# Проверка локального релизного комплекта

## Android 0.9.1-gravity.50 (89) — Public release prep, 9 декабря 2026

- Добавлена политика безопасности `SECURITY.md`, санитизированы тестовые
  фикстуры (`TranscriptBrickParserTests.kt`, `MgyApiTest.kt`) и журналы
  (`docs/VALIDATION.md`, `docs/releases/v0.9.1-gravity.2.md`), обновлены
  `README.md`, `NOTICE.md`, `release.json`, `scripts/New-GravityRelease.ps1`,
  `docs/README.md`, `docs/PUBLISH.md` и добавлен `docs/releases/v0.9.1-gravity.4.md`.
- Целевые Android unit-тесты (`:feature:transcript:testDebugUnitTest --tests "*TranscriptBrickParserTests*"`,
  `:server:testDebugUnitTest --tests "*MgyApiTest*"`,
  `:feature:session:testDebugUnitTest --tests "*RunErrorTests*" --tests "*MediaReferenceTests*"`,
  `:feature:composer:testDebugUnitTest --tests "*BrickAndQuoteReducerTests*"`):
  `BUILD SUCCESSFUL` (52 s).
- Тест установщика `tests/Test-Installer.ps1`: 36 assertions passed (exit 0).
- Аудит приватности (`git grep` по личным путям, именам хостов/устройств и паттернам токенов): 0 совпадений.
- Gateway Go-тесты в этой сессии не запускались (`go` отсутствует в `PATH`);
  APK заново не пересобирался (актуальный подписанный `0.9.1-gravity.50` / code 89,
  SHA-256 `C93EED4640EC9EE7C523D21DA9245E9B0D4F20267CCAF356BF319573AEFE2FEC`).

## Android 0.9.1-gravity.38 (77) — Brick footer/pending fix, 9 декабря 2026

- Применён `gravity-brick-footer-and-pending-fix.patch` (коммит `e971b41`)
  через `git am -3`: full-width colon в gateway footer и прямой рендер
  pending Bricks.
- Патч ожидал `byteCount: Int`; в нашей базе размер — `Long?`, helper
  расширен без сужения (`72a2791`).
- `:feature:transcript`: 246 тестов, 4 старых падения (1 Robolectric native
  + 3 устаревшие типографские проверки), 1 skipped.
- `:feature:session`: 872 теста, 5 старых/env-падений.
- Новых регрессов нет.
- APK `0.9.1-gravity.38` / code77 собран с прежним сертификатом; SHA-256
  `5BB80CD7…D4DA63`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.37 (76) — Brick PDF/footer fix, 9 декабря 2026

- Применён `gravity-brick-pdf-footer-fix.patch` (коммит `1c5119f`) через
  `git am -3`: gateway attachment footer вырезается из тела Brick,
  на file chip показывается размер файла.
- 3-way автоматически совместил хунк с прежним фиксом `onPreviewImage`.
- `:feature:transcript`: 245 тестов, 4 старых падения (1 Robolectric native
  + 3 устаревшие типографские проверки), 1 skipped; новые тесты прошли.
- `:feature:session`: 872 теста, 5 старых/env-падений.
- Новых регрессов нет.
- APK `0.9.1-gravity.37` / code76 собран с прежним сертификатом; SHA-256
  `5EF71AA0…3F88C3`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.36 (75) — adaptive Brick cards, 9 декабря 2026

- `gravity-brick-compact-multi.patch` уже присутствовал в ветке
  (`3c93a99`, adaptive dot-matrix Brick cards с inline thumbs и file tray)
  вместе с API-фиксом `4e4b3c3`; повторно не применялся.
- `:feature:transcript`: 243 теста, 4 старых падения (1 Robolectric native
  + 3 устаревшие типографские проверки), 1 skipped; новые
  `TranscriptBrickParserTests` прошли.
- `:feature:session`: 872 теста, 5 старых/env-падений.
- Новых регрессов нет.
- APK `0.9.1-gravity.36` / code75 собран с прежним сертификатом; SHA-256
  `E1EF75D5…792726`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.35 (74) — Gravity Studio Phase 2, 8 декабря 2026

- Применён `gravity-studio-phase2.patch` (коммит `7997510`) через
  `git am -3`: Live Preview Stage, стили чат-бабблов и режимы
  Connection Hero.
