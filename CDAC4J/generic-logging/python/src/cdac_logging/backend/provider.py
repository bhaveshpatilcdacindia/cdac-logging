from __future__ import annotations

import atexit
from dataclasses import dataclass
from threading import RLock

from ..api.event import LogEvent
from ..api.levels import LogLevel
from ..api.logger import Logger
from ..core.configuration import ConfigurationLoader, LoggingConfiguration
from ..core.manager import LoggingManager
from .appenders import Appender, ConsoleAppender
from .layouts import PatternLayout
from .registry import PluginRegistry


@dataclass(frozen=True)
class _AppenderBinding:
    appender: Appender
    threshold: LogLevel | None = None

    def accepts(self, level: LogLevel) -> bool:
        return self.threshold is None or level.is_enabled_for(self.threshold)


class BackendLogEventHandler:
    def __init__(self, bindings: list[_AppenderBinding]) -> None:
        self._bindings = list(bindings)
        for b in self._bindings:
            if not b.appender.is_started:
                b.appender.start()

    def handle(self, event: LogEvent) -> None:
        for b in self._bindings:
            if b.accepts(event.level):
                b.appender.append(event)

    def close(self) -> None:
        for b in self._bindings:
            b.appender.stop()
        self._bindings.clear()


class BackendConfigurer:
    @staticmethod
    def configure(manager: LoggingManager, configuration: LoggingConfiguration) -> None:
        bindings: list[_AppenderBinding] = []
        for app_cfg in configuration.appender_configs:
            if not app_cfg.enabled:
                continue
            layout = PluginRegistry.create_layout(app_cfg)
            appender = PluginRegistry.create_appender(app_cfg, layout)
            bindings.append(_AppenderBinding(appender, app_cfg.level))

        if not bindings:
            bindings.append(_AppenderBinding(ConsoleAppender(layout=PatternLayout(configuration.pattern)), None))

        filters = [PluginRegistry.create_filter(fc, configuration) for fc in configuration.filter_configs]
        processors = [PluginRegistry.create_processor(pc, configuration) for pc in configuration.processor_configs]
        handler = BackendLogEventHandler(bindings)
        manager.reconfigure(configuration, handlers=[handler], filters=filters, processors=processors)


class GenericLoggingProvider:
    name = "generic-logging-backend"
    version = "1.0.0"
    priority = 100

    def __init__(self) -> None:
        self._lock = RLock()
        self._manager: LoggingManager | None = None
        self._atexit_registered = False

    def initialize(self) -> None:
        with self._lock:
            if self._manager is not None:
                return
            cfg = ConfigurationLoader.load_default()
            mgr = LoggingManager(cfg)
            BackendConfigurer.configure(mgr, cfg)
            self._manager = mgr
            if not self._atexit_registered:
                atexit.register(self.shutdown)
                self._atexit_registered = True

    def reconfigure(self, configuration: LoggingConfiguration) -> None:
        with self._lock:
            if self._manager is None:
                self._manager = LoggingManager(configuration)
            BackendConfigurer.configure(self._manager, configuration)

    def get_logger(self, name: str) -> Logger:
        if self._manager is None:
            self.initialize()
        assert self._manager is not None
        return self._manager.get_logger(name)

    def shutdown(self) -> None:
        with self._lock:
            if self._manager is not None:
                self._manager.shutdown()
                self._manager = None
