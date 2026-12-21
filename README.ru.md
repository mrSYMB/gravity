<p align="center">
  <img src="docs/gravity-orb.png" width="144" alt="Gravity">
</p>

<h1 align="center">Gravity</h1>

<p align="center">
  <a href="README.md">English</a> · <b>Русский</b>
</p>

<p align="center">
  Неофициальный Android-клиент и Windows-шлюз для работы с локальным Antigravity через Tailscale.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-13%2B%20(API%2033%2B)-18181b?style=flat-square&logo=android&logoColor=white" alt="Android 13+">
  <img src="https://img.shields.io/badge/Windows-x64%20Gateway%20%2B%20Tray-18181b?style=flat-square&logo=windows&logoColor=white" alt="Windows x64">
  <img src="https://img.shields.io/badge/Network-Tailscale--only-18181b?style=flat-square" alt="Tailscale-only">
  <img src="https://img.shields.io/badge/Android-0.9.1--gravity.66-27272a?style=flat-square" alt="Android 0.9.1-gravity.66">
  <img src="https://img.shields.io/badge/Gateway-1.3.3--gravity.11-27272a?style=flat-square" alt="Gateway 1.3.3-gravity.11">
  <img src="https://img.shields.io/badge/Tray-1.1.0-27272a?style=flat-square" alt="Tray 1.1.0">
</p>

<p align="center">
  <a href="#быстрый-старт">Быстрый старт</a> ·
  <a href="#возможности">Возможности</a> ·
  <a href="#архитектура">Архитектура</a> ·
  <a href="#безопасность">Безопасность</a> ·
  <a href="#документация">Документация</a> ·
  <a href="#происхождение-и-лицензии">Происхождение и лицензии</a>
</p>

<p align="center">
  <a href="https://github.com/mrSYMB/gravity/releases"><b>Все выпуски (Releases)</b></a> ·
  <a href="https://github.com/mrSYMB/gravity/releases/latest/download/Gravity.apk"><b>Скачать Gravity.apk</b></a> ·
  <a href="https://github.com/mrSYMB/gravity/releases/latest/download/Gravity-Setup-windows-x64.zip"><b>Скачать Gravity-Setup-windows-x64.zip</b></a>
</p>

<p align="center">
  <img src="docs/screenshots/01-drawer-hero.jpg" width="23%" alt="Connection Hero и меню">
  <img src="docs/screenshots/02-model-picker.jpg" width="23%" alt="Пикер моделей и режимы разрешений">
  <img src="docs/screenshots/03-orchestrator.jpg" width="23%" alt="Orchestrator и Executor">
  <img src="docs/screenshots/04-studio-vibes.jpg" width="23%" alt="Gravity Studio и Live Preview">
</p>

---

## Архитектура

Gravity связывает телефон и ваш домашний/рабочий ПК напрямую внутри вашей приватной сети Tailscale — без облачных прокси и без открытия портов в публичный интернет:

```mermaid
flowchart LR
    A["Android (Gravity)<br/>app.gravity.mobile"] <-->|"Tailscale (100.64.0.0/10)<br/>Per-device token"| B["Windows Gateway<br/>gravity.exe :58900"]
    C["Windows Tray<br/>gravity-tray.exe"] -->|"Local IPC + QR pairing"| B
    B <-->|"Local RPC / Filesystem"| D["Antigravity Desktop"]
```

---

## Возможности

### Gravity Studio & LED-Dot-Matrix UI
- **OLED-дизайн и палитры:** чистый тёмный интерфейс `#09090b` с hairline-границами, 6 LED-палитрами (`Gravity`, `Nothing Red`, `Pure Mono`, `Phosphor Amber`, `Matrix Green`, `Cyber Cyan`), переключением **1-tap Vibes + Shuffle** и настройкой скорости анимации.
- **Живые глифы:** объёмные Working-анимации (`Feathered Wave`, `Gravity Dot Orb`, `Horizon Comet`, `Organic Drift`), глифы фоновых шеллов, иконки меню, анимированный Connection Hero и дот-матричные индикаторы квот Gemini (`5h` / `7d`).
- **Настраиваемый чип модели (`Composer Model Chip`):** 11 стилей (`S1–S8` однострочные и `C1–C3` двухстрочные, включая деликатный `3×5 Micro Dot`) и отдельный выбор оттенка уровня рассуждения (**Level Tint**: `Bright`, `Model`, `LED`, `Accent`, `Effort`).

