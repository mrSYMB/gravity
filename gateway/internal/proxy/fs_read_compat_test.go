package proxy

import (
	"encoding/json"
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

func TestHandleFsReadCompatServesDirectoryListing(t *testing.T) {
	dir := t.TempDir()
	t.Setenv("MULTIGRAVITY_ALLOWED_WORKSPACE_ROOTS", dir)
	resetWorkspaceRootsForTest()
	t.Cleanup(resetWorkspaceRootsForTest)

	legalDir := filepath.Join(dir, "legal")
	if err := os.MkdirAll(filepath.Join(legalDir, "sub"), 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(legalDir, "offer.md"), []byte("# Offer"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(legalDir, ".env"), []byte("SECRET=1"), 0o644); err != nil {
		t.Fatal(err)
	}

	query := url.Values{"location[directory]": {dir}}
	req := httptest.NewRequest(http.MethodGet, "/api/fs/read/legal?"+query.Encode(), nil)
	rec := httptest.NewRecorder()
	(&Proxy{}).HandleFsReadCompat(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("status = %d, want 200: %s", rec.Code, rec.Body.String())
	}
	if ct := rec.Header().Get("Content-Type"); ct != "application/vnd.gravity.directory+json; charset=utf-8" {
		t.Fatalf("Content-Type = %q", ct)
	}
	var body struct {
		Path    string `json:"path"`
		Entries []struct {
			Name  string `json:"name"`
			IsDir bool   `json:"isDir"`
			Size  int64  `json:"size"`
		} `json:"entries"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &body); err != nil {
		t.Fatalf("decode json: %v", err)
	}
	if len(body.Entries) != 2 {
		t.Fatalf("entries = %+v, want 2 (.env must be filtered)", body.Entries)
	}
	if body.Entries[0].Name != "sub" || !body.Entries[0].IsDir {
		t.Fatalf("first entry = %+v, want sub dir first", body.Entries[0])
	}
	if body.Entries[1].Name != "offer.md" || body.Entries[1].IsDir || body.Entries[1].Size != 7 {
		t.Fatalf("second entry = %+v, want offer.md size 7", body.Entries[1])
	}
}
