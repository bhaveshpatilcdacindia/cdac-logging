# Generic Logging Framework — Type Reference & Cross-Language Architecture Guide

This document provides:
1. A complete inventory of all **interfaces**, **abstract classes**, **enums**, **concrete classes**, and **methods** in the Java implementation, along with **why each exists**.
2. A blueprint for porting this same wrapper to **Python** and **Go (Golang)** while preserving an identical developer experience and log contract.
3. How the unified wrapper is consumed across **polyglot (Java + Python + Go)** projects.

---

## 1. Summary by Type Kind

| Kind | Count | Types |
| --- | --- | --- |
| **Interfaces** | 9 (+1 private) | `Logger`, `LogEvent`, `LoggingProvider`, `MDC.CloseableEntry`, `LoggingConfiguration`, `LogFilter`, `LogEventHandler`, `Appender`, `Layout` *(and private `PatternLayout.TokenWriter`)* |
| **Abstract Classes** | 0 | *None in Phase 1 — see note below.* |
| **Enums** | 1 | `LogLevel` |
| **Concrete Classes** | 21 (+2 nested builders, +2 private NOP classes) | `LoggerFactory` (`NopLoggingProvider`, `NopLogger`), `Marker`, `MDC`, `LoggingException`, `DefaultLogger`, `DefaultLoggerFactory`, `LoggerContext`, `LoggerRegistry`, `LoggingManager`, `DefaultConfiguration` (`Builder`), `ConfigurationLoader`, `LevelFilter`, `DefaultLogEvent` (`Builder`), `LogEventDispatcher`, `GenericLoggingProvider`, `ConsoleAppender`, `FileAppender`, `PatternLayout`, `MessageFormatter`, `BackendLogEventHandler`, `BackendConfigurer`, `Application` |

> **Why are there 0 abstract classes in Phase 1?**
> The framework deliberately prefers **small interfaces + composition** over inheritance hierarchies. Abstract base classes create tight coupling and do not translate cleanly across languages like **Go** (which has interfaces and struct embedding, not class inheritance). In future phases, an optional `AbstractAppender` helper could be added inside `logging-backend` if multiple appenders begin sharing lifecycle boilerplate, without touching `logging-api` or `logging-core`.

---

## 2. Interfaces (Contracts & Extension Points)

### `logging-api`

#### 1. `com.cdac.logging.Logger`
- **Why created**: The primary public logging contract that application code interacts with. Keeps applications completely decoupled from backend implementations.
- **Methods**:
  - `String getName()` — Returns the logger's logical name (usually the class name).
  - `boolean isTraceEnabled()`, `isDebugEnabled()`, `isInfoEnabled()`, `isWarnEnabled()`, `isErrorEnabled()` — Fast level guards so callers can skip expensive argument construction.
  - `default boolean isEnabled(LogLevel level)` — Dynamic level check given a `LogLevel` enum value.
  - `void trace(String message)`, `debug(String)`, `info(String)`, `warn(String)`, `error(String)` — Single-message logging methods.
  - `void trace(String message, Object... args)`, `debug(String, Object...)`, `info(String, Object...)`, `warn(String, Object...)`, `error(String, Object...)` — Parameterized logging using `{}` placeholders.
  - `void error(String message, Throwable throwable)` — Logs an error along with an exception stack trace.
  - `default void log(LogLevel level, Marker marker, String message, Object... args)` — Unified logging method supporting a `Marker` tag.

#### 2. `com.cdac.logging.LogEvent`
- **Why created**: Represents a single immutable snapshot of a log record passed across module boundaries (`core` → `backend` → `appender` → `layout`).
- **Methods**:
  - `Instant getTimestamp()`
  - `LogLevel getLevel()`
  - `String getLoggerName()`
  - `String getThreadName()`
  - `String getMessage()`
  - `Object[] getArguments()`
  - `Throwable getThrowable()`
  - `Marker getMarker()`
  - `Map<String, String> getMdcContext()`

#### 3. `com.cdac.logging.spi.LoggingProvider`
- **Why created**: Service Provider Interface (SPI) discovered via `java.util.ServiceLoader`. Allows `logging-api` to locate and initialize any backend at runtime without a compile-time dependency on `logging-backend`.
- **Methods**:
  - `String getName()` — Unique provider identifier.
  - `String getVersion()` — Provider version string.
  - `default int getPriority()` — Tie-breaker when multiple providers exist on the classpath (default `0`, higher wins).
  - `default void initialize()` — Initializes provider resources before returning loggers.
  - `default void shutdown()` — Flushes and closes provider resources.
  - `Logger getLogger(String name)` — Returns a `Logger` instance from the backend.