- `:core`: 134 теста, 3 старых падения; новые `GravityStudioTests` прошли.
- `:feature:drawer`: 551 тест, 10 старых (native/image + ServerLink).
- `:feature:session`: 872 теста, 5 старых/env.
- `:feature:settings`: 103 теста, 2 старых.
- `:feature:transcript`: 238 тестов, 4 старых (1 Robolectric native +
  3 устаревшие типографские проверки), 1 skipped.
- Новых регрессов нет.
- APK `0.9.1-gravity.35` / code74 собран с прежним сертификатом; SHA-256
  `AAAC899C…91DF5A`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.34 (73) — Brick menu order, 8 декабря 2026

- Применён `gravity-brick-menu-order.patch` (коммит `5c211f3`) через
  `git am -3`: Brick перенесён в конец composer-меню, focus target
  переехал на первый обычный пункт.
- `:feature:session`: 872 теста, 5 старых/env-падений.
- Новых регрессов нет.
- APK `0.9.1-gravity.34` / code73 собран с прежним сертификатом; SHA-256
  `46EEB708…072DC9`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.33 (72) — compact Bricks, 8 декабря 2026

- Применён `gravity-bricks-compact.patch` (коммит `95e07cd`) через
  `git am -3`: фиксированный toolbar редактора Brick, компактная
  Brick-карточка и лимит медиа в цитате поднят до 10.
- `:core`: 131 тест, 3 старых падения.
- `:server`: 415 тестов, 2 старых env/branding-падения (6 skipped).
- `:feature:composer`: 217 тестов, 15 Robolectric native; обновлённый
  тест лимита 10 прошёл.
- `:feature:session`: 872 теста, 5 старых/env.
- `:feature:settings`: 103 теста, 2 старых.
- Новых регрессов нет.
- APK `0.9.1-gravity.33` / code72 собран с прежним сертификатом; SHA-256
  `992F8E94…A5E6D5`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.32 (71) — Bricks polish, 8 декабря 2026

- Применён `gravity-bricks-polish.patch` (коммит `9caaf2c`) через
  `git am -3`: Brick lifecycle/picker stability, dot-matrix Brick UI
  и новые unit-тесты.
- `:core`: 131 тест, 3 старых падения.
- `:server`: 415 тестов, 2 старых env/branding-падения (6 skipped);
  новый тест прошёл.
- `:feature:composer`: 217 тестов, 15 Robolectric native;
  `BrickAndQuoteReducerTests` прошли.
- `:feature:session`: 872 теста, 5 старых/env.
- `:feature:settings`: 103 теста, 2 старых.
- Новых регрессов нет.
- APK `0.9.1-gravity.32` / code71 собран с прежним сертификатом; SHA-256
  `1DA1F164…38231C`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.31 (70) — Bricks & Quotes, 8 декабря 2026

- Применён `gravity-bricks-and-quotes.patch` (коммит `a5fda35`) через
  `git am -3`: Bricks sub-message blocks и per-block voice/media в Quotes.
- Единственный конфликт — уже адаптированный под ленивый scaffold
  `OrchestratorSettingsView`; патч содержит этот же фикс, 3-way разрешил
  без ручных правок.
- `:core`: 131 тест, 3 старых падения.
- `:server`: 414 тестов, 2 старых env/branding-падения (6 skipped);
  новый `MgyApiTest` прошёл.
- `:feature:composer`: 214 тестов, 15 Robolectric native.
- `:feature:session`: 872 теста, 5 старых/env.
- `:feature:settings`: 103 теста, 2 старых.
- Новых регрессов нет.
- APK `0.9.1-gravity.31` / code70 собран с прежним сертификатом; SHA-256
  `B25A7A96…61C448`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Gateway 1.3.3-gravity.2 — Orchestrator config, 8 декабря 2026

- Собран из `gateway/` (`7a699fc`) командой
  `go build -trimpath -o gravity-1.3.3-gravity.2.exe ./cmd/gateway`;
  SHA-256 `3C4829EC…000136`, 31 243 264 байт.
- Установлен в `%USERPROFILE%\.local\bin\gravity.exe` вместо
  `1.3.3-gravity.1`; прежний бинарник сохранён в
  `~/.gravity/install-backups/manual-20261208-194706`.
