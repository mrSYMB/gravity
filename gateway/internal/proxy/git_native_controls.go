package proxy

import (
	"antigravity-mobile/internal/procutil"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"os"
	"os/exec"
	"strings"
	"time"
)

// HandleNativeGitDiff reads only a path currently reported by this conversation's repository.
func (p *Proxy) HandleNativeGitDiff(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
		return
	}
	var req struct {
		CascadeID string `json:"cascadeId"`
		Path      string `json:"path"`
	}
	if json.NewDecoder(io.LimitReader(r.Body, 64*1024)).Decode(&req) != nil || !cascadeIDRe.MatchString(req.CascadeID) || req.Path == "" {
		writeJSONError(w, "Invalid conversation or file path", http.StatusBadRequest)
		return
	}
	port, token := p.ActiveUpstream()
	if port == 0 {
		writeJSONError(w, "No active Antigravity upstream", http.StatusServiceUnavailable)
		return
	}
	root, err := p.resolveCascadeRepo(r.Context(), req.CascadeID, port, token)
	if err != nil {
		writeJSONError(w, err.Error(), gitErrorStatus(err))
		return
	}
	diff, err := nativeGitDiff(r.Context(), root, req.Path)
	if err != nil {
		writeJSONError(w, err.Error(), http.StatusUnprocessableEntity)
		return
	}
	writeGitJSON(w, map[string]interface{}{"path": req.Path, "diff": diff})
}

func nativeGitDiff(parent context.Context, root, path string) (string, error) {
	status, err := gitStatusCached(parent, root, true)
	if err != nil {
		return "", err
	}
	var selected *GitFileStatus
	for i := range status.Files {
		if status.Files[i].Path == path {
			selected = &status.Files[i]
			break
		}
	}
	if selected == nil || strings.HasPrefix(path, "-") || resolveRepoSubpath(root, path) == "" {
		return "", errors.New("File is not a current repository change")
	}
	ctx, cancel := context.WithTimeout(parent, 15*time.Second)
	defer cancel()
	run := func(args ...string) (string, error) {
		cmd := procutil.HideWindow(exec.CommandContext(ctx, "git", append([]string{"--literal-pathspecs", "-C", root}, args...)...))
		cmd.Env = append(os.Environ(), "GIT_TERMINAL_PROMPT=0", "GIT_OPTIONAL_LOCKS=0")
		out := &limitedBuffer{max: gitMaxOutput}
		cmd.Stdout = out
		cmd.Stderr = out
		err := cmd.Run()
		if err != nil {
			var exit *exec.ExitError
			if !(len(args) > 1 && args[1] == "--no-index" && errors.As(err, &exit) && exit.ExitCode() == 1) {
				return "", err
			}
		}
		return out.buf.String(), nil
	}
	if selected.Status == "UNTRACKED" {
		return run("diff", "--no-index", "--no-ext-diff", "--no-textconv", "--", os.DevNull, resolveRepoSubpath(root, path))
	}
	// Separate index and worktree diffs also work before the repository's first commit.
	staged, err := run("diff", "--cached", "--no-ext-diff", "--no-textconv", "--", path)
	if err != nil {
		return "", err
	}
	working, err := run("diff", "--no-ext-diff", "--no-textconv", "--", path)
	if err != nil {
		return "", err
	}
	result := staged + working
	if len(result) > gitMaxOutput {
		result = result[:gitMaxOutput] + "\n[diff truncated]"
	}
	return result, nil
}
