# Inspecto · core-service

Основной сервис информационной системы Inspecto: аутентификация, объекты недвижимости, осмотры, чек-листы, дефекты, сравнение осмотров и статистика.

Архитектура, контракты API и стандарты — в репозитории [`platform`](https://github.com/inspecto-system/platform): контракт этого сервиса — `api/core.yaml`, правила качества — `docs/CODE_QUALITY.md`.

## Технологии

Java 21, Spring Boot 4.1, Spring Data JPA, Flyway, PostgreSQL 16, Gradle (wrapper в репозитории).

## Запуск локально

1. Поднять инфраструктуру из `platform`: `docker compose -f deploy/compose.dev.yaml --env-file deploy/.env up -d --wait`.
2. Задать пароли ролей базы (из `platform/deploy/.env`):

   ```bash
   export CORE_DB_APP_PASSWORD=...        # пароль core_app
   export CORE_DB_MIGRATOR_PASSWORD=...   # пароль core_migrator
   ```

3. Запустить: `./gradlew bootRun`. Проверка: `curl http://localhost:8081/health`.

## Предварительная смета ремонта

Контракт `api-v0.9.0` добавляет `POST /api/v1/defects/{defectId}/repair-estimate`. Сервис подбирает цены по городу из локального CSV, указанного в `CORE_REPAIR_PRICE_FILE`. В контейнере путь должен указывать на файл внутри контейнера. Его можно подключить отдельным локальным Compose-файлом:

```yaml
services:
  core:
    environment:
      CORE_REPAIR_PRICE_FILE: /config/repair-prices.csv
    volumes:
      - ./repair-prices.csv:/config/repair-prices.csv:ro
```

Путь к файлу на ПК отсчитывается от каталога основного compose-файла. Сервис читает CSV при запуске. Для обновления цен замени файл и перезапусти core. При пустой настройке API возвращает неполную смету с недостающими ценами.

Файл в UTF-8 использует запятые, точку в дробных числах и даты `ГГГГ-ММ-ДД`. Колонки `city,offer,code,unit,low,high,source,observed_on,valid_until` совпадают с локальным калькулятором в `platform`. Для сервера добавь следующие колонки:

| Колонка | Для каких позиций | Содержание |
|---|---|---|
| `package_capacity` | `filler`, `primer`, `paint`, `glue` | Масса упаковки смеси в кг или площадь покрытия упаковки на один слой в м² |
| `consumption` | `filler` | Расход смеси в кг/м² на 1 мм |
| `max_depth_mm` | `filler` | Максимальная глубина заполнения по выбранной технологии |
| `roll_width_mm`, `roll_length_mm` | `wallpaper` | Размеры рулона выбранного артикула |

Для остальных позиций дополнительные колонки оставляются пустыми. На город допустим один `offer` для работ, минимального заказа и выезда и один `offer` для материалов. Отсутствие платы за минимум или выезд указывают отдельной строкой с нулевой ценой. [Тестовый CSV](src/test/resources/estimate/prices.csv)

## Проверки качества

```bash
./gradlew spotlessApply   # форматирование (google-java-format)
./gradlew build           # Spotless, Checkstyle, PMD, SpotBugs, тесты (нужен Docker для Testcontainers), JaCoCo
```

Те же проверки выполняет CI (`.github/workflows/ci.yml` → общий workflow `platform/.github/workflows/java-gradle.yml`) плюс Gitleaks, Dependency Review и CodeQL. Отчёты: `build/reports/`.

## Структура

```text
config/            правила Checkstyle, PMD, SpotBugs
src/main/java      код сервиса (пакет dev.inspecto.core)
src/main/resources конфигурация и миграции Flyway (db/migration)
src/test/java      тесты; интеграционные — с настоящим PostgreSQL через Testcontainers
```
