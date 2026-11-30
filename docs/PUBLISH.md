# Будущая публикация

Сейчас GitHub-аккаунт/репозиторий не выбран. Никакого push или upload не выполнено.
Порядок на будущее, когда пользователь даст адрес и разрешит публикацию:

1. Уточнить лицензию Android-базы и условия использования icon artwork.
2. Создать отдельный приватный репозиторий Gravity. Публичные GitHub-forks приватными
   не бывают; upstream-происхождение сохранено в upstreams.json.
3. Проверить source diff, tests/Test-Installer.ps1 и содержимое assets/пакета.
4. Загрузить исходники; assets/ и artifacts/ остаются вне Git.
5. В Releases прикрепить Gravity.apk, Gravity-Setup-windows-x64.zip,
   Gravity-Setup-windows-x64.zip.sha256, release-manifest.json и SHA256SUMS.
6. Оставить релиз приватным как сам репозиторий, без публичных зеркал/relay.

Нельзя выкладывать .env, admin_token, auth_store.json, e2ee_identity.json,
пользовательские логи, разговоры и APK signing keystore. Весь рабочий Desktop-каталог
заливать нельзя: он содержит отладочные материалы и старые копии; используйте
только подготовленный Git-репозиторий Gravity.

Для будущей установки после gh auth login возможна одна команда PowerShell:

```powershell
$repo='OWNER/gravity'; $dest=Join-Path $env:TEMP ('Gravity-'+[guid]::NewGuid().ToString('N')); gh repo clone $repo $dest; if($LASTEXITCODE -ne 0){throw 'Clone failed'}; powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $dest 'install.ps1') -Repository $repo
```

Заменить OWNER/gravity только после выбора настоящего адреса. Более удобный вариант:
клонировать репозиторий и вызвать install.ps1 -Repository OWNER/gravity — этот путь
также сверяет SHA-256 всего скачанного архива до распаковки. Обычный анонимный
irm raw.githubusercontent.com/... | iex для private repository не работает;
GitHub token не вставляется ни в команду, ни в URL. Автономный ZIP работает без gh.
