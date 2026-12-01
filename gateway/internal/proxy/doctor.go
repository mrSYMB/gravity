package proxy

import (
	"encoding/json"
	"net/http"
	"runtime"
	"time"

	"antigravity-mobile/internal/inspector"
)

// GatewayProtocol is the client-facing protocol version this build speaks.
// /gateway/doctor reports it so the app can tell "update the gateway" from
// "update the app" without guessing from an HTTP error.
const GatewayProtocol = 1

// DoctorGateway is the gateway half of a doctor report.
type DoctorGateway struct {
	Version string `json:"version,omitempty"`
	ID      string `json:"id,omitempty"`
	Name    string `json:"name,omitempty"`
	OS      string `json:"os"`
}

// DoctorUpstream is the Antigravity language-server half of a doctor report.
type DoctorUpstream struct {
	Found   bool   `json:"found"`
	Healthy bool   `json:"healthy"`
	Version string `json:"version,omitempty"`
	PID     int    `json:"pid,omitempty"`
	Port    int    `json:"port,omitempty"`
	Reason  string `json:"reason,omitempty"`
}

// DoctorCheck is one named verdict for a support report. Status is stable:
// "ok", "degraded", "unsupported", "unknown", "not_found" or "unhealthy".
type DoctorCheck struct {
	ID     string `json:"id"`
	Status string `json:"status"`
	Detail string `json:"detail,omitempty"`
}

// DoctorReport is the authenticated GET /gateway/doctor payload. It carries
// versions, health and feature availability only: no tokens, paths or addresses.
type DoctorReport struct {
	Protocol  int               `json:"protocol"`
	Gateway   DoctorGateway     `json:"gateway"`
	Upstream  DoctorUpstream    `json:"upstream"`
	Compat    *Compatibility    `json:"compat,omitempty"`
	Checks    []DoctorCheck     `json:"checks"`
	Endpoints map[string]string `json:"endpoints"`
	Timestamp time.Time         `json:"timestamp"`
}

func compatibilityCheck(compat *Compatibility) DoctorCheck {
	check := DoctorCheck{ID: "compatibility", Status: "unknown"}
	if compat == nil || !compat.Checked {
		return check
	}
	switch {
	case !compat.CoreOK:
		check.Status = "unsupported"
		if compat.Version != "" {
			check.Detail = "Antigravity " + compat.Version
		}
	case len(compat.Unavailable) > 0:
		check.Status = "degraded"
	default:
		check.Status = "ok"
	}
	return check
}

func (p *Proxy) handleDoctor(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		w.Header().Set("Allow", http.MethodGet)
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}

	var current *inspector.InstanceInfo
	if p.insp != nil {
		current = p.insp.Current()
	}
	compat := p.currentCompatibility(current)
	gwID, gwName := p.GatewayIdentity()
	version := p.GatewayVersion()
	if version == "" {
		version = "dev"
	}

	upstream := DoctorUpstream{Found: current != nil}
	if current != nil {
		upstream.Healthy = current.IsHealthy
		upstream.Version = current.Version
		upstream.PID = current.PID
		upstream.Port = current.Port
	}
	if !upstream.Healthy {
		upstream.Reason = p.upstreamFailureReason()
	}

	checks := []DoctorCheck{
		{ID: "gateway", Status: "ok", Detail: version},
		{ID: "upstream", Status: "ok"},
		compatibilityCheck(compat),
		{ID: "protocol", Status: "ok", Detail: "1"},
	}
	if !upstream.Found {
		checks[1].Status = "not_found"
		if upstream.Reason != "" {
			checks[1].Detail = upstream.Reason
		}
	} else if !upstream.Healthy {
		checks[1].Status = "unhealthy"
		if upstream.Reason != "" {
			checks[1].Detail = upstream.Reason
		}
	}

	report := DoctorReport{
		Protocol: GatewayProtocol,
		Gateway: DoctorGateway{
			Version: version,
			ID:      gwID,
			Name:    gwName,
			OS:      runtime.GOOS,
		},
		Upstream: upstream,
		Compat:   compat,
		Checks:   checks,
		Endpoints: map[string]string{
			"doctor":   "/gateway/doctor",
			"status":   "/gateway/status",
			"projects": "/gateway/projects",
			"models":   "/gateway/models",
			"events":   "/gateway/events",
			"cascade":  "/gateway/cascade/stream",
		},
		Timestamp: time.Now().UTC(),
	}

	data, err := json.Marshal(report)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(data)
}