- Штатный `gravity service stop` / `service start`; задача `GravityGateway`
  Running, `/healthz` отдаёт `1.3.3-gravity.2`.
- `GET /gateway/orchestrator-config` — 200, конфигурация Orchestrator/Executor
  возвращается.
- `gravity.exe` отправлен на `secondary-windows-host` через Taildrop, exit 0.
- APK `0.9.1-gravity.30` (69) остаётся текущей тестовой сборкой Android.

## Android 0.9.1-gravity.30 (69) — Orchestrator settings, 8 декабря 2026

- Применён `gravity-orchestrator-settings.patch` (коммит `7a699fc`)
  через `git am --3way`: Orchestrator/Executor модели и reasoning на
  gateway и Android, эндпоинт `/gateway/orchestrator-config`.
- Патч вызывал `remember` внутри ленивого `SettingsPageScaffold`;
  группировка моделей вынесена в обычные вычисления (`c9639e8`).
- Gateway: `go test ./internal/proxy/...` — ok (28 с).
- `:core`: 131 тест, 3 старых падения.
- `:server`: 413 тестов, 2 старых env/branding-падения (6 skipped).
- `:feature:settings`: 103 теста, 2 старых; новый
  `OrchestratorSettingsTests` прошёл.
- Новых регрессов нет.
- APK `0.9.1-gravity.30` / code69 собран с прежним сертификатом; SHA-256
  `908286B7…7050A1`; `apksigner verify` пройден; отправлен на Pixel 5.
- Для работы `/gateway/orchestrator-config` нужен пересобранный и
  перезапущенный Gravity Gateway на ПК.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.29 (68) — Studio Phase 1 polish, 8 декабря 2026

- Применён `gravity-studio-phase1-polish.patch` (коммит `83865ec`)
  через `git am --3way` без конфликтов: LED speed-слайдеры, единая ширина
  composer, Gravity-only темы в Vibes и скрытие Location.
- `:core`: 131 тест, 3 старых падения.
- `:feature:composer`: 214 тестов, 15 Robolectric native.
- `:feature:drawer`: 551 тест, 10 старых (native/image + ServerLink).
- `:feature:session`: 872 теста, 5 старых/env.
- `:feature:settings`: 102 теста, 2 старых.
- Новых регрессов нет.
- APK `0.9.1-gravity.29` / code68 собран с прежним сертификатом; SHA-256
  `A38B48E1…68325B`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.28 (67) — Gravity Studio Phase 1, 8 декабря 2026

- Применён `gravity-studio-phase1.patch` (коммит `febc443`) через
  `git am --3way`: LED-палитры, 1-tap Vibes + Shuffle, стили Send,
  размещение квот и общий LED-спектр для глифов.
- Патч рассчитан на более новую базу: добавлены drawer-стили
  `MatrixPill`/`LedBadge` с отрисовкой в `GravityGlyphVisuals` (`6485e0b`);
  `colors.surfaceStrong` заменён на существующий `groupedCard`.
- `:core`: 131 тест, 3 старых падения.
- `:feature:composer`: 214 тестов, 15 Robolectric native.
- `:feature:drawer`: 551 тест, 10 старых (native/image + ServerLink).
- `:feature:session`: 872 теста, 5 старых/env.
- `:feature:settings`: 102 теста, 2 старых.
- Новых регрессов нет.
- APK `0.9.1-gravity.28` / code67 собран с прежним сертификатом; SHA-256
  `86C32A08…F0B179`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.27 (66) — curated composer styles, 8 декабря 2026

- Применён `gravity-curated-composer-styles.patch` (коммит `ec0d0a1`)
  через `git am --3way`: curated 8 стилей composer-чипа (S1–S6 однострочные,
  C1–C2 двухстрочные).
- Патч не компилировался: второй `when` в `OnePickerChip` не покрывал
  `TwoLineAccent`/`TwoLineLedBar`; добавлена ветка `else -> Unit` (`4c4626b`).
- `:core`: 131 тест, 3 старых падения.
- `:feature:composer`: 214 тестов, 15 Robolectric native.
- `:feature:settings`: 102 теста, 2 старых.
- Новых регрессов нет.
- APK `0.9.1-gravity.27` / code66 собран с прежним сертификатом; SHA-256
  `33C8601A…F4180C`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.26 (65) — composer styles + dot mic, 8 декабря 2026