#### 4. `com.cdac.logging.MDC.CloseableEntry` *(nested `@FunctionalInterface`)*
- **Why created**: Enables `try (MDC.CloseableEntry ignored = MDC.putCloseable("k", "v"))` so MDC keys are automatically restored/cleaned up even when exceptions occur.
- **Methods**:
  - `void close()` — Restores the previous MDC value (or removes the key).

---

### `logging-core`

#### 5. `com.cdac.logging.core.configuration.LoggingConfiguration`
- **Why created**: Abstracts how configuration is read (properties today, YAML/JSON/env/programmatic in the future) from the core engine that enforces thresholds and configures appenders.
- **Constants**: `KEY_LEVEL`, `KEY_APPENDER`, `KEY_PATTERN`, `KEY_FILE_PATH`, `KEY_LOGGER_PREFIX`.
- **Methods**:
  - `LogLevel getRootLevel()`
  - `LogLevel getLevel(String loggerName)` — Longest-prefix package/class level lookup.
  - `List<String> getAppenders()`
  - `String getPattern()`
  - `String getFilePath()`
  - `String getProperty(String key, String defaultValue)`
  - `Map<String, LogLevel> getLoggerLevels()`
  - `Properties toProperties()`

#### 6. `com.cdac.logging.core.filter.LogFilter`
- **Why created**: Extensible filtering hook evaluated both before constructing a `LogEvent` (`isEnabled`) and before dispatching it (`accept`).
- **Methods**:
  - `default boolean isEnabled(String loggerName, LogLevel level, Marker marker)`
  - `boolean accept(LogEvent event)`

#### 7. `com.cdac.logging.core.event.LogEventHandler`
- **Why created**: Dependency-inversion seam that lets `logging-core` dispatch `LogEvent`s to `logging-backend` without `logging-core` depending on `logging-backend`.
- **Methods**:
  - `void handle(LogEvent event)`
  - `default void close()`

---

### `logging-backend`

#### 8. `com.cdac.logging.backend.appender.Appender`
- **Why created**: Output destination abstraction so console, file, and future HTTP/database/cloud sinks share a uniform lifecycle and write contract.
- **Methods**:
  - `String getName()`
  - `Layout getLayout()`
  - `void start()`
  - `void stop()`
  - `boolean isStarted()`
  - `void append(LogEvent event)`

#### 9. `com.cdac.logging.backend.layout.Layout`
- **Why created**: Separates *how* a `LogEvent` is serialized (plain text pattern today, JSON/structured layout later) from *where* it is written (`Appender`).
- **Methods**:
  - `String format(LogEvent event)`
  - `default String getContentType()` — Returns `"text/plain"` by default.

#### 10. `PatternLayout.TokenWriter` *(private nested `@FunctionalInterface`)*
- **Why created**: Internal compiled token lambda used by `PatternLayout` so pattern parsing happens once at construction instead of per log call.
- **Methods**:
  - `void write(LogEvent event, StringBuilder out)`

---

## 3. Enums

### `com.cdac.logging.LogLevel` (`logging-api`)
- **Why created**: Defines standard severity levels (`TRACE(100)`, `DEBUG(200)`, `INFO(300)`, `WARN(400)`, `ERROR(500)`, `OFF(Integer.MAX_VALUE)`) and numeric comparison semantics.
- **Methods**:
  - `int getSeverity()`
  - `boolean isEnabledFor(LogLevel threshold)`
  - `static LogLevel parse(String value, LogLevel fallback)`

---

## 4. Concrete Classes & Methods

### `logging-api`

#### 1. `com.cdac.logging.LoggerFactory`
- **Why created**: Single static entry point for callers to obtain `Logger` instances while hiding `ServiceLoader` discovery and caching.
- **Methods**:
  - `static Logger getLogger(Class<?> clazz)`
  - `static Logger getLogger(String name)`
  - `static LoggingProvider getProvider()`
  - `static void reset()` *(package-private test helper)*
  - `private static LoggingProvider discoverProvider()`
