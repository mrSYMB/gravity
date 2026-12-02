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

Android: JDK17, Android SDK platform37, `cd android`.
Локальный release собирается с приватным ключом из `~/.gravity/android-release.jks`;
пароли читаются из переменных окружения, а не из репозитория:

```powershell
$env:GRAVITY_RELEASE_STORE_FILE = "$env:USERPROFILE\.gravity\android-release.jks"
$env:GRAVITY_RELEASE_STORE_PASSWORD = "..."
$env:GRAVITY_RELEASE_KEY_ALIAS = "gravity"
$env:GRAVITY_RELEASE_KEY_PASSWORD = "..."
$env:OC_VERSION_CODE = "40"
$env:OC_VERSION_NAME = "0.9.1-gravity.1"
.\gradlew.bat :app:assembleRelease
```

Пакет `app.gravity.mobile`, label **Gravity**. Для обновления уже установленной
Gravity нужен ТОТ ЖЕ закрытый ключ: сертификат SHA-256
`2491ebd8de6fa51e390ba92ddaa4b58b87421730fa12e084a1b9fcf6e8f30edb`.
Ключ и `android-release.properties` не входят в репозиторий/ZIP; хранить их
резервную копию отдельно и приватно. `:app:assembleBenchmark`
(`app.gravity.mobile.benchmark`) — только тестовая сборка, не релиз.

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
