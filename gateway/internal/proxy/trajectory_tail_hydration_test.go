package proxy

import (
	"context"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"
)

type mockTailStepState struct {
	mu                 sync.Mutex
	allSteps           []map[string]interface{}
	baseLimit          int
	getCascadeCount    int
	streamPageRequests [][2]int
}

func makeTailTestStep(idx int) map[string]interface{} {
	ts := fmt.Sprintf("2026-12-14T05:00:%02dZ", idx%60)
	if idx%2 == 0 {
		return map[string]interface{}{
			"type": "CORTEX_STEP_TYPE_USER_INPUT",
			"metadata": map[string]interface{}{
				"createdAt": ts,
			},
			"userInput": map[string]interface{}{
				"userResponse": fmt.Sprintf("User prompt %d", idx),
			},
		}
	}
	return map[string]interface{}{
		"type": "CORTEX_STEP_TYPE_PLANNER_RESPONSE",
		"metadata": map[string]interface{}{
			"createdAt": ts,
		},
		"plannerResponse": map[string]interface{}{
			"response": fmt.Sprintf("Assistant reply %d", idx),
		},
	}
}

func newMockTailStepProxy(t *testing.T, cascadeID string, totalSteps, baseLimit int) (*Proxy, int, *mockTailStepState) {
	t.Helper()
	ClearTrajectoryCache(cascadeID)
	t.Cleanup(func() { ClearTrajectoryCache(cascadeID) })

	m := &mockTailStepState{baseLimit: baseLimit}
	for i := 0; i < totalSteps; i++ {
		m.allSteps = append(m.allSteps, makeTailTestStep(i))
	}

	p, _ := newMockTLSProxy(t, func(w http.ResponseWriter, r *http.Request) {
		switch {
		case strings.HasSuffix(r.URL.Path, "/GetAllCascadeTrajectories"):
			m.mu.Lock()
			n := len(m.allSteps)
			m.mu.Unlock()
			w.Header().Set("Content-Type", "application/json")
			_ = json.NewEncoder(w).Encode(map[string]interface{}{
				"trajectorySummaries": map[string]interface{}{
					cascadeID: map[string]interface{}{
						"status":    "CASCADE_RUN_STATUS_IDLE",
						"stepCount": n,
						"summary":   "Bloodborne Tail Test",
					},
				},
			})

		case strings.HasSuffix(r.URL.Path, "/GetCascadeTrajectory"):
			m.mu.Lock()
			m.getCascadeCount++
			n := len(m.allSteps)
			cut := m.baseLimit
			if cut > n {
				cut = n
			}
			base := append([]map[string]interface{}(nil), m.allSteps[:cut]...)
			m.mu.Unlock()
			w.Header().Set("Content-Type", "application/json")
			_ = json.NewEncoder(w).Encode(map[string]interface{}{
				"status": "CASCADE_RUN_STATUS_IDLE",
				"trajectory": map[string]interface{}{
					"cascadeId": cascadeID,
					"summary":   "Bloodborne Tail Test",
					"steps":     base,
				},
			})

		case strings.HasSuffix(r.URL.Path, "/StreamAgentStateUpdates"):
			_, frameBody, err := readConnectEnvelope(r.Body)
			if err != nil {
				http.Error(w, err.Error(), http.StatusBadRequest)
				return
			}
			var req struct {
				InitialStepsPageBounds struct {
					StartIndex        int `json:"startIndex"`
					EndIndexExclusive int `json:"endIndexExclusive"`
				} `json:"initialStepsPageBounds"`
			}
			_ = json.Unmarshal(frameBody, &req)
			start := req.InitialStepsPageBounds.StartIndex
			end := req.InitialStepsPageBounds.EndIndexExclusive

			m.mu.Lock()
			m.streamPageRequests = append(m.streamPageRequests, [2]int{start, end})
			n := len(m.allSteps)
			if start < 0 {
				start = 0
			}
			if end > n {
				end = n
			}
			var slice []map[string]interface{}
			var indices []uint32
			if start < end {
				slice = m.allSteps[start:end]
				for i := start; i < end; i++ {
					indices = append(indices, uint32(i))
				}
			}
			m.mu.Unlock()

			payload, _ := json.Marshal(map[string]interface{}{
				"update": map[string]interface{}{
					"conversationId": cascadeID,
					"status":         "CASCADE_RUN_STATUS_IDLE",
					"mainTrajectoryUpdate": map[string]interface{}{
						"stepsUpdate": map[string]interface{}{
							"indices":     indices,
							"steps":       slice,
							"totalLength": n,
						},
					},
				},
			})
			var hdr [5]byte
			binary.BigEndian.PutUint32(hdr[1:5], uint32(len(payload)))
			w.Header().Set("Content-Type", "application/connect+json")
			_, _ = w.Write(hdr[:])
			_, _ = w.Write(payload)

		default:
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{}`))
		}
	})
	port, _ := p.ActiveUpstream()
	return p, port, m
}

func TestHydrateTruncatedTrajectoryTail_SingleChunk(t *testing.T) {
	cid := "cid-tail-single"
	p, port, _ := newMockTailStepProxy(t, cid, 7, 3)

	// Populate allTrajectories snapshot so knownCascadeStepCount sees stepCount=7.
	if _, err := p.fetchAllTrajectoriesRaw(context.Background(), port, "test-token"); err != nil {
		t.Fatalf("fetchAllTrajectoriesRaw: %v", err)
	}

	req := httptest.NewRequest(http.MethodGet, "/gateway/cascade/messages?cascadeId="+cid+"&limit=10", nil)
	rec := httptest.NewRecorder()
	p.ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", rec.Code, rec.Body.String())
	}

	var resp CascadeMessagesResponse
	if err := json.Unmarshal(rec.Body.Bytes(), &resp); err != nil {
		t.Fatalf("unmarshal response: %v", err)
	}
	if resp.TotalSteps != 7 {
		t.Fatalf("expected totalSteps=7 after hydration, got %d", resp.TotalSteps)
	}
	if len(resp.Messages) == 0 || resp.Messages[len(resp.Messages)-1].Text != "User prompt 6" {
		t.Fatalf("expected newest message 'User prompt 6', got %+v", resp.Messages)
	}
}

func TestHydrateTruncatedTrajectoryTail_MultiChunk(t *testing.T) {
	origChunk := tailStepChunkSize
	tailStepChunkSize = 2
	t.Cleanup(func() { tailStepChunkSize = origChunk })

	cid := "cid-tail-multi"
	p, port, mock := newMockTailStepProxy(t, cid, 7, 2)

	if _, err := p.fetchAllTrajectoriesRaw(context.Background(), port, "test-token"); err != nil {
		t.Fatalf("fetchAllTrajectoriesRaw: %v", err)
	}

	raw, err := p.fetchUpstreamTrajectoryWithContext(context.Background(), cid, port, "test-token")
	if err != nil {
		t.Fatalf("fetchUpstreamTrajectoryWithContext: %v", err)
	}
	if len(raw.Trajectory.Steps) != 7 {
		t.Fatalf("expected 7 hydrated steps, got %d", len(raw.Trajectory.Steps))
	}
	for i := 0; i < 7; i++ {
		if i%2 == 0 {
			want := fmt.Sprintf("User prompt %d", i)
			if raw.Trajectory.Steps[i].UserInput == nil || raw.Trajectory.Steps[i].UserInput.UserResponse != want {
				t.Fatalf("step %d mismatch: got %+v", i, raw.Trajectory.Steps[i])
			}
		} else {
			want := fmt.Sprintf("Assistant reply %d", i)
			if raw.Trajectory.Steps[i].PlannerResponse == nil || raw.Trajectory.Steps[i].PlannerResponse.Response != want {
				t.Fatalf("step %d mismatch: got %+v", i, raw.Trajectory.Steps[i])
			}
		}
	}

	mock.mu.Lock()
	reqs := len(mock.streamPageRequests)
	mock.mu.Unlock()
	if reqs != 3 {
		t.Fatalf("expected 3 chunked StreamAgentStateUpdates calls for 5 missing steps with chunk=2, got %d", reqs)
	}
}

func TestHydrateTruncatedTrajectoryTail_IncrementalRefreshSkipsFullFetch(t *testing.T) {
	cid := "cid-tail-incr"
	p, port, mock := newMockTailStepProxy(t, cid, 7, 3)

	if _, err := p.fetchAllTrajectoriesRaw(context.Background(), port, "test-token"); err != nil {
		t.Fatalf("fetchAllTrajectoriesRaw: %v", err)
	}
	if _, err := p.fetchUpstreamTrajectoryWithContext(context.Background(), cid, port, "test-token"); err != nil {
		t.Fatalf("initial fetch: %v", err)
	}

	// Simulate 2 new steps arriving and cache freshness expiring.
	mock.mu.Lock()
	mock.getCascadeCount = 0
	mock.allSteps = append(mock.allSteps, makeTailTestStep(7), makeTailTestStep(8))
	mock.mu.Unlock()
	expireTrajectoryCacheFreshness(cid)

	raw2, err := p.fetchUpstreamTrajectoryWithMaxAgeContext(context.Background(), cid, port, "test-token", time.Second)
	if err != nil {
		t.Fatalf("incremental fetch: %v", err)
	}
	if len(raw2.Trajectory.Steps) != 9 {
		t.Fatalf("expected 9 steps after incremental refresh, got %d", len(raw2.Trajectory.Steps))
	}
	mock.mu.Lock()
	fullCount := mock.getCascadeCount
	mock.mu.Unlock()
	if fullCount != 0 {
		t.Fatalf("expected incremental refresh to skip GetCascadeTrajectory, got %d calls", fullCount)
	}
}

func TestHydrateTruncatedTrajectoryTail_RevertFallsBackToFullFetch(t *testing.T) {
	cid := "cid-tail-revert"
	p, port, mock := newMockTailStepProxy(t, cid, 9, 4)

	if _, err := p.fetchAllTrajectoriesRaw(context.Background(), port, "test-token"); err != nil {
		t.Fatalf("fetchAllTrajectoriesRaw: %v", err)
	}
	if _, err := p.fetchUpstreamTrajectoryWithContext(context.Background(), cid, port, "test-token"); err != nil {
		t.Fatalf("initial fetch: %v", err)
	}

	// Simulate a revert shrinking total steps from 9 down to 4.
	mock.mu.Lock()
	mock.getCascadeCount = 0
	mock.allSteps = mock.allSteps[:4]
	mock.mu.Unlock()
	expireTrajectoryCacheFreshness(cid)

	raw2, err := p.fetchUpstreamTrajectoryWithMaxAgeContext(context.Background(), cid, port, "test-token", time.Second)
	if err != nil {
		t.Fatalf("revert fetch: %v", err)
	}
	if len(raw2.Trajectory.Steps) != 4 {
		t.Fatalf("expected 4 steps after revert fallback, got %d", len(raw2.Trajectory.Steps))
	}
	mock.mu.Lock()
	fullCount := mock.getCascadeCount
	mock.mu.Unlock()
	if fullCount != 1 {
		t.Fatalf("expected fallback to GetCascadeTrajectory once on revert, got %d", fullCount)
	}
}

func TestHandleCascadeMessages_CallsLoadTrajectoryWhenEmptyStepsReturned(t *testing.T) {
	cid := "cid-empty-load"
	ClearTrajectoryCache(cid)
	t.Cleanup(func() { ClearTrajectoryCache(cid) })

	var mu sync.Mutex
	loaded := false
	loadCalls := 0
	p, _ := newMockTLSProxy(t, func(w http.ResponseWriter, r *http.Request) {
		switch {
		case strings.HasSuffix(r.URL.Path, "/LoadTrajectory"):
			var body struct {
				CascadeID string `json:"cascadeId"`
			}
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body.CascadeID == cid {
				mu.Lock()
				loaded = true
				loadCalls++
				mu.Unlock()
			}
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{}`))
		case strings.HasSuffix(r.URL.Path, "/GetCascadeTrajectory"):
			mu.Lock()
			isLoaded := loaded
			mu.Unlock()
			w.Header().Set("Content-Type", "application/json")
			if !isLoaded {
				_, _ = w.Write([]byte(`{"status":"CASCADE_RUN_STATUS_IDLE","trajectory":{"cascadeId":"` + cid + `","steps":[]}}`))
				return
			}
			_ = json.NewEncoder(w).Encode(map[string]interface{}{
				"status": "CASCADE_RUN_STATUS_IDLE",
				"trajectory": map[string]interface{}{
					"cascadeId": cid,
					"steps":     []map[string]interface{}{makeTailTestStep(0), makeTailTestStep(1)},
				},
			})
		default:
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{}`))
		}
	})

	req := httptest.NewRequest(http.MethodGet, "/gateway/cascade/messages?cascadeId="+cid+"&limit=10", nil)
	rec := httptest.NewRecorder()
	p.handleCascadeMessages(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", rec.Code, rec.Body.String())
	}
	var resp struct {
		Messages []CascadeMessageItem `json:"messages"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &resp); err != nil {
		t.Fatalf("decode response: %v", err)
	}
	if len(resp.Messages) != 2 {
		t.Fatalf("expected 2 messages after LoadTrajectory recovery, got %d", len(resp.Messages))
	}
	mu.Lock()
	calls := loadCalls
	mu.Unlock()
	if calls != 1 {
		t.Fatalf("expected 1 LoadTrajectory call, got %d", calls)
	}
}

