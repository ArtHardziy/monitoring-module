# Примеры использования (на русском)

Практический гайд: как обвешать метриками типичный сервис, который **принимает задачи
из Kafka**, **работает с БД**, **публикует результат обратно в Kafka**, а также
**периодически отдаёт в Prometheus состояние БД** и **чистит данные по расписанию**.

Все примеры — это обычный бизнес-код с аннотациями. Никакой ручной работы с
`MeterRegistry` не требуется. Достаточно подключить зависимость
(`monitoring-spring-boot-starter`) — `/actuator/prometheus` поднимется сам.

> Имена метрик ниже даны с точками (`tasks.processing`). В Prometheus Micrometer
> заменяет точки на подчёркивания и добавляет суффиксы: таймер `tasks.processing`
> превращается в `tasks_processing_seconds_count`, `_sum`, `_bucket`; счётчик
> `tasks.entities.created` — в `tasks_entities_created_total`.

## Содержание

1. [Доменная модель для примеров](#1-доменная-модель)
2. [Консьюмер задач из Kafka + операции с БД](#2-консьюмер-задач-из-kafka)
3. [Чтение данных из БД (REST / сервисный слой)](#3-чтение-данных-из-бд)
4. [Консьюмер-трансформер: топик → БД → топик](#4-консьюмер-трансформер)
5. [Бизнес-метрики: выполнено/не выполнено, создано/обновлено](#5-бизнес-метрики)
6. [Периодическая выгрузка состояния БД в Prometheus (gauge)](#6-состояние-бд-в-prometheus)
7. [Скедулер удаления помеченных записей](#7-скедулер-удаления)
8. [Готовые запросы PromQL и связь с дашбордами](#8-promql-и-дашборды)
9. [Подводные камни](#9-подводные-камни)

---

## 1. Доменная модель

Чтобы примеры были конкретными, договоримся о модели:

```java
public enum EntityStatus { ACTIVE, PROCESSED, MARKED_FOR_DELETION }

// Задача, приходящая из Kafka.
public record TaskMessage(String taskId, String type, List<String> payload) {}

// Результат обработки задачи — из него удобно доставать бизнес-значения для метрик.
public record TaskResult(int created, int updated, boolean success) {}
```

---

## 2. Консьюмер задач из Kafka

`@KafkaListener` — это обычный бин Spring, поэтому аннотации работают на нём напрямую.

```java
@Component
public class TaskConsumer {

    private final TaskService taskService;

    public TaskConsumer(TaskService taskService) {
        this.taskService = taskService;
    }

    // Таймер вокруг обработки задачи: даёт латентность, throughput и долю ошибок.
    // Теги result=success|failure и exception=<класс> проставляются автоматически.
    @Measured(value = "tasks.processing", description = "Обработка задачи из Kafka",
              percentilesHistogram = true, extraTags = {"source", "kafka"})
    @KafkaListener(topics = "tasks-in", groupId = "task-processor")
    public void onTask(TaskMessage task) {
        taskService.handle(task);
    }
}
```

Что вы сразу получаете из одной аннотации `@Measured`:

- **сколько задач обработано** — `rate(tasks_processing_seconds_count[5m])`;
- **сколько не удалось** — те же серии с фильтром `result="failure"`;
- **по какому исключению падает** — тег `exception`;
- **латентность p95/p99** — благодаря `percentilesHistogram = true`.

То есть отдельные счётчики «успешно/неуспешно» обычно **не нужны** — это уже зашито в
теги таймера. Бизнес-счётчики (сколько сущностей создано) добавим в разделе 5.

### Метрики на операциях с БД

Навесьте `@Measured` на методы репозитория/DAO, чтобы видеть время обращений к БД
отдельно от общего времени задачи:

```java
@Repository
public class EntityRepository {

    @Measured(value = "db.entity.save", extraTags = {"db", "orders"})
    public Entity save(Entity e) { /* insert/update */ }

    @Measured(value = "db.entity.find_active", extraTags = {"db", "orders"})
    public List<Entity> findActive() { /* select ... */ }
}
```

> Можно повесить `@Measured` **на класс** — тогда замеряются все публичные методы бина:
> ```java
> @Measured(extraTags = {"layer", "repository"})
> @Repository
> public class EntityRepository { /* все методы под таймером */ }
> ```

---

## 3. Чтение данных из БД

Для REST-эндпоинтов время и частота запросов уже собираются автоматически
(`http_server_requests_seconds_*` — дашборд **HTTP REST**). Дополнительно стоит
измерить сервисный/репозиторный слой, чтобы отделить «тормозит БД» от «тормозит REST»:

```java
@Service
public class ReportService {

    @Measured(value = "report.build", percentilesHistogram = true)
    public Report build(ReportQuery query) {
        var rows = repository.fetch(query);   // этот вызов измерен своим @Measured
        return assemble(rows);
    }
}
```

На дашборде **Database** есть панель «Custom repository methods (p95)», которая
подхватывает все метрики с `*repository*` в имени.

---

## 4. Консьюмер-трансформер

Сервис слушает топик, делает операцию в БД и публикует результат в другой топик.
Размечаем обе границы — приём и публикацию:

```java
@Component
public class TransformConsumer {

    private final EntityRepository repository;
    private final KafkaTemplate<String, ResultMessage> kafka;

    public TransformConsumer(EntityRepository repository,
                             KafkaTemplate<String, ResultMessage> kafka) {
        this.repository = repository;
        this.kafka = kafka;
    }

    @Measured(value = "transform.handle", description = "Топик → БД → топик",
              percentilesHistogram = true)
    @KafkaListener(topics = "transform-in", groupId = "transformer")
    public void onMessage(SourceMessage in) {
        Entity saved = repository.save(toEntity(in));   // измеряется в репозитории
        publish(new ResultMessage(saved.getId(), "OK"));
    }

    // Отдельный таймер на публикацию — видно, кто тормозит: БД или брокер.
    @Measured(value = "transform.publish")
    public void publish(ResultMessage out) {
        kafka.send("transform-out", out.id(), out);
    }
}
```

Метрики самого Kafka-клиента (скорость отправки, ошибки, retry, lag консьюмера,
подключения, обработка `@KafkaListener`) собираются автоматически Spring Boot + Micrometer
и уже разложены по панелям дашборда **Kafka** — отдельный код не нужен.

---

## 5. Бизнес-метрики

Сценарий: задача из Kafka инициировала создание 20 сущностей и обновление 5.
Нужно репортить **сколько задач выполнено/не выполнено** и **сколько сущностей
создано/обновлено**.

`@BusinessMetric` достаёт числовое значение из результата метода по выражению SpEL.
Аннотацию можно указывать **несколько раз** на одном методе — по одной на каждое
бизнес-значение.

```java
@Service
public class TaskService {

    // created/updated берутся из результата метода (#result.created / #result.updated)
    // и складываются в счётчики (type = COUNTER) — то есть растут на величину значения.
    @BusinessMetric(name = "tasks.entities.created", value = "#result.created",
                    type = BusinessMetric.MetricType.COUNTER,
                    tags = {"task_type", "#task.type()"})
    @BusinessMetric(name = "tasks.entities.updated", value = "#result.updated",
                    type = BusinessMetric.MetricType.COUNTER,
                    tags = {"task_type", "#task.type()"})
    @Measured(value = "tasks.handle")   // заодно — латентность и success/failure задачи
    public TaskResult handle(TaskMessage task) {
        int created = /* ... */ 20;
        int updated = /* ... */ 5;
        return new TaskResult(created, updated, true);
    }
}
```

Как это читать:

- **сколько задач выполнено / не удалось** — из `tasks_handle_seconds_count`
  (тег `result=success|failure`), отдельный счётчик не нужен;
- **сколько сущностей создано** — `tasks_entities_created_total` (можно разрезать по
  `task_type`);
- **сколько обновлено** — `tasks_entities_updated_total`.

### Если нужно именно «количество задач», а не время

Когда таймер не нужен, а нужен чистый бизнес-счётчик попыток/успехов:

```java
// value не указан → метрика работает как счётчик событий (по +1 на вызов),
// onlyOnSuccess=false → считаем и упавшие, разрезая по результату.
@BusinessMetric(name = "tasks.attempts", value = "1",
                type = BusinessMetric.MetricType.COUNTER,
                tags = {"type", "#task.type()"}, onlyOnSuccess = false)
public TaskResult handle(TaskMessage task) { ... }
```

### Тонкости SpEL

- `#result` — возвращаемое значение; `#<имяАргумента>` — аргумент по имени
  (`#task`), работает благодаря флагу компилятора `-parameters` (в `pom.xml` уже включён);
- значения тегов — тоже SpEL: литерал в кавычках (`"'web'"`), выражение через `#`;
- если выражение `value` вернуло не число — запись пропускается (метрика не засоряется);
- **не кладите в теги** идентификаторы задач, email, полные URL — это взрывает
  кардинальность Prometheus. Тегируйте по типу/каналу/статусу.

---

## 6. Состояние БД в Prometheus

Задача: раз в N секунд отдавать в Prometheus «сколько активных записей со статусом X»
и «сколько записей помечено к удалению» — без отдельного UI.

`@TrackAsGauge` вешается на метод бина без аргументов, возвращающий число. Метод
**опрашивается при каждом скрейпе Prometheus** (обычно раз в 15 секунд) — это и есть
ваше «раз в N секунд».

```java
@Component
public class EntityStats {

    private final EntityRepository repository;

    public EntityStats(EntityRepository repository) {
        this.repository = repository;
    }

    @TrackAsGauge(value = "entities.active", description = "Активные записи",
                  extraTags = {"status", "ACTIVE"})
    public long activeCount() {
        return repository.countByStatus(EntityStatus.ACTIVE);
    }

    @TrackAsGauge(value = "entities.pending_deletion",
                  description = "Записи, помеченные к удалению")
    public long pendingDeletionCount() {
        return repository.countByStatus(EntityStatus.MARKED_FOR_DELETION);
    }
}
```

Получаете gauge-метрики `entities_active` и `entities_pending_deletion`, которые всегда
показывают текущее значение.

### Если запрос к БД тяжёлый — кэшируйте

`@TrackAsGauge` дёргает метод на **каждый** скрейп. Если `count(*)` дорогой, не гоняйте
его так часто: считайте по расписанию `@Scheduled`, а gauge пусть читает уже посчитанное
значение из памяти.

```java
@Component
public class EntityStatsCached {

    private final EntityRepository repository;
    private final AtomicLong active = new AtomicLong();
    private final AtomicLong pendingDeletion = new AtomicLong();

    public EntityStatsCached(EntityRepository repository) {
        this.repository = repository;
    }

    // Тяжёлые запросы — раз в 30 секунд, а не на каждый скрейп.
    @Scheduled(fixedDelayString = "PT30S")
    @Measured("entities.stats.refresh")   // заодно видно, сколько занимает пересчёт
    public void refresh() {
        active.set(repository.countByStatus(EntityStatus.ACTIVE));
        pendingDeletion.set(repository.countByStatus(EntityStatus.MARKED_FOR_DELETION));
    }

    @TrackAsGauge(value = "entities.active", extraTags = {"status", "ACTIVE"})
    public long activeCount() {
        return active.get();          // чтение из памяти — мгновенно
    }

    @TrackAsGauge(value = "entities.pending_deletion")
    public long pendingDeletionCount() {
        return pendingDeletion.get();
    }
}
```

> Не забудьте `@EnableScheduling` в конфигурации приложения.

> **Разные статусы.** Заводите по методу `@TrackAsGauge` на каждый интересующий статус
> (как выше). Это держит кардинальность под контролем. Если статусов много и они
> динамические — регистрируйте gauge'и вручную через `MeterRegistry.gauge(...)` в цикле
> по статусам.

---

## 7. Скедулер удаления

Раз в N часов скедулер физически удаляет из БД записи, помеченные к удалению. Полезно
видеть: **как долго шла чистка**, **сколько записей удалено**, **и сколько ещё в очереди**
(последнее уже покрыто gauge из раздела 6).

```java
@Component
public class CleanupScheduler {

    private final EntityRepository repository;

    public CleanupScheduler(EntityRepository repository) {
        this.repository = repository;
    }

    // @Measured     -> длительность прогона + result=success|failure (tasks по графику).
    // @BusinessMetric -> сколько строк удалено (значение из результата метода, COUNTER).
    @Measured(value = "cleanup.run", description = "Удаление помеченных записей")
    @BusinessMetric(name = "cleanup.deleted", value = "#result",
                    type = BusinessMetric.MetricType.COUNTER)
    @Scheduled(cron = "0 0 */4 * * *")   // каждые 4 часа
    public int purgeMarked() {
        int deleted = repository.deleteByStatus(EntityStatus.MARKED_FOR_DELETION);
        return deleted;   // вернули число — его и заберёт @BusinessMetric
    }
}
```

Теперь в Prometheus:

- `cleanup_run_seconds_*` — длительность и факт запусков (а также падения по `result`);
- `cleanup_deleted_total` — накопительно удалённых записей; скорость удаления —
  `increase(cleanup_deleted_total[1d])`;
- `entities_pending_deletion` (из раздела 6) — текущая «очередь на удаление»; если она
  растёт быстрее, чем чистится, это сразу видно.

---

## 8. PromQL и дашборды

Несколько готовых запросов под описанные сценарии (подставьте свой `application`):

```promql
# Throughput обработки задач (задач/сек)
sum(rate(tasks_processing_seconds_count{application="my-service"}[5m]))

# Доля неуспешных задач
sum(rate(tasks_processing_seconds_count{result="failure"}[5m]))
  / sum(rate(tasks_processing_seconds_count[5m]))

# p95 латентности обработки задачи
histogram_quantile(0.95,
  sum(rate(tasks_processing_seconds_bucket[5m])) by (le))

# Сущностей создано за час (по типам задач)
sum(increase(tasks_entities_created_total[1h])) by (task_type)

# Текущая «очередь на удаление»
entities_pending_deletion{application="my-service"}

# Удалено записей за сутки
increase(cleanup_deleted_total[1d])
```

Где это видно на готовых дашбордах (`grafana/dashboards`):

| Метрика | Дашборд |
|---------|---------|
| `http_server_requests_*` | **HTTP REST** |
| `tasks_*`, `cleanup_*`, `entities_*`, любые `@BusinessMetric` | **Business Metrics** (выбор метрики в выпадающем списке) |
| `db_*` / `*repository*` (ваши `@Measured`) | **Database** (панель custom repository methods) |
| `kafka_*`, `spring_kafka_listener_seconds_*` | **Kafka** |
| `jvm_*`, `process_*` | **JVM Runtime** |

Дашборд **Business Metrics** — это шаблон: выбираете метрику в выпадающем списке, и
панели (rate, накопительно, среднее, разрез по тегам) подстраиваются. Для разреза по
своим тегам поправьте `by (...)` в последней панели (например, `by (task_type, status)`).

---

## 9. Подводные камни

- **Самовызов не перехватывается.** Аннотации работают через прокси Spring AOP. Если
  бин вызывает свой же аннотированный метод напрямую (`this.method()`), advice не
  сработает. Вызывайте через другой бин (как в примерах: консьюмер → сервис → репозиторий).
- **`@BusinessMetric` и `void`.** Чтобы достать число через `#result`, метод должен его
  вернуть. Если метод `void`, либо верните результат (как `purgeMarked()` возвращает
  `int`), либо берите значение из аргумента (`#task...`), либо используйте `value="1"`
  как счётчик событий.
- **Кардинальность.** Теги — это измерения в Prometheus. Никогда не тегируйте по `taskId`,
  email, полному URL, произвольному тексту. Только ограниченные множества: тип, статус,
  канал, исход.
- **Стоимость `@TrackAsGauge`.** Метод вызывается на каждый скрейп. Для дорогих запросов
  к БД используйте кэширование через `@Scheduled` (раздел 6).
- **`@Scheduled`/`@KafkaListener`.** Аннотации метрик на них работают, потому что Spring
  вызывает их через прокси. Не помечайте такие методы `private`/`final` — иначе прокси не
  применится.
- **Префикс метрик.** Через `monitoring.metric-prefix: acme` ко всем метрикам аннотаций
  добавится `acme.` — удобно, чтобы отделить свои метрики от системных.
```
