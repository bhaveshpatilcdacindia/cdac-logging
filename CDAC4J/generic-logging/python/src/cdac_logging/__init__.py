from .api import (
    ContextProvider,
    ErrorInfo,
    LogContext,
    LogEvent,
    LogLevel,
    Logger,
    LoggerFactory,
    LoggingProvider,
    Marker,
)
from .core import ConfigurationLoader, LoggingConfiguration, LoggingManager
from .integrations import StdlibLoggingHandler, install_stdlib_bridge


def get_logger(name: str | type) -> Logger:
    return LoggerFactory.get_logger(name)


__all__ = [
    "ConfigurationLoader",
    "ContextProvider",
    "ErrorInfo",
    "LogContext",
    "LogEvent",
    "LogLevel",
    "Logger",
    "LoggerFactory",
    "LoggingConfiguration",
    "LoggingManager",
    "LoggingProvider",
    "Marker",
    "StdlibLoggingHandler",
    "get_logger",
    "install_stdlib_bridge",
]
