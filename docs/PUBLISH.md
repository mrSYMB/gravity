# Публикация Gravity в личный приватный GitHub

Репозиторий и релиз создаёт владелец вручную. В этой папке подготовлены исходники,
README, документация и готовые ассеты; автоматического push/upload нет.
Репозиторий **приватный** и предназначен только для владельца: публичный APK и
исходники не распространяются, пока не закрыты лицензия Android-базы и права на
иконку.

## 1. Создать пустой репозиторий

На GitHub выберите **New repository**:

- Owner: `mrSYMB`.
- Repository name: `gravity`.
- Description: `Личный Android-клиент и Windows-шлюз для Antigravity`.
- Visibility: **Private**.
- README, `.gitignore` и License при создании не добавлять: файлы уже подготовлены.

Репозиторий создан владельцем: `https://github.com/mrSYMB/gravity`.
Источник с двумя upstream-базами загружается как один личный репозиторий;
происхождение зафиксировано в `upstreams.json` и `NOTICE.md`.

## 2. Загрузить исходники через Git

Откройте PowerShell в подготовленной папке `Gravity`. Используйте установленный Git;
GitHub CLI для этого способа не требуется:

`origin` в подготовленной папке уже указывает на этот репозиторий; проверьте
`git remote -v`. Если `origin` отсутствует, добавьте его:

```powershell
git remote add origin https://github.com/mrSYMB/gravity.git
```

Затем включите последнюю работу в `main` и отправьте её:

```powershell
git switch main
git merge --ff-only feature/gravity-identity
git push -u origin main
```

Ветка с последней работой — `feature/gravity-identity`. Она содержит identity,
pairing, квоты и новый чат. Если fast-forward не проходит, сначала разберите
расхождение, не делайте force-push. Тег релиза ставьте на коммит, который
содержит эту работу.

Если Git попросит вход, авторизуйтесь в своём аккаунте. Токен доступа не вставляйте
в URL репозитория, команду или README. Если `origin` уже существует, сначала
проверьте `git remote -v`; не заменяйте адрес неизвестного репозитория вслепую.

Это загрузит отслеживаемые исходники и документы. Папки `assets/`, `artifacts/`,
личная `.gravity`, `.env`, credentials и signing keystore не входят в Git.
Вручную перетаскивать весь каталог проекта в веб-форму не требуется.

Ранее настроенные `upstream-android` и `upstream-gateway` предназначены для чтения,
их push отключён. Команда выше отправляет только ветку `main` в свой `origin`.

После загрузки проверьте на GitHub видимость **Private**, README, папки
`android/`, `gateway/`, `desktop/`, `docs/`, `scripts/` и отсутствие личных данных.

## 3. Создать выпуск с готовыми файлами

В репозитории откройте **Releases → Draft a new release**:

- Создайте тег `v0.9.1-gravity.3` на загруженной ветке с исходниками этого выпуска.
- Название: `Gravity 0.9.1 — quotes, fresh chat and background shells`.
- Описание: скопируйте содержимое
  [примечаний к выпуску](releases/v0.9.1-gravity.3.md).

Прикрепите ровно эти пять готовых файлов из локальной папки
`artifacts/v0.9.1-gravity.3/`:

| Файл | Для чего |
| --- | --- |
| `Gravity.apk` | Установка/обновление приложения на телефоне |
| `Gravity-Setup-windows-x64.zip` | Установка шлюза и трея на Windows |
| `Gravity-Setup-windows-x64.zip.sha256` | SHA-256 ZIP |
| `release-manifest.json` | Версии и состав установочного комплекта |
| `SHA256SUMS` | SHA-256 APK и ZIP |

Папку `bundle/` отдельно не прикрепляйте: она уже внутри ZIP. Автоматические
`Source code` архивы GitHub добавит сам. APK/ZIP не нужно добавлять в Git-коммит.

Сначала сохраните черновик и проверьте пять ассетов. После проверки нажмите
**Publish release**. Доступ к выпускам определяется доступом к репозиторию:
для второго ПК войдите в свой GitHub-аккаунт и скачайте готовые файлы из Releases.

## 4. Проверить ссылки после публикации

В README уже добавлены ссылки для нашего репозитория:

```text
https://github.com/mrSYMB/gravity/releases/latest
https://github.com/mrSYMB/gravity/releases/latest/download/Gravity.apk
https://github.com/mrSYMB/gravity/releases/latest/download/Gravity-Setup-windows-x64.zip
```

Прямые ссылки заработают после первого опубликованного выпуска. Для приватного
проекта скачивание требует доступа к
репозиторию; анонимный `irm raw.githubusercontent.com/... | iex` не является
нашим быстрым стартом. Основной путь — Releases и автономный ZIP без GitHub CLI.

## Следующие выпуски

Обновите версии/SHA-256 в `release.json`, соберите комплект через
`scripts/New-GravityRelease.ps1`, выполните `tests/Test-Installer.ps1` и проверьте
упаковку. Сделайте новый коммит, новый тег и новый Release с его пятью ассетами.
Подпись Android должна остаться прежней: см. [BUILD.md](BUILD.md).

Сохраняйте upstream-уведомления и статус проверки лицензий из [NOTICE.md](../NOTICE.md)
и [LICENSE-REVIEW.md](LICENSE-REVIEW.md). Весь Gravity не объявляется MIT.
Личные токены, логи, разговоры и signing key не публикуются даже в private repo.

Первичные инструкции GitHub: [создание репозитория](https://docs.github.com/en/repositories/creating-and-managing-repositories/quickstart-for-repositories),
[выпуски и доступ](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases).
