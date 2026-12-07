# Проверка лицензий — 6 декабря 2026

| Компонент | Установленный факт | Решение для подготовки |
| --- | --- | --- |
| GHSaiMo/antigravity-mobile | MIT, исходное уведомление Copyright 2026 Antigravity Mobile Contributors | Собственный форк возможен с сохранением лицензии и copyright |
| anomalyco/opencode-android | 2 декабря 2026 добавлен MIT LICENSE (коммит `895c6dd`, Copyright (c) 2026 Anomaly); README объявляет MIT | Код Android-базы можно распространять по MIT с сохранением уведомления. Наш снимок `v0.8.15` (`a99673e4`) сделан 30 ноября, до появления LICENSE; для публичного релиза обновить снимок до лицензированного коммита или получить письменное подтверждение |
| Inter/OpenMono | OFL-файлы в исходниках и приложении | Уведомления сохранены |
| Иконка и брендовый арт | Launcher, adaptive, splash, welcome и project marks — оригинальный арт Gravity, передан владельцем 7 декабря 2026. В строке Working остаётся маленький Antigravity-ribbon (`feature/session/src/main/res/drawable/antigravity_mark.xml`) | MIT не покрывает товарные знаки и арт. Для публичного релиза заменить оставшийся ribbon; приватный релиз — с явной оговоркой |
| Названия Antigravity / OpenCode / Multigravity | Товарные знаки и названия проектов | Не использовать как название продукта и не заявлять официальную связь; допустимы описательные ссылки «based on / неофициальный клиент» |
| Antigravity desktop / language server | Проприетарный сервис Google; gateway только подключается локально | Перед публичным релизом проверить Terms of Service Antigravity; MIT шлюза не даёт прав на сам сервис |

Кодовая лицензия Android-базы больше не является блокером. Остаются брендинг,
маленький Antigravity-ribbon в строке Working и условия использования самого
Antigravity. Приватный релиз в `mrSYMB/gravity` допустим с сохранением
MIT-уведомлений; публичный — после замены ribbon и обновления снимка до
лицензированного коммита.

Проверенные первичные источники:
- https://github.com/GHSaiMo/antigravity-mobile/blob/main/LICENSE
- https://github.com/anomalyco/opencode-android/blob/dev/LICENSE
- https://github.com/anomalyco/opencode-android/commit/895c6ddd77afbf5b189229dc5b8e4ec9e16fdd77
- https://github.com/anomalyco/opencode-android/tree/v0.8.15
- https://api.github.com/repos/anomalyco/opencode-android/license?ref=v0.8.15

Не нужно писать авторам без отдельного поручения. На будущую публикацию сначала
зафиксировать найденную лицензию/разрешение; приватность сама по себе не заменяет
проверку прав. Релизные скрипты не выполняют upload/push и не меняют видимость.
