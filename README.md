# Учёт материалов и списаний

## Задача

Сервис хранит материалы и их остатки на складе. Пользователи создают заявки на списание, согласующие утверждают и закрывают их. Каждая смена статуса сохраняет событие для фоновой публикации.

## Архитектура

- `web`: REST-контроллеры, валидация, DTO, мапперы и ошибки `application/problem+json`.
- `service`, `domain`: транзакции, учёт остатков, правила переходов и идемпотентность.
- `repository`: Spring Data JPA; схема создаётся Flyway, Hibernate её проверяет.
- `security`: вход по логину и паролю, JWT, роли; `outbox`: накопление и публикация событий.

| Таблица | Назначение |
|---|---|
| `app_users` | Пользователи, BCrypt-хэши, признак активности |
| `app_user_roles` | Роли пользователей; FK на `app_users` |
| `materials` | Материалы, остатки и текущая цена |
| `write_offs` | Заявки; FK на материал, снимок цены, статус, ключ идемпотентности |
| `outbox_events` | События заявок и состояние их публикации |

```text
NEW ── approve: вычесть количество из остатка ──► APPROVED ── complete: остаток не меняется ──► DONE
```

## Запуск

```bash
docker compose up --build
```

Приложение: `http://localhost:8080`. Compose включает профиль `demo`: demo-секрет JWT и seed-данные. Порты Compose доступны только на локальном интерфейсе. Для собственного окружения запускайте приложение без профиля `demo` и обязательно задайте `JWT_SECRET` (Base64 от не менее 32 байт) — без него приложение не стартует; seed-пользователи не создаются. При запуске без Compose используйте Java 21, Maven и PostgreSQL; настройки подключения: `DB_URL`, `DB_USER`, `DB_PASSWORD`. Значения по умолчанию и пользователи ниже предназначены **только для локального демо**.

| Логин | Пароль | Роль |
|---|---|---|
| `admin` | `password` | `ADMIN` |
| `approver` | `password` | `APPROVER` |
| `requester` | `password` | `REQUESTER` |

Примеры для Bash с `curl` и `jq`, на чистой базе. Команды для `curl` в Windows PowerShell используйте с `curl.exe` и синтаксисом PowerShell.

```bash
BASE=http://localhost:8080
login() {
  curl -fsS -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"password\"}" | jq -er .accessToken
}
ADMIN_TOKEN=$(login admin)
APPROVER_TOKEN=$(login approver)
REQUESTER_TOKEN=$(login requester)

# Создание материала: 201, Location в заголовке ответа.
MATERIAL_ID=$(curl -fsS -X POST "$BASE/api/v1/materials" -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"code":"MAT-DEMO","name":"Медь","unit":"кг","balance":10,"unitPrice":120.50}' | jq -er .id)

create_write_off() {
  curl -sS -X POST "$BASE/api/v1/write-offs" -H "Authorization: Bearer $REQUESTER_TOKEN" \
    -H 'Content-Type: application/json' -H "Idempotency-Key: $1" \
    -d "{\"materialId\":$MATERIAL_ID,\"quantity\":$2}" "${@:3}"
}
WRITE_OFF_ID=$(create_write_off demo-writeoff-01 2 | jq -er .id)  # 201
create_write_off demo-writeoff-01 2.0000 -i  # 200, Idempotent-Replay: true

curl -i -X POST "$BASE/api/v1/write-offs/$WRITE_OFF_ID/approve" -H "Authorization: Bearer $APPROVER_TOKEN"
curl -i -X POST "$BASE/api/v1/write-offs/$WRITE_OFF_ID/complete" -H "Authorization: Bearer $APPROVER_TOKEN"
curl -sS "$BASE/api/v1/write-offs?status=DONE&page=0&size=20" -H "Authorization: Bearer $REQUESTER_TOKEN"
curl -sS "$BASE/api/v1/materials?page=0&size=20" -H "Authorization: Bearer $ADMIN_TOKEN"

# На складе осталось 8 кг: подтверждение заявки на 100 кг вернёт 409 INSUFFICIENT_BALANCE.
TOO_LARGE_ID=$(create_write_off demo-writeoff-02 100 | jq -er .id)
curl -i -X POST "$BASE/api/v1/write-offs/$TOO_LARGE_ID/approve" -H "Authorization: Bearer $APPROVER_TOKEN"

curl -fsS "$BASE/actuator/prometheus"
```

## Тесты

```bash
mvn test     # unit-тесты
mvn verify   # включая интеграционные тесты; нужен запущенный Docker
```