- Применён `gravity-composer-styles-and-mic.patch` (коммит `413c5e9`)
  через `git am --3way`: 8 стилей composer-чипа и slim dot mic.
- `:core`: 131 тест, 3 старых падения.
- `:feature:composer`: 214 тестов, 15 Robolectric native.
- `:feature:session`: 872 теста, 5 старых/env-падений.
- `:feature:settings`: 102 теста, 2 старых.
- Новых регрессов нет.
- APK `0.9.1-gravity.26` / code65 собран с прежним сертификатом; SHA-256
  `1BF5C134…6A5EA7`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.25 (64) — Gravity 2.0 full polish, 8 декабря 2026

- `8621c7a` — хеш из ветки Antigravity; в локальном репозитории его нет.
  Использован tree-эквивалент `4fa01d5` (appearance-icons): блобы совпали,
  full-polish патч прошёл `git apply --check` без конфликтов.
- Применён `gravity-2.0-full-polish.patch` (коммит `9629b74`): общие иконки,
  квоты, composer, drawer hero и темы Gravity 2.0.
- Добавлены compatibility-обёртки `rememberConnectionMonitor` и
  `RunWhileResumed` (`5118b41`), которых ждёт патч.
- `:core`: 131 тест, 3 старых падения.
- `:feature:composer`: 214 тестов, 15 Robolectric native.
- `:feature:drawer`: 551 тест, 10 старых (native/image + ServerLink).
- `:feature:settings`: 102 теста, 2 старых.
- APK `0.9.1-gravity.25` / code64 собран с прежним сертификатом; SHA-256
  `08F23781…935E08`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feat/gravity-connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.22 (61) — HTML preview + volumetric wave, 8 декабря 2026

- Применён `gravity-html-preview-and-glyphs.patch` (коммит `9ee8bd9`)
  через `git am -3`; конфликт в `SessionTranscriptView` разрешён в пользу
  объёмной 9×5 Working-волны из патча, старый импорт `GravityWorkingGlyph`
  убран.
- Добавлены HTML/SVG WebView preview в media, Gravity shell glyph в
  transcript, объёмная Working-волна.
- `:feature:media`: 239 тестов, 67 падений — Robolectric native/ColorSpace.
- `:feature:transcript`: 238 тестов, 4 падения — 1 Robolectric native и
  3 старых ожидания типографики.
- `:feature:session`: 872 теста, 5 старых/env-падений.
- APK `0.9.1-gravity.22` / code61 собран с прежним сертификатом; SHA-256
  `D1BE618C…877786`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feature/connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.21 (60) — quota styles, 8 декабря 2026

- Применён `gravity-quota-style-picker.patch` (коммит `7aef814`):
  выбираемые стили quota-индикаторов в Appearance (`dots24`, `dots18`,
  `ticks24`, `pill`, `classic`), общий `QuotaGaugeVisual` в `core/ui`,
  SharedKey `quotaGaugeStyle`.
- `:core:testDebugUnitTest`: 131 тест, 3 падения — 1 Robolectric native и
  2 diagnostics-теста (журнал/приватность), к quota-патчу не относятся.
- `:feature:settings`: 102 теста, 2 старых падения.
- `:feature:session`: 872 теста, 5 старых/env-падений.
- APK `0.9.1-gravity.21` / code60 собран с прежним сертификатом; SHA-256
  `FB8C7CE3…F623`; `apksigner verify` пройден. Taildrop на Pixel 5 не ушёл:
  телефон offline/502, APK лежит в `artifacts/Gravity-0.9.1-gravity.21.apk`.
