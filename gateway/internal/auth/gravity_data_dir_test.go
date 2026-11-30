package auth

import (
	"os"
	"path/filepath"
	"testing"
)

func TestGravityAdminTokenIgnoresLegacyDefaultDirectory(t *testing.T) {
	home := t.TempDir()
	t.Setenv("HOME", home)
	t.Setenv("USERPROFILE", home)
	t.Setenv("GRAVITY_DATA_DIR", "")
	t.Setenv("MULTIGRAVITY_DATA_DIR", "")
	t.Setenv("MULTIGRAVITY_AUTH_STORE_PATH", "")
	t.Setenv("AUTH_STORE_PATH", "")
	t.Setenv("MULTIGRAVITY_ADMIN_TOKEN", "")
	for dir, token := range map[string]string{".gravity": "gravity-fixture-token", ".multigravity": "legacy-fixture-token"} {
		path := filepath.Join(home, dir)
		if err := os.MkdirAll(path, 0700); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(filepath.Join(path, "admin_token"), []byte(token), 0600); err != nil {
			t.Fatal(err)
		}
	}
	path, generated, err := EnsureAdminToken(false)
	if err != nil || generated {
		t.Fatalf("expected existing Gravity token: generated=%v err=%v", generated, err)
	}
	if path != filepath.Join(home, ".gravity", "admin_token") || GetAdminToken() != "gravity-fixture-token" {
		t.Fatal("auth used a different token directory from Gravity")
	}
	if DefaultAuthStorePath() != filepath.Join(home, ".gravity", "auth_store.json") {
		t.Fatal("paired-device store must share the Gravity data directory")
	}
}

func TestGravityDataDirectoryPrecedesLegacyOverride(t *testing.T) {
	home := t.TempDir()
	t.Setenv("HOME", home)
	t.Setenv("USERPROFILE", home)
	gravity := filepath.Join(home, "gravity-custom")
	legacy := filepath.Join(home, "legacy-custom")
	t.Setenv("GRAVITY_DATA_DIR", gravity)
	t.Setenv("MULTIGRAVITY_DATA_DIR", legacy)
	if DefaultDataDir() != gravity {
		t.Fatal("explicit Gravity directory must take precedence")
	}
	t.Setenv("GRAVITY_DATA_DIR", "")
	if DefaultDataDir() != legacy {
		t.Fatal("explicit legacy directory remains a supported compatibility override")
	}
}
