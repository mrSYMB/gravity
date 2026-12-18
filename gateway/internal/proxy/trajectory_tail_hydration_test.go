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