<p align="center">
  <img src="docs/screenshots/05-studio-spectrum.jpg" width="23%" alt="LED Spectrum и анимации Working">
  <img src="docs/screenshots/06-studio-glyphs.jpg" width="23%" alt="Глифы шеллов и иконки меню">
  <img src="docs/screenshots/07-studio-controls.jpg" width="23%" alt="Level Tint, кнопка отправки и пузыри чата">
  <img src="docs/screenshots/08-reasoning-effort.jpg" width="23%" alt="Выбор уровня рассуждения">
</p>

<details>
  <summary>Ещё скриншоты (настройки и детали квот)</summary>
  <p align="center">
    <img src="docs/screenshots/09-settings.jpg" width="24%" alt="Настройки">
    <img src="docs/screenshots/10-quota-tooltip.jpg" width="24%" alt="Детали квот">
  </p>
</details>

### Управление агентом, Bricks & Quotes
- **Bricks & Quotes как единая сущность:** структурированные блоки с изображениями, файлами, голосовой диктовкой и цитатами в одном аккуратном пузыре с непрерывной нумерацией `BRICK 01`, `BRICK 02` и т.д.
- **Queue Strip v2 & Steer:** отменяемая очередь при занятом агенте (`01`–`03` + сворачиваемый спойлер для 4+), мгновенное продвижение в `Steer` и возврат отменённого сообщения обратно в композер.
- **Надёжный `Revert to Here`:** откат истории сессии с восстановлением текста и доступных вложений обратно в черновик, без зависания состояния и с долгим нажатием на карточки Bricks/Quotes.
- **Model Picker & Permission Modes:** группировка моделей по reasoning/effort, настройки Orchestrator/Executor и быстрая панель режимов разрешений агента (`Strict | Default | Auto | Turbo`) прямо внутри пикера моделей.

### Инструменты и multi-PC
- **Фоновые шеллы и превью:** капсула фоновых команд с живым выводом и кнопкой `Stop`, встроенный Android WebView-превьюер для HTML/SVG-артефактов.
- **Несколько компьютеров:** отдельные сохранённые подключения на телефоне с быстрым переключением.
- **Windows Tray (`1.1.0`):** тихий автозапуск при входе в Windows, управление шлюзом (`Start / Stop / Restart / Exit`) и QR-код подключения телефона в один клик.

---

## Быстрый старт

