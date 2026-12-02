package auth

import (
	"encoding/base64"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestExtractTokenBasic(t *testing.T) {
	req := httptest.NewRequest(http.MethodGet, "/api/fs/read/file.cpp", nil)
	req.Header.Set("Authorization", "Basic "+base64.StdEncoding.EncodeToString([]byte("gravity:device-token")))
	if got := ExtractToken(req); got != "device-token" {
		t.Fatalf("ExtractToken = %q, want device-token", got)
	}
}

func TestExtractTokenBasicRejectsMalformed(t *testing.T) {
	for _, header := range []string{"Basic !!!", "Basic " + base64.StdEncoding.EncodeToString([]byte("gravity:")), "Basic " + base64.StdEncoding.EncodeToString([]byte("gravity"))} {
		req := httptest.NewRequest(http.MethodGet, "/api/fs/read/file.cpp", nil)
		req.Header.Set("Authorization", header)
		if got := ExtractToken(req); got != "" {
			t.Errorf("ExtractToken(%q) = %q, want empty", header, got)
		}
	}
}
