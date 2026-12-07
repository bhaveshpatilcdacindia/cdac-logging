# Cross-Language Feature Parity & Extensibility Matrix

This document tracks parity across **Java 17+**, **Python 3.10+**, and **Go 1.21+** against `spec/logging-spec.md`.

## 1. Core Feature Parity

| Feature | Java (`com.cdac.logging`) | Python (`cdac_logging`) | Go (`github.com/cdac/logging`) | Status |
| --- | --- | --- | --- | --- |
| Levels (`TRACE..ERROR, OFF`) | `LogLevel` | `LogLevel(IntEnum)` | `api.Level` | Full Parity |
| Hierarchical logger resolution | `DefaultConfiguration.getLevel` | `LoggingConfiguration.get_level` | `core.Config.ResolveLevel` | Full Parity |
| `{}` placeholder & `\{}` escaping | `MessageFormatter` | `format_message` | `backend.FormatMessage` | Full Parity |
| YAML + Properties + Env config | `ConfigurationLoader` + `YamlSubsetParser` | `ConfigurationLoader` + `yaml_parser` | `core.LoadConfigDefault` + `ParseYAMLObject` | Full Parity |
| Canonical `PatternLayout` tokens | `PatternLayout` | `PatternLayout` | `backend.PatternLayout` | Full Parity |
| Canonical `JsonLayout` (NDJSON) | `JsonLayout` | `JsonLayout` | `backend.JsonLayout` | Full Parity |
| Correlation & context propagation | `MDC` (`ThreadLocal`) + `ContextProvider` | `LogContext` (`contextvars`) — sync & `asyncio` | `api.WithCorrelationID` / `context.Context` | Full Parity |
| Structured fields & `Marker` | `Logger.atInfo().field(...).marker(...)` | `logger.info(..., fields=..., marker=...)` | `logger.Log(ctx, ..., WithFields, WithMarker)` | Full Parity |
| Exception / error normalization | `Throwable` (`type`, `message`, `stacktrace`) | `exc_info` (`ErrorInfo`) | `err error` + `runtime.Stack` (`ErrorInfo`) | Full Parity |
| Rolling-file policy (size + date + maxHistory) | `RollingFileAppender` + `RollingPolicy` | `RollingFileAppender` + `RollingPolicy` | `RollingFileAppender` + `RollingPolicy` | Full Parity |
| Per-appender level threshold | `BackendLogEventHandler.AppenderBinding` | `BackendLogEventHandler._AppenderBinding` | `backend.Handler` (`AppenderBinding`) | Full Parity |
| Standard ecosystem integration | Direct API (zero SLF4J/Log4j dep) | `StdlibLoggingHandler` (`logging.Handler`) | `SlogBridge` (`log/slog.Handler`) | Full Parity |

## 2. Extensibility Points

| Extension Point | Java | Python | Go |
| --- | --- | --- | --- |
| Custom Appender | `PluginRegistry.registerAppender(...)` | `PluginRegistry.register_appender(...)` | `mgr.Registry().RegisterAppender(...)` |
| Custom Layout / Formatter | `PluginRegistry.registerLayout(...)` | `PluginRegistry.register_layout(...)` | `mgr.Registry().RegisterLayout(...)` |
| Custom Filter | `PluginRegistry.registerFilter(...)` / `LoggerContext.addFilter` | `PluginRegistry.register_filter(...)` / `context.add_filter` | `mgr.Registry().RegisterFilter(...)` / `ctx.AddFilter` |
| Custom Processor | `PluginRegistry.registerProcessor(...)` / `LoggerContext.addProcessor` | `PluginRegistry.register_processor(...)` / `context.add_processor` | `mgr.Registry().RegisterProcessor(...)` / `ctx.AddProcessor` |
| Custom Config Provider | `ConfigurationLoader.registerProvider(...)` | `ConfigurationLoader.register_provider(...)` | `core.LoadConfigDefault(providers...)` |
| Custom Context Provider | `LoggerContext.setContextProvider(...)` | `context.set_context_provider(...)` | `ctx.SetContextProvider(...)` |
| Backend SPI | `ServiceLoader<LoggingProvider>` | `importlib.metadata` entry points (`cdac_logging.providers`) | `api.Logger` / `core.LoggerContext` constructor injection |

## 3. Running Cross-Language Compatibility Tests

```bash
# 1. Build Java & run Java compatibility tests
mvn clean install

# 2. Run Python unit & compatibility tests
python -m unittest discover -s python/tests -v

# 3. Run Go tests (when Go 1.21+ is installed)
cd go && go test ./...

# 4. Run cross-language normalized parity runner (compares Java + Python + Go outputs)
python tests/compatibility/run_compat.py
```
