from __future__ import annotations

from importlib.metadata import entry_points
from threading import RLock
from typing import Any

from .levels import LogLevel
from .logger import Logger, LoggingProvider
from .marker import Marker


class _NopLogger:
    def __init__(self, name: str) -> None:
        self._name = name

    @property
    def name(self) -> str:
        return self._name

    def is_enabled(self, level: LogLevel) -> bool:
        return False

    def is_trace_enabled(self) -> bool:
        return False

    def is_debug_enabled(self) -> bool:
        return False

    def is_info_enabled(self) -> bool:
        return False

    def is_warn_enabled(self) -> bool:
        return False

    def is_error_enabled(self) -> bool:
        return False

    def trace(self, message: str, *args: Any, **kwargs: Any) -> None:
        pass

    def debug(self, message: str, *args: Any, **kwargs: Any) -> None:
        pass

    def info(self, message: str, *args: Any, **kwargs: Any) -> None:
        pass

    def warn(self, message: str, *args: Any, **kwargs: Any) -> None:
        pass

    def error(self, message: str, *args: Any, **kwargs: Any) -> None:
        pass

    def log(self, level: LogLevel, message: str, *args: Any, marker: Marker | None = None, **kwargs: Any) -> None:
        pass


class _NopProvider:
    name = "nop"
    version = "1.0.0"
    priority = -1

    def initialize(self) -> None:
        pass

    def shutdown(self) -> None:
        pass

    def get_logger(self, name: str) -> Logger:
        return _NopLogger(name)


class LoggerFactory:
    """Entry point discovering a LoggingProvider via Python entry_points or default backend."""

    _lock = RLock()
    _provider: LoggingProvider | None = None

    @classmethod
    def get_logger(cls, name: str | type[Any]) -> Logger:
        if isinstance(name, type):
            resolved = f"{name.__module__}.{name.__qualname__}"
        else:
            resolved = str(name or "").strip()
        if not resolved:
            raise ValueError("Logger name must not be blank")
        return cls.get_provider().get_logger(resolved)

    @classmethod
    def get_provider(cls) -> LoggingProvider:
        if cls._provider is not None:
            return cls._provider
        with cls._lock:
            if cls._provider is None:
                cls._provider = cls._discover_provider()
            return cls._provider

    @classmethod
    def set_provider(cls, provider: LoggingProvider | None) -> None:
        with cls._lock:
            if cls._provider is not None:
                cls._provider.shutdown()
            cls._provider = provider
            if provider is not None:
                provider.initialize()

    @classmethod
    def reset(cls) -> None:
        cls.set_provider(None)

    @classmethod
    def _discover_provider(cls) -> LoggingProvider:
        discovered: list[LoggingProvider] = []
        try:
            eps = entry_points(group="cdac_logging.providers")
            for ep in eps:
                loaded = ep.load()
                provider = loaded() if callable(loaded) else loaded
                discovered.append(provider)
        except Exception:
            pass

        if not discovered:
            try:
                from ..backend.provider import GenericLoggingProvider

                discovered.append(GenericLoggingProvider())
            except Exception:
                return _NopProvider()

        discovered.sort(key=lambda p: getattr(p, "priority", 0), reverse=True)
        selected = discovered[0]
        selected.initialize()
        return selected