- **Private nested fallback classes**:
  - `NopLoggingProvider` (`getName()`, `getVersion()`, `getLogger(String)`) — Safe no-op provider if no backend is present on the classpath.
  - `NopLogger` (all `Logger` methods) — No-op logger returned by `NopLoggingProvider`.

#### 2. `com.cdac.logging.Marker`
- **Why created**: Lightweight hierarchical tag for categorizing log events (e.g., `AUDIT`, `SQL`) independently of logger names.
- **Methods**:
  - `static Marker of(String name)`
  - `String getName()`
  - `synchronized void add(Marker reference)`
  - `synchronized boolean contains(Marker target)`
  - `synchronized Set<Marker> getReferences()`
  - `equals(Object)`, `hashCode()`, `toString()`

#### 3. `com.cdac.logging.MDC`
- **Why created**: Thread-local Mapped Diagnostic Context for attaching correlation metadata (request IDs, user IDs) across call stacks without passing logger arguments everywhere.
- **Methods**:
  - `static void put(String key, String value)`
  - `static String get(String key)`
  - `static void remove(String key)`
  - `static void clear()`
  - `static Map<String, String> getCopyOfContextMap()`
  - `static void setContextMap(Map<String, String> contextMap)`
  - `static CloseableEntry putCloseable(String key, String value)`

#### 4. `com.cdac.logging.exception.LoggingException`
- **Why created**: Unchecked framework exception for configuration, file I/O, or SPI initialization failures.
- **Constructors**: `LoggingException(String)`, `LoggingException(String, Throwable)`, `LoggingException(Throwable)`.

---

### `logging-core`

#### 5. `com.cdac.logging.core.DefaultLogger`
- **Why created**: Implements `Logger` in the core layer; checks `LoggerContext` filters before allocating `DefaultLogEvent`, captures thread/timestamp/MDC snapshots, extracts trailing `Throwable` arguments, and dispatches events.
- **Constructor & Methods**:
  - `DefaultLogger(String name, LoggerContext context)`
  - All `Logger` interface methods (`getName`, `is*Enabled`, `trace`, `debug`, `info`, `warn`, `error`, `log`)
  - `private void logInternal(...)`, `private static int countPlaceholders(String)`

#### 6. `com.cdac.logging.core.DefaultLoggerFactory`
- **Why created**: Bridges `LoggerContext` and `LoggerRegistry` to instantiate and reuse `DefaultLogger` instances.
- **Constructor & Methods**:
  - `DefaultLoggerFactory(LoggerContext context)`
  - `Logger getLogger(String name)`
  - `Logger getLogger(Class<?> clazz)`

#### 7. `com.cdac.logging.core.LoggerRegistry`
- **Why created**: Thread-safe `ConcurrentHashMap` cache ensuring `getLogger("X")` returns the same `Logger` instance across concurrent callers.
- **Methods**:
  - `Logger getOrCreate(String name, Function<String, Logger> creator)`
  - `Logger get(String name)`
  - `Collection<Logger> getAll()`
  - `void clear()`

#### 8. `com.cdac.logging.core.LoggerContext`
- **Why created**: Holds the active `LoggingConfiguration`, `LoggerRegistry`, `LogFilter` list, and `LogEventDispatcher`, allowing runtime reconfiguration without invalidating existing `Logger` references.
- **Constructors & Methods**:
  - `LoggerContext()`, `LoggerContext(LoggingConfiguration)`
  - `LoggingConfiguration getConfiguration()`
  - `void updateConfiguration(LoggingConfiguration newConfiguration)`
  - `LoggerRegistry getRegistry()`
  - `void addFilter(LogFilter filter)`
  - `void addHandler(LogEventHandler handler)`
  - `void setHandlers(List<LogEventHandler> handlers)`
  - `boolean isEnabled(String loggerName, LogLevel level, Marker marker)`
  - `void dispatch(LogEvent event)`
  - `void shutdown()`

#### 9. `com.cdac.logging.core.LoggingManager`
- **Why created**: Top-level lifecycle coordinator inside `logging-core` that loads default configuration, wires `LoggerContext` + `DefaultLoggerFactory`, and exposes `reconfigure` / `shutdown`.
- **Constructors & Methods**:
  - `LoggingManager()`, `LoggingManager(LoggingConfiguration)`
  - `LoggerContext getContext()`
  - `DefaultLoggerFactory getLoggerFactory()`
  - `Logger getLogger(String name)`
  - `void reconfigure(LoggingConfiguration newConfiguration, List<LogEventHandler> handlers)`
  - `void shutdown()`

