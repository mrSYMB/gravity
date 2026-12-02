package proxy

import (
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"testing"
)

func TestHandleFsReadCompatServesRanges(t *testing.T) {
	dir := t.TempDir()
	t.Setenv("MULTIGRAVITY_ALLOWED_WORKSPACE_ROOTS", dir)
	resetWorkspaceRootsForTest()
	t.Cleanup(resetWorkspaceRootsForTest)

	name := "hello.txt"
	if err := os.WriteFile(filepath.Join(dir, name), []byte("hello"), 0o600); err != nil {
		t.Fatal(err)
	}
	query := url.Values{"location[directory]": {dir}}
	req := httptest.NewRequest(http.MethodGet, "/api/fs/read/"+name+"?"+query.Encode(), nil)
	rec := httptest.NewRecorder()
	(&Proxy{}).HandleFsReadCompat(rec, req)
	if rec.Code != http.StatusOK || rec.Body.String() != "hello" {
		t.Fatalf("read = %d %q", rec.Code, rec.Body.String())
	}

	req = httptest.NewRequest(http.MethodGet, "/api/fs/read/"+name+"?"+query.Encode(), nil)
	req.Header.Set("Range", "bytes=1-3")
	rec = httptest.NewRecorder()
	(&Proxy{}).HandleFsReadCompat(rec, req)
	if rec.Code != http.StatusPartialContent || rec.Body.String() != "ell" {
		t.Fatalf("range = %d %q", rec.Code, rec.Body.String())
	}
}

func TestHandleFsReadCompatRefusesEscapesAndSecrets(t *testing.T) {
	dir := t.TempDir()
	t.Setenv("MULTIGRAVITY_ALLOWED_WORKSPACE_ROOTS", dir)
	resetWorkspaceRootsForTest()
	t.Cleanup(resetWorkspaceRootsForTest)

	for _, name := range []string{"../outside.txt", ".env"} {
		req := httptest.NewRequest(http.MethodGet, "/api/fs/read/"+name+"?location%5Bdirectory%5D="+url.QueryEscape(dir), nil)
		rec := httptest.NewRecorder()
		(&Proxy{}).HandleFsReadCompat(rec, req)
		if rec.Code != http.StatusForbidden {
			t.Errorf("%s = %d, want 403", name, rec.Code)
		}
	}
}
