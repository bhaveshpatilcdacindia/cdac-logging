from __future__ import annotations

import sys
import threading
import traceback
from datetime import datetime, timezone
from typing import Any, Callable

from ..api.context import LogContext
from ..api.event import ErrorInfo, LogEvent
from ..api.levels import LogLevel
from ..api.logger import ContextProvider, Logger
from ..api.marker import Marker
from .configuration import ConfigurationLoader, LoggingConfiguration
from .dispatcher import LogEventDispatcher, LogEventHandler
from .filters import LevelFilter, LogFilter
from .processors import LogEventProcessor


class _DefaultContextProvider:
    def get_context(self) -> dict[str, str]:
        return LogContext.copy()


class LoggerRegistry:
    def __init__(self) -> None:
        self._lock = threading.RLock()
        self._loggers: dict[str, Logger] = {}

    def get_or_create(self, name: str, creator: Callable[[str], Logger]) -> Logger:
        if not name or not name.strip():
            raise ValueError("Logger name must not be blank")
        with self._lock:
            existing = self._loggers.get(name)
            if existing is None:
                existing = creator(name)
                self._loggers[name] = existing
            return existing

    def clear(self) -> None:
        with self._lock:
            self._loggers.clear()


class LoggerContext:
    def __init__(self, configuration: LoggingConfiguration | None = None) -> None:
        self._configuration = configuration or LoggingConfiguration()
        self._registry = LoggerRegistry()
        self._level_filter = LevelFilter(self._configuration)
        self._filters: list[LogFilter] = [self._level_filter]
        self._processors: list[LogEventProcessor] = []
        self._context_provider: ContextProvider = _DefaultContextProvider()
        self._dispatcher = LogEventDispatcher()
        self._lock = threading.RLock()

    @property
    def configuration(self) -> LoggingConfiguration:
        return self._configuration

    @property
    def registry(self) -> LoggerRegistry:
        return self._registry

    def update_configuration(self, new_configuration: LoggingConfiguration) -> None:
        with self._lock:
            self._configuration = new_configuration
            self._level_filter.update_configuration(new_configuration)

    def set_context_provider(self, provider: ContextProvider) -> None:
        self._context_provider = provider

    def capture_context(self) -> dict[str, str]:
        return dict(self._context_provider.get_context() or {})

    def add_filter(self, log_filter: LogFilter) -> None:
        with self._lock:
            self._filters.append(log_filter)

    def set_filters(self, custom_filters: list[LogFilter]) -> None:
        with self._lock:
            self._filters = [self._level_filter] + [
                f for f in custom_filters if not isinstance(f, LevelFilter)
            ]

    def add_processor(self, processor: LogEventProcessor) -> None:
        with self._lock:
            self._processors.append(processor)

    def set_processors(self, processors: list[LogEventProcessor]) -> None:
        with self._lock:
            self._processors = list(processors)

    def add_handler(self, handler: LogEventHandler) -> None:
        self._dispatcher.add_handler(handler)

    def set_handlers(self, handlers: list[LogEventHandler]) -> None:
        self._dispatcher.set_handlers(handlers)

    def is_enabled(self, logger_name: str, level: LogLevel, marker: Marker | None = None) -> bool:
        with self._lock:
            filters = list(self._filters)
        return all(f.is_enabled(logger_name, level, marker) for f in filters)

    def dispatch(self, event: LogEvent) -> None:
        with self._lock:
            processors = list(self._processors)
            filters = list(self._filters)

        current: LogEvent | None = event
        for p in processors:
            current = p.process(current)
            if current is None:
                return
        for f in filters:
            if not f.accept(current):
                return
        self._dispatcher.dispatch(current)

    def shutdown(self) -> None:
        self._dispatcher.close_all()
        self._registry.clear()


class DefaultLogger:
    def __init__(self, name: str, context: LoggerContext) -> None:
        self._name = name
        self._context = context

    @property
    def name(self) -> str:
        return self._name

    def is_enabled(self, level: LogLevel) -> bool:
        return self._context.is_enabled(self._name, level, None)

    def is_trace_enabled(self) -> bool:
        return self.is_enabled(LogLevel.TRACE)

    def is_debug_enabled(self) -> bool:
        return self.is_enabled(LogLevel.DEBUG)

    def is_info_enabled(self) -> bool:
        return self.is_enabled(LogLevel.INFO)

    def is_warn_enabled(self) -> bool:
        return self.is_enabled(LogLevel.WARN)

    def is_error_enabled(self) -> bool:
        return self.is_enabled(LogLevel.ERROR)

    def trace(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None:
        self.log(LogLevel.TRACE, message, *args, fields=fields, marker=marker, exc_info=exc_info)

    def debug(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None:
        self.log(LogLevel.DEBUG, message, *args, fields=fields, marker=marker, exc_info=exc_info)

    def info(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None:
        self.log(LogLevel.INFO, message, *args, fields=fields, marker=marker, exc_info=exc_info)

    def warn(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None:
        self.log(LogLevel.WARN, message, *args, fields=fields, marker=marker, exc_info=exc_info)

    def error(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None:
        self.log(LogLevel.ERROR, message, *args, fields=fields, marker=marker, exc_info=exc_info)

    def log(
        self,
        level: LogLevel,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None:
        if level == LogLevel.OFF or not self._context.is_enabled(self._name, level, marker):
            return

        ctx = self._context.capture_context()
        corr_key = self._context.configuration.correlation_key
        corr_id = ctx.get(corr_key)

        error_info = _build_error_info(exc_info)

        event = LogEvent(
            level=level,
            logger_name=self._name,
            message=message,
            timestamp=datetime.now(timezone.utc),
            thread_name=threading.current_thread().name,
            arguments=tuple(args),
            error=error_info,
            marker=marker,
            context=ctx,
            fields=dict(fields) if fields else {},
            correlation_id=corr_id,
        )
        self._context.dispatch(event)


def _build_error_info(exc_info: BaseException | bool | None) -> ErrorInfo | None:
    if exc_info is None or exc_info is False:
        return None
    if exc_info is True:
        exc_type, exc_val, exc_tb = sys.exc_info()
        if exc_val is None:
            return None
        trace = "".join(traceback.format_exception(exc_type, exc_val, exc_tb)).strip()
        return ErrorInfo(type(exc_val).__name__, str(exc_val), trace)
    trace = "".join(traceback.format_exception(type(exc_info), exc_info, exc_info.__traceback__)).strip()
    if not trace:
        trace = f"{type(exc_info).__name__}: {exc_info}"
    return ErrorInfo(type(exc_info).__name__, str(exc_info), trace)


class LoggingManager:
    def __init__(self, configuration: LoggingConfiguration | None = None) -> None:
        cfg = configuration if configuration is not None else ConfigurationLoader.load_default()
        self._context = LoggerContext(cfg)

    @property
    def context(self) -> LoggerContext:
        return self._context

    def get_logger(self, name: str) -> Logger:
        return self._context.registry.get_or_create(name, lambda n: DefaultLogger(n, self._context))

    def reconfigure(
        self,
        new_configuration: LoggingConfiguration,
        handlers: list[LogEventHandler] | None = None,
        filters: list[LogFilter] | None = None,
        processors: list[LogEventProcessor] | None = None,
    ) -> None:
        self._context.update_configuration(new_configuration)
        if filters is not None:
            self._context.set_filters(filters)
        if processors is not None:
            self._context.set_processors(processors)
        if handlers is not None:
            self._context.set_handlers(handlers)

    def shutdown(self) -> None:
        self._context.shutdown()
