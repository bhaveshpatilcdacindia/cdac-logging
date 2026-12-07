from __future__ import annotations

from typing import Protocol, runtime_checkable

from ..api.event import LogEvent
from ..api.levels import LogLevel
from ..api.marker import Marker
from .configuration import LoggingConfiguration


@runtime_checkable
class LogFilter(Protocol):
    def is_enabled(self, logger_name: str, level: LogLevel, marker: Marker | None) -> bool: ...
    def accept(self, event: LogEvent) -> bool: ...


class LevelFilter:
    def __init__(self, configuration: LoggingConfiguration) -> None:
        self._configuration = configuration

    def update_configuration(self, configuration: LoggingConfiguration) -> None:
        self._configuration = configuration

    def is_enabled(self, logger_name: str, level: LogLevel, marker: Marker | None) -> bool:
        threshold = self._configuration.get_level(logger_name)
        return level.is_enabled_for(threshold)

    def accept(self, event: LogEvent) -> bool:
        return self.is_enabled(event.logger_name, event.level, event.marker)


class MarkerFilter:
    def __init__(self, marker_name: str, mode: str = "ALLOW") -> None:
        if not marker_name or not marker_name.strip():
            raise ValueError("marker_name must not be blank")
        self._marker_name = marker_name.strip()
        self._mode = mode.strip().upper()

    def is_enabled(self, logger_name: str, level: LogLevel, marker: Marker | None) -> bool:
        if marker is None:
            return self._mode == "DENY"
        matched = marker.name == self._marker_name
        return matched if self._mode == "ALLOW" else not matched

    def accept(self, event: LogEvent) -> bool:
        return self.is_enabled(event.logger_name, event.level, event.marker)


class FieldFilter:
    def __init__(self, field_key: str, expected_value: str | None = None, mode: str = "ALLOW") -> None:
        if not field_key or not field_key.strip():
            raise ValueError("field_key must not be blank")
        self._field_key = field_key.strip()
        self._expected_value = expected_value
        self._mode = mode.strip().upper()

    def is_enabled(self, logger_name: str, level: LogLevel, marker: Marker | None) -> bool:
        return True

    def accept(self, event: LogEvent) -> bool:
        actual = event.fields.get(self._field_key)
        if self._expected_value is None:
            matched = actual is not None
        else:
            matched = actual is not None and str(actual) == self._expected_value
        return matched if self._mode == "ALLOW" else not matched