- Ветка `feature/connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.20 (59) — dot quotas + cleanup, 7 декабря 2026

- Применён `gravity-dot-quotas-and-cleanup.patch` (коммит `85c1631`):
  дот-матричные quota rings, Antigravity-глиф провайдера, чистка Settings,
  канонизация провайдеров моделей.
- `:server:testDebugUnitTest`: 413 тестов, 2 старых падения.
- `:feature:settings:testDebugUnitTest`: 102 теста, 2 старых падения
  (`OpenCode` vs `OpenCode Console`, Robolectric native).
- `:feature:composer:testDebugUnitTest`: 214 тестов, 15 падений — все
  Robolectric native (`ColorSpace`/`ShadowWrangler`/`RenderNode`), не логика.
- APK `0.9.1-gravity.20` / code59 собран с прежним сертификатом; SHA-256
  `FC001F7D…049BF5`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feature/connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.19 (58) — model variants + persistence, 7 декабря 2026

- Применён `gravity-model-variants-and-persist.patch` (коммит `e388ab5`):
  Gravity-модели группируются по effort, выбор модели сохраняется per-server
  и per-session (`mgy-default-models.json`, `mgy-session-models.json`).
- `:server:testDebugUnitTest`: 413 тестов, 2 старых падения
  (`opencode-ios` vs `gravity`, `/Users` vs `\Users`); новые тесты моделей
  прошли.
- `:feature:session:testDebugUnitTest`: 872 теста, те же 5 старых/env-падений;
  регрессов от патча нет.
- APK `0.9.1-gravity.19` / code58 собран с прежним сертификатом; SHA-256
  `B3783E9B…696BB1`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feature/connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.18 (57) — images/agent fix, 7 декабря 2026

- Применён `gravity-images-and-agent-fix.patch` (коммит `dcf4946`):
  дедуп inline media против resolved images, `preview=1` для полноразмерных
  user-изображений, сохранение выбранного агента как default.
- Исправлен регресс (`33edfcf`): `defaultAgentID` теперь пишется после
  `pickingDraftAgent`, иначе draft сохранял лишний `draftModelPicks`.
- `:server:testDebugUnitTest`: 412 тестов, 2 старых падения
  (`opencode-ios` vs `gravity`, `/Users` vs `\Users`); новый `MgyApiTest`
  на дедуп изображений прошёл.
- `:feature:session:testDebugUnitTest`: 872 теста, 5 старых/env-падений;
  `SessionFeatureTestsAgentSelection` после фикса зелёный.
- APK `0.9.1-gravity.18` / code57 собран с прежним сертификатом; SHA-256
  `44FF9AF0…D2C10`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feature/connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.17 (56) — Hero v3 + AVD splash, 7 декабря 2026

- Применён `gravity-hero-v3-perf-and-splash.patch` (коммит `92a69e7`)
  через `git am -3`; конфликт в `themes.xml` разрешён в пользу нового AVD:
  фон `#0B0C0F`, `@drawable/avd_gravity_splash`, длительность 550 мс.
- Hero-шейдер переведён на zero-loop CPU-field, волна увеличена до 152 dp,
  поправлена ширина pill.
- APK `0.9.1-gravity.17` / code56 собран с прежним сертификатом; SHA-256
  `AB952962…2C5856`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feature/connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.16 (55) — Hero wave fix, 7 декабря 2026

- Применён `gravity-connection-hero-fix.patch` (коммит `d7e8fb8`):
  расстояние до Hero-кривой считается в изотропных клетках сетки, поправлены
  форма гребня и edge-mask.
- APK `0.9.1-gravity.16` / code55 собран с прежним сертификатом; SHA-256
  `56309362…56003`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feature/connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.15 (54) — Hero connection card, 7 декабря 2026

- Применён патч `gravity-connection-hero.patch` (коммит `b464ce9`):
  Settings-карточка подключения стала borderless Hero-волной с четырьмя
  состояниями (Connected / Slow·Unstable / Reconnecting·Switching / Offline).
- `:feature:settings:testDebugUnitTest`: 102 теста, 2 падения не по патчу —
  `VoiceServerPickerTests` (старое ожидание «OpenCode» vs «OpenCode Console»)
  и `WhatsNewDotSymbolTests` (Robolectric native runtime).
- APK `0.9.1-gravity.15` / code54 собран с прежним сертификатом; SHA-256
  `47F6563F…DBE5C`; `apksigner verify` пройден; отправлен на Pixel 5.
- Ветка `feature/connection-hero`, в `main` не мержена.

## Android 0.9.1-gravity.14 (53) — connection sine, 7 декабря 2026

- Трейс в карточке подключения теперь рисует бегущую дот-синусоиду Gravity
  вместо EKG. Сохранены статусные цвета (green/orange/pearl/red), перо,
  erase-gap, afterglow, ping и подпись статуса; саммари health-check осталось.
- APK `0.9.1-gravity.14` / code53 собран с прежним сертификатом; SHA-256
  `110113F0…05C39C`; отправлен на Pixel 5.