#### 10. `com.cdac.logging.core.configuration.DefaultConfiguration` (+ `DefaultConfiguration.Builder`)
- **Why created**: Immutable, thread-safe configuration object with fluent programmatic `Builder` and longest-prefix package/logger level matching.
- **Methods**:
  - `static DefaultConfiguration defaults()`, `static Builder builder()`
  - All `LoggingConfiguration` methods (`getRootLevel`, `getLevel`, `getAppenders`, `getPattern`, `getFilePath`, `getProperty`, `getLoggerLevels`, `toProperties`)
  - `Builder`: `rootLevel(LogLevel)`, `appenders(List<String>)`, `appender(String)`, `pattern(String)`, `filePath(String)`, `loggerLevel(String, LogLevel)`, `properties(Properties)`, `build()`

#### 11. `com.cdac.logging.core.configuration.ConfigurationLoader`
- **Why created**: Resolves properties from `-Dgeneric.logging.config=...`, classpath `generic-logging.properties`, `Path`, `InputStream`, or `Properties`, with JVM system property overrides.
- **Methods**:
  - `static LoggingConfiguration loadDefault()`
  - `static LoggingConfiguration load(Path filePath)`
  - `static LoggingConfiguration load(InputStream inputStream)`
  - `static LoggingConfiguration fromProperties(Properties properties)`

#### 12. `com.cdac.logging.core.filter.LevelFilter`
- **Why created**: Default `LogFilter` enforcing the configured root or per-logger `LogLevel` threshold.
- **Constructor & Methods**:
  - `LevelFilter(LoggingConfiguration configuration)`
  - `void updateConfiguration(LoggingConfiguration configuration)`
  - `boolean isEnabled(String loggerName, LogLevel level, Marker marker)`
  - `boolean accept(LogEvent event)`

#### 13. `com.cdac.logging.core.event.DefaultLogEvent` (+ `DefaultLogEvent.Builder`)
- **Why created**: Immutable value object implementing `LogEvent`, defensively copying `arguments` and capturing defaults (`Instant.now()`, current thread name).
- **Methods**:
  - `static Builder builder()`
  - All `LogEvent` getters (`getTimestamp`, `getLevel`, `getLoggerName`, `getThreadName`, `getMessage`, `getArguments`, `getThrowable`, `getMarker`, `getMdcContext`)
  - `Builder`: `timestamp`, `level`, `loggerName`, `threadName`, `message`, `arguments`, `throwable`, `marker`, `mdcContext`, `build()`

#### 14. `com.cdac.logging.core.event.LogEventDispatcher`
- **Why created**: Thread-safe fan-out dispatcher routing events to registered `LogEventHandler`s and isolating handler errors so logging failures never crash application threads.
- **Methods**:
  - `void addHandler(LogEventHandler handler)`
  - `void setHandlers(List<LogEventHandler> newHandlers)`
  - `List<LogEventHandler> getHandlers()`
  - `void dispatch(LogEvent event)`
  - `void closeAll()`

---

### `logging-backend`

#### 15. `com.cdac.logging.backend.GenericLoggingProvider`
- **Why created**: Concrete `LoggingProvider` implementation discovered via SPI; bootstraps `LoggingManager`, configures backend appenders, and registers a JVM shutdown hook.
- **Methods**:
  - `String getName()`, `String getVersion()`, `int getPriority()`
  - `synchronized void initialize()`
  - `synchronized void reconfigure(LoggingConfiguration configuration)`
  - `Logger getLogger(String name)`
  - `synchronized void shutdown()`

#### 16. `com.cdac.logging.backend.appender.ConsoleAppender`
- **Why created**: Thread-safe (`ReentrantLock`) `Appender` writing formatted log events to `PrintStream` (`System.out` by default).
- **Constructors & Methods**:
  - `ConsoleAppender()`, `ConsoleAppender(Layout)`, `ConsoleAppender(String name, Layout, PrintStream target)`
  - `getName()`, `getLayout()`, `start()`, `stop()`, `isStarted()`, `append(LogEvent)`

