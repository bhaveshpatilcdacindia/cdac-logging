from __future__ import annotations

import logging
from typing import Any

from ..api.factory import LoggerFactory
from ..api.levels import LogLevel
from ..core.manager import LoggingManager


class StdlibLoggingHandler(logging.Handler):
    """Bridges Python's standard library logging module into CDAC logging."""

    _LEVEL_MAP = {
        logging.DEBUG: LogLevel.DEBUG,
        logging.INFO: LogLevel.INFO,
        logging.WARNING: LogLevel.WARN,
        logging.ERROR: LogLevel.ERROR,
        logging.CRITICAL: LogLevel.ERROR,
    }

    def __init__(self, manager: LoggingManager | None = None) -> None:
        super().__init__(level=logging.NOTSET)
        self._manager = manager

    def emit(self, record: logging.LogRecord) -> None:
        try:
            target = (
                self._manager.get_logger(record.name)
                if self._manager is not None
                else LoggerFactory.get_logger(record.name)
            )
            level = self._map_level(record.levelno)
            if not target.is_enabled(level):
                return
            exc = record.exc_info[1] if record.exc_info and record.exc_info[1] is not None else None
            extra_fields: dict[str, Any] = {}
            if hasattr(record, "fields") and isinstance(record.fields, dict):
                extra_fields = dict(record.fields)
            target.log(level, record.getMessage(), fields=extra_fields, exc_info=exc)
        except Exception:
            self.handleError(record)

    @classmethod
    def _map_level(cls, levelno: int) -> LogLevel:
        if levelno <= 5:
            return LogLevel.TRACE
        if levelno < logging.INFO:
            return LogLevel.DEBUG
        if levelno < logging.WARNING:
            return LogLevel.INFO
        if levelno < logging.ERROR:
            return LogLevel.WARN
        return LogLevel.ERROR


def install_stdlib_bridge(
    manager: LoggingManager | None = None,
    root_logger: logging.Logger | None = None,
    clear_existing: bool = True,
) -> StdlibLoggingHandler:
    target = root_logger or logging.getLogger()
    if clear_existing:
        target.handlers.clear()
    handler = StdlibLoggingHandler(manager)
    target.addHandler(handler)
    target.setLevel(logging.DEBUG)
    return handler
