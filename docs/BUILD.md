# Локальная сборка

Пакетирование готовых, уже проверенных бинарников:

```powershell
.\scripts\New-GravityRelease.ps1
.\tests\Test-Installer.ps1
```

Gateway: Go 1.27.4 (go.mod minimum 1.26.9), `cd gateway`,
`go build -trimpath -o ..\assets\gravity.exe ./cmd/gateway`.
При смене артефакта сначала записать проверенную версию/SHA-256 в release.json.
Windows-тесты используют отдельные HOME и USERPROFILE, явный loopback;
два LAN/wildcard теста пропускаются. Не запускать тесты оригинального upstream
на реальной Windows-сети как baseline.

Android: JDK17, Android SDK platform37, `cd android`,
`.\gradlew.bat :app:assembleBenchmark`. Это ai.opencode.mobilecode.benchmark,
versionName 0.8.15-gravity.3 / code9, подпись через локальный debug signing config.
Для обновления уже установленной Gravity нужен ТОТ ЖЕ закрытый ключ:
сертификат SHA-256 22eda7129b7d0533bfb793b7cdef16aabd9c34e9e011065fe4f183adc68a3bad.
На текущем ПК ключ находится в пользовательском ~/.android/debug.keystore.
Он не входит в репозиторий/ZIP. На новом ПК другой автоматически созданный debug
keystore даст другой сертификат и обновление не установится. Хранить резервную
копию ключа отдельно и приватно; не загружать его в Git даже для private repo.

После сборки обязательно apksigner verify --print-certs и проверка package/version;
не повышать версию пакета без проверки возможности обновления. Для будущей CI-сборки
понадобится отдельно настроенный закрытый signing secret. Автоматический upload
в Google Play, anomalyco или GHSaiMo в этом проекте отсутствует.

Снимки исходников происходят из проверенных рабочих форков; upstreams.json хранит
точные commits. Не выполнять git pull upstream в корень этого monorepo: исходные
деревья находятся в android/ и gateway/. Обновление базы сначала интегрируется
в соответствующем рабочем форке и проверяется, затем обновляется снимок и provenance.

## Windows tray

Run scripts/Build-Tray.ps1 on Windows with Python and .NET Framework compiler
(standard Framework64/v4.0.30319/csc.exe). This emits assets/gravity-tray.exe with
our existing ICO embedded in managed/Win32 resources and runs the controller tests.
No additional NuGet dependencies or GUI toolkit downloads are needed. After a
source change record its SHA-256 in release.json and rebuild the offline release.
End-user package contains the compiled EXE; Python/compiler are not required there.
