package proxy

import (
	"encoding/json"
	"strings"
	"testing"

	"antigravity-mobile/internal/cockpit"
)

func TestQuotaReportMapsProviderWindows(t *testing.T) {
	account := &cockpit.AccountQuota{
		Email: "private@example.com",
		Gemini5h: &cockpit.QuotaMetric{
			RemainingPercent: 85,
			ResetFriendly:    "in 2h",
		},
		GeminiWeekly: &cockpit.QuotaMetric{RemainingPercent: 42},
	}
	report := quotaReport(account)
	if report.Gemini == nil || report.Gemini.FiveHour == nil || report.Gemini.Weekly == nil {
		t.Fatalf("gemini windows missing: %+v", report)
	}
	if report.Gemini.FiveHour.RemainingPercent != 85 || report.Gemini.FiveHour.ResetFriendly != "in 2h" {
		t.Errorf("five-hour window = %+v", report.Gemini.FiveHour)
	}
	if report.Claude != nil {
		t.Errorf("claude must stay absent when the account has no claude windows: %+v", report.Claude)
	}

	data, err := json.Marshal(report)
	if err != nil {
		t.Fatal(err)
	}
	body := string(data)
	for _, forbidden := range []string{"private@example.com", "email", "name"} {
		if strings.Contains(strings.ToLower(body), forbidden) {
			t.Errorf("quota report leaks %q: %s", forbidden, body)
		}
	}
}

func TestQuotaWindowSkipsPlaceholders(t *testing.T) {
	if got := quotaWindow(&cockpit.QuotaMetric{IsPlaceholder: true, RemainingPercent: 100}); got != nil {
		t.Errorf("placeholder window = %+v", got)
	}
	if got := quotaProvider(nil, &cockpit.QuotaMetric{IsPlaceholder: true}); got != nil {
		t.Errorf("all-placeholder provider = %+v", got)
	}
}
