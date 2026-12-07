from __future__ import annotations

import sys
from threading import RLock
from typing import Protocol, runtime_checkable

from ..api.event import LogEvent


@runtime_checkable
class LogEventHandler(Protocol):
    def handle(self, event: LogEvent) -> None: ...
    def close(self) -> None: ...


class LogEventDispatcher:
    def __init__(self) -> None:
        self._lock = RLock()
        self._handlers: list[LogEventHandler] = []

    def add_handler(self, handler: LogEventHandler) -> None:
        with self._lock:
            self._handlers.append(handler)

    def set_handlers(self, handlers: list[LogEventHandler]) -> None:
        with self._lock:
            old = list(self._handlers)
            self._handlers = list(handlers)
        for h in old:
            if h not in handlers:
                self._safe_close(h)

    def dispatch(self, event: LogEvent) -> None:
        with self._lock:
            snapshot = list(self._handlers)
        for h in snapshot:
            try:
                h.handle(event)
            except Exception as ex:
                print(f"[cdac-logging] Error in LogEventHandler: {ex}", file=sys.stderr)

    def close_all(self) -> None:
        with self._lock:
            snapshot = list(self._handlers)
            self._handlers.clear()
        for h in snapshot:
            self._safe_close(h)

    @staticmethod
    def _safe_close(handler: LogEventHandler) -> None:
        try:
            handler.close()
        except Exception as ex:
            print(f"[cdac-logging] Error closing LogEventHandler: {ex}", file=sys.stderr)
