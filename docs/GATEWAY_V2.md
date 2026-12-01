# Gravity Gateway Protocol v2

Статус: черновик. v1 продолжает работать; v2 добавляется рядом и включается в приложении
флагом. Никаких «больших взрывов» и удаления v1 до миграции.

## Зачем

Сейчас приложение знает внутренние имена Antigravity (`SendUserCascadeMessage`,
`GetAllCascadeTrajectories`, …). Поэтому обновление Antigravity может потребовать обновления
APK. Цель v2 — убрать это знание из приложения:

- приложение говорит только с `/gateway/v2/*`;
- gateway владеет адаптером к language server и его версиями;
- обновление Antigravity чинится обновлением gateway на ПК, APK трогается редко;
- несовместимость видна как понятное состояние, а не «Couldn't connect».

## Принципы

1. **Приложение не знает RPC.** Никаких `/api/exa.language_server_pb...` из клиента.
2. **Контракт важнее реализации.** Модели v2 — про сессии, сообщения и события, не про
   protobuf-типы Antigravity.
3. **Только аддитивные изменения внутри major-версии.** Новые поля можно; переименования и
   удаления — только в новой major-версии с окном депрекации.
4. **Ошибка — это данные.** Стабильный `code`, человекочитаемый `message`, флаг `retryable`.
5. **TLS по умолчанию.** Plaintext WS остаётся для localhost/совместимости, но клиент
   предпочитает `https://`/`wss://`.
6. **Совместимость проверяется, а не предполагается.** Gateway сканирует методы LS и отдаёт
   `compat`; приложение показывает деградацию.

## Версионирование

- `protocol` — целое. Сейчас `1`; v2 будет `2`.
- `GET /gateway/doctor` уже отдаёт `protocol`, версию gateway, версию Antigravity, `compat`,
  проверки и список endpoints.
- `GET /gateway/v2/meta` будет отдавать то же плюс `min_app_protocol` и `features`.
- Правило: приложение сравнивает `protocol` и `min_app_protocol`; при несовпадении показывает
  «обновите Gravity на ПК» или «обновите приложение», а не общий реконнект.

## Аутентификация

- `Authorization: Bearer <device_token>` для всех `/gateway/*`, включая WS.
- Админ-токен — только для создания приглашения и управления устройствами.
- Токены и pairing-коды никогда не попадают в URL, логи и ответы doctor.
- WebSocket использует тот же заголовок; отдельный ticket не нужен.

## Ошибки

```json
{
  "error": {
    "code": "antigravity_unsupported",
    "message": "Antigravity 2.36.0 is not supported by this Gravity build.",
    "retryable": false,
    "details": { "missing": ["SearchConversations"] }
  }
}
```

Стабильные коды v2:

| code | HTTP | Значение |
|---|---|---|
| `auth_required` | 401 | нет или протух device token |
| `forbidden` | 403 | токен не даёт доступа к этому действию |
| `upstream_not_connected` | 503 | Antigravity не запущена/не найдена |
| `antigravity_unsupported` | 409 | LS найден, но core RPC отсутствуют |
| `rate_limited` | 429 | слишком много запросов |
| `not_found` | 404 | сессии/сообщения нет |
| `invalid_request` | 400 | плохое тело/параметры |
| `internal` | 500 | ошибка gateway |

## v2 surface (целевой)

### `GET /gateway/v2/meta`

```json
{
  "protocol": 2,
  "minAppProtocol": 2,
  "gateway": { "version": "1.4.0", "id": "gw_…", "name": "DESKTOP-…" },
  "antigravity": { "version": "2.35.2", "checked": true, "coreOk": true,
                   "unavailable": ["search"] },
  "features": { "sessions": true, "send": true, "approvals": true,
                "terminal": true, "search": false }
}
```

### `GET /gateway/v2/sessions`

Список сессий, уже сгруппированный по проектам. Приложение больше не склеивает
`/gateway/projects` и `GetAllCascadeTrajectories` само.

