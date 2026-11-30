package proxy

import (
	"net/url"
	pathpkg "path"
	"path/filepath"
	"runtime"
	"strings"
)

func isRemoteURI(uri string) bool {
	return strings.HasPrefix(uri, "vscode-remote://") || strings.HasPrefix(uri, "ssh://")
}

func normalizeURI(raw string) string {
	raw = strings.TrimSpace(raw)
	if raw == "" {
		return ""
	}
	if isRemoteURI(raw) {
		return strings.TrimSuffix(raw, "/")
	}
	isDrive := len(raw) >= 2 && isWindowsDriveLetter(raw[0]) && raw[1] == ':'
	if strings.HasPrefix(raw, "file://") || filepath.IsAbs(raw) || strings.HasPrefix(raw, "/") || isDrive {
		local := uriToPath(raw)
		if runtime.GOOS == "windows" && len(local) >= 2 && isWindowsDriveLetter(local[0]) && local[1] == ':' {
			local = strings.ToLower(local[:1]) + local[1:]
		}
		return strings.TrimSuffix(filePathToURI(local), "/")
	}
	return strings.TrimSuffix(raw, "/")
}

func uriToPath(rawURI string) string {
	rawURI = strings.TrimSpace(rawURI)
	if rawURI == "" {
		return ""
	}

	if isRemoteURI(rawURI) {
		u, err := url.Parse(rawURI)
		if err == nil && u.Path != "" {
			return u.Path
		}
		for _, prefix := range []string{"vscode-remote://", "ssh://"} {
			if strings.HasPrefix(rawURI, prefix) {
				rest := strings.TrimPrefix(rawURI, prefix)
				if idx := strings.Index(rest, "/"); idx != -1 {
					pathPart := rest[idx:]
					if unescaped, uErr := url.PathUnescape(pathPart); uErr == nil {
						return unescaped
					}
					return pathPart
				}
			}
		}
		return rawURI
	}

	// Fix 2-slash file://d:/... or file://d%3A/... -> file:///d:/...
	if strings.HasPrefix(rawURI, "file://") && !strings.HasPrefix(rawURI, "file:///") {
		rest := strings.TrimPrefix(rawURI, "file://")
		if len(rest) >= 2 && isWindowsDriveLetter(rest[0]) && (rest[1] == ':' || (len(rest) >= 4 && strings.EqualFold(rest[1:4], "%3a"))) {
			rawURI = "file:///" + rest
		}
	}

	if !strings.HasPrefix(rawURI, "file://") {
		// POSIX paths from remote sessions keep their separator on Windows.
		if strings.HasPrefix(rawURI, "/") && !strings.HasPrefix(rawURI, "//") {
			return pathpkg.Clean(rawURI)
		}
		// Filesystem paths already contain literal characters, not URI escapes.
		return filepath.Clean(rawURI)
	}

	u, err := url.Parse(rawURI)
	var path string
	var host string
	if err != nil {
		path = strings.TrimPrefix(rawURI, "file://")
	} else {
		host = u.Host
		// net/url has already decoded Path exactly once.
		path = u.Path
	}

	if runtime.GOOS == "windows" {
		if host != "" && !strings.EqualFold(host, "localhost") {
			return filepath.Clean(`\\` + host + filepath.FromSlash(path))
		}
		if len(path) > 2 && (path[0] == '/' || path[0] == '\\') && isWindowsDriveLetter(path[1]) && path[2] == ':' {
			path = path[1:]
		}
		if strings.HasPrefix(path, "/") {
			return pathpkg.Clean(path)
		}
		return filepath.FromSlash(path)
	}
	return filepath.Clean(path)
}

// isDriveRoot checks whether a path represents a filesystem drive root or empty root
// such as "C:\", "D:", "/", "\", etc., which should never be considered a workspace project.
func isDriveRoot(p string) bool {
	p = strings.TrimSpace(p)
	if p == "" || p == "/" || p == "\\" || p == "." {
		return true
	}
	stripped := strings.TrimRight(p, "/\\")
	if stripped == "" || stripped == "." {
		return true
	}
	if len(stripped) == 2 && isWindowsDriveLetter(stripped[0]) && stripped[1] == ':' {
		return true
	}
	clean := filepath.Clean(p)
	if clean == "/" || clean == "\\" || clean == "." || (len(clean) == 3 && isWindowsDriveLetter(clean[0]) && clean[1] == ':' && clean[2] == '.') {
		return true
	}
	if len(clean) == 2 && isWindowsDriveLetter(clean[0]) && clean[1] == ':' {
		return true
	}
	if len(clean) == 3 && isWindowsDriveLetter(clean[0]) && clean[1] == ':' && (clean[2] == '\\' || clean[2] == '/') {
		return true
	}
	return false
}