func TestHydrateEmptyTrajectoryTailViaStreamAgentStateUpdates(t *testing.T) {
	cid := "cid-empty-tail"
	p, port, _ := newMockTailStepProxy(t, cid, 6, 0)

	if _, err := p.fetchAllTrajectoriesRaw(context.Background(), port, "test-token"); err != nil {
		t.Fatalf("fetchAllTrajectoriesRaw: %v", err)
	}
	raw, err := p.fetchUpstreamTrajectoryWithContext(context.Background(), cid, port, "test-token")
	if err != nil {
		t.Fatalf("fetchUpstreamTrajectoryWithContext: %v", err)
	}
	if len(raw.Trajectory.Steps) != 6 {
		t.Fatalf("expected 6 hydrated steps when GetCascadeTrajectory returned empty, got %d", len(raw.Trajectory.Steps))
	}
}

func TestDecodeAgentStateStepsUpdateStreaming_SkipsLargeUnknownFields(t *testing.T) {
	bigNoise := strings.Repeat("x", 1024*1024)
	payload := fmt.Sprintf(`{
		"update": {
			"status": "CASCADE_RUN_STATUS_IDLE",
			"generatorMetadata": {"huge": %q},
			"mainTrajectoryUpdate": {
				"otherField": %q,
				"stepsUpdate": {
					"totalLength": 10,
					"indices": [8, 9],
					"steps": [
						{"type": "CORTEX_STEP_TYPE_USER_INPUT", "userInput": {"userResponse": "u8"}},
						{"type": "CORTEX_STEP_TYPE_PLANNER_RESPONSE", "plannerResponse": {"response": "a9"}}
					]
				}
			}
		}
	}`, bigNoise, bigNoise)

	steps, indices, totalLength, status, _, err := decodeAgentStateStepsUpdateStreaming(strings.NewReader(payload))
	if err != nil {
		t.Fatalf("decodeAgentStateStepsUpdateStreaming: %v", err)
	}
	if status != "CASCADE_RUN_STATUS_IDLE" || totalLength != 10 {
		t.Fatalf("status=%q totalLength=%d", status, totalLength)
	}
	if len(indices) != 2 || indices[0] != 8 || indices[1] != 9 {
		t.Fatalf("indices=%v", indices)
	}
	if len(steps) != 2 || steps[0].UserInput.UserResponse != "u8" || steps[1].PlannerResponse.Response != "a9" {
		t.Fatalf("unexpected steps: %+v", steps)
	}
}