## Android 0.9.1-gravity.13 (52) — traveling wave, 7 декабря 2026

- В AGSL-шейдер добавлена фазовая синусоида в форму гребня
  (`waveCrest`): теперь движется сама волна, а не только бегущая подсветка.
  Амплитуда 0.24, частота 4.6; для Working и Prism общий компонент.
- APK `0.9.1-gravity.13` / code52 собран с прежним сертификатом; SHA-256
  `91F40323…E560D`; отправлен на Pixel 5.

## Android 0.9.1-gravity.12 (51) — Welcome animation, 7 декабря 2026

- Prism на Welcome/Connecting анимируется сразу, без ожидания `progress`.
  Системный splash остаётся статическим: в архиве глифов не было AVD, а
  `windowSplashScreenAnimatedIcon` указывает на обычный PNG.
- APK `0.9.1-gravity.12` / code51 собран с прежним сертификатом; SHA-256
  `228A8F28…6CCCA6`; отправлен на Pixel 5.

## Android 0.9.1-gravity.11 (50) — UI-глифы, 7 декабря 2026

- В `core/ui` добавлены `GravityWorkingGlyph` и `GravityPrismGlyph` на AGSL
  `RuntimeShader`: Working-строка использует 20 dp, Welcome/Connecting — 84 dp.
  Компоненты учитывают тему (передаём luminance фона), останавливаются вне
  `RESUMED` и переключаются в статику при Reduce Motion.
- Уведомления переведены с `ic_opencode_mark` на `ic_stat_gravity`; старые
  `ic_opencode_mark.png` и `antigravity_mark.xml` удалены.
- APK `0.9.1-gravity.11` / code50 собран `:app:assembleRelease` с прежним
  сертификатом; `aapt`/`apksigner` пройдены. SHA-256 `CB2112E1…4A4CDA`;
  APK отправлен на Pixel 5. Эмулятор на SwiftShader AGSL не отрисовывает,
  поэтому визуальная проверка — на реальном устройстве.

## Android 0.9.1-gravity.10 (49) — иконки, 7 декабря 2026

- Добавлен комплект оригинальных иконок Gravity: adaptive `mipmap-anydpi-v26`,
  background/foreground/monochrome во всех пяти плотностях, legacy
  `ic_launcher`/`ic_launcher_round`, splash, welcome и project marks.
- APK `0.9.1-gravity.10` / code49 собран `:app:assembleRelease` с прежним
  сертификатом `2491ebd8…f30edb`; `aapt dump badging` показывает versionCode 49,
  `apksigner verify` пройден. APK установлен на эмулятор, Welcome-экран
  открывается; launcher-иконка заменена.
- Старые `antigravity_foreground/mark/monochrome` удалены. Working-ribbon
  заменён на `GravityWorkingGlyph`, старый drawable удалён.

## v0.9.1-gravity.3 — 6 декабря 2026

- Android `0.9.1-gravity.9` / code48 собран `:app:assembleRelease` с приватным
  ключом. Package `app.gravity.mobile`, label **Gravity**, сертификат
  `2491ebd8…f30edb`; `apksigner verify` и `aapt dump badging` пройдены.
- SHA-256 APK `D54F0311…49B5C8`; APK отправлен на телефон через Taildrop.
- Gateway `1.3.3-gravity.2` пересобран из текущего исходника:
  `go build -trimpath`, SHA-256 `9F5B67A6…2654B3`. Включает 1-секундный кэш
  транскрипта и чтение цитат; версия поднята с `.1` до `.2`.
- JVM: `MgyApiTest` (включая новый тест маппинга фоновых задач, курсоров вывода
  и Stop) проходит; затронутый `SessionFeatureTestsRendering` проходит после
  возврата прежней каденции опроса. Полный прогон модуля сессии: 871 тест,
  5 падений среды/устаревших ожиданий (Robolectric native runtime/OOM и схема
  pairing `opencode-ios` вместо `gravity`), не связанных с шеллами.
- Лицензии: upstream `anomalyco/opencode-android` добавлен MIT 2 декабря 2026
  (коммит `895c6dd`, Copyright © 2026 Anomaly). Текст MIT добавлен в
  `android/LICENSE`, `licenses/Android-MIT.txt` и assets APK; `NOTICE.md` и
  `upstreams.json` обновлены.
