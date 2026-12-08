package proxy

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func setupFakeOrchestratorProxy(t *testing.T) *Proxy {
	t.Helper()
	return newFakeLSProxy(t, func(w http.ResponseWriter, r *http.Request) {
		switch {
		case strings.HasSuffix(r.URL.Path, "/GetAvailableModels"):
			_, _ = w.Write([]byte(`{
				"response": {
					"defaultAgentModelId": "gemini-4-neon-high",
					"models": {
						"gemini-4-neon-low": {"displayName":"Gemini 4 Neon (Low)","model":"MODEL_PLACEHOLDER_M534","modelProvider":"MODEL_PROVIDER_GOOGLE","recommended":true,"supportsImages":true,"supportsThinking":true,"maxTokens":1048576},
						"gemini-4-neon-medium": {"displayName":"Gemini 4 Neon (Medium)","model":"MODEL_PLACEHOLDER_M533","modelProvider":"MODEL_PROVIDER_GOOGLE","recommended":true,"supportsImages":true,"supportsThinking":true,"maxTokens":1048576},
						"gemini-4-neon-high": {"displayName":"Gemini 4 Neon (High)","model":"MODEL_PLACEHOLDER_M532","modelProvider":"MODEL_PROVIDER_GOOGLE","recommended":true,"supportsImages":true,"supportsThinking":true,"maxTokens":1048576},
						"gemini-4-neon-xhigh": {"displayName":"Gemini 4 Neon (XHigh)","model":"MODEL_PLACEHOLDER_M535","modelProvider":"MODEL_PROVIDER_GOOGLE","recommended":true,"supportsImages":true,"supportsThinking":true,"maxTokens":1048576},
						"gemini-4-hydrogen-low": {"displayName":"Gemini 4 Hydrogen (Low)","model":"MODEL_PLACEHOLDER_M527","modelProvider":"MODEL_PROVIDER_GOOGLE","recommended":true,"supportsImages":true,"supportsThinking":true,"maxTokens":1048576},
						"gemini-4-hydrogen-medium": {"displayName":"Gemini 4 Hydrogen (Medium)","model":"MODEL_PLACEHOLDER_M526","modelProvider":"MODEL_PROVIDER_GOOGLE","recommended":true,"supportsImages":true,"supportsThinking":true,"maxTokens":1048576},
						"gemini-4-hydrogen-high": {"displayName":"Gemini 4 Hydrogen (High)","model":"MODEL_PLACEHOLDER_M525","modelProvider":"MODEL_PROVIDER_GOOGLE","recommended":true,"supportsImages":true,"supportsThinking":true,"maxTokens":1048576},
						"claude-sonnet-5-5-medium": {"displayName":"Claude Sonnet 5.5 (Medium)","model":"MODEL_PLACEHOLDER_M404","modelProvider":"MODEL_PROVIDER_ANTHROPIC","recommended":true,"supportsImages":true,"supportsThinking":true,"maxTokens":250000},
						"claude-sonnet-5-5-high": {"displayName":"Claude Sonnet 5.5 (High)","model":"MODEL_PLACEHOLDER_M405","modelProvider":"MODEL_PROVIDER_ANTHROPIC","recommended":true,"supportsImages":true,"supportsThinking":true,"maxTokens":250000},
						"gemini-pro-orchestrator-neon": {"displayName":"Orchestrator (Neon)","model":"MODEL_PLACEHOLDER_M537","modelProvider":"MODEL_PROVIDER_GOOGLE","recommended":true,"supportsImages":true,"supportsThinking":true,"tagTitle":"New"}
					},
					"agentModelSorts": [{
						"displayName": "Recommended",
						"groups": [{"modelIds": [
							"gemini-4-neon-low","gemini-4-neon-medium","gemini-4-neon-high","gemini-4-neon-xhigh",
							"gemini-4-hydrogen-low","gemini-4-hydrogen-medium","gemini-4-hydrogen-high",
							"claude-sonnet-5-5-medium","claude-sonnet-5-5-high",
							"gemini-pro-orchestrator-neon"
						]}]
					}]
				}
			}`))
		case strings.HasSuffix(r.URL.Path, "/GetMendelFlags"):
			_, _ = w.Write([]byte(`{
				"experimentConfig": {
					"experiments": [
						{"keyString": "enable-orchestrator-model-selection"},
						{"keyString": "orchestrator-model-roles", "string": "{\"orchestrators\":[\"gemini-4-neon\"],\"executors\":[\"gemini-4-hydrogen\",\"claude-sonnet-5-5\"]}"}
					]
				}
			}`))
		default:
			http.NotFound(w, r)
		}
	})
}