#### 17. `com.cdac.logging.backend.appender.FileAppender`
- **Why created**: Thread-safe (`ReentrantLock`) `Appender` writing UTF-8 formatted log events to disk, auto-creating parent directories.
- **Constructors & Methods**:
  - `FileAppender(Path filePath, Layout)`, `FileAppender(String name, Path, Layout, boolean append)`
  - `Path getFilePath()`
  - `getName()`, `getLayout()`, `start()`, `stop()`, `isStarted()`, `append(LogEvent)`

#### 18. `com.cdac.logging.backend.layout.PatternLayout`
- **Why created**: Compiles conversion patterns (`%d{...}`, `%level`, `%thread`, `%logger`, `%msg`, `%marker`, `%mdc{key}`, `%n`, `%nopex`) into fast token writers and appends exception stack traces.
- **Constructors & Methods**:
  - `PatternLayout()`, `PatternLayout(String pattern)`
  - `String getPattern()`
  - `String format(LogEvent event)`

#### 19. `com.cdac.logging.backend.formatter.MessageFormatter`
- **Why created**: Performs `{}` placeholder substitution with `\{}` escaping and deep array formatting, independent of any external library.
- **Methods**:
  - `static String format(String template, Object[] arguments)`

#### 20. `com.cdac.logging.backend.handler.BackendLogEventHandler`
- **Why created**: Implements `logging-core`'s `LogEventHandler` to start, invoke, and stop the configured list of backend `Appender`s.
- **Constructor & Methods**:
  - `BackendLogEventHandler(List<Appender> appenders)`
  - `List<Appender> getAppenders()`
  - `void handle(LogEvent event)`
  - `void close()`

#### 21. `com.cdac.logging.backend.config.BackendConfigurer`
- **Why created**: Translates `LoggingConfiguration` (`logging.appender`, `logging.pattern`, `logging.file.path`) into concrete `Layout` + `Appender` instances and binds them to `LoggingManager`.
- **Methods**:
  - `static void configure(LoggingManager manager, LoggingConfiguration configuration)`
  - `static List<Appender> createAppenders(LoggingConfiguration configuration, Layout layout)`

### `examples/basic-java-example`

#### 22. `Application`
- **Why created**: Demonstrates external consumption using only `logging-distribution` and `com.cdac.logging.*` imports.
- **Methods**: `static void main(String[] args)`, `private static void simulateFailure()`.

---

## 5. Moving to Python and Go (Same Wrapper Design)

Because the Java framework cleanly separates **API → Core → Backend** using interfaces, immutable events, and SPI discovery, we can replicate **the exact same wrapper contract** in Python and Go without wrapping Java/JVM inside non-JVM runtimes.

### Why NOT embed the Java JAR inside Python/Go?
A `.jar` requires a JVM. Forcing a Go CLI or Python FastAPI service to spin up a JVM (via JNI/JPype) just to log would add huge memory overhead and startup latency. Instead, **"the same wrapper"** means a **single unified specification & SDK family** (`generic-logging-java`, `generic-logging-py`, `generic-logging-go`) that shares:
1. Identical concepts (`Logger`, `LoggerFactory`, `LogLevel`, `LogEvent`, `Marker`, `MDC`).
2. Identical configuration keys (`logging.level`, `logging.appender`, `logging.pattern`, `logging.file.path`).
3. Identical output format (`%d{yyyy-MM-dd HH:mm:ss} [%level] [%thread] %logger - %msg%n`).

### Cross-Language Concept & API Mapping

