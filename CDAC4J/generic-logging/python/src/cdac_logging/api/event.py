from __future__ import annotations

from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Any

from .levels import LogLevel
from .marker import Marker


@dataclass(frozen=True)
class ErrorInfo:
    """Normalized exception/error representation matching spec/log-event-schema.json."""

    error_type: str
    message: str
    stacktrace: str = ""


@dataclass(frozen=True)
class LogEvent:
    """Immutable log event flowing through processors, filters, and appenders."""

    level: LogLevel
    logger_name: str
    message: str
    timestamp: datetime = field(default_factory=lambda: datetime.now(timezone.utc))
    thread_name: str = "MainThread"
    arguments: tuple[Any, ...] = ()
    error: ErrorInfo | None = None
    marker: Marker | None = None
    context: dict[str, str] = field(default_factory=dict)
    fields: dict[str, Any] = field(default_factory=dict)
    correlation_id: str | None = None
