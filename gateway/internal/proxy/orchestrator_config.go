package proxy

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"
)

// OrchestratorModelChoice describes a selectable planner or executor model variant
// (including its reasoning effort tier).
type OrchestratorModelChoice struct {
	ID                   string `json:"id"`
	Name                 string `json:"name"`
	Provider             string `json:"provider,omitempty"`
	Enum                 string `json:"enum,omitempty"`
	OrchestratorOptionID string `json:"orchestratorOptionId,omitempty"`
}

// OrchestratorConfigResponse is served by GET/POST /gateway/orchestrator-config.
type OrchestratorConfigResponse struct {
	Enabled              bool                      `json:"enabled"`
	OrchestratorModel    string                    `json:"orchestratorModel,omitempty"`
	OrchestratorOptionID string                    `json:"orchestratorOptionId,omitempty"`
	ExecutorModel        string                    `json:"executorModel,omitempty"`
	ExecutorEnum         string                    `json:"executorEnum,omitempty"`
	ExecutorSource       string                    `json:"executorSource,omitempty"` // "desktop" | "default" | ""
	OrchestratorModels   []OrchestratorModelChoice `json:"orchestratorModels"`
	ExecutorModels       []OrchestratorModelChoice `json:"executorModels"`
}

var desktopConfigWriteMu sync.Mutex

// writeDesktopOrchestratorExecutorModel updates userSettings.orchestratorExecutorModel
// in ~/.gemini/config/config.json while preserving all existing top-level and nested settings.
func writeDesktopOrchestratorExecutorModel(enumOrID string) error {
	cfgPath := desktopConfigPathFn()
	if cfgPath == "" {
		return fmt.Errorf("desktop config path is unavailable")
	}

	desktopConfigWriteMu.Lock()
	defer desktopConfigWriteMu.Unlock()

	root := map[string]interface{}{}
	data, err := os.ReadFile(cfgPath)
	if err != nil {
		if !os.IsNotExist(err) {
			return fmt.Errorf("failed to read desktop config: %w", err)
		}
	} else if len(strings.TrimSpace(string(data))) > 0 {
		if err := json.Unmarshal(data, &root); err != nil {
			return fmt.Errorf("failed to parse desktop config: %w", err)
		}
		if root == nil {
			root = map[string]interface{}{}
		}
	}

	userSettings, _ := root["userSettings"].(map[string]interface{})
	if userSettings == nil {
		userSettings = map[string]interface{}{}
	}
	trimmed := strings.TrimSpace(enumOrID)
	if trimmed == "" {
		delete(userSettings, "orchestratorExecutorModel")
	} else {
		userSettings["orchestratorExecutorModel"] = trimmed
	}
	root["userSettings"] = userSettings

	if err := os.MkdirAll(filepath.Dir(cfgPath), 0755); err != nil {
		return fmt.Errorf("failed to create desktop config directory: %w", err)
	}
	buf, err := json.MarshalIndent(root, "", "  ")
	if err != nil {
		return fmt.Errorf("failed to encode desktop config: %w", err)
	}
	buf = append(buf, '\n')
	tmpFile := fmt.Sprintf("%s.tmp.%d", cfgPath, time.Now().UnixNano())
	if err := os.WriteFile(tmpFile, buf, 0644); err != nil {
		return fmt.Errorf("failed to write temp desktop config: %w", err)
	}
	if err := os.Rename(tmpFile, cfgPath); err != nil {
		_ = os.Remove(tmpFile)
		return fmt.Errorf("failed to replace desktop config: %w", err)
	}
	return nil
}

func sortFamilyModelOptions(opts []ModelOption) {
	sort.SliceStable(opts, func(i, j int) bool {
		_, effI := splitModelBaseAndEffort(opts[i].ID)
		_, effJ := splitModelBaseAndEffort(opts[j].ID)
		scI, scJ := effortOrderScore(effI), effortOrderScore(effJ)
		if scI != scJ {
			return scI < scJ
		}
		return opts[i].Name < opts[j].Name
	})
}

func collectRoleFamilyChoices(
	roleBases []string,
	sourceOptions []ModelOption,
	byID map[string]ModelOption,
	includeByID bool,
	plannerToSynth map[string]string,
) []OrchestratorModelChoice {
	seenID := map[string]bool{}
	out := make([]OrchestratorModelChoice, 0, len(roleBases)*4)
	for _, rawBase := range roleBases {
		wantBase := strings.ToLower(strings.TrimSpace(rawBase))
		if wantBase == "" {
			continue
		}
		var familyOpts []ModelOption
		addOpt := func(opt ModelOption) {
			if opt.Provider == "orchestrator" || opt.ID == "" {
				return
			}
			key := strings.ToLower(opt.ID)
			if seenID[key] {
				return
			}
			base, effort := splitModelBaseAndEffort(opt.ID)
			if base != wantBase || (effort == "" && !strings.EqualFold(opt.ID, wantBase)) {
				return
			}
			seenID[key] = true
			familyOpts = append(familyOpts, opt)
		}
		for _, opt := range sourceOptions {
			addOpt(opt)
		}
		if includeByID {
			for _, opt := range byID {
				addOpt(opt)
			}
		}
		sortFamilyModelOptions(familyOpts)
		for _, opt := range familyOpts {
			out = append(out, OrchestratorModelChoice{
				ID:                   opt.ID,
				Name:                 opt.Name,
				Provider:             opt.Provider,
				Enum:                 opt.Enum,
				OrchestratorOptionID: plannerToSynth[strings.ToLower(opt.ID)],
			})
		}
	}
	return out
}