| Concept | Java (`com.cdac.logging`) | Python (`generic_logging`) | Go (`genericlogging`) |
| --- | --- | --- | --- |
| **Logger API** | `Logger` interface | `Logger` (`typing.Protocol` / ABC) | `Logger` interface |
| **Factory** | `LoggerFactory.getLogger(App.class)` | `LoggerFactory.get_logger(__name__)` | `genericlogging.GetLogger("app")` |
| **Levels** | `LogLevel` (`TRACE`..`ERROR`, `OFF`) | `LogLevel` (`IntEnum`) | `LogLevel` (`type LogLevel int`) |
| **Log Event** | `LogEvent` interface / `DefaultLogEvent` | `LogEvent` (`@dataclass(frozen=True)`) | `LogEvent` struct |
| **MDC** | `MDC` (`ThreadLocal`) | `MDC` (`contextvars.ContextVar` — async & thread safe) | `MDC` / `WithFields(ctx)` via `context.Context` |
| **Marker** | `Marker` | `Marker` | `Marker` struct |
| **Provider SPI** | `ServiceLoader` + `META-INF/services` | `importlib.metadata.entry_points(group="generic_logging.providers")` | `RegisterProvider(p)` via `init()` blank import (like `database/sql`) |
| **Core Engine** | `logging-core` (`Registry`, `Context`, `Filter`) | `generic_logging_core` | `core` package (`Registry`, `Context`, `Filter`) |
| **Backend** | `logging-backend` (`Console`, `File`, `PatternLayout`) | `generic_logging_backend` | `backend` package (`ConsoleAppender`, `FileAppender`, `PatternLayout`) |
| **Single Distribution** | `logging-distribution` (1 shaded JAR) | `generic-logging` meta-package (`pip install generic-logging`) | `github.com/.../generic-logging` Go module (`go get ...`) |

### Proposed Polyglot Repository Layout

```text
generic-logging/
├── spec/                          # Shared cross-language contract & test vectors
│   ├── config-schema.json         # Canonical logging.* keys & pattern tokens
│   └── log-format-cases.json      # Expected formatted lines shared by Java/Py/Go tests
├── java/                          # Current Maven multi-module implementation
│   ├── logging-api/
│   ├── logging-core/
│   ├── logging-backend/
│   └── logging-distribution/
├── python/                        # Future Python implementation (PyPI wheel)
│   ├── generic_logging_api/
│   ├── generic_logging_core/
│   ├── generic_logging_backend/
│   └── pyproject.toml             # Bundles api + core + backend for `pip install`
└── go/                            # Future Go module
    ├── api/
    ├── core/
    ├── backend/
    ├── genericlogging.go          # Single public entry point (`GetLogger`)
    └── go.mod
```

### Equivalent Application Code Across All 3 Languages

**Java** (already implemented):
```java
Logger logger = LoggerFactory.getLogger(Application.class);
logger.info("User {} logged in", "alice");
```

**Python** (future `generic-logging-py`):
```python
from generic_logging import LoggerFactory, MDC

logger = LoggerFactory.get_logger(__name__)
with MDC.put_closeable("requestId", "req-1042"):
    logger.info("User {} logged in", "alice")
```

**Go** (future `generic-logging-go`):
```go
logger := genericlogging.GetLogger("Application")
ctx := genericlogging.WithMDC(context.Background(), "requestId", "req-1042")
logger.InfoCtx(ctx, "User {} logged in", "alice")
```

All three emit the exact same output line:
```text
2026-11-26 12:00:00 [INFO] [main] Application - User alice logged in
```

---

## 6. How This Single Wrapper Works in Multi-Language Projects

1. **JVM Languages (Java, Kotlin, Scala, Groovy)**:
   - Add the single `logging-distribution` JAR dependency. Every JVM service calls the exact `com.cdac.logging.LoggerFactory` API directly.
2. **Polyglot Microservices (Java + Python + Go)**:
   - Every service installs its native distribution package (`logging-distribution` JAR, `pip install generic-logging`, `go get .../generic-logging`).
   - All services share **one `generic-logging.properties` / config schema** and produce **identical log formats and MDC correlation keys (`requestId`, `traceId`)**, so log shippers (Fluent Bit, Promtail/Loki, Elasticsearch, CloudWatch) parse all languages with a single rule.
   - Switching backends later (e.g., adding an HTTP/OTLP JSON appender) requires zero application code changes in any language—only swapping or configuring the backend provider.
3. **Optional Shared-Core / Single-Engine Bridge (Advanced Option)**:
   - If a project genuinely wants *one single native implementation* rather than three language ports of `core`+`backend`, two patterns integrate cleanly with this wrapper:
     - **Sidecar / Local Socket Backend**: A lightweight `SocketAppender` / `HttpAppender` in each language's wrapper streams serialized `LogEvent` JSON payloads to one local collector process.
     - **Shared Native C-ABI Core**: Implement `core` + `backend` once in Go (`-buildmode=c-shared`) or Rust, and let thin Java (JNI / Java 22 Panama FFM), Python (`ctypes`/`cffi`), and Go wrappers delegate `LogEvent`s through it while preserving the exact `Logger` API in each language.
