# Origin and licensing

Gravity is a personal derivative application, not an official Google or Anomaly release.
Renaming the product does not transfer authorship of its upstream code.

- gateway/ derives from GHSaiMo/antigravity-mobile. Its MIT license and original
  copyright notice are retained in gateway/LICENSE and licenses/Gateway-MIT.txt.
- android/ derives from anomalyco/opencode-android v0.8.15. The inspected source
  tree contains no project-wide LICENSE; GitHub license metadata is null and its
  v0.8.15 /license endpoint returned 404 on 2026-11-30. The MIT license of other
  OpenCode repositories does not establish the license of this separate project.
  Do not assume permission for redistribution or relicense this component as MIT.
- Inter and OpenMono use their bundled OFL licenses; mermaid/other dependency
  notices remain in the Android source and shipped application.
- Existing Antigravity-derived icon artwork remains a separate attribution/rights
  question before wider distribution; no trademark rights are claimed here.

The prepared bundle is local only. Before publishing APK/source to any audience,
clarify the Android source license or obtain the relevant permission. GitHub's
permission to view/fork public repositories is narrower than a general software
redistribution license.

Primary references (checked 2026-11-30):
https://github.com/GHSaiMo/antigravity-mobile/blob/main/LICENSE
https://github.com/anomalyco/opencode-android/tree/v0.8.15
https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository
https://docs.github.com/en/site-policy/github-terms/github-terms-of-service

Exact upstream/fork commits: upstreams.json. Local modifications remain identifiable
through this repository's history; upstream source changes should be reviewed in
its original working fork before refreshing the snapshot.
