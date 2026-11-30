# Проверка лицензий — 30 ноября 2026

| Компонент | Установленный факт | Решение для подготовки |
| --- | --- | --- |
| GHSaiMo/antigravity-mobile | MIT, исходное уведомление Copyright 2026 Antigravity Mobile Contributors | Собственный форк возможен с сохранением лицензии и copyright |
| anomalyco/opencode-android v0.8.15 | В Git tree нет общего LICENSE; README лицензию не объявляет; GitHub license=null и /license?ref=v0.8.15 возвращает 404 | Не переносить MIT из anomalyco/opencode и не утверждать разрешение на распространение этой Android-базы |
| Inter/OpenMono | OFL-файлы в исходниках и приложении | Уведомления сохранены |
| Иконка на основе Antigravity | Существующее выбранное пользователем изображение, отдельное разрешение на artwork не установлено | Не считать переименование передачей прав на чужую символику |

Форк публичного репозитория на GitHub разрешён функциональностью сервиса, но он
остаётся публичным. Это не универсальное разрешение на распространение APK и
модификаций вне этих условий. Для приватного репозитория — отдельный import, после
уточнения условий Android-части. Подготовка сейчас только локальная, без публикации.

Проверенные первичные источники:
- https://github.com/GHSaiMo/antigravity-mobile/blob/main/LICENSE
- https://github.com/anomalyco/opencode-android/tree/v0.8.15
- https://api.github.com/repos/anomalyco/opencode-android/license?ref=v0.8.15
- https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository
- https://docs.github.com/en/pull-requests/reference/forks
- https://docs.github.com/en/site-policy/github-terms/github-terms-of-service

Не нужно писать авторам без отдельного поручения. На будущую публикацию сначала
зафиксировать найденную лицензию/разрешение; приватность сама по себе не заменяет
проверку прав. Релизные скрипты не выполняют upload/push и не меняют видимость.
