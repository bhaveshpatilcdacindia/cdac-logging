from __future__ import annotations

from typing import Any, Protocol, runtime_checkable

from .levels import LogLevel
from .marker import Marker


@runtime_checkable
class ContextProvider(Protocol):
    def get_context(self) -> dict[str, str]: ...


@runtime_checkable
class Logger(Protocol):
    @property
    def name(self) -> str: ...

    def is_enabled(self, level: LogLevel) -> bool: ...
    def is_trace_enabled(self) -> bool: ...
    def is_debug_enabled(self) -> bool: ...
    def is_info_enabled(self) -> bool: ...
    def is_warn_enabled(self) -> bool: ...
    def is_error_enabled(self) -> bool: ...

    def trace(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None: ...

    def debug(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None: ...

    def info(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None: ...

    def warn(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None: ...

    def error(
        self,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None: ...

    def log(
        self,
        level: LogLevel,
        message: str,
        *args: Any,
        fields: dict[str, Any] | None = None,
        marker: Marker | None = None,
        exc_info: BaseException | bool | None = None,
    ) -> None: ...


@runtime_checkable
class LoggingProvider(Protocol):
    @property
    def name(self) -> str: ...

    @property
    def version(self) -> str: ...

    @property
    def priority(self) -> int: ...

    def initialize(self) -> None: ...
    def shutdown(self) -> None: ...
    def get_logger(self, name: str) -> Logger: ...