func TestDirectTailPaginationAndLazyScrollBackfill(t *testing.T) {
	origThresh := directTailPaginationThreshold
	directTailPaginationThreshold = 5
	t.Cleanup(func() { directTailPaginationThreshold = origThresh })

	origChunk := tailStepChunkSize
	tailStepChunkSize = 4
	t.Cleanup(func() { tailStepChunkSize = origChunk })

	cid := "cid-reverse-page"
	p, port, mock := newMockTailStepProxy(t, cid, 10, 0)

	if _, err := p.fetchAllTrajectoriesRaw(context.Background(), port, "test-token"); err != nil {
		t.Fatalf("fetchAllTrajectoriesRaw: %v", err)
	}

	// 1. Initial load: fetches only tail [6..10), skips GetCascadeTrajectory.
	req1 := httptest.NewRequest(http.MethodGet, "/gateway/cascade/messages?cascadeId="+cid+"&limit=3", nil)
	rec1 := httptest.NewRecorder()
	p.handleCascadeMessages(rec1, req1)
	if rec1.Code != http.StatusOK {
		t.Fatalf("req1 status=%d body=%s", rec1.Code, rec1.Body.String())
	}
	var resp1 struct {
		Messages   []CascadeMessageItem `json:"messages"`
		HasMore    bool                 `json:"hasMore"`
		NextOffset int                  `json:"nextOffset"`
	}
	if err := json.Unmarshal(rec1.Body.Bytes(), &resp1); err != nil {
		t.Fatalf("decode resp1: %v", err)
	}
	if !resp1.HasMore || len(resp1.Messages) != 3 {
		t.Fatalf("resp1: hasMore=%v len=%d", resp1.HasMore, len(resp1.Messages))
	}
	mock.mu.Lock()
	getCount := mock.getCascadeCount
	mock.mu.Unlock()
	if getCount != 0 {
		t.Fatalf("expected 0 GetCascadeTrajectory calls on direct tail pagination, got %d", getCount)
	}

	// 2. Scroll up past hydratedStartIndex (6): backfills [2..6).
	req2 := httptest.NewRequest(http.MethodGet, fmt.Sprintf("/gateway/cascade/messages?cascadeId=%s&offset=%d&limit=3", cid, resp1.NextOffset), nil)
	rec2 := httptest.NewRecorder()
	p.handleCascadeMessages(rec2, req2)
	if rec2.Code != http.StatusOK {
		t.Fatalf("req2 status=%d body=%s", rec2.Code, rec2.Body.String())
	}
	var resp2 struct {
		Messages   []CascadeMessageItem `json:"messages"`
		HasMore    bool                 `json:"hasMore"`
		NextOffset int                  `json:"nextOffset"`
	}
	if err := json.Unmarshal(rec2.Body.Bytes(), &resp2); err != nil {
		t.Fatalf("decode resp2: %v", err)
	}
	if !resp2.HasMore || len(resp2.Messages) != 3 {
		t.Fatalf("resp2: hasMore=%v len=%d", resp2.HasMore, len(resp2.Messages))
	}

	// 3. Scroll up to start [0..2): reaches 0, eventually hasMore becomes false.
	req3 := httptest.NewRequest(http.MethodGet, fmt.Sprintf("/gateway/cascade/messages?cascadeId=%s&offset=%d&limit=10", cid, resp2.NextOffset), nil)
	rec3 := httptest.NewRecorder()
	p.handleCascadeMessages(rec3, req3)
	if rec3.Code != http.StatusOK {
		t.Fatalf("req3 status=%d body=%s", rec3.Code, rec3.Body.String())
	}
	var resp3 struct {
		Messages   []CascadeMessageItem `json:"messages"`
		HasMore    bool                 `json:"hasMore"`
		NextOffset int                  `json:"nextOffset"`
	}
	if err := json.Unmarshal(rec3.Body.Bytes(), &resp3); err != nil {
		t.Fatalf("decode resp3: %v", err)
	}
	if resp3.HasMore || resp3.NextOffset != 0 {
		t.Fatalf("resp3: expected hasMore=false nextOffset=0 at step 0, got hasMore=%v nextOffset=%d", resp3.HasMore, resp3.NextOffset)
	}
}

