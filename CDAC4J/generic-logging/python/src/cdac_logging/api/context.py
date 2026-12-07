from __future__ import annotations

from contextlib import contextmanager
from contextvars import ContextVar
from typing import Iterator

_LOG_CONTEXT: ContextVar[dict[str, str] | None] = ContextVar("cdac_log_context", default=None)


class LogContext:
    """Asyncio- and thread-safe contextual key-value store backed by contextvars."""

    @staticmethod
    def put(key: str, value: str | None) -> None:
        if not key:
            raise ValueError("Context key must not be empty")
        current = dict(_LOG_CONTEXT.get() or {})
        if value is None:
            current.pop(key, None)
        else:
            current[key] = str(value)
        _LOG_CONTEXT.set(current if current else None)

    @staticmethod
    def get(key: str) -> str | None:
        current = _LOG_CONTEXT.get()
        return current.get(key) if current else None

    @staticmethod
    def remove(key: str) -> None:
        current = _LOG_CONTEXT.get()
        if not current or key not in current:
            return
        updated = dict(current)
        updated.pop(key, None)
        _LOG_CONTEXT.set(updated if updated else None)

    @staticmethod
    def clear() -> None:
        _LOG_CONTEXT.set(None)

    @staticmethod
    def copy() -> dict[str, str]:
        current = _LOG_CONTEXT.get()
        return dict(current) if current else {}

    @staticmethod
    def set_context_map(values: dict[str, str] | None) -> None:
        if not values:
            _LOG_CONTEXT.set(None)
        else:
            _LOG_CONTEXT.set({str(k): str(v) for k, v in values.items() if v is not None})

    @staticmethod
    @contextmanager
    def bind(**values: str | None) -> Iterator[None]:
        """Temporarily binds context keys for the current sync or async scope."""
        previous = _LOG_CONTEXT.get()
        merged = dict(previous or {})
        for k, v in values.items():
            if v is None:
                merged.pop(k, None)
            else:
                merged[k] = str(v)
        token = _LOG_CONTEXT.set(merged if merged else None)
        try:
            yield
        finally:
            _LOG_CONTEXT.reset(token)
