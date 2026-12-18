# Vehicle Information System

Информационная система для управления объектами класса `Vehicle` (транспортные средства).
Реализована как Spring Boot приложение с разделением на слои, ORM Hibernate, Infinispan и базой данных PostgreSQL.
Сборка — Maven, пакет — WAR, сервер приложений — WildFly 23 (Java 17).
Приложение также запускается локально на встроенном Tomcat.

## Содержание

- [Предметная область](#предметная-область)
- [Пользователи и роли](#пользователи-и-роли)
- [Стек](#стек)
- [Структура проекта](#структура-проекта)
- [Сборка и тесты](#сборка-и-тесты)
- [Локальный запуск](#локальный-запуск)
- [База данных](#база-данных)
- [Развёртывание на Helios](#развёртывание-на-helios)
- [Веб-интерфейс](#веб-интерфейс)
- [Импорт объектов](#импорт-объектов)
- [История импорта](#история-импорта)
- [Изоляция транзакций](#изоляция-транзакций)
- [ЛР3: отчет и демонстрация](#лр3-отчет-и-демонстрация)
- [Нагрузочное тестирование Apache JMeter](#нагрузочное-тестирование-apache-jmeter)
- [REST API](#rest-api)
- [Специальные операции](#специальные-операции)
- [Соответствие требованиям ЛР3](#соответствие-требованиям-лр3)
- [Соответствие требованиям ЛР2](#соответствие-требованиям-лр2)
- [Особенности реализации](#особенности-реализации)

## Предметная область

### Vehicle

| Поле | Тип | Ограничения |
| --- | --- | --- |
| `id` | `Long` | генерируется БД, уникальное, `> 0` |
| `name` | `String` | не `null`, не пустая строка |
| `coordinates` | `Coordinates` | не `null`, связь многие-к-одному |
| `creationDate` | `ZonedDateTime` | заполняется автоматически, не `null`, не изменяется |
| `type` | `VehicleType` | может быть `null` |
| `enginePower` | `double` | `> 0` |
| `numberOfWheels` | `Long` | может быть `null`, иначе `> 0` |
| `capacity` | `Long` | не `null`, `> 0` |
| `distanceTravelled` | `float` | `> 0` |
| `fuelConsumption` | `double` | `> 0` |
| `fuelType` | `FuelType` | может быть `null` |

`VehicleType`: `DRONE`, `BOAT`, `SHIP`, `BICYCLE`.

`FuelType`: `GASOLINE`, `KEROSENE`, `ELECTRICITY`, `NUCLEAR`, `ANTIMATTER`.

Порядок объявления значений `FuelType` используется в специальной операции сравнения:
`GASOLINE < KEROSENE < ELECTRICITY < NUCLEAR < ANTIMATTER`.

### Coordinates

| Поле | Тип | Ограничения |
| --- | --- | --- |
| `id` | `Long` | генерируется БД, уникальное, `> 0` |
| `x` | `Double` | не `null`, `<= 862` |
| `y` | `int` | `> -860` |

Один объект `Coordinates` может быть связан с несколькими `Vehicle`.
При удалении `Coordinates` связанные транспортные средства переназначаются на другой объект.

### Новые ограничения уникальности (ЛР2)

| Ограничение | Правило | Где проверяется |
| --- | --- | --- |
| `U1: Vehicle.name` | название транспортного средства уникально без учёта регистра и пробелов по краям | `VehicleService` при создании/обновлении, `VehicleImportTxService` при импорте |
| `U2: Coordinates(x, y)` | пара координат `(x, y)` уникальна; при создании `Vehicle` с уже существующей парой используется существующий `Coordinates` | `VehicleService.resolveCoordinates`, `CoordinatesService.create`, `VehicleImportTxService` |

Для `U1` при нарушении возвращается `409 Conflict` с ошибкой в поле `name`.
Для `U2` прямой `POST /api/coordinates` с существующей парой возвращает `409`,
а создание/редактирование `Vehicle` переиспользует существующий `Coordinates`.

Так как проверки `U1`/`U2` устроены по схеме «прочитали — проверили — записали»,
транзакции изменения выполняются на уровне изоляции `SERIALIZABLE`
(обоснование — в разделе [Изоляция транзакций](#изоляция-транзакций)).

## Пользователи и роли

В системе есть два типа пользователей:

| Роль | Возможности |
| --- | --- |
| `USER` | создание/редактирование/удаление объектов, импорт, просмотр **только своих** операций импорта |
| `ADMIN` | те же операции + просмотр **всех** операций импорта |

Аутентификация — сессионная (`JSESSIONID`), пароли хранятся в виде BCrypt-хешей.
При первом запуске создаются тестовые пользователи (управляется параметром
`app.users.seed-enabled`, переменная окружения `APP_USERS_SEED_ENABLED`):

| Логин | Пароль | Роль |
| --- | --- | --- |
| `admin` | `admin` | `ADMIN` |
| `admin2` | `admin2` | `ADMIN` (второй администратор для JMeter) |
| `user` | `user` | `USER` |
| `user2` | `user2` | `USER` |

Неавторизованные запросы к `/api/**` получают `401`.

## Стек

- Java 17
- Spring Boot 2.7.18: Spring MVC, Spring Validation, встроенный Tomcat
- Spring ORM, Spring TX, `JpaTransactionManager`
- Hibernate ORM 5.3 (JPA 2.2), Infinispan для L2-кэша
- Apache Commons DBCP2 для пула JDBC-соединений
- SeaweedFS (S3 API) для хранения файлов импорта; в приложении используется MinIO Java SDK 8.5.17
- PostgreSQL (драйвер 42.6.2)
- MapStruct 1.5.5 (`WebMapper`: сущности ↔ DTO; `VehicleMapper`: копирование и снимки сущности)
- Bean Validation 2.0 (Hibernate Validator из `spring-boot-starter-validation`)
- `spring-security-crypto` (BCrypt для паролей)
- Jackson (из Spring Boot BOM, включая JSR-310)
- JUnit 5, Mockito, Spring Test
- Maven WAR Plugin, Spring Boot Maven Plugin
- WildFly 23.0.2.Final
- Apache JMeter 5.6+ (нагрузочный сценарий)
- Клиентская часть: HTML + CSS + vanilla JavaScript (без сборщика)

## Структура проекта

```
src/
  main/
    java/ru/itmo/vehicle/
      VehicleApplication.java   точка входа Spring Boot и SpringBootServletInitializer
      config/        AppConfig (JPA/Hibernate, DBCP2, транзакции, Validator, BCrypt),
                     WebConfig (интерсептор авторизации), DataInitializer (сидирование),
                     CacheStatisticsLogger (AOP-логирование L2-статистики)
      domain/        JPA-сущности Vehicle, Coordinates, AppUser, ImportOperation,
                     StorageCleanupTask, enum-типы, конвертер даты, UserPrincipal
      exception/     ValidationException, ConflictException, UnauthorizedException,
                     ImportFailedException, ResourceNotFoundException, ApiExceptionHandler
      repo/          репозитории (JPQL через EntityManager), в том числе StorageCleanupTaskRepository
      service/       бизнес-логика, аутентификация, валидация, шина событий
      service/importing/  CSV-парсер, транзакционный импорт, история импорта,
                          ImportFileStorage (S3 с retry), StorageCleanupTaskService
                          (короткие транзакции над заданиями очистки),
                          StorageCleanupService (планировщик фоновой очистки), компенсация
      web/           REST-контроллеры, DTO, MapStruct-маппер WebMapper, AuthInterceptor
      mapper/        VehicleMapper: копирование изменяемых полей сущности и снимки для событий
    resources/
      application.properties     параметры приложения, БД, пула, S3, очистки, кэша и multipart
      META-INF/persistence.xml   конфигурация JPA/Hibernate
      infinispan.xml             конфигурация L2-кэша Infinispan
      schema-postgres.sql        DDL для PostgreSQL
      static/                    index.html, js/app.js, css/style.css, import-sample.csv
    webapp/
      WEB-INF/web.xml                    welcome-file
      WEB-INF/jboss-deployment-structure.xml   отключение JPA-подсистемы WildFly
  test/
    java/ru/itmo/vehicle/VehicleServiceTest.java          CRUD, версии, уникальность
    java/ru/itmo/vehicle/CsvVehicleParserTest.java         разбор CSV
    java/ru/itmo/vehicle/VehicleImportTxServiceTest.java   атомарность и валидация импорта
    java/ru/itmo/vehicle/ImportServiceTest.java            откат импорта, история и планирование очистки
    java/ru/itmo/vehicle/ImportHistoryServiceTest.java     фильтрация истории по ролям
    java/ru/itmo/vehicle/WebMapperTest.java                число добавленных только у SUCCESS
    java/ru/itmo/vehicle/ApiExceptionHandlerTest.java      коды 401 для JSON и SSE
    java/ru/itmo/vehicle/repo/StorageCleanupTaskRepositoryTest.java   захват задач через SKIP LOCKED
    java/ru/itmo/vehicle/service/importing/ImportFileStorageTest.java  retry удаления из S3
    java/ru/itmo/vehicle/service/importing/StorageCleanupServiceTest.java  фоновая очистка и статусы задач
jmeter/
  vehicle-is-load-test.jmx    сценарий JMeter
  data/admins.csv             две учётные записи администраторов
  data/users.csv              пользователь и администратор
defense/
  README.md                   сценарии защиты и ограничения Saga
  *.ps1                       автоматические проверки отказов S3/БД, RuntimeException, импортов и JMeter
pom.xml
```

## Сборка и тесты

Требуется JDK 17 и Maven 3.8+.

```powershell
mvn -o clean package
```

Результат сборки: `target/vehicle-is.war` (исполняемый WAR, собранный Spring Boot Maven Plugin).

Только тесты (офлайн, если зависимости уже в локальном Maven-кэше):

```powershell
mvn -o test
```

Всего выполняется **50 тестов**. Они покрывают валидацию, создание/обновление/удаление,
специальные операции, добавление колёс и ограничения `Coordinates`, новые ограничения
уникальности, оптимистическую блокировку, разбор CSV, атомарность импорта, запись
неудачного импорта в историю, фильтрацию истории по ролям, правило отображения
`addedCount`, обработку неавторизованных запросов (`401` JSON и пустой `401` для SSE),
а также повторные попытки удаления из S3, прерывание ожидания, фоновую очистку
`storage_cleanup_task`, переходы статусов `PENDING`/`PROCESSING`/`COMPLETED`/`FAILED`
и атомарный захват задач через `SELECT ... FOR UPDATE SKIP LOCKED`.

## Локальный запуск

Полный локальный запуск состоит из трёх частей: PostgreSQL, S3-совместимое хранилище
SeaweedFS и само приложение Spring Boot. Приложение можно запустить без WildFly на
встроенном Tomcat. На Windows удобно выполнять команды в PowerShell 5.1/7.

### 1. Требования

- JDK 17 (`java -version`);
- Maven 3.8+ (`mvn -version`);
- PostgreSQL (локальный сервер или доступная база `studs` на `pg`);
- `weed.exe` — SeaweedFS для Windows AMD64 (в проекте/рядом с ним уже может лежать
  `C:\Users\NLSHAKAL\Documents\ITMO\ис\weed.exe`);
- `psql` из состава PostgreSQL — для применения схемы.

### 2. Запуск SeaweedFS

В отдельном окне PowerShell из корня проекта (или укажите свой путь к `weed.exe`):

```powershell
$env:AWS_ACCESS_KEY_ID = 'vehicleadmin'
$env:AWS_SECRET_ACCESS_KEY = 'lab-secret-change-me'
$env:S3_BUCKET = 'vehicle-imports'

& 'C:\Users\NLSHAKAL\Documents\ITMO\ис\weed.exe' mini `
  -dir='C:\Users\NLSHAKAL\Documents\ITMO\ис\seaweed-data' `
  '-ip=127.0.0.1' '-ip.bind=127.0.0.1'
```

Проверьте, что S3 и filer отвечают (ожидаются HTTP-коды, отличные от `000`):

```powershell
curl.exe -s -o NUL -w "s3=%{http_code}`n" http://127.0.0.1:8333/
curl.exe -s -o NUL -w "filer=%{http_code}`n" http://127.0.0.1:8888/
```

Окно с `weed.exe` оставьте открытым до конца работы. Остановка — `Ctrl+C`.

> В PowerShell 5.1 аргументы с точками (`-ip=127.0.0.1`, `-ip.bind=...`) нужно
> заключать в кавычки, иначе PowerShell разбивает их на несколько аргументов.

### 3. Подготовка PostgreSQL и схемы

Если используется локальный PostgreSQL (порт `5432`), создайте базу `studs` и примените
схему. Пароль подставьте свой:

```powershell
$env:DB_USER = 'postgres'
$env:DB_PASSWORD = 'ваш_пароль'
$env:PGPASSWORD = $env:DB_PASSWORD

createdb -h 127.0.0.1 -U $env:DB_USER studs
psql -h 127.0.0.1 -U $env:DB_USER -d studs -f .\src\main\resources\schema-postgres.sql
```

Если база `studs` уже есть, `createdb` можно пропустить и выполнить только `psql`.
Скрипт идемпотентен: он создаёт таблицы, индексы и ограничения, в том числе
`storage_cleanup_task`, а также обновляет CHECK-ограничение статусов для уже
существующей таблицы. При использовании удалённой базы на Helios применяйте схему
там, откуда доступен хост `pg` (обычно из SSH-сессии Helios).

### 4. Переменные окружения и запуск приложения

В окне PowerShell, где будет запущен Spring Boot, задайте подключение к БД и S3.
Для локального PostgreSQL переопределите URL базы через `APP_DATABASE_URL`
(в `application.properties` по умолчанию указан `jdbc:postgresql://pg:5432/studs`):

```powershell
cd C:\Users\NLSHAKAL\Documents\ITMO\ис\workspace

$env:APP_DATABASE_URL = 'jdbc:postgresql://127.0.0.1:5432/studs'
$env:DB_USER = 'postgres'
$env:DB_PASSWORD = 'ваш_пароль'

$env:MINIO_ENDPOINT = 'http://127.0.0.1:8333'
$env:MINIO_ACCESS_KEY = 'vehicleadmin'
$env:MINIO_SECRET_KEY = 'lab-secret-change-me'
$env:MINIO_BUCKET = 'vehicle-imports'

$env:APP_IMPORT_FAIL_AFTER_STORAGE = 'false'

mvn -o spring-boot:run
```

При первом запуске `DataInitializer` создаст пользователей `admin/admin`,
`admin2/admin2`, `user/user`, `user2/user2`. Hibernate дополнительно применит
`hbm2ddl.auto=update`, но схему и CHECK-ограничения всё равно нужно брать из
`schema-postgres.sql`.

Если БД находится на Helios и доступна по имени `pg`, строку `APP_DATABASE_URL`
можно не задавать, а `DB_USER`/`DB_PASSWORD` взять от своей учётной записи Helios:

```powershell
Remove-Item Env:APP_DATABASE_URL -ErrorAction SilentlyContinue
$env:DB_USER = 's434931'
$env:DB_PASSWORD = 'пароль_из_pgpass'
```

Вместо `mvn -o spring-boot:run` можно собрать WAR и запустить его как исполняемый:

```powershell
mvn -o clean package
java -jar target\vehicle-is.war
```

### 5. Проверка

1. Откройте `http://localhost:8080/` и войдите как `admin/admin`.
2. Проверьте импорт: `#/import` → выберите `src/main/resources/static/import-sample.csv`
   → должен появиться результат `SUCCESS`, а в `#/history` — ссылка на скачивание файла.
3. Для API-проверки:

```powershell
$base = 'http://localhost:8080'
'{ "username": "admin", "password": "admin" }' | Set-Content login.json -Encoding ascii
curl.exe -s -c cookies.txt -H 'Content-Type: application/json' --data-binary '@login.json' "$base/api/auth/login"
curl.exe -s -b cookies.txt "$base/api/imports?page=1&size=5"
```

### 6. Остановка

- приложение — `Ctrl+C` в окне с `mvn spring-boot:run` или `java -jar`;
- SeaweedFS — `Ctrl+C` в окне с `weed.exe`;
- локальный PostgreSQL можно оставить запущенным как служба Windows.

Для запуска на Helios через WildFly и SSH-туннели используйте раздел
[Развёртывание на Helios](#развёртывание-на-helios) и `defense/README.md`.


## База данных

Параметры подключения задаются в `src/main/resources/application.properties`:

```
app.database.url=jdbc:postgresql://pg:5432/studs
app.database.user=${DB_USER:${user.name}}
app.database.password=${DB_PASSWORD:}
app.database.ddl-generation=create-or-extend-tables
```

`AppConfig` читает эти значения, создаёт DBCP2 `BasicDataSource` и передаёт его Hibernate
из `persistence.xml`. Если `DB_USER` не задан, используется имя текущего пользователя ОС,
`DB_PASSWORD` по умолчанию пустой.

Схема создаётся скриптом `src/main/resources/schema-postgres.sql`:

```bash
psql -h pg -U "$DB_USER" -d studs -f src/main/resources/schema-postgres.sql
```

Скрипт создаёт таблицы `coordinates`, `vehicle`, `app_user`, `import_operation`,
`storage_cleanup_task`, индексы, CHECK-ограничения и колонку `vehicle.version`
для оптимистической блокировки. Скрипт идемпотентен (`CREATE TABLE IF NOT EXISTS`,
`CREATE INDEX IF NOT EXISTS`, `ALTER TABLE ... ADD COLUMN IF NOT EXISTS`) и
обновляет CHECK-ограничение `chk_storage_cleanup_status`, добавляя статус
`PROCESSING` для уже существующих баз.

Важно: новые ограничения уникальности `U1` (`Vehicle.name`) и `U2`
(`Coordinates(x, y)`) в БД **не создаются**. В схеме нет `UNIQUE`-индексов
по этим полям — они проверяются только в бизнес-логике приложения, как требует
задание ЛР2. `UNIQUE` есть только у `app_user.username`, что относится к учётным
записям, а не к предметной области.

Перед первым запуском примените `schema-postgres.sql`. Скрипт уже создаёт колонку
`import_operation.storage_key`; для ранее созданной БД её добавит Hibernate
`hbm2ddl.auto=update`.

## Развёртывание на Helios

### 1. Сборка

```bash
mvn clean package
```

### 2. Копирование WAR на сервер

```bash
scp -P 2222 target/vehicle-is.war \
  s434931@helios.cs.ifmo.ru:~/vehicle-runtime/wildfly-23.0.2.Final/standalone/deployments/
```

### 3. Запуск WildFly

Подключиться к серверу:

```bash
ssh -p 2222 s434931@helios.cs.ifmo.ru
```

Выполнить:

```bash
cd ~/vehicle-runtime/wildfly-23.0.2.Final

export JAVA_HOME=/usr/local/openjdk17

export DB_USER=s434931
export DB_PASSWORD="$(awk -F: '$4=="s434931" {print $5; exit}' ~/.pgpass)"

export _JAVA_OPTIONS="-Xms64m -Xmx512m -XX:MaxMetaspaceSize=512m"

rm -rf standalone/tmp/vfs/deployment*
bin/standalone.sh -c standalone-test.xml
```

`JAVA_HOME` обязателен: без него WildFly может взять неподходящую версию Java.
`_JAVA_OPTIONS` ограничивает память процесса, иначе контейнер может быть остановлен
из-за превышения лимита.

После повторных развёртываний WildFly может накопить старые архивы в
`standalone/data/content`; пользовательская квота может закончиться при свободном
месте на файловой системе. Перед очисткой остановите сервер, сверяйте SHA-1
каталога с текущим WAR и сохраняйте все хэши, на которые ссылаются активные
развёртывания. Не удаляйте каталог `content` целиком.

Конфигурация `standalone-test.xml` уже задаёт фиксированные порты:

- HTTP: `25500`
- HTTPS: `25501`
- Management: `25502`

Если эти порты свободны, параметр `-Djboss.socket.binding.port-offset` использовать
не нужно. Если порт `25500` на Helios занят другим пользователем, запустите
WildFly со смещением, например:

```bash
bin/standalone.sh -c standalone-test.xml -Djboss.socket.binding.port-offset=1000
```

Тогда HTTP будет на `26500`, HTTPS на `26501`, Management на `26502`; SSH-туннель
нужно поднять как `-L 26500:127.0.0.1:26500`, а сценариям передавать
`-Base http://localhost:26500/vehicle-is` (включая `defense\run-demo.ps1`).

### 4. SSH-туннель

На локальной машине:

```bash
ssh -p 2222 -L 25500:127.0.0.1:25500 s434931@helios.cs.ifmo.ru
```

После этого приложение доступно по адресу:

```
http://localhost:25500/vehicle-is/
```

Spring Boot отдаёт `index.html` из `classpath:/static` как welcome-страницу,
поэтому корневой URL сразу открывает интерфейс. REST API доступен по
`http://localhost:25500/vehicle-is/api`.

### Остановка

В консоли WildFly — `Ctrl+C`. Перед повторным запуском убедиться, что порт `25500`
не занят предыдущим процессом.

## Веб-интерфейс

Одностраничное приложение на hash-маршрутах:

- `#/` — список транспортных средств;
- `#/view/:id` — подробная информация об объекте;
- `#/new` — открывает диалог создания объекта;
- `#/import` — загрузка CSV-файла и массовый импорт;
- `#/history` — история операций импорта;
- `#/special` — специальные операции.

Возможности:

- вход в систему по логину и паролю, отображение текущего пользователя и роли;
- постраничный вывод (5, 8, 10, 20 или 50 строк);
- сортировка по клику на заголовок любой колонки (повторный клик меняет направление);
- фильтрация по выбранной колонке с частичным совпадением подстроки;
- создание и редактирование в модальном диалоге;
- клиентская и серверная валидация с подсветкой конкретных полей;
- выбор существующего `Coordinates` или создание нового вместе с `Vehicle`;
- просмотр связанного объекта `Coordinates` на странице деталей;
- удаление с подтверждением (с передачей версии для защиты от конкурентного удаления);
- автоматическое обновление списка и страницы деталей при изменениях,
  сделанных другим клиентом (Server-Sent Events);
- индикатор состояния SSE-соединения в шапке;
- удаление `Coordinates` с переназначением связанных `Vehicle`;
- загрузка CSV-файла через браузер и отображение результата импорта;
- таблица истории импорта: id операции, статус, пользователь, число добавленных
  объектов (только для успешных операций), файл, время, текст ошибки.
  Обычный пользователь видит только свои операции, администратор — все.

Базовый адрес API вычисляется в `app.js` из пути загруженного скрипта, поэтому
интерфейс работает и в корне домена, и с контекстным путём `/vehicle-is`.

## Импорт объектов

### Формат файла

Файл должен быть в формате **CSV, UTF-8**, первая строка — заголовок. Разделитель — `;` или `,` (определяется автоматически по заголовку).
Поддерживаются кавычки и экранирование кавычек удвоением (`""`).

Вложенный объект `Coordinates` задаётся **в той же строке**, что и основной
`Vehicle`, колонками `coordinates.x` и `coordinates.y`. Идентификатор
`Coordinates` в файле не задаётся: если пара `(x, y)` уже есть, она
переиспользуется; иначе создаётся новый `Coordinates` в той же транзакции.

| Колонка | Обязательна | Ограничение |
| --- | --- | --- |
| `name` | да | не пустая, уникальна без учёта регистра (`U1`) |
| `coordinates.x` | да | число `<= 862` |
| `coordinates.y` | да | целое `> -860` |
| `type` | нет | `DRONE`, `BOAT`, `SHIP`, `BICYCLE` |
| `enginePower` | да | число `> 0` |
| `numberOfWheels` | нет | целое `> 0` |
| `capacity` | да | целое `> 0` |
| `distanceTravelled` | да | число `> 0` |
| `fuelConsumption` | да | число `> 0` |
| `fuelType` | нет | `GASOLINE`, `KEROSENE`, `ELECTRICITY`, `NUCLEAR`, `ANTIMATTER` |

Пример (`src/main/resources/static/import-sample.csv`):

```csv
name;coordinates.x;coordinates.y;type;enginePower;numberOfWheels;capacity;distanceTravelled;fuelConsumption;fuelType
Импорт-Квадрокоптер;12.5;7;DRONE;15.5;4;2;120.0;3.5;ELECTRICITY
Импорт-Катер;40.0;12;BOAT;220;;8;5400.5;18.2;GASOLINE
Импорт-Велосипед;86.25;-15;BICYCLE;0.5;2;1;350.0;0.1;
```

Пустые необязательные значения означают `null`. Пустые строки пропускаются.
Максимальный размер файла — 5 МБ.

### Транзакционность и валидация

Импорт выполняется в **одной транзакции** уровня `SERIALIZABLE`:

1. файл полностью разбирается и все строки валидируются;
2. проверяются ограничения предметной области и уникальность `U1`/`U2`;
3. проверяются дубликаты названий внутри самого файла;
4. только после успешной проверки всех строк объекты сохраняются и выполняется `flush`;
5. любая ошибка (валидация, уникальность, ошибка БД) приводит к откату —
   **ни один объект не создаётся**.

Ошибки возвращаются с привязкой к строке и полю, например:

```json
{
  "operationId": 42,
  "status": "FAILED",
  "totalRows": 3,
  "errors": {
    "row 3.enginePower": "Значение поля enginePower должно быть больше 0",
    "general": "Импорт не выполнен: ни один объект не был добавлен"
  }
}
```

Запись об операции создаётся в **отдельной транзакции** до начала импорта,
поэтому при откате она сохраняется в истории со статусом `FAILED`. Для успешной
операции статус `SUCCESS` и число добавленных объектов фиксируются в той же
транзакции, что и сами объекты.

### API импорта

| Метод | Путь | Описание |
| --- | --- | --- |
| `POST` | `/imports` | загрузить CSV (`multipart/form-data`, поле `file`), ответ `201` |
| `GET` | `/imports?page=1&size=20` | история импорта (своя для `USER`, все для `ADMIN`) |
| `GET` | `/imports/{id}/file` | скачать исходный файл успешной операции (владелец или `ADMIN`) |

Ответ успешного импорта:

```json
{
  "operationId": 42,
  "status": "SUCCESS",
  "addedCount": 3,
  "totalRows": 3
}
```

## История импорта

Хранится в таблице `import_operation`. В интерфейсе `#/history` отображаются:

- `id` операции;
- статус (`RUNNING`, `SUCCESS`, `FAILED`);
- пользователь, запустивший операцию;
- число добавленных объектов — **только для `SUCCESS`** (для остальных `null`);
- имя файла, время начала/завершения и текст ошибки (дополнительно).

`GET /api/imports` для обычного пользователя автоматически фильтрует операции
по `user_id` текущего пользователя; администратор получает все операции.
Фильтрация выполняется на сервере, а не только в интерфейсе.

## Пул соединений, L2-кэш и S3-файлы (ЛР3)

### DBCP2

`AppConfig.dataSource` создаёт Apache Commons DBCP2 `BasicDataSource`. Значения
задаются переменными окружения или `application.properties`:

| Параметр | Значение по умолчанию | Назначение |
| --- | ---: | --- |
| `DB_POOL_INITIAL_SIZE` | 2 | соединения, открытые при старте пула |
| `DB_POOL_MAX_TOTAL` | 10 | максимум одновременных соединений |
| `DB_POOL_MIN_IDLE` | 2 | минимум простаивающих соединений |
| `DB_POOL_MAX_IDLE` | 5 | максимум простаивающих соединений |
| `DB_POOL_MAX_WAIT_MILLIS` | 10000 | ожидание свободного соединения перед ошибкой |
| `testOnBorrow` | `true` (задано в коде) | проверка соединения при выдаче из пула через `SELECT 1` |

### Infinispan L2 JPA Cache

В `pom.xml` зафиксированы `hibernate-core` 5.3.20.Final и
`infinispan-hibernate-cache-v53` 13.0.20.Final. WildFly 23.0.2 содержит
собственный серверный модуль Infinispan 11.0.9.Final; не путайте его с кэшем
приложения — версия L2-провайдера определяется зависимостью Maven и попадает
в WAR.
Сущности `Vehicle`, `Coordinates` и `AppUser` помечены для L2-кэширования с
concurrency strategy `READ_WRITE`. `ImportOperation` намеренно не включена в L2-кэш:
её статус часто меняется в отдельных транзакциях (`RUNNING` → `SUCCESS`/`FAILED`),
и кэширование приводило бы к устаревшему статусу операции. `StorageCleanupTask`
также не кэшируется, так как задания часто меняют состояние (`PENDING` →
`PROCESSING` → `COMPLETED`/`FAILED`). В `infinispan.xml` настроен `local-cache`, то
есть один локальный кэш в памяти конкретной JVM; репликации между процессами нет.
Параметры влияют на хранение так:

| Параметр | Значение | Влияние |
| --- | ---: | --- |
| `statistics` у контейнера и кэша | `true` | Infinispan собирает статистику кэша, необходимую для наблюдения |
| `memory.max-count` | 10000 | максимум записей в памяти; это ограничение количества, не размера в байтах |
| `memory.when-full` | `REMOVE` | при заполнении кэша старые записи вытесняются, а не записываются на диск |
| `expiration.lifespan` | 1800000 мс (30 минут) | запись истекает через 30 минут после помещения в кэш |
| `expiration.max-idle` | 600000 мс (10 минут) | запись истекает после 10 минут без обращений |

Персистентного store в XML нет: при перезапуске процесса кэш теряется,
PostgreSQL остаётся постоянным источником данных. Query cache выключен; L2
содержит состояния сущностей, а не результаты произвольных JPQL-запросов.

Статистика Hibernate включена. Spring AOP аспект оборачивает публичные
транзакционные методы сервисного слоя. Администратор может включать/выключать
логирование разницы глобальных счётчиков L2 cache hits/misses через API.
`GET /api/admin/cache-statistics`
возвращает `enabled`, `hits` и `misses`; `POST` меняет `enabled` и возвращает то же
состояние. Войти нужно учётной записью администратора
(`admin` / `admin` в чистой базе):

```bash
BASE='http://localhost:25500/vehicle-is'
curl -c cookies.txt -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin"}' "$BASE/api/auth/login"
curl -b cookies.txt -X POST "$BASE/api/admin/cache-statistics?enabled=true"
curl -b cookies.txt -X POST "$BASE/api/admin/cache-statistics?enabled=false"
curl -b cookies.txt "$BASE/api/admin/cache-statistics"
```

Включите логирование, несколько раз запросите одну и ту же сущность, затем
посмотрите файл `standalone/log/jpa-l2-cache-statistics.log` в каталоге WildFly:
для каждого транзакционного вызова сервиса появляется строка
`JPA L2 cache ... hits=..., misses=...`. Путь можно переопределить свойством
`app.cache.statistics.log-file` (или переменной окружения
`CACHE_STATISTICS_LOG_FILE`); если путь не задан, используется системное
свойство `jboss.server.log.dir` и файл
`jpa-l2-cache-statistics.log` (на WildFly это
`standalone/log/jpa-l2-cache-statistics.log`, при локальном запуске —
`logs/jpa-l2-cache-statistics.log`). `GET` показывает накопленные счётчики
Hibernate. Выключение режима прекращает строки; сами счётчики продолжают
собираться. Счётчики глобальны для `SessionFactory`, поэтому при параллельных
запросах разница за один вызов может включать события других потоков.

### SeaweedFS S3 и согласование импорта

В качестве S3-совместимого хранилища используется SeaweedFS: он запускается
одним бинарником на Windows и не требует Docker. Клиент в приложении — MinIO
Java SDK, поэтому переменные окружения приложения называются `MINIO_*`;
фактическое хранилище — SeaweedFS. На Helios запрещено
открывать сетевые порты даже на loopback, поэтому запустите SeaweedFS на
Windows-машине, а порт S3 передайте на Helios обратным SSH-туннелем. Скачайте
Windows AMD64 архив со
[страницы релизов SeaweedFS](https://github.com/seaweedfs/seaweedfs/releases/latest),
распакуйте его и запустите в PowerShell:

```powershell
$env:AWS_ACCESS_KEY_ID = 'vehicleadmin'
$env:AWS_SECRET_ACCESS_KEY = 'lab-secret-change-me'
$env:S3_BUCKET = 'vehicle-imports'
.\weed.exe mini -dir="$PWD\seaweed-data" '-ip=127.0.0.1' '-ip.bind=127.0.0.1'
```

В PowerShell 5.1 аргументы с точками (`-ip=127.0.0.1`, `-ip.bind=...`) нужно
заключать в кавычки: иначе PowerShell разбивает их на несколько аргументов,
и SeaweedFS не стартует с нужным адресом.

В другом окне PowerShell оставьте открытым туннель к WildFly и S3:

```powershell
ssh -p 2222 -L 25500:127.0.0.1:25500 -R 127.0.0.1:18333:127.0.0.1:8333 s434931@helios.cs.ifmo.ru
```

В отдельной SSH-сессии на Helios проверьте `curl -i http://127.0.0.1:18333/`.
Перед запуском WildFly экспортируйте переменные приложения (они должны быть в
той же SSH-сессии, в которой запускается сервер):

```bash
export MINIO_ENDPOINT=http://127.0.0.1:18333
export MINIO_ACCESS_KEY=vehicleadmin
export MINIO_SECRET_KEY=lab-secret-change-me
export MINIO_BUCKET=vehicle-imports
```

`MINIO_*` — только имена переменных приложения; клиент обращается к стандартному
S3 API. Bucket `vehicle-imports` создаётся при старте SeaweedFS (переменная
`S3_BUCKET`) и дополнительно проверяется приложением при первом импорте
(`ImportFileStorage.ensureBucketExists`), поэтому вручную создавать его не нужно.
Запускайте `weed.exe` именно из архива для Windows AMD64 на локальной машине;
FreeBSD-сборка не запустится на Windows, а Helios запрещает серверу приложения
самостоятельно открывать порт объектного хранилища.
В таблице истории ссылка на успешный импорт скачивает исходный файл через
`GET /api/imports/{id}/file`; endpoint проверяет владельца операции
(администратор может скачивать любой файл).

Импорт использует двухэтапную схему с компенсирующими действиями (Saga), а не
двухфазный commit (2PC) и не общий XA commit. Сначала история фиксирует `RUNNING`; файл записывается под
уникальным UUID-ключом в S3; затем одной `SERIALIZABLE`-транзакцией вставляются
все автомобили и запись `SUCCESS` со ссылкой на ключ. Пользователь видит файл
только после появления ссылки в успешно завершённой операции. При ошибке второй
фазы SQL транзакция откатывается, файл удаляется, а отдельная транзакция истории
записывает `FAILED`, если БД доступна. При недоступном S3 импорт объектов в БД
не начинается. Если БД полностью недоступна ещё до создания истории, запрос
завершается до загрузки файла; если БД становится недоступной после загрузки,
объект удаляется, но статус истории может остаться `RUNNING` и сам не исправится
после восстановления БД.

Отказ commit после загрузки файла обрабатывается компенсационным удалением.
UUID исключает пересечение ключей параллельных импортов; сериализуемая изоляция
БД защищает проверку уникальности. При аварийном завершении JVM в промежутке
между загрузкой и завершением компенсации может остаться недоступный сиротский
объект. При неоднозначном результате сетевого сбоя во время commit БД также
нельзя гарантировать атомарность между PostgreSQL и S3 без XA/координатора или
фоновой сверки состояния. Для штатных ошибок удаления при работающем процессе
предусмотрены повторные попытки и фоновая очередь очистки (см. следующий раздел).
При аварии процесса или недоступности БД в момент постановки задания очистки
строгая распределённая атомарность всё ещё не гарантируется; в отчёте это следует
назвать ограничением и описать операционную сверку `RUNNING` и объектов по UUID.

Параллельные загрузки имеют независимые ключи и строки истории. При временной
ошибке сериализации PostgreSQL (`40001`) или deadlock (`40P01`) приложение
повторяет транзакцию БД до трёх раз, сохраняя загруженный объект S3. Если после
повтора обнаружено совпадающее имя, операция завершается `FAILED`, её объект S3
удаляется, а импорт-победитель сохраняется. JMeter проверяет валидный и
невалидный импорт, но эти шаги идут в одном потоке; для демонстрации
конкурентных импортов см. инструкцию ниже.

### Повторное удаление и фоновая очистка S3

Компенсация импорта устроена в несколько уровней:

1. **Быстрые попытки.** `ImportFileStorage.deleteQuietly(key)` делает до трёх
   попыток удаления объекта с паузами 500 мс и 1000 мс. Если удаление удалось с
   любой попытки, метод возвращает `true`. Если поток прервали во время ожидания,
   флаг прерывания восстанавливается (`Thread.currentThread().interrupt()`),
   пишется `log.warn`, и метод возвращает `false`.
2. **Постановка фонового задания.** Если все три быстрые попытки не удались,
   `ImportService.compensate()` вызывает `StorageCleanupService.scheduleCleanup()`,
   который через `StorageCleanupTaskService.scheduleCleanup()` в отдельной
   транзакции `REQUIRES_NEW` сохраняет задачу в таблице `storage_cleanup_task`.
   Сбой сохранения задания логируется через `log.error`, но не скрывает исходную
   ошибку импорта: `historyService.markFailed(...)` всё равно выполняется.
3. **Фоновый планировщик.** `StorageCleanupService.cleanupOrphanedObjects()`
   запускается по `@Scheduled` (по умолчанию каждые 30 с после старта приложения).
   Захват задач выполняется короткой транзакцией в
   `StorageCleanupTaskService.claimPendingTasks(now)`: JPQL выбирает `PENDING`-задачи
   с `nextAttemptAt <= now` с блокировкой `PESSIMISTIC_WRITE` и хинтом
   `javax.persistence.lock.timeout = LockOptions.SKIP_LOCKED`
   (`SELECT ... FOR UPDATE SKIP LOCKED` на PostgreSQL), переводит их в `PROCESSING`
   и фиксирует транзакцию. Поэтому второй экземпляр приложения пропускает уже
   захваченные задачи и не удаляет их параллельно.
4. **Сетевой вызов вне транзакции.** После захвата `StorageCleanupService` вызывает
   `fileStorage.deleteObject(bucket, key)` (bucket и key берутся из самой задачи)
   без открытой транзакции PostgreSQL. Успех → `markCompleted()` переводит задачу в
   `COMPLETED`. Ошибка удаления → `recordAttemptFailure()` увеличивает `attempts`,
   задаёт `nextAttemptAt = now + 2^attempts * 5 с` и возвращает `PENDING`; при
   достижении `maxAttempts` задача становится `FAILED`.
5. **Сбой обновления статуса.** Если объект в S3 уже удалён, а `markCompleted()`
   не сработал, ошибка логируется отдельно и не считается ошибкой удаления;
   `releaseClaim()` возвращает задачу из `PROCESSING` в `PENDING` с немедленной
   готовностью к повторной обработке (удаление в S3 идемпотентно).

Параметры фоновой очистки (`application.properties` / переменные окружения):

| Параметр | Переменная окружения | По умолчанию | Назначение |
| --- | --- | ---: | --- |
| `app.storage.cleanup.enabled` | `STORAGE_CLEANUP_ENABLED` | `true` | включает фоновую очистку |
| `app.storage.cleanup.max-attempts` | `STORAGE_CLEANUP_MAX_ATTEMPTS` | `10` | максимум попыток удаления задачи до `FAILED` |
| `app.storage.cleanup.retry-delay-millis` | `STORAGE_CLEANUP_RETRY_DELAY_MILLIS` | `60000` | задержка перед первой фоновой попыткой |
| `app.storage.cleanup.fixed-delay-millis` | `STORAGE_CLEANUP_FIXED_DELAY_MILLIS` | `30000` | пауза между запусками планировщика |
| `app.storage.cleanup.scheduler-initial-delay-millis` | `STORAGE_CLEANUP_SCHEDULER_INITIAL_DELAY_MILLIS` | `30000` | задержка первого запуска планировщика |

Статусы задачи: `PENDING` (ожидает), `PROCESSING` (захвачена экземпляром),
`COMPLETED` (объект удалён), `FAILED` (исчерпан лимит попыток). Если процесс
аварийно завершится в момент `PROCESSING`, задача останется в этом статусе до
ручного разбора/сверки; это ограничение принято для учебной реализации. При
полной недоступности БД в момент `compensate()` задание очистки может не
сохраниться, но исходная ошибка импорта при этом не теряется.

### ЛР3: отчет и демонстрация

Для отчёта используйте таблицы параметров DBCP2 и Infinispan выше. В выводах
укажите: что `READ_WRITE` обеспечивает согласованность L2-кэша для сущностей,
`local-cache` хранится только в памяти одной JVM, `REMOVE`/expiration вытесняют
данные, а потеря кэша при рестарте безопасна, потому что PostgreSQL остаётся
источником истины. Опишите протокол S3 + PostgreSQL, отдельные транзакции истории
и ограничения компенсации при аварии JVM.

На защите последовательно покажите:

1. **Обычный импорт и скачивание файла.** Импортируйте CSV через `#/import`,
   откройте `#/history`, убедитесь в статусе `SUCCESS` и скачайте исходный файл
   из строки операции.
2. **Отказ S3 при работающей БД.** Остановите `weed.exe` (`Ctrl+C` в окне
   PowerShell), отправьте другой CSV. Операция должна стать `FAILED`, а новые
   автомобили не должны появиться. Снова запустите SeaweedFS.
3. **Ошибка в бизнес-логике после загрузки файла.** Перед запуском WildFly
   установите `APP_IMPORT_FAIL_AFTER_STORAGE=true`. Импорт должен завершиться
   ошибкой; файл компенсирующе удаляется, автомобили не вставляются, история
   становится `FAILED`. После показа перезапустите WildFly без этой переменной
   или с `APP_IMPORT_FAIL_AFTER_STORAGE=false`.
4. **Ошибка на стороне БД после загрузки файла.** На отдельной тестовой БД
   временно создайте триггер `BEFORE INSERT ON vehicle`, который вызывает
   `RAISE EXCEPTION` только для названий с префиксом `FAILDB-`. Импортируйте
   CSV с таким именем, пока S3 доступен: SQL-транзакция должна откатиться,
   S3-файл удалиться, история перейти в `FAILED`. После проверки удалите триггер
   и его функцию. Например, в PostgreSQL:

   ```sql
   CREATE OR REPLACE FUNCTION faildb_import_demo() RETURNS trigger AS $$
   BEGIN
     IF NEW.name LIKE 'FAILDB-%' THEN
       RAISE EXCEPTION 'Демонстрационный отказ БД после загрузки файла';
     END IF;
     RETURN NEW;
   END;
   $$ LANGUAGE plpgsql;
   CREATE TRIGGER faildb_import_demo_trigger
     BEFORE INSERT ON vehicle FOR EACH ROW EXECUTE FUNCTION faildb_import_demo();
   -- После демонстрации:
   DROP TRIGGER faildb_import_demo_trigger ON vehicle;
   DROP FUNCTION faildb_import_demo();
   ```

   Используйте отдельную тестовую БД/схему, не общую базу курса.
   При полном отключении БД до запроса `start()` не сможет создать строку истории,
   файл не загрузится и статус операции сохранить будет негде.
5. **Параллельный импорт от разных пользователей.** Откройте две независимые
   сессии браузера под `admin` и `admin2`, подготовьте CSV с разными именами и
   одновременно отправьте импорт. Оба результата должны стать `SUCCESS`, в
   истории должны быть две операции, каждый файл должен скачиваться из своей
   строки. Для совпадающих названий допустим один успешный импорт и один
   `FAILED`/`409`; дубли и чужие файлы не должны появиться.
6. **Параллельные запросы JMeter.** Запустите описанный ниже сценарий: группа
   `01` создаёт две сессии администраторов (`admin`, `admin2`) и проверяет
   гонки создания, редактирования и удаления; группа `02` входит как `user`
   и проверяет успешный CSV, откат невалидного CSV и видимость истории.
7. **Переключение статистики L2.** Войдите администратором, выполните команды
   `curl` из раздела Infinispan, несколько раз откройте одну сущность и покажите
   строки `hits`/`misses` в файле `standalone/log/jpa-l2-cache-statistics.log`
   и значения счётчиков через `GET`;
   выключите сбор логов и покажите, что строки перестали появляться.

После демонстрации остановите WildFly (`Ctrl+C` в его SSH-сессии), SSH-туннель
(`Ctrl+C` в локальном окне с `ssh -L ... -R ...`; если `-L` и `-R` запускались
в разных окнах — в обоих), затем SeaweedFS (`Ctrl+C` в PowerShell). Убедитесь,
что процесс WildFly больше не работает и порты 25500/25501 освободились.

## Изоляция транзакций

Исходная система ЛР1 использовала уровень по умолчанию (`READ_COMMITTED`
в PostgreSQL). В ЛР2 (и далее в ЛР3) выбраны следующие уровни:

| Операция | Уровень | Почему |
| --- | --- | --- |
| чтение списка, карточки, специальные операции | `READ_COMMITTED` | достаточно для чтения; не блокирует другие транзакции |
| создание/обновление/удаление `Vehicle` | `SERIALIZABLE` | проверки `U1`/`U2` выполняются в приложении по схеме «прочитали — проверили — записали»; при `READ_COMMITTED` возможна аномалия *write skew*: два пользователя одновременно не находят дубликат и оба вставляют его |
| импорт | `SERIALIZABLE` | та же причина + импорт должен быть атомарным и не конфликтовать с параллельным созданием/импортом |
| создание `Coordinates` | `SERIALIZABLE` | проверка уникальности пары `(x, y)` |
| добавление колёс, удаление `Coordinates` с переназначением | `SERIALIZABLE` | конкурентные изменения связанных объектов |
| запись истории импорта (`start`, `markFailed`) | `READ_COMMITTED`, `REQUIRES_NEW` | отдельная короткая транзакция, не должна откатываться вместе с импортом |

Дополнительно для обнаружения одновременного редактирования/удаления одного
объекта добавлено поле `Vehicle.version` (`@Version`) и оптимистическая
блокировка. Клиент передаёт `version` в `PUT` (обязательно) и `DELETE`
(необязательно); при несовпадении возвращается `409 Conflict`. Это позволяет
отличить «гонку» от обычного последнего изменения и не потерять данные.

Spring передаёт уровень изоляции Hibernate-соединению через `JpaTransactionManager`, поэтому аннотации
`@Transactional(isolation = ...)` реально применяются к соединению PostgreSQL.
Проверка уникального имени и сохранение выполняются внутри одной
`SERIALIZABLE`-транзакции; JVM-локальные блокировки не используются, поэтому
правило сохраняется и при работе нескольких экземпляров приложения.
Если PostgreSQL прерывает транзакцию из-за конфликта сериализации (SQLState
`40001`), Spring транслирует это в `ConcurrencyFailureException`, а приложение
возвращает `409` — частичных изменений не остаётся.

## Нагрузочное тестирование Apache JMeter

Сценарий: `jmeter/vehicle-is-load-test.jmx`. Он имитирует одновременную работу
двух администраторов и пользователя и проверяет:

1. **создание** — два администратора одновременно создают объект с одинаковым
   уникальным названием; ожидается ровно один `201` и один `409`;
2. **редактирование** — два администратора одновременно обновляют один объект
   с одной и той же версией; ожидается один `200` и один `409`;
3. **удаление** — один администратор обновляет объект, второй одновременно
   удаляет его; успешно завершается ровно одна операция, вторая получает
   `404` или `409`, ответов `500` быть не должно;
4. **импорт** — корректный CSV из 3 строк (с вложенными координатами) и
   некорректный CSV; после некорректного импорта проверяется, что не создан
   ни один объект (атомарность);
5. **история** — обычный пользователь видит свою операцию, администратор
   видит операции пользователя.

Запуск (из корня проекта, приложение уже запущено). По умолчанию сценарий
настроен на Helios/WildFly (`port=25500`, `context=/vehicle-is`):

```bash
jmeter -n -t jmeter/vehicle-is-load-test.jmx \
  -l jmeter/results.jtl -e -o jmeter/report
```

Параметры можно переопределить; для локального Spring Boot:

```bash
jmeter -n -t jmeter/vehicle-is-load-test.jmx \
  -Jhost=localhost -Jport=8080 -Jcontext= \
  -l jmeter/results.jtl -e -o jmeter/report
```

Файл `jmeter/data/admins.csv` содержит `admin/admin` и `admin2/admin2`;
`jmeter/data/users.csv` — `user/user` и `admin/admin`. Сценарий использует
`admin`, `admin2` и `user`; `user2` в нём не участвует.

Итоги проверяются в `PostThreadGroup` по агрегированным счётчикам: сценарий
падает, если нарушено ожидаемое распределение кодов ответа, импортировано не
3 объекта, после ошибочного импорта найдены объекты или история импорта
отфильтрована неверно.
Последний прогон на Helios после добавления S3 завершился с 22 запросами и
0 ошибками; результат сохранён в `jmeter/final-run.jtl`.

### Ожидаемые результаты

Сценарий спроектирован так, чтобы подтвердить следующее поведение:

При конкурентном создании объекта с одинаковым названием без `SERIALIZABLE`
оба запроса проходят проверку `U1` и создают дубликат. После перевода
изменяющих транзакций на `SERIALIZABLE` PostgreSQL прерывает одну из
конфликтующих транзакций (`40001`), приложение возвращает `409`, дубликат
не создаётся. Для конкурентного редактирования/удаления дополнительно введена
оптимистическая блокировка по `version`: второй клиент получает `409` вместо
молчаливой перезаписи или удаления чужого изменения. Импорт остаётся
атомарным: ошибка в любой строке откатывает всю транзакцию, а запись истории
сохраняется отдельно со статусом `FAILED`.

Проверочный прогон выполняется в non-GUI режиме. Успешным считается итог
`Err: 0 (0.00%)`; ожидаемые конфликтные ответы `409` учитываются JSR223-
постпроцессорами и не считаются ошибками отдельных запросов. Результаты можно
сохранить в `jmeter/results.jtl`, HTML-отчёт — в `jmeter/report`.

## REST API

Базовый префикс: `/api` (при развёртывании WAR — `/vehicle-is/api`).

### Аутентификация

| Метод | Путь | Описание |
| --- | --- | --- |
| `POST` | `/auth/login` | вход, тело `{"username":"...","password":"..."}`, устанавливает сессию |
| `POST` | `/auth/logout` | выход, ответ `204` |
| `GET` | `/auth/me` | текущий пользователь `{"id":1,"username":"admin","role":"ADMIN"}` |

Все остальные `/api/**` требуют активной сессии; иначе ответ `401`.
Сессия хранится в `JSESSIONID`, поэтому JMeter и браузер работают одинаково.

### Транспортные средства

| Метод | Путь | Описание |
| --- | --- | --- |
| `GET` | `/vehicles` | постраничный список |
| `POST` | `/vehicles` | создать объект, ответ `201` |
| `GET` | `/vehicles/{id}` | получить объект |
| `PUT` | `/vehicles/{id}` | обновить объект |
| `DELETE` | `/vehicles/{id}?version=N` | удалить объект (необязательная проверка версии), ответ `{"deleted": id}` |
| `GET` | `/vehicles/events` | поток SSE-событий |

Параметры списка:

| Параметр | По умолчанию | Описание |
| --- | --- | --- |
| `filterField` | — | колонка фильтра |
| `filterValue` | — | подстрока для частичного совпадения |
| `sortField` | `id` | колонка сортировки |
| `asc` | `true` | направление сортировки |
| `page` | `1` | номер страницы, начиная с 1 |
| `size` | `10` | размер страницы, от 1 до 100 |

Доступные поля фильтрации и сортировки:
`id`, `name`, `type`, `fuelType`, `creationDate`, `enginePower`, `numberOfWheels`,
`capacity`, `distanceTravelled`, `fuelConsumption`, `coordX`, `coordY`.

Фильтрация по строковым полям (`name`, `type`, `fuelType`) выполняется без учёта регистра.
Для остальных полей значение приводится к строке и сравнивается как подстрока.

Пример ответа списка:

```json
{
  "items": [],
  "total": 0,
  "page": 1,
  "size": 10
}
```

Тело создания и обновления (`VehicleDto`):

```json
{
  "name": "Quadrocopter",
  "coordinates": { "id": null, "x": 12.5, "y": 7 },
  "type": "DRONE",
  "enginePower": 15.5,
  "numberOfWheels": 4,
  "capacity": 2,
  "distanceTravelled": 120.0,
  "fuelConsumption": 3.5,
  "fuelType": "ELECTRICITY",
  "version": 0
}
```

Если у `coordinates` задан `id`, используется существующий объект `Coordinates`.
Если `id` равен `null`, сначала ищется существующая пара `(x, y)` (ограничение `U2`);
если она есть — переиспользуется, иначе создаётся новый объект.

Поле `version` возвращается в ответах и используется для оптимистической
блокировки. При `PUT` клиент передаёт полученную ранее версию; если объект уже
изменён, возвращается `409`. При `DELETE` версия передаётся необязательным
параметром `version`.

Валидация выполняется в сервисном слое. Ошибки возвращаются с кодом `400`:

```json
{
  "errors": {
    "coordinates.x": "Максимальное значение поля x: 862"
  }
}
```

Ошибки, не привязанные к конкретному полю, и ответы `404` имеют ключ `general`:

```json
{
  "errors": {
    "general": "Транспортное средство с id=42 не найдено"
  }
}
```

Нарушение новых ограничений уникальности и конфликт версий возвращают `409`:

```json
{
  "errors": {
    "name": "Транспортное средство с названием «Quadrocopter» уже существует"
  }
}
```

```json
{
  "errors": {
    "general": "Объект уже изменён другим пользователем. Обновите данные и повторите редактирование."
  }
}
```

### Coordinates

| Метод | Путь | Описание |
| --- | --- | --- |
| `GET` | `/coordinates` | список всех объектов |
| `POST` | `/coordinates` | создать объект, ответ `201` |
| `DELETE` | `/coordinates/{id}?replacementId=N` | переназначить связанные `Vehicle` и удалить объект |

Параметр `replacementId` обязателен и должен указывать на другой объект `Coordinates`.

### SSE

`GET /vehicles/events` возвращает поток `text/event-stream`.
Имена событий: `created`, `updated`, `deleted`.
Данные события содержат полный `VehicleDto`:

```json
{
  "vehicle": {
    "id": 1,
    "name": "Quadrocopter",
    "coordinates": { "id": 3, "x": 12.5, "y": 7 },
    "creationDate": "2026-10-27 12:00:00 MSK",
    "type": "DRONE",
    "enginePower": 15.5,
    "numberOfWheels": 4,
    "capacity": 2,
    "distanceTravelled": 120.0,
    "fuelConsumption": 3.5,
    "fuelType": "ELECTRICITY",
    "version": 0
  }
}
```

События публикуются только после успешного коммита транзакции, поэтому клиент
получает уже сохранённый идентификатор объекта. Механизм работает в пределах
одного экземпляра WildFly.

## Специальные операции

| Метод | Путь | Описание | Ответ |
| --- | --- | --- | --- |
| `GET` | `/special/fuel-consumption-sum` | сумма `fuelConsumption` всех объектов | `{"result": 12.5}` |
| `GET` | `/special/min-by-type` | объект с минимальным `type` (по порядку enum) | `VehicleDto` или `404` |
| `GET` | `/special/count-fuel-type-greater?fuelType=X` | количество объектов, у которых `fuelType` больше `X` | `{"result": 3}` |
| `GET` | `/special/by-type?type=X` | все объекты заданного `VehicleType` | `{"items": [...]}` |
| `POST` | `/special/{id}/wheels?count=N` | добавить `N` колёс объекту с `id` | обновлённый `VehicleDto` |

Для `min-by-type` объекты с `type = null` не учитываются.
Для `count-fuel-type-greater` объекты с `fuelType = null` не учитываются,
а сравнение идёт по порядку объявления значений `FuelType`.

Некорректное значение `type` или `fuelType` приводит к ответу `400` с ошибкой
в формате `{"errors": {"type": "..."}}` или `{"errors": {"fuelType": "..."}}`.
Для `wheels` значение `count` должно быть больше `0`.

## Соответствие требованиям ЛР3

| Требование | Реализация |
| --- | --- |
| Пул соединений с настраиваемыми параметрами | `AppConfig.dataSource` создаёт DBCP2 `BasicDataSource`; размеры пула, `maxWait`, `testOnBorrow` и `SELECT 1` описаны в разделе [DBCP2](#dbcp2) |
| L2-кэш Infinispan | `infinispan-hibernate-cache-v53` 13.0.20, стратегия `READ_WRITE`, `local-cache` в `infinispan.xml`; кэш живёт в памяти одной JVM |
| Статистика L2 и переключение в runtime | AOP-аспект `CacheStatisticsLogger` оборачивает транзакционные методы сервисов; `GET/POST /api/admin/cache-statistics` включают и выключают запись `hits`/`misses` в `jpa-l2-cache-statistics.log` |
| Файлы импорта в S3-совместимом хранилище | `ImportFileStorage` (MinIO Java SDK → SeaweedFS), UUID-ключи объектов, bucket `vehicle-imports` |
| Скачивание файла из истории | `GET /api/imports/{id}/file`; проверяется владелец операции или роль `ADMIN` |
| Согласованность PostgreSQL и S3, компенсация | Saga: `RUNNING` → загрузка в S3 → `SERIALIZABLE`-транзакция БД и `SUCCESS`; при ошибке — откат SQL, `deleteQuietly` (3 быстрые попытки), при неудаче — задание `storage_cleanup_task` и фоновая очистка с `SELECT ... FOR UPDATE SKIP LOCKED`, backoff и статусами `PROCESSING`/`COMPLETED`/`FAILED`, затем `FAILED` истории в отдельной транзакции; повтор при `40001`/`40P01` |
| Демонстрация отказов и конкуренции | сценарии 1–7 в разделе [ЛР3: отчет и демонстрация](#лр3-отчет-и-демонстрация) |

## Соответствие требованиям ЛР2

| Требование | Реализация |
| --- | --- |
| Импорт через веб-интерфейс, формат согласован с преподавателем | страница `#/import`, `POST /api/imports`; CSV UTF-8 с заголовком, разделитель `;` или `,` (см. [Импорт объектов](#импорт-объектов)) |
| Импорт атомарен: при любой ошибке не создаётся ни один объект | `VehicleImportTxService.importRows` — одна транзакция `SERIALIZABLE`, сохранение только после валидации всех строк; тест `VehicleImportTxServiceTest` |
| Проверка вложенного `Coordinates` в той же строке CSV | колонки `coordinates.x`/`coordinates.y`, ограничения `x <= 862`, `y > -860`; тесты `CsvVehicleParserTest`, `VehicleImportTxServiceTest` |
| История импорта: id операции, статус, пользователь, число добавленных объектов только у успешных | `ImportOperation`, `ImportHistoryService`, `WebMapper`, страница `#/history` |
| `USER` видит только свои операции, `ADMIN` — все | фильтрация по `userId` в `ImportHistoryService.page`, проверяется в JMeter |
| 2–3 новых ограничения уникальности, только в бизнес-логике | `U1` (уникальное имя) и `U2` (уникальная пара координат); в `schema-postgres.sql` по этим полям нет `UNIQUE` |
| JMeter: создание/редактирование/удаление/импорт, конкурентные update/delete и duplicate create, проверка изоляции | `jmeter/vehicle-is-load-test.jmx` |
| Обоснованная смена уровня изоляции | `SERIALIZABLE` для изменений, `READ_COMMITTED` для чтений, `REQUIRES_NEW` для истории; см. [Изоляция транзакций](#изоляция-транзакций) |
| Конструкторная инъекция, без `@Autowired` на полях | все Spring-бины и репозитории принимают зависимости через конструктор; репозитории получают `EntityManagerFactory` и создают shared-`EntityManager` |
| Контроллеры выполняют только свой функционал | в контроллерах нет `try/catch` и бизнес-логики; ошибки — в `ApiExceptionHandler`, SSE — в `VehicleEventStream` |
| Маппинг через `org.mapstruct.Mapper` | `WebMapper` для DTO API и `VehicleMapper` для копирования/обновления сущности Vehicle |

## Особенности реализации

- Spring Boot управляет конфигурацией и запуском; JPA настроена явно в `AppConfig`.
- Слои разделены: `web` → `service` → `repo` → `domain`.
- Преобразование DTO выполняет MapStruct-маппер `WebMapper` в пакете `web`.
  Отдельный `VehicleMapper` в общем пакете `mapper` копирует изменяемые поля
  сущности и создаёт снимки для событий; он игнорирует идентификатор, версию и
  дату создания при обновлении. Сервисы не зависят от web-классов.
- Все зависимости внедряются через конструкторы; `@Autowired` на полях не
  используется. Репозитории принимают `EntityManagerFactory` и создают
  shared-`EntityManager` (как у `@PersistenceContext`), поэтому в контексте
  нет двух бинов типа `EntityManager`.
- Контроллеры только принимают запрос, вызывают сервис и маппер и возвращают
  ответ. Обработка исключений централизована, SSE-соединения обслуживает
  `VehicleEventStream`.
- Валидация и бизнес-проверки (в том числе уникальность имени и разрешение
  Coordinates через БД) остаются в сервисах; Bean Validation дополнена
  проверками в сеттерах доменных классов.
- Ошибки централизованно обрабатываются `ApiExceptionHandler`
  (`@RestControllerAdvice`): `400` для валидации и некорректного JSON,
  `401` для неавторизованных запросов, `404` для отсутствующих объектов,
  `409` для нарушения уникальности и конфликтов версий/сериализации.
- Транзакциями управляет Spring (`@Transactional`, `JpaTransactionManager`);
  изменяющие транзакции используют `SERIALIZABLE`, чтения — `READ_COMMITTED`.
- `creationDate` выставляется в `@PrePersist` и не обновляется при редактировании.
- `Vehicle.version` (`@Version`) обеспечивает оптимистическую блокировку при
  одновременном редактировании/удалении.
- Пароли пользователей хранятся в виде BCrypt-хешей, сессия — `JSESSIONID`.
- Импорт читает CSV в кодировке UTF-8, поддерживает `;` и `,`, кавычки и BOM.
  Вложенные `Coordinates` задаются в той же строке, что и `Vehicle`.
- Идентификатор нового объекта генерируется PostgreSQL (`GENERATED ALWAYS AS IDENTITY`).
- Фильтрация и сортировка строятся по белому списку полей, поэтому имена колонок
  не подставляются в JPQL напрямую из запроса.
- Даты сериализуются как строки; для `creationDate` задан шаблон
  `yyyy-MM-dd HH:mm:ss z`.
- Статические ресурсы отдаются Spring Boot из `classpath:/static`; `index.html`
  используется как welcome-страница.
- `jboss-deployment-structure.xml` отключает JPA-подсистему WildFly,
  чтобы JPA-подсистема WildFly не подменяла JPA-провайдер приложения.
