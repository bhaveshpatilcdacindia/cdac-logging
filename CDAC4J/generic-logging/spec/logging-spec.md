# CDAC Generic Logging Framework — Formal Cross-Language Specification (v1.0)

## 1. Purpose & Design Goals

This specification defines the language-agnostic contracts, semantics, configuration format, canonical event schema, and extensibility model implemented identically across **Java**, **Python**, and **Go** (and extensible to future languages such as JavaScript, Rust, or C#).

All implementations **MUST** share identical semantics while exposing **idiomatic public APIs** for each host language.

---

## 2. Severity Levels (`LogLevel`)

| Name | Numeric Severity | Semantics |
| --- | --- | --- |
| `TRACE` | `100` | Fine-grained diagnostic tracing |
| `DEBUG` | `200` | Developer debugging events |
| `INFO` | `300` | Normal operational milestones |
| `WARN` | `400` | Unexpected conditions that do not abort work |
| `ERROR` | `500` | Failures impacting an operation or request |
| `OFF` | `2147483647` | Disables all logging when used as threshold |

**Threshold Rule**: An event at level `E` is enabled under threshold `T` if and only if `T != OFF`, `E != OFF`, and `severity(E) >= severity(T)`.

---

## 3. Logger Naming & Hierarchy Resolution

Logger names use dot-separated segments (e.g., `com.cdac.order.OrderService` or `cdac.order.service`).

Given a logger name `L` and configured logger levels map `M`:
1. If `L` exists verbatim in `M`, return `M[L]`.
2. Iteratively strip the rightmost `.segment` from `L` and check `M` (longest-prefix match).
3. If no prefix matches, return `logging.level` (root level, default `INFO`).

---

## 4. Pipeline & Evaluation Order

Every language runtime executes this exact sequence:
1. **Pre-filter Check**: Evaluate `LevelFilter` (using longest-prefix logger threshold) and registered `LogFilter.isEnabled(logger, level, marker)`. If `false`, short-circuit immediately without formatting or allocating event objects.
2. **Event Construction**: Capture UTC `timestamp`, `level`, `logger`, `message` (resolved `{}` placeholders) + `template`, `arguments`, `fields`, `marker`, `context` snapshot, `error` (if any), and `runtime` metadata (`language`, `thread`).
3. **Processor Chain**: Execute registered `LogEventProcessor` instances in order (e.g., correlation ID extraction/enrichment, field redaction). Processors may return a modified event or `null`/drop to suppress.
4. **Post-filter Evaluation**: Evaluate `LogFilter.accept(event)` across all filters. If any returns `false`, drop the event.
5. **Dispatch to Appenders**: Forward the event to each enabled `Appender` whose own optional threshold (`appender.level`) permits `event.level`. Each `Appender` formats the event via its configured `Layout` (`pattern` or `json` or custom) and writes atomically (thread/goroutine safe).

---

## 5. Message Formatting (`{}` Placeholders)

- Unescaped `{}` placeholders are replaced left-to-right with stringified positional arguments.
- `\{}` renders as literal `{}`.
- `\\{}` renders as literal `\` followed by the formatted argument.
- Extra arguments beyond the placeholder count are ignored by text formatting (except in Java's legacy varargs overload where a single trailing `Throwable` beyond the placeholder count populates `error`).
- Missing arguments leave remaining `{}` placeholders literal.

---

## 6. Correlation & Contextual Logging

- Every log event may carry a `context` map (`string -> string`).
- In **Java**, default `ContextProvider` reads `MDC` (`ThreadLocal`).
- In **Python**, default `ContextProvider` reads `contextvars.ContextVar` (safe across both threads and `asyncio` coroutines).
- In **Go**, context flows explicitly via `context.Context` (`WithContext` / `WithCorrelationID` passed to `*Ctx` methods), with zero hidden goroutine-local globals.
- If `context` contains the configured `logging.correlationKey` (default: `correlationId`), its value **MUST** be surfaced in `LogEvent.correlationId` (and in `JsonLayout`'s top-level `correlationId`).

---

## 7. Exception / Error Semantics

When an exception/error is attached to a log event:
- `error.type`: Language runtime class/error type name (e.g., `IllegalStateException`, `ValueError`, `*errors.errorString` / custom struct name).
- `error.message`: Error message string (`throwable.getMessage()`, `str(exc)`, `err.Error()`).
- `error.stacktrace`: Stack trace string (non-empty when stack capture is available).
- In **PatternLayout** (unless `%nopex` is specified), the stack trace is appended on following lines after the formatted message.
- In **JsonLayout**, `error` is serialized as an object `{ "type": ..., "message": ..., "stacktrace": ... }` and omitted when no error is attached.

---

## 8. Configuration Discovery & Precedence

1. Explicit programmatic `LoggingConfiguration` or explicit file path passed to loader.
2. Path specified by `CDAC_LOGGING_CONFIG` env var or `-Dcdac.logging.config` (Java fallback: `-Dgeneric.logging.config`).
3. Working directory / classpath resource lookup in order:
   - `cdac-logging.yaml`
   - `cdac-logging.yml`
   - `cdac-logging.properties`
   - `generic-logging.properties` *(backward-compatibility fallback)*
4. Overrides from environment variables / JVM system properties:
   - `CDAC_LOGGING_LEVEL` / `logging.level`
   - `CDAC_LOGGING_APPENDER` / `logging.appender`
   - `CDAC_LOGGING_PATTERN` / `logging.pattern`
   - `CDAC_LOGGING_FILE_PATH` / `logging.file.path`
5. Built-in defaults (`level=INFO`, `console` appender, `pattern` layout).

---

## 9. Rolling-File Policy Semantics

A `rolling-file` appender writes to `filePath` and enforces:
- **`maxFileSize`**: Byte threshold (supports `B`, `KB`, `MB`, `GB`, case-insensitive; e.g., `512B`, `10MB`). Before writing an event whose serialized byte length would cause the active file to exceed `maxFileSize` (when current file size > 0), rotate files.
- **`maxHistory`**: Maximum number of archived backup files retained (e.g., `3` keeps `.1`, `.2`, `.3`; oldest beyond `maxHistory` is deleted).
- **Archive naming**: Driven by `fileNamePattern` using `%i` (1-based index, `.1` is most recent) and optional `%d{yyyy-MM-dd}` date token. Default when omitted: `<stem>-%i<ext>` (e.g., `application-1.log`, `application-2.log`).
- **`rollOnDate`**: When `true`, rotates when the local/UTC calendar day changes in addition to size checks.

---

## 10. Extensibility Contracts

Every language exposes idiomatic registration for six extension points:
1. **Appender** (`console`, `file`, `rolling-file`, custom)
2. **Layout / Formatter** (`pattern`, `json`, custom)
3. **Filter** (`level`, `marker`, `field`, custom)
4. **ConfigurationProvider** (`yaml`, `properties`, `env`, custom)
5. **ContextProvider** (contextual key-value extraction)
6. **LogEventProcessor** (`correlation`, `redaction`, custom pre-dispatch enrichment/transformation)
