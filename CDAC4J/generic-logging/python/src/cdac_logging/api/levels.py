from __future__ import annotations

from enum import IntEnum


class LogLevel(IntEnum):
    """Canonical severity levels matching spec/logging-spec.md."""

    TRACE = 100
    DEBUG = 200
    INFO = 300
    WARN = 400
    ERROR = 500
    OFF = 2147483647

    def is_enabled_for(self, threshold: LogLevel | None) -> bool:
        if threshold is None or threshold == LogLevel.OFF or self == LogLevel.OFF:
            return False
        return int(self) >= int(threshold)

    @classmethod
    def parse(cls, value: str | None, fallback: LogLevel | None = None) -> LogLevel | None:
        if value is None or not str(value).strip():
            return fallback
        normalized = str(value).strip().upper()
        if normalized == "WARNING":
            normalized = "WARN"
        elif normalized == "CRITICAL" or normalized == "FATAL":
            normalized = "ERROR"
        try:
            return cls[normalized]
        except KeyError:
            return fallback