func collectFallbackEffortChoices(sourceOptions []ModelOption) []OrchestratorModelChoice {
	out := make([]OrchestratorModelChoice, 0, len(sourceOptions))
	seen := map[string]bool{}
	for _, opt := range sourceOptions {
		if opt.Provider == "orchestrator" || opt.ID == "" {
			continue
		}
		if _, effort := splitModelBaseAndEffort(opt.ID); effort == "" {
			continue
		}
		key := strings.ToLower(opt.ID)
		if seen[key] {
			continue
		}
		seen[key] = true
		out = append(out, OrchestratorModelChoice{
			ID:       opt.ID,
			Name:     opt.Name,
			Provider: opt.Provider,
			Enum:     opt.Enum,
		})
	}
	return out
}

func findModelOptionByIDOrEnum(query string, choices []OrchestratorModelChoice, byID, byEnum map[string]ModelOption) (ModelOption, bool) {
	q := strings.TrimSpace(query)
	if q == "" {
		return ModelOption{}, false
	}
	for _, c := range choices {
		if strings.EqualFold(c.ID, q) || (c.Enum != "" && strings.EqualFold(c.Enum, q)) {
			return ModelOption{
				ID:       c.ID,
				Name:     c.Name,
				Provider: c.Provider,
				Enum:     c.Enum,
			}, true
		}
	}
	if o, ok := byID[strings.ToLower(q)]; ok {
		return o, true
	}
	if o, ok := byEnum[q]; ok {
		return o, true
	}
	for enumKey, o := range byEnum {
		if strings.EqualFold(enumKey, q) {
			return o, true
		}
	}
	return ModelOption{}, false
}

func (p *Proxy) buildOrchestratorConfigResponse(activeEmail string) OrchestratorConfigResponse {
	rawOptions, byID, byEnum, roles, orchSpecs, preferredExec := liveModels.orchestratorConfigSnapshot()

	sourceOptions := rawOptions
	if len(sourceOptions) == 0 {
		sourceOptions = fallbackModels
	}
	if len(byID) == 0 {
		byID = make(map[string]ModelOption, len(sourceOptions))
		for _, opt := range sourceOptions {
			byID[strings.ToLower(opt.ID)] = opt
		}
	}
	if len(byEnum) == 0 {
		byEnum = make(map[string]ModelOption, len(sourceOptions))
		for _, opt := range sourceOptions {
			if opt.Enum != "" {
				byEnum[opt.Enum] = opt
			}
		}
	}

	plannerToSynth := make(map[string]string, len(orchSpecs))
	for _, spec := range orchSpecs {
		if spec.PlannerModelID != "" && spec.ID != "" {
			plannerToSynth[strings.ToLower(spec.PlannerModelID)] = spec.ID
		}
	}

	var orchChoices []OrchestratorModelChoice
	var execChoices []OrchestratorModelChoice
	if roles != nil && roles.Enabled && len(roles.Orchestrators) > 0 && len(roles.Executors) > 0 {
		orchChoices = collectRoleFamilyChoices(roles.Orchestrators, sourceOptions, byID, false, plannerToSynth)
		execChoices = collectRoleFamilyChoices(roles.Executors, sourceOptions, byID, true, plannerToSynth)
	}
	if len(orchChoices) == 0 {
		orchChoices = collectFallbackEffortChoices(sourceOptions)
	}
	if len(execChoices) == 0 {
		execChoices = collectFallbackEffortChoices(sourceOptions)
	}

	enabled := roles != nil && roles.Enabled && len(orchSpecs) > 0 && len(orchChoices) > 0 && len(execChoices) > 0

	var activeOrchID, activeOrchOptionID string
	if prefs, err := loadModelPreferencesForAccount(activeEmail); err == nil {
		if saved := strings.TrimSpace(prefs.OrchestratorModel); saved != "" {
			if spec, ok := orchSpecs[strings.ToLower(saved)]; ok {
				activeOrchID = spec.PlannerModelID
				activeOrchOptionID = spec.ID
			} else if opt, ok := findModelOptionByIDOrEnum(saved, orchChoices, byID, byEnum); ok && opt.Provider != "orchestrator" {
				activeOrchID = opt.ID
				activeOrchOptionID = plannerToSynth[strings.ToLower(opt.ID)]
			}
		}
	}
	if activeOrchID == "" {
		if spec, ok := liveModels.defaultOrchestratorSpec(""); ok {
			activeOrchID = spec.PlannerModelID
			activeOrchOptionID = spec.ID
		} else if len(orchChoices) > 0 {
			activeOrchID = orchChoices[0].ID
			activeOrchOptionID = orchChoices[0].OrchestratorOptionID
		}
	}

	var activeExecID, activeExecEnum, execSource string
	desktopExec := readDesktopOrchestratorExecutorModel()
	if desktopExec == "" {
		desktopExec = preferredExec
	}
	if desktopExec != "" {
		if opt, ok := findModelOptionByIDOrEnum(desktopExec, execChoices, byID, byEnum); ok {
			activeExecID = opt.ID
			activeExecEnum = opt.Enum
			execSource = "desktop"
		}
	}
	if activeExecID == "" && roles != nil {
		if cands := resolveOrchestratorExecutors(sourceOptions, byID, roles, ""); len(cands) > 0 {
			activeExecID = cands[0].ID
			activeExecEnum = cands[0].Enum
			execSource = "default"
		}
	}
	if activeExecID == "" && len(execChoices) > 0 {
		activeExecID = execChoices[0].ID
		activeExecEnum = execChoices[0].Enum
		execSource = "default"
	}

	return OrchestratorConfigResponse{
		Enabled:              enabled,
		OrchestratorModel:    activeOrchID,
		OrchestratorOptionID: activeOrchOptionID,
		ExecutorModel:        activeExecID,
		ExecutorEnum:         activeExecEnum,
		ExecutorSource:       execSource,
		OrchestratorModels:   orchChoices,
		ExecutorModels:       execChoices,
	}
}

