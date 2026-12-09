# Origin and licensing

Gravity is a personal derivative application, not an official Google or Anomaly release.
Renaming the product does not transfer authorship of its upstream code.

- gateway/ derives from GHSaiMo/antigravity-mobile. Its MIT license and original
  copyright notice are retained in gateway/LICENSE and licenses/Gateway-MIT.txt.
- android/ derives from anomalyco/opencode-android. The upstream repository added an
  MIT LICENSE on 2026-12-02 (commit 895c6ddd77afbf5b189229dc5b8e4ec9e16fdd77,
  Copyright (c) 2026 Anomaly). The MIT text is retained at android/LICENSE,
  licenses/Android-MIT.txt and in the app's assets/licenses/OpenCode-Android-MIT.txt.
  Gravity's snapshot is v0.8.15 (a99673e4), taken on 2026-11-30 before the license
  file existed; a public source release should refresh to a licensed upstream commit
  or obtain written confirmation from the copyright holder.
- Inter and OpenMono use their bundled OFL licenses; mermaid/other dependency
  notices remain in the Android source and shipped application.
- The MIT licenses cover code, not trademarks or artwork. The launcher, adaptive,
  splash, welcome, project marks, Working indicator and notification icon are
  original Gravity artwork supplied by the project owner; the old Antigravity
  ribbon and OpenCode notification mark were removed. No trademark rights are
  claimed here. The product name Gravity and descriptive "based on OpenCode
  Android / Multigravity" references are not an official endorsement by Google,
  Anomaly or the Multigravity authors.
- Connecting to a locally installed Antigravity desktop is also subject to Google's
  Antigravity terms; the upstream MIT licenses do not grant rights to that service.

Gravity is distributed as an independent, unofficial derivative project with original
Gravity artwork, retained upstream MIT/OFL copyright notices, and transparent attribution
in `upstreams.json` and `docs/LICENSE-REVIEW.md`. Before any public distribution,
maintainers must keep the upstream MIT/OFL notices intact, ensure the `v0.8.15` vs
`895c6dd` Android license status is acceptable, and respect Google's Antigravity
Terms of Service.

Primary references (checked 2026-12-07):
https://github.com/GHSaiMo/antigravity-mobile/blob/main/LICENSE
https://github.com/anomalyco/opencode-android/blob/dev/LICENSE
https://github.com/anomalyco/opencode-android/commit/895c6ddd77afbf5b189229dc5b8e4ec9e16fdd77
https://github.com/anomalyco/opencode-android/tree/v0.8.15
https://api.github.com/repos/anomalyco/opencode-android/license?ref=v0.8.15
https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository
https://docs.github.com/en/site-policy/github-terms/github-terms-of-service

Exact upstream/fork commits: upstreams.json. Local modifications remain identifiable
through this repository's history; upstream source changes should be reviewed in
its original working fork before refreshing the snapshot.
