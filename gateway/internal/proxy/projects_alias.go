package proxy

import (
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"os"
	"path/filepath"
	"runtime"
	"sort"
	"strings"
	"time"

	"antigravity-mobile/internal/config"
)

// WorkspaceAliasesStore manages custom display aliases for workspaces and paths.
type WorkspaceAliasesStore struct {
	Version   int               `json:"version"`
	UpdatedAt string            `json:"updated_at,omitempty"`
	Aliases   map[string]string `json:"aliases"`
}

func getWorkspaceAliasesFilePath() string {
	return filepath.Join(config.GetDataDir(), "workspace_aliases.json")
}

func normalizeWorkspaceKey(raw string) string {
	if strings.TrimSpace(raw) == "" {
		return ""
	}
	cleaned := strings.TrimRight(filepath.Clean(uriToPath(raw)), "/\\")
	if runtime.GOOS == "windows" {
		cleaned = strings.ToLower(cleaned)
	}
	return cleaned
}

func canonicalAliases(aliases map[string]string) map[string]string {
	keys := make([]string, 0, len(aliases))
	for key := range aliases {
		keys = append(keys, key)
	}
	sort.Strings(keys)
	out := make(map[string]string, len(aliases))
	for _, key := range keys {
		out[normalizeWorkspaceKey(key)] = aliases[key]
	}
	// An already canonical entry wins deterministically over legacy spellings.
	for _, key := range keys {
		if key == normalizeWorkspaceKey(key) {
			out[key] = aliases[key]
		}
	}
	return out
}

var (
	cachedAliasesPath  string
	cachedAliasesMTime time.Time
	cachedAliasesSize  int64
	cachedAliasesMap   map[string]string
)

func cloneAliasesMap(src map[string]string) map[string]string {
	out := make(map[string]string, len(src))
	for k, v := range src {
		out[k] = v
	}
	return out
}

func loadWorkspaceAliases() map[string]string {
	filePath := getWorkspaceAliasesFilePath()
	fi, err := os.Stat(filePath)
	if err != nil {
		return make(map[string]string)
	}

	workspaceAliasesMu.RLock()
	if cachedAliasesMap != nil &&
		cachedAliasesPath == filePath &&
		cachedAliasesMTime.Equal(fi.ModTime()) &&
		cachedAliasesSize == fi.Size() {
		cp := cloneAliasesMap(cachedAliasesMap)
		workspaceAliasesMu.RUnlock()
		return cp
	}
	workspaceAliasesMu.RUnlock()

	workspaceAliasesMu.Lock()
	defer workspaceAliasesMu.Unlock()

	data, err := os.ReadFile(filePath)
	if err != nil {
		return make(map[string]string)
	}

	var store WorkspaceAliasesStore
	if err := json.Unmarshal(data, &store); err != nil {
		slog.Warn(fmt.Sprintf("[Projects] Warning: failed to parse workspace aliases from %s", filePath), "err", err)
		return make(map[string]string)
	}

	if store.Aliases == nil {
		store.Aliases = make(map[string]string)
	}
	store.Aliases = canonicalAliases(store.Aliases)
	cachedAliasesPath = filePath
	cachedAliasesMTime = fi.ModTime()
	cachedAliasesSize = fi.Size()
	cachedAliasesMap = cloneAliasesMap(store.Aliases)
	return cloneAliasesMap(store.Aliases)
}

func saveWorkspaceAlias(rawKey string, alias string) error {
	normKey := normalizeWorkspaceKey(rawKey)
	if normKey == "" {
		return fmt.Errorf("invalid path or uri")
	}

	workspaceAliasesMu.Lock()
	defer workspaceAliasesMu.Unlock()

	filePath := getWorkspaceAliasesFilePath()
	dir := filepath.Dir(filePath)
	if err := os.MkdirAll(dir, 0755); err != nil {
		return fmt.Errorf("failed to create data directory: %w", err)
	}

	store := WorkspaceAliasesStore{
		Version: 1,
		Aliases: make(map[string]string),
	}

	if data, err := os.ReadFile(filePath); err == nil {
		_ = json.Unmarshal(data, &store)
		if store.Aliases == nil {
			store.Aliases = make(map[string]string)
		}
	}

	store.Aliases = canonicalAliases(store.Aliases)
	cleanAlias := strings.TrimSpace(alias)
	if len([]rune(cleanAlias)) > 128 {
		cleanAlias = string([]rune(cleanAlias)[:128])
	}
	if cleanAlias == "" {
		delete(store.Aliases, normKey)
	} else {
		if _, exists := store.Aliases[normKey]; !exists && len(store.Aliases) >= 512 {
			return fmt.Errorf("too many workspace aliases (max 512)")
		}
		store.Aliases[normKey] = cleanAlias
	}

	store.UpdatedAt = time.Now().UTC().Format(time.RFC3339)

	buf, err := json.MarshalIndent(store, "", "  ")
	if err != nil {
		return fmt.Errorf("failed to encode workspace aliases: %w", err)
	}

	tmpFile := filePath + ".tmp"
	if err := os.WriteFile(tmpFile, buf, 0644); err != nil {
		return fmt.Errorf("failed to write temp aliases file: %w", err)
	}

	if err := os.Rename(tmpFile, filePath); err != nil {
		return fmt.Errorf("failed to replace aliases file: %w", err)
	}

	if fi, statErr := os.Stat(filePath); statErr == nil {
		cachedAliasesPath = filePath
		cachedAliasesMTime = fi.ModTime()
		cachedAliasesSize = fi.Size()
		cachedAliasesMap = cloneAliasesMap(store.Aliases)
	} else {
		cachedAliasesMap = nil
	}

	return nil
}

// UpdateProjectAliasRequest represents payload to set/clear workspace alias.
type UpdateProjectAliasRequest struct {
	Path  string `json:"path"`
	Alias string `json:"alias"`
}

// HandleProjectAlias handles POST /gateway/projects/alias.
func (p *Proxy) HandleProjectAlias(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
		return
	}

	var req UpdateProjectAliasRequest
	if err := json.NewDecoder(io.LimitReader(r.Body, 64*1024)).Decode(&req); err != nil {
		http.Error(w, "Invalid request body: "+err.Error(), http.StatusBadRequest)
		return
	}

	targetPath := strings.TrimSpace(req.Path)
	if targetPath == "" {
		http.Error(w, "Path cannot be empty", http.StatusBadRequest)
		return
	}

	if err := saveWorkspaceAlias(targetPath, req.Alias); err != nil {
		slog.Warn(fmt.Sprintf("[Proxy] Failed to save workspace alias for %s", targetPath), "err", err)
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
	p.invalidateProjectsCache()

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write([]byte(`{"status":"ok"}`))
}