- Tray `1.1.0` не менялся; SHA-256 прежний.

Пределы: снимок Android `v0.8.15` сделан до появления MIT-файла; для публичного
релиза нужно обновить снимок до лицензированного коммита или получить письменное
разрешение. Иконка/арт Antigravity и названия брендов MIT не покрывает; публичная
раздача требует замены арта и проверки Terms of Service Antigravity.

## v0.9.1-gravity.1 — 2 декабря 2026

- Android `0.9.1-gravity.1` / code40 собран `:app:assembleRelease` с приватным
  ключом. Package `app.gravity.mobile`, label **Gravity**, сертификат
  `2491ebd8…f30edb`; `apksigner verify` и `aapt2 dump badging` пройдены.
- SHA-256 APK `8043D722…452E2B`; kit `artifacts/v0.9.1-gravity.1/` пересобран,
  `SHA256SUMS` и `release-manifest.json` совпадают с файлами.
- JVM: `InlineRowsTests`, `TranscriptEntryTests`, `AntigravityTokensTests`
  проходят. Ранее проходили `ThemePaletteTests`, `UserBubbleFoldTests`,
  `ServerFlowTests`. Полные suite модулей не зелёные из-за известных проблем
  среды Robolectric native и устаревших ожиданий типографики (15/19 против
  текущих 16/22), не связанных с этим комплектом.
- На телефоне пользователь проверил benchmark-сборки v37/v38: чек-лист шагов,
  diff-карточка, файловые иконки, цвета Shell, shimmer и знак Working.
- Gateway `1.3.3-gravity.1` добавляет совместимый `GET /api/fs/read/` с Range
  и принимает `Basic <user>:<device token>` от файлового загрузчика Android.
  Раньше телефон присылал Basic, gateway видел `missing_token` и отвечал 401.
  Go-тесты `TestHandleFsReadCompat*` и `TestExtractTokenBasic*` проходят;
  реальный `sample_file.cpp` через HTTPS `:8444` вернул 200 и 41 911 байт.
  Gateway установлен и healthy.
- Tray `1.1.0` не менялся; его SHA-256 совпадает с прежним kit. Установка
  release-варианта поверх 0.9.0 и pairing после неё ещё требуют отдельной
  проверки на телефоне.

Пределы: публичная раздача не проверялась и не разрешена; Android-база без
project-wide license, иконка и файловые иконки происходят из Antigravity.

## v0.8.15-gravity.3-pairing.1 — 30 ноября 2026

- Android `.3` / code9 собран `:app:assembleBenchmark`. Package и сертификат
  совпадают с предыдущей установленной версией; `apksigner verify` пройден.
- 52 JVM-теста: GravityPairingTest (4), MgyApiTest (38), PairPageLinkTests (6),
  PairingLinkNameTests (4). Проверены схема/вставка, обмен, отсутствие redirect/retry,
  отдельная per-origin identity, применение выданного токена. Русские ресурсы:
  translations.py ru — 0 missing / 0 to fix (10 предупреждений в прежних strings).
- Go `internal/auth` и `internal/config` прошли с отдельными HOME/USERPROFILE:
  требование admin даже на loopback, TTL, PNG, GET без расходования кода,
  запрет replay, токен устройства, ротация и отзыв.
- Трей: 24 assertions без UI и сетевых слушателей. Проверены POST/admin credential,
  чтение ответа с nanosecond expiry и ошибка отсутствия Tailscale.
- Установщик: 34 assertions в PowerShell 7.6.9 и Windows PowerShell 5.1.
  Bundle/ZIP и SHA-256 отдельно проверены. Предыдущий опубликованный комплект
  сохранён; новый находится в собственной локальной папке artifacts.
- Штатный установщик реально обновил ПК до gateway `.4` и tray 1.1.0.
  Hash установленных EXE совпадает с release.json; обе задачи соответствуют
  Limited/Interactive definition; прежнее узкое Firewall правило Tailscale валидно.
  Значок подтверждён через локальный IPC; авторизованный health — connected.
- Живой опыт: CLI invitation, настоящий PNG прочитан ZXing без вывода QR/code;
  временный device прошёл pairing, replay отклонён, повторное pairing заменило
  токен, старый получил 401. Tailscale WebSocket выдал HTTP101, hello и два beat.
  Временное устройство отозвано; его токен после отзыва получил 401.
