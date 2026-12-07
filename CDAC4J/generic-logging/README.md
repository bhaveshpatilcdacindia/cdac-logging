# Generic Logging Framework

A generic, extensible, dependency-light logging framework designed around a clean separation between a public logging abstraction (inspired by SLF4J) and a modular implementation backend (inspired by Log4j 2).

The initial implementation targets **Java 17+**, with a conceptual API and architecture designed to translate cleanly to **Python** and **Golang** in future phases.

For a complete inventory of every interface, enum, class, and method—plus the Python/Go migration plan and multi-language usage guide—see [ARCHITECTURE.md](ARCHITECTURE.md).

---

## Architecture & Module Dependency Graph

### Compile-Time Dependency Graph (Acyclic DAG)

```text
examples/basic-java-example
        │
        ▼
logging-distribution  (Single shaded JAR artifact)
   ├──▶ logging-backend
   │       ├──▶ logging-core
   │       └──▶ logging-api
   ├──▶ logging-core
   │       └──▶ logging-api
   └──▶ logging-api   (Zero runtime dependencies)
```

Every edge points strictly downward (`example -> distribution -> backend -> core -> api`), guaranteeing **zero circular dependencies**.

### Runtime Dispatch Flow

```text
Application
    │
    ▼
Logger / LoggerFactory (logging-api)
    │  ServiceLoader<LoggingProvider>
    ▼
LoggingProvider SPI (logging-api)
    │
    ▼
GenericLoggingProvider (logging-backend)
    │
    ▼
LoggingManager / LoggerContext / DefaultLogger (logging-core)
    │  LogEventHandler abstraction
    ▼
BackendLogEventHandler (logging-backend)
    │
    ▼
Appender (ConsoleAppender / FileAppender) + PatternLayout
```

---

## Modules

| Module | Package Root | Responsibility |
| --- | --- | --- |
| `logging-api` | `com.cdac.logging` | Public API (`Logger`, `LoggerFactory`, `LogLevel`, `LogEvent`, `Marker`, `MDC`), `spi.LoggingProvider`, and `exception.LoggingException`. Zero dependencies. |
| `logging-core` | `com.cdac.logging.core` | Logger registry/caching, `LoggerContext`, `LoggingManager`, properties configuration loading, level filtering, and `LogEventHandler` dispatch. |
| `logging-backend` | `com.cdac.logging.backend` | SPI provider (`GenericLoggingProvider`), `ConsoleAppender`, `FileAppender`, `PatternLayout`, `{}` `MessageFormatter`, and backend configurer. |
| `logging-distribution` | — | Packages `logging-api`, `logging-core`, and `logging-backend` into a single shaded JAR with `META-INF/services` merged. |
| `examples/basic-java-example` | — | Sample Java application consuming only `logging-distribution`. |

---

## Quick Start

### 1. Build & Install

Requires **Java 17+** and **Maven 3.8+**:

```bash
mvn clean install
```

### 2. Maven Dependency

Add the single distribution JAR to your project:

```xml
<dependency>
    <groupId>com.cdac.logging</groupId>
    <artifactId>logging-distribution</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

### 3. Usage Example

```java
import com.cdac.logging.Logger;
import com.cdac.logging.LoggerFactory;

public class Application {

    private static final Logger logger =
            LoggerFactory.getLogger(Application.class);

    public static void main(String[] args) {
        logger.info("Hello from Generic Logging Framework");
    }
}
```

Example console output:

```text
2026-11-26 12:00:00 [INFO] [main] Application - Hello from Generic Logging Framework
```

### 4. Run the Example App

After `mvn clean install`:

```bash
java -cp "examples/basic-java-example/target/classes;logging-distribution/target/logging-distribution-1.0.0-SNAPSHOT.jar" Application
```

*(On Linux/macOS, replace `;` with `:` in `-cp`.)*

---

## Configuration

Place `generic-logging.properties` on the classpath (or pass `-Dgeneric.logging.config=/path/to/file.properties`):

```properties
logging.level=INFO
logging.appender=CONSOLE
logging.pattern=%d{yyyy-MM-dd HH:mm:ss} [%level] [%thread] %logger - %msg%n
logging.file.path=logs/application.log
```

Supported properties:
- `logging.level`: Root log level (`TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR`, `OFF`).
- `logging.level.<logger-or-package>`: Per-package or per-logger threshold override (e.g., `logging.level.com.myapp.db=DEBUG`).
- `logging.appender`: Comma-separated list of appenders (`CONSOLE`, `FILE`, or `CONSOLE,FILE`).
- `logging.pattern`: Pattern supporting `%d{...}`, `%level`, `%thread`, `%logger`, `%msg`, `%marker`, `%mdc{key}`, `%n`, and automatic stack-trace printing (`%nopex` to suppress).
- `logging.file.path`: Target path when `FILE` appender is enabled.

---

## Cross-Language Roadmap

- **Phase 1 (Current)**: Java 17+ API, core lifecycle, properties configuration, console & file appenders, single-JAR distribution.
- **Phase 2**: Python & Go API/provider implementations sharing the same `Logger`, `LogLevel`, `LogEvent`, `Marker`, `MDC`, and pattern concepts.
- **Phase 3**: YAML configuration, asynchronous appenders, rolling file appenders, and HTTP/database/cloud appenders.