func TestInitialFetchBackfillsPastToolHeavyTurn(t *testing.T) {
	origThresh := directTailPaginationThreshold
	directTailPaginationThreshold = 5
	t.Cleanup(func() { directTailPaginationThreshold = origThresh })

	origChunk := tailStepChunkSize
	tailStepChunkSize = 4
	t.Cleanup(func() { tailStepChunkSize = origChunk })

	cid := "cid-tool-heavy-initial"
	p, port, mock := newMockTailStepProxy(t, cid, 10, 0)

	// Replace steps 6..9 (the first 400-step/4-step window) with 4 tool steps that collapse into 1 tools message.
	mock.mu.Lock()
	for i := 6; i < 10; i++ {
		mock.allSteps[i] = map[string]interface{}{
			"type":   "CORTEX_STEP_TYPE_RUN_COMMAND",
			"status": "CORTEX_STEP_STATUS_DONE",
			"metadata": map[string]interface{}{
				"createdAt": fmt.Sprintf("2026-12-14T05:00:%02dZ", i),
			},
			"runCommand": map[string]interface{}{
				"commandLine": "echo hi",
			},
		}
	}
	mock.mu.Unlock()

	if _, err := p.fetchAllTrajectoriesRaw(context.Background(), port, "test-token"); err != nil {
		t.Fatalf("fetchAllTrajectoriesRaw: %v", err)
	}

	req := httptest.NewRequest(http.MethodGet, "/gateway/cascade/messages?cascadeId="+cid+"&limit=3", nil)
	rec := httptest.NewRecorder()
	p.handleCascadeMessages(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("status=%d body=%s", rec.Code, rec.Body.String())
	}
	var resp struct {
		Messages []CascadeMessageItem `json:"messages"`
		HasMore  bool                 `json:"hasMore"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &resp); err != nil {
		t.Fatalf("decode: %v", err)
	}
	if len(resp.Messages) < 3 {
		t.Fatalf("expected >= 3 messages after initial tool-heavy backfill, got %d", len(resp.Messages))
	}
	if !resp.HasMore {
		t.Fatalf("expected hasMore=true when earlier steps still remain")
	}
}
