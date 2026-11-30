package auth

import (
	"bytes"
	"encoding/base64"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func TestGravityInvitationLifecycle(t *testing.T) {
	const admin = "fixture-admin-secret"
	t.Setenv("MULTIGRAVITY_ADMIN_TOKEN", admin)
	store, err := NewAuthStore(filepath.Join(t.TempDir(), "auth.json"))
	if err != nil {
		t.Fatal(err)
	}
	defer store.Close()
	manager := NewPairingManager()
	h := NewAuthHandler(store, manager, "100.100.10.20", 58900, false)
	defer h.Close()
	mux := http.NewServeMux()
	mux.HandleFunc("/api/v1/auth/gravity/session", h.HandleGravitySession)
	mux.HandleFunc("/api/v1/auth/pair", h.HandlePair)
	mux.HandleFunc("/gateway/events", func(w http.ResponseWriter, _ *http.Request) { w.WriteHeader(http.StatusNoContent) })
	router := AuthMiddleware(store, mux)
	request := func(method, path, token string, body []byte) *httptest.ResponseRecorder {
		r := httptest.NewRequest(method, path, bytes.NewReader(body))
		r.RemoteAddr = "100.100.20.30:1234"
		if token != "" {
			r.Header.Set("Authorization", "Bearer "+token)
		}
		w := httptest.NewRecorder()
		router.ServeHTTP(w, r)
		return w
	}
	for _, credential := range []string{"", "wrong-token"} {
		if got := request("POST", "/api/v1/auth/gravity/session", credential, nil).Code; got != 401 {
			t.Fatalf("invitation without admin: %d", got)
		}
	}
	// Even localhost cannot create an invitation without the real administrator key.
	r := httptest.NewRequest("POST", "/api/v1/auth/gravity/session", nil)
	r.RemoteAddr = "127.0.0.1:1234"
	w := httptest.NewRecorder()
	router.ServeHTTP(w, r)
	if w.Code != 401 {
		t.Fatalf("loopback without admin: %d", w.Code)
	}
	if got := request("GET", "/api/v1/auth/gravity/session", admin, nil).Code; got != 405 {
		t.Fatalf("GET created invitation: %d", got)
	}
	w = request("POST", "/api/v1/auth/gravity/session", admin, nil)
	if w.Code != 200 {
		t.Fatalf("create: %d", w.Code)
	}
	if w.Header().Get("Cache-Control") != "no-store" {
		t.Fatal("invitation can be cached")
	}
	var invitation GravityInvitation
	if err := json.Unmarshal(w.Body.Bytes(), &invitation); err != nil {
		t.Fatal(err)
	}
	u, err := url.Parse(invitation.URI)
	if err != nil {
		t.Fatal(err)
	}
	if u.Scheme != "gravity" || u.Host != "pair" || u.Query().Get("url") != "http://100.100.10.20:58900" {
		t.Fatal("wrong pairing route")
	}
	if strings.Contains(invitation.URI, admin) || strings.Contains(invitation.URI, "token") {
		t.Fatal("admin credential in invitation")
	}
	if left := time.Until(invitation.ExpiresAt); left < 4*time.Minute || left > 5*time.Minute {
		t.Fatalf("invalid TTL: %s", left)
	}
	png, err := base64.StdEncoding.DecodeString(invitation.PNG)
	if err != nil || !bytes.HasPrefix(png, []byte("\x89PNG\r\n\x1a\n")) {
		t.Fatal("QR is not PNG")
	}
	body, _ := json.Marshal(PairRequest{PairingCode: u.Query().Get("code"), DeviceName: "Gravity fixture", Platform: "android"})
	// A preview/GET must never spend the code.
	if got := request("GET", "/api/v1/auth/pair", "", body).Code; got != 405 {
		t.Fatalf("GET redeemed code: %d", got)
	}
	w = request("POST", "/api/v1/auth/pair", "", body)
	if w.Code != 200 {
		t.Fatalf("redeem: %d", w.Code)
	}
	var paired PairResponse
	if err := json.Unmarshal(w.Body.Bytes(), &paired); err != nil {
		t.Fatal(err)
	}
	if paired.DeviceToken == "" || paired.DeviceToken == admin {
		t.Fatal("no separate device credential")
	}
	if got := request("POST", "/api/v1/auth/pair", "", body).Code; got != 401 {
		t.Fatalf("invitation replay: %d", got)
	}
	if got := request("GET", "/gateway/events", paired.DeviceToken, nil).Code; got != 204 {
		t.Fatalf("device event auth: %d", got)
	}
	if got := request("POST", "/api/v1/auth/gravity/session", paired.DeviceToken, nil).Code; got != 401 {
		t.Fatalf("device minted invitations: %d", got)
	}
	// This phone's private identity rotates its existing access on re-pairing.
	var first, second PairResponse
	for index := 0; index < 2; index++ {
		session, err := manager.GenerateSession(DefaultPairingTTL)
		if err != nil {
			t.Fatal(err)
		}
		body, _ := json.Marshal(PairRequest{PairingCode: session.Code, DeviceName: "Same phone", DeviceKey: "fixture-stable-device-key"})
		w = request("POST", "/api/v1/auth/pair", "", body)
		if w.Code != 200 {
			t.Fatalf("re-pair: %d", w.Code)
		}
		if index == 0 {
			_ = json.Unmarshal(w.Body.Bytes(), &first)
		} else {
			_ = json.Unmarshal(w.Body.Bytes(), &second)
		}
	}
	if first.DeviceID != second.DeviceID || first.DeviceToken == second.DeviceToken {
		t.Fatal("device identity/token rotation failed")
	}
	if len(store.ListDevices()) != 2 {
		t.Fatal("re-pairing accumulated duplicate devices")
	}
	if got := request("GET", "/gateway/events", first.DeviceToken, nil).Code; got != 401 {
		t.Fatalf("old credential still works: %d", got)
	}
	if got := request("GET", "/gateway/events", second.DeviceToken, nil).Code; got != 204 {
		t.Fatalf("rotated credential: %d", got)
	}
	if err := store.RemoveDevice(second.DeviceID); err != nil {
		t.Fatal(err)
	}
	if got := request("GET", "/gateway/events", second.DeviceToken, nil).Code; got != 401 {
		t.Fatalf("revoked credential: %d", got)
	}
}
