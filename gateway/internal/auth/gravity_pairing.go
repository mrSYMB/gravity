package auth

import (
	"encoding/base64"
	"encoding/json"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"

	"github.com/skip2/go-qrcode"
)

// Gravity invitations advertise only the private tailnet route. They never
// contain an admin/device token, LAN fallback, relay or third-party URL.
type GravityInvitation struct {
	URI       string    `json:"uri"`
	PNG       string    `json:"png_base64"`
	ExpiresAt time.Time `json:"expires_at"`
	Origin    string    `json:"origin"`
}

func tailscaleIPv4(host string) bool {
	address, err := netip.ParseAddr(host)
	return err == nil && netip.MustParsePrefix("100.64.0.0/10").Contains(address)
}

func gravityPairingOrigin(host string, port int, ssl bool) string {
	if override := strings.TrimSpace(os.Getenv("GRAVITY_PAIR_ORIGIN")); override != "" {
		return strings.TrimRight(override, "/")
	}
	if !tailscaleIPv4(host) {
		addresses, _ := net.InterfaceAddrs()
		host = ""
		for _, address := range addresses {
			ip, _, err := net.ParseCIDR(address.String())
			if err == nil && tailscaleIPv4(ip.String()) {
				host = ip.String()
				break
			}
		}
	}
	if host == "" {
		return ""
	}
	scheme := "http"
	if ssl {
		scheme = "https"
	}
	return scheme + "://" + net.JoinHostPort(host, strconv.Itoa(port))
}

// HandleGravitySession creates the invitation on an explicit admin action.
// Unlike the legacy endpoint, it never prints pairing secrets into service logs.
func (h *AuthHandler) HandleGravitySession(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("Content-Type", "application/json")
	fail := func(status int, message string) {
		w.WriteHeader(status)
		_ = json.NewEncoder(w).Encode(map[string]string{"error": message})
	}
	if r.Method != http.MethodPost {
		w.Header().Set("Allow", "POST")
		fail(http.StatusMethodNotAllowed, "method not allowed")
		return
	}
	// Always require the actual admin credential, including loopback requests.
	if token := GetAdminToken(); token == "" || !ConstantTimeTokenEquals(BearerToken(r), token) {
		fail(http.StatusUnauthorized, "administrator token required")
		return
	}
	if h.limiter != nil && !h.limiter.Allow("gravity-pair:"+RateLimitKeyIP(ExtractClientIP(r)), 5, time.Minute) {
		w.Header().Set("Retry-After", "60")
		fail(http.StatusTooManyRequests, "too many pairing invitations")
		return
	}
	h.mu.RLock()
	origin := gravityPairingOrigin(h.host, h.port, h.ssl)
	name := h.gatewayName
	h.mu.RUnlock()
	if origin == "" {
		fail(http.StatusServiceUnavailable, "connect Tailscale on this computer first")
		return
	}
	session, err := h.pairingMgr.GenerateSession(DefaultPairingTTL)
	if err != nil {
		fail(http.StatusInternalServerError, "could not create invitation")
		return
	}
	query := url.Values{"code": {session.Code}, "url": {origin}, "name": {name}}
	// Custom URI query items use RFC3986 percent encoding, not HTML form '+' spaces.
	uri := "gravity://pair?" + strings.ReplaceAll(query.Encode(), "+", "%20")
	png, err := qrcode.Encode(uri, qrcode.Medium, 384)
	if err != nil {
		fail(http.StatusInternalServerError, "could not create QR code")
		return
	}
	_ = json.NewEncoder(w).Encode(GravityInvitation{uri, base64.StdEncoding.EncodeToString(png), session.ExpiresAt, origin})
}
