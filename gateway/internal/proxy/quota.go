package proxy

import (
	"encoding/json"
	"fmt"
	"net/http"
	"time"

	"antigravity-mobile/internal/cockpit"
)

// QuotaWindow is one quota pool as the app draws it: percentage left and when it resets.
type QuotaWindow struct {
	RemainingPercent float64 `json:"remainingPercent"`
	ResetAt          string  `json:"resetAt,omitempty"`
	ResetFriendly    string  `json:"resetFriendly,omitempty"`
}

// QuotaProvider groups the two windows a provider exposes.
type QuotaProvider struct {
	FiveHour *QuotaWindow `json:"fiveHour,omitempty"`
	Weekly   *QuotaWindow `json:"weekly,omitempty"`
}

// QuotaReport is the authenticated GET /gateway/quota payload. It carries no account identity.
type QuotaReport struct {
	Gemini    *QuotaProvider `json:"gemini,omitempty"`
	Claude    *QuotaProvider `json:"claude,omitempty"`
	UpdatedAt int64          `json:"updatedAt,omitempty"`
}

func quotaWindow(metric *cockpit.QuotaMetric) *QuotaWindow {
	if metric == nil || metric.IsPlaceholder {
		return nil
	}
	return &QuotaWindow{
		RemainingPercent: metric.RemainingPercent,
		ResetAt:          metric.ResetTime,
		ResetFriendly:    metric.ResetFriendly,
	}
}

func quotaProvider(fiveHour, weekly *cockpit.QuotaMetric) *QuotaProvider {
	five, week := quotaWindow(fiveHour), quotaWindow(weekly)
	if five == nil && week == nil {
		return nil
	}
	return &QuotaProvider{FiveHour: five, Weekly: week}
}

func quotaReport(account *cockpit.AccountQuota) QuotaReport {
	if account == nil {
		return QuotaReport{}
	}
	return QuotaReport{
		Gemini:    quotaProvider(account.Gemini5h, account.GeminiWeekly),
		Claude:    quotaProvider(account.Claude5h, account.ClaudeWeekly),
		UpdatedAt: account.UpdatedAt,
	}
}

func writeQuotaError(w http.ResponseWriter, status int, code string) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(map[string]string{"error": code})
}

func (p *Proxy) handleQuota(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		w.Header().Set("Allow", http.MethodGet)
		writeQuotaError(w, http.StatusMethodNotAllowed, "method_not_allowed")
		return
	}
	port, token := p.ActiveUpstream()
	if port <= 0 {
		writeQuotaError(w, http.StatusServiceUnavailable, "upstream_not_connected")
		return
	}
	account, err := cockpit.FetchLiveQuota(cockpit.LiveQuotaClient(), fmt.Sprintf("https://127.0.0.1:%d", port), token)
	if err != nil || account == nil {
		writeQuotaError(w, http.StatusServiceUnavailable, "quota_unavailable")
		return
	}
	report := quotaReport(account)
	if report.UpdatedAt == 0 {
		report.UpdatedAt = time.Now().UnixMilli()
	}
	data, err := json.Marshal(report)
	if err != nil {
		writeQuotaError(w, http.StatusInternalServerError, "internal")
		return
	}
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(data)
}