// HandleOrchestratorConfig handles GET/POST/PUT /gateway/orchestrator-config.
func (p *Proxy) HandleOrchestratorConfig(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet && r.Method != http.MethodPost && r.Method != http.MethodPut {
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
		return
	}

	forceRefresh := r.URL.Query().Get("refresh") == "1"
	if port, token := p.ActiveUpstream(); port != 0 && liveModels.beginRefresh(forceRefresh) {
		ctx, cancel := context.WithTimeout(r.Context(), liveModelsTimeout)
		if err := p.refreshLiveModels(ctx, port, token); err != nil {
			slog.Warn("[Models] orchestrator-config refresh failed, using cached/fallback", "err", err)
		}
		cancel()
		liveModels.endRefresh()
	}

	activeEmail := p.resolveActiveAccountEmail(forceRefresh)

	if r.Method == http.MethodPost || r.Method == http.MethodPut {
		var req struct {
			OrchestratorModel string `json:"orchestratorModel,omitempty"`
			ExecutorModel     string `json:"executorModel,omitempty"`
		}
		if err := json.NewDecoder(io.LimitReader(r.Body, 16*1024)).Decode(&req); err != nil {
			writeJSONError(w, "invalid request body: "+err.Error(), http.StatusBadRequest)
			return
		}

		orchInput, err := sanitizeModelPreferenceID(req.OrchestratorModel)
		if err != nil {
			writeJSONError(w, "invalid orchestratorModel: "+err.Error(), http.StatusBadRequest)
			return
		}
		execInput, err := sanitizeModelPreferenceID(req.ExecutorModel)
		if err != nil {
			writeJSONError(w, "invalid executorModel: "+err.Error(), http.StatusBadRequest)
			return
		}
		if orchInput == "" && execInput == "" {
			writeJSONError(w, "orchestratorModel or executorModel is required", http.StatusBadRequest)
			return
		}

		rawOptions, byID, byEnum, _, orchSpecs, _ := liveModels.orchestratorConfigSnapshot()

		if execInput != "" {
			var execPrefValue string
			if opt, ok := findModelOptionByIDOrEnum(execInput, collectFallbackEffortChoices(rawOptions), byID, byEnum); ok && opt.Provider != "orchestrator" {
				execPrefValue = opt.Enum
				if execPrefValue == "" {
					execPrefValue = opt.ID
				}
			} else if len(byID) == 0 {
				execPrefValue = execInput
			} else {
				writeJSONError(w, "unknown executorModel: "+execInput, http.StatusBadRequest)
				return
			}
			if err := writeDesktopOrchestratorExecutorModel(execPrefValue); err != nil {
				writeJSONError(w, err.Error(), http.StatusInternalServerError)
				return
			}
			liveModels.rebuildOrchestratorWithExecutor(execPrefValue)
		}

		if orchInput != "" {
			resolvedOrch := orchInput
			if spec, ok := orchSpecs[strings.ToLower(orchInput)]; ok && spec.PlannerModelID != "" {
				resolvedOrch = spec.PlannerModelID
			} else if opt, ok := findModelOptionByIDOrEnum(orchInput, collectFallbackEffortChoices(rawOptions), byID, byEnum); ok && opt.Provider != "orchestrator" {
				resolvedOrch = opt.ID
			} else if len(byID) > 0 {
				writeJSONError(w, "unknown orchestratorModel: "+orchInput, http.StatusBadRequest)
				return
			}
			if _, err := saveOrchestratorModelPreference(activeEmail, resolvedOrch); err != nil {
				writeJSONError(w, err.Error(), http.StatusBadRequest)
				return
			}
		}
	}

	writeJSONOK(w, p.buildOrchestratorConfigResponse(activeEmail))
}