- Независимый статический review: Required с ротацией токена исправлен и повторно
  одобрен. git diff --check без ошибок.

Пределы: физический телефон после обновления APK ещё не проверялся; CUA/GUI
автоматизация не использовалась. Новые инструкции локализованы EN/RU; остальные
локали сохраняют upstream copy. Полная чистая Windows VM установка и полный
набор lint/тестов всех Android модулей в этой задаче не запускались.
GitHub push и загрузка Release assets остаются за владельцем.

## Проверки предыдущего комплекта до QR (история)

Дата: 30 ноября 2026. Публикация в GitHub не выполнялась.

- 30 проверок установщика прошли в PowerShell 7.6.9 и Windows PowerShell 5.1:
  SHA-256/состав, повреждённый бинарник, лишние файлы, дубликаты/ZIP traversal,
  границы путей/junction, приватные ACL, безопасный Limited/Interactive task,
  сохранение credentials при миграции известной настройки, dry run без установки.
- Готовый ZIP отдельно распакован во временную папку; именно его entry script
  проверен в новом Windows PowerShell 5.1 процессе с -WhatIf.
- Реальная повторная установка на текущем компьютере: токен прежний, PID прежний,
  процесс шлюза один, статус connected. Первичная установка на чистой Windows VM
  не выполнялась; это не заявляется как проверенный сценарий.
- Полный экспортированный gateway: go test ./internal/... ./web ./cmd/gateway
  прошёл с изолированными HOME/USERPROFILE; Windows LAN/wildcard guards сохранены.
- APK и EXE перенесены без изменения байтов из предыдущего проверенного выпуска:
  Android 0.8.15-gravity.2/code8 и gateway 1.3.0-gravity.3. Android повторно не
  компилировался в этой подготовке; package, SHA-256 и сертификат сохранены.
- Проверка всего содержимого ZIP: все файлы покрыты manifest SHA-256/size,
  нет живых admin_token/auth_salt или runtime credential-файлов. В Git не входят
  assets/artifacts, пользовательские профили, signing keystore и .env.
- Отдельный read-only code review: четыре Required исправлены; узкая повторная
  проверка подтвердила их закрытие. UI/computer-use не применялся.

30 ноября после подтверждения UAC старый mgy удалён: отсутствуют mgy.exe,
.multigravity, задача MultigravityGateway, процесс, записи Run и правила Firewall
для старого EXE. Скрипт исправлен для отсутствующих значений Run; реальная
повторная очистка прошла. Gravity connected, upstream healthy, трей Running;
токен совпадает с проверенной приватной резервной копией. Копии остаются в
~/.gravity/migration-backup. Итог записан в legacy-removal-result.json там же,
вне репозитория/релиза.

Ограничения самого приложения и не подтверждённый live browser host описаны
в CAPABILITIES.md. Не заявляется полное соответствие Google Remote Control.

## Трей Gravity 1.0.0

Локальный выпуск v0.8.15-gravity.2-tray.1, 30 ноября 2026.

- Новый GUI EXE собран штатным C# compiler .NET Framework без предупреждений.
  19 проверок контроллера/ICO/таймаутов прошли без сетевых слушателей или UI.
- 34 проверки установщика прошли в PowerShell 7.6.9 и Windows PowerShell 5.1.
- Все пять PNG-кадров ICO побайтово совпадают с одобренной иконкой Android.
- На установленном бинарнике проверен полный цикл stop/start/restart/exit через
  тот же контроллер, что использует меню. Stop сохраняет значок; Exit завершает
  шлюз и трей. После проверки оба компонента снова запущены.
- Повторная установка сохранила токен и PID обоих процессов. Повторный запуск
  GUI EXE завершился без создания второго экземпляра.
- Финальный ZIP отдельно распакован: manifest SHA-256/size и dry run его
  install.ps1 в Windows PowerShell 5.1 прошли. Живых admin_token/auth_salt в
  содержимом нет. Финальное состояние: connected/Running, два процесса,
  обе задачи Limited/Running; узкое правило Tailscale повторно проверено.
- Узкий read-only review финальных исправлений: Required замечаний нет.
  Ручные клики, computer-use, перезапуск Explorer и перезагрузка Windows не
  выполнялись. Последующее удаление старого mgy описано выше.