func TestHandleOrchestratorConfig_GetAndUpdatePreservesConfigAndRebuildsSpecs(t *testing.T) {
	resetLiveModels(t)
	tmpDir := t.TempDir()
	t.Setenv("HOME", tmpDir)
	t.Setenv("USERPROFILE", tmpDir)

	cfgPath := filepath.Join(tmpDir, ".gemini", "config", "config.json")
	if err := os.MkdirAll(filepath.Dir(cfgPath), 0755); err != nil {
		t.Fatal(err)
	}
	initialCfg := `{
  "plugins": {"android-cli-plugin": {"enabled": true}},
  "userSettings": {
    "remoteControlEnabled": true,
    "orchestratorExecutorModel": "MODEL_PLACEHOLDER_M525"
  }
}`
	if err := os.WriteFile(cfgPath, []byte(initialCfg), 0644); err != nil {
		t.Fatal(err)
	}
	oldPathFn := desktopConfigPathFn
	desktopConfigPathFn = func() string { return cfgPath }
	t.Cleanup(func() { desktopConfigPathFn = oldPathFn })

	p := setupFakeOrchestratorProxy(t)

	// 1. GET returns all effort variants for both orchestrators and executors.
	getRec := httptest.NewRecorder()
	p.ServeHTTP(getRec, httptest.NewRequest(http.MethodGet, "/gateway/orchestrator-config?refresh=1", nil))
	if getRec.Code != http.StatusOK {
		t.Fatalf("GET status=%d body=%s", getRec.Code, getRec.Body.String())
	}
	var got OrchestratorConfigResponse
	if err := json.Unmarshal(getRec.Body.Bytes(), &got); err != nil {
		t.Fatalf("unmarshal GET: %v", err)
	}
	if !got.Enabled {
		t.Fatalf("expected enabled=true, got %+v", got)
	}
	if len(got.OrchestratorModels) != 4 {
		t.Fatalf("orchestratorModels len = %d, want 4 (%+v)", len(got.OrchestratorModels), got.OrchestratorModels)
	}
	if len(got.ExecutorModels) != 5 {
		t.Fatalf("executorModels len = %d, want 5 (%+v)", len(got.ExecutorModels), got.ExecutorModels)
	}
	if got.ExecutorModel != "gemini-4-hydrogen-high" || got.ExecutorEnum != "MODEL_PLACEHOLDER_M525" || got.ExecutorSource != "desktop" {
		t.Fatalf("unexpected initial executor: %+v", got)
	}

	// 2. POST updates both orchestrator and executor, preserves plugins/remoteControlEnabled, and rebuilds specs.
	postBody := `{"orchestratorModel":"gemini-4-neon-xhigh","executorModel":"gemini-4-hydrogen-medium"}`
	postRec := httptest.NewRecorder()
	p.ServeHTTP(postRec, httptest.NewRequest(http.MethodPost, "/gateway/orchestrator-config", bytes.NewBufferString(postBody)))
	if postRec.Code != http.StatusOK {
		t.Fatalf("POST status=%d body=%s", postRec.Code, postRec.Body.String())
	}
	var updated OrchestratorConfigResponse
	if err := json.Unmarshal(postRec.Body.Bytes(), &updated); err != nil {
		t.Fatalf("unmarshal POST: %v", err)
	}
	if updated.OrchestratorModel != "gemini-4-neon-xhigh" || updated.OrchestratorOptionID != "gemini-pro-orchestrator-neon-xhigh" {
		t.Fatalf("updated orchestrator = %+v", updated)
	}
	if updated.ExecutorModel != "gemini-4-hydrogen-medium" || updated.ExecutorEnum != "MODEL_PLACEHOLDER_M526" {
		t.Fatalf("updated executor = %+v", updated)
	}

	// Verify ~/.gemini/config/config.json preserved unrelated keys.
	rawSaved, err := os.ReadFile(cfgPath)
	if err != nil {
		t.Fatal(err)
	}
	var savedMap map[string]interface{}
	if err := json.Unmarshal(rawSaved, &savedMap); err != nil {
		t.Fatal(err)
	}
	if _, ok := savedMap["plugins"]; !ok {
		t.Fatalf("plugins key was dropped from config.json: %s", string(rawSaved))
	}
	us := savedMap["userSettings"].(map[string]interface{})
	if us["remoteControlEnabled"] != true || us["orchestratorExecutorModel"] != "MODEL_PLACEHOLDER_M526" {
		t.Fatalf("unexpected userSettings: %+v", us)
	}

	// Verify live orchSpecs now injects MODEL_PLACEHOLDER_M526 as executionModel.
	cfgObj := applyModelToCascadeConfig(map[string]interface{}{}, "", "gemini-pro-orchestrator-neon-xhigh")
	cfgMap := cfgObj.(map[string]interface{})
	pCfg := cfgMap["plannerConfig"].(map[string]interface{})
	pec := pCfg["planExecuteConfig"].(map[string]interface{})
	if pec["executionModel"] != "MODEL_PLACEHOLDER_M526" {
		t.Fatalf("rebuilt executionModel = %v, want MODEL_PLACEHOLDER_M526", pec["executionModel"])
	}
}
