package proxy

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"antigravity-mobile/internal/inspector"
)

func TestDoctorReportsProtocolAndChecks(t *testing.T) {
	p := NewProxy(inspector.NewInspector(5 * time.Second))
	p.SetGatewayVersion("1.3.0-test")
	p.SetGatewayIdentity("gw_test", "TEST")

	rec := httptest.NewRecorder()
	p.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "/gateway/doctor", nil))
	if rec.Code != http.StatusOK {
		t.Fatalf("status = %d body=%s", rec.Code, rec.Body.String())
	}
	if got := rec.Header().Get("Cache-Control"); got != "no-store" {
		t.Errorf("Cache-Control = %q", got)
	}

	var body DoctorReport
	if err := json.Unmarshal(rec.Body.Bytes(), &body); err != nil {
		t.Fatalf("decode: %v body=%s", err, rec.Body.String())
	}
	if body.Protocol != GatewayProtocol {
		t.Errorf("protocol = %d, want %d", body.Protocol, GatewayProtocol)
	}
	if !strings.Contains(body.Gateway.Version, "test") {
		t.Errorf("gateway version = %q", body.Gateway.Version)
	}
	if body.Gateway.ID != "gw_test" || body.Gateway.Name != "TEST" {
		t.Errorf("identity = %q/%q", body.Gateway.ID, body.Gateway.Name)
	}
	if len(body.Endpoints) == 0 || body.Endpoints["events"] != "/gateway/events" {
		t.Errorf("endpoints = %+v", body.Endpoints)
	}
	want := map[string]bool{"gateway": true, "upstream": true, "compatibility": true, "protocol": true}
	for _, check := range body.Checks {
		delete(want, check.ID)
		if check.Status == "" {
			t.Errorf("check %q has no status", check.ID)
		}
	}
	if len(want) != 0 {
		t.Errorf("missing checks: %v (got %+v)", want, body.Checks)
	}
	for _, forbidden := range []string{"csrf", "bearer", "admin_token", "http://", "https://"} {
		if strings.Contains(strings.ToLower(rec.Body.String()), forbidden) {
			t.Errorf("doctor leaks %q: %s", forbidden, rec.Body.String())
		}
	}
}

func TestDoctorRejectsNonGet(t *testing.T) {
	p := NewProxy(inspector.NewInspector(5 * time.Second))
	rec := httptest.NewRecorder()
	p.ServeHTTP(rec, httptest.NewRequest(http.MethodPost, "/gateway/doctor", nil))
	if rec.Code != http.StatusMethodNotAllowed {
		t.Fatalf("status = %d, want 405", rec.Code)
	}
	if got := rec.Header().Get("Allow"); got != http.MethodGet {
		t.Errorf("Allow = %q", got)
	}
}

func TestCompatibilityCheckStatuses(t *testing.T) {
	cases := []struct {
		name   string
		compat *Compatibility
		want   string
	}{
		{"missing", nil, "unknown"},
		{"unchecked", &Compatibility{CoreOK: true}, "unknown"},
		{"unsupported", &Compatibility{Checked: true, CoreOK: false, Version: "2.36.0"}, "unsupported"},
		{"degraded", &Compatibility{Checked: true, CoreOK: true, Unavailable: []string{"search"}}, "degraded"},
		{"ok", &Compatibility{Checked: true, CoreOK: true}, "ok"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := compatibilityCheck(tc.compat).Status; got != tc.want {
				t.Errorf("status = %q, want %q", got, tc.want)
			}
		})
	}
}