1. **Подготовьте ПК и телефон:** установите и запустите Antigravity на Windows, подключите оба устройства к одной сети **Tailscale**.
2. **Скачайте релиз:** откройте [Releases](https://github.com/mrSYMB/gravity/releases/latest) и скачайте `Gravity-Setup-windows-x64.zip` и `Gravity.apk`.
3. **Установите Windows-комплект:** распакуйте ZIP, откройте **PowerShell от имени администратора** в распакованной папке и выполните:
   ```powershell
   powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\install.ps1
   ```
   *(Для работы готового комплекта не нужны Git, Go, JDK или Android SDK.)*
4. **Подключите телефон:** установите `Gravity.apk` (при обновлении поверх старой версии удалять приложение не нужно), кликните правой кнопкой на значок Gravity в трее → **Подключить телефон…** и отсканируйте QR-код из приложения.

Подробная инструкция — в [docs/QUICKSTART.md](docs/QUICKSTART.md). Известные ограничения и статус проверок — в [docs/CAPABILITIES.md](docs/CAPABILITIES.md) и [docs/VALIDATION.md](docs/VALIDATION.md).

---

## Что в релизе

В каждом выпуске (**Releases → Assets**) публикуются 5 проверенных файлов:

| Файл | Назначение |
| --- | --- |
| `Gravity.apk` | Приложение для Android 13+ (`app.gravity.mobile`) |
| `Gravity-Setup-windows-x64.zip` | Автономный установочный комплект для Windows x64 (шлюз + трей + скрипты) |
| `Gravity-Setup-windows-x64.zip.sha256` | Контрольная сумма установочного ZIP |
| `SHA256SUMS` | Контрольные суммы `Gravity.apk` и `Gravity-Setup-windows-x64.zip` |
| `release-manifest.json` | Версии компонентов, список файлов и их SHA-256 |

---

## Безопасность

- **Только Tailscale:** шлюз на порту `58900` закрыт правилом Windows Firewall для всех адресов вне диапазона Tailscale (`100.64.0.0/10`) и loopback.
- **Разделённые токены:** привязка телефона идёт по одноразовому короткоживущему QR-коду и выдаёт отдельный отзываемый токен устройства (не `admin_token`).
- **Никаких секретов в Git:** ключи подписи APK, токены, `auth_salt` и локальные логи никогда не попадают в репозиторий и релизные архивы.

Подробнее и контакты для приватного сообщения об уязвимостях — в [SECURITY.md](SECURITY.md).

---

## Документация

| Документ | Содержание |
| --- | --- |
| [docs/QUICKSTART.md](docs/QUICKSTART.md) | Установка и подключение первого или второго ПК |
| [docs/OFFLINE-INSTALL.md](docs/OFFLINE-INSTALL.md) | Автономный комплект, обновление, автозапуск и удаление |
| [docs/PAIRING.md](docs/PAIRING.md) | QR, pairing-ссылка, токены устройств и отзыв доступа |
| [docs/TRAY.md](docs/TRAY.md) | Устройство Windows-трея и управление шлюзом |
| [docs/CAPABILITIES.md](docs/CAPABILITIES.md) | Возможности приложения и текущие ограничения |
| [docs/BUILD.md](docs/BUILD.md) | Сборка Android, шлюза и трея из исходников |
| [docs/VALIDATION.md](docs/VALIDATION.md) | Журнал проверок и прогона тестов |
| [docs/PUBLISH.md](docs/PUBLISH.md) | Инструкция по публикации релизов и переводу в Public |
| [docs/LICENSE-REVIEW.md](docs/LICENSE-REVIEW.md) | Статус проверки лицензий, арта и товарных знаков |
| [SECURITY.md](SECURITY.md) | Архитектура безопасности и политика раскрытия уязвимостей |

---

## Происхождение и лицензии

Gravity — **неофициальный производный проект**, созданный поверх двух открытых upstream-баз с сохранением их уведомлений и добавлением собственных компонентов:

| Компонент | Происхождение | Лицензия |
| --- | --- | --- |
| `android/` | Форк [`anomalyco/opencode-android`](https://github.com/anomalyco/opencode-android) (`v0.8.15`, `a99673e4`) | MIT (добавлена upstream 2026-12-02 в [`895c6dd`](https://github.com/anomalyco/opencode-android/commit/895c6ddd77afbf5b189229dc5b8e4ec9e16fdd77); см. [NOTICE.md](NOTICE.md)) |
| `gateway/` | Форк [`GHSaiMo/antigravity-mobile`](https://github.com/GHSaiMo/antigravity-mobile) (`12188a1`) | MIT ([`gateway/LICENSE`](gateway/LICENSE), [`licenses/Gateway-MIT.txt`](licenses/Gateway-MIT.txt)) |
| `desktop/Gravity.Tray/`, `scripts/`, арт Gravity | Оригинальные компоненты Gravity | Оригинальная графика и системная обвязка; см. [NOTICE.md](NOTICE.md) |
| Шрифты Inter / OpenMono | Встроенные шрифты | OFL (`licenses/Inter-OFL.txt`, `licenses/OpenMono-OFL.txt`) |

> **Дисклеймер:** Gravity не является официальным продуктом Google, Anomaly или Multigravity и не аффилирован с ними. Подключение к локально установленному Antigravity Desktop регулируется соответствующими условиями использования Google Antigravity. Подробности — в [NOTICE.md](NOTICE.md), [upstreams.json](upstreams.json) и [docs/LICENSE-REVIEW.md](docs/LICENSE-REVIEW.md).

---

<p align="center"><sub>Сделано совместно с Google Antigravity</sub></p>