```json
{
  "revision": 246009544,
  "projects": [ { "id": "…", "name": "Games", "path": "…" } ],
  "sessions": [
    { "id": "…", "projectId": "…", "title": "…", "status": "idle|running|attention",
      "updatedAt": "…", "parentId": null, "archived": false }
  ]
}
```

### `GET /gateway/v2/sessions/{id}`

Снапшот сессии и транскрипта в моделях v2. Никаких `trajectorySummaries` и protobuf-полей.

### `POST /gateway/v2/sessions/{id}/messages`

```json
{
  "text": "…",
  "model": "gemini-…",
  "delivery": "steer|queue|auto",
  "attachments": [ { "name": "…", "mime": "…", "dataBase64": "…" } ],
  "clientMessageId": "…"
}
```

Ответ — `202` с `messageId`; дальнейшие изменения приходят событиями/стримом.

### `GET /gateway/v2/events` (WebSocket)

`hello`/`beat`/`changed` с `revision`; без данных списка. Клиент по `changed` делает
`GET /gateway/v2/sessions`.

### `GET /gateway/v2/sessions/{id}/stream` (WebSocket/SSE)

Снапшот + дельты сообщений, инструментов и approvals. Формат — v2-модели, не LS.

### `POST /gateway/v2/sessions/{id}/interactions/{interactionId}`

```json
{ "decision": "approve|deny", "optionId": "…" }
```

### `GET /gateway/v2/models`, `GET /gateway/v2/projects`, `GET /gateway/v2/doctor`

Модели и проекты — в стабильных v2-моделях; doctor — тот же отчёт, что `/gateway/doctor`,
но с `protocol: 2`.

## Совместимость

Gateway уже сканирует методы language server (`capabilities.go`) и отдаёт:

```json
{
  "version": "2.35.2",
  "checked": true,
  "coreOk": true,
  "unavailable": ["search", "export"],
  "missingRpcs": ["SearchConversations"]
}
```

Правила для приложения:

- `checked=false` — не скрывать ничего, показать «совместимость не проверена» только в doctor.
- `coreOk=false` — баннер «Antigravity X.Y пока не поддерживается; обновите Gravity на ПК»,
  отключить отправку и стрим, но оставить doctor и настройки.
- `unavailable` — скрыть соответствующие входы (поиск, экспорт, changes, revert…).
- Никогда не превращать это в «Couldn't connect».

## Транспорт

- Предпочитать `https://`/`wss://`; Tailscale Serve или встроенный TLS.
- Проверять именно WebSocket-handshake, а не только `/gateway/status`.
- Для `/gateway/v2/events` иметь polling-fallback: если WS не поднялся за N секунд,
  опрашивать `/gateway/v2/sessions` по `revision` и показывать «live-обновления недоступны»,
  не объявляя сервер офлайн.

## Миграция

1. Добавить `/gateway/v2/meta` и `/gateway/v2/doctor` (doctor уже есть в v1).
2. Добавить `/gateway/v2/sessions` и `/gateway/v2/sessions/{id}`.
3. Перевести приложение на v2 для Home и сессии.
4. Перевести отправку и approvals.
5. Удалить прямые `/api/exa.*` вызовы из `MgyApi`.
6. После окна депрекации удалить v1-эндпоинты, которые больше не нужны.

## Тесты

- Контрактные тесты v2 на Go: коды ошибок, версии, отсутствие секретов.
- Golden-фикстуры ответов LS для поддерживаемых версий Antigravity.
- E2E: pair → sessions → send → stream → approve → reconnect; HTTP и HTTPS.
- Doctor-тест: `protocol`, `gateway.version`, `compat`, никаких токенов/путей.

## Вне scope

- CLI/ACP-адаптер: в этом форке не нужен, desktop-сессии важнее.
- Публичный relay/cloud: только Tailscale/local-first.
- Мультипользовательский хостинг.
