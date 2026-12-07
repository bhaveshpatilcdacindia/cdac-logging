from __future__ import annotations

import sys
from typing import Callable

from ..core.configuration import (
    AppenderConfig,
    FilterConfig,
    LoggingConfiguration,
    ProcessorConfig,
)
from ..core.filters import FieldFilter, LevelFilter, LogFilter, MarkerFilter
from ..core.processors import CorrelationProcessor, LogEventProcessor, RedactProcessor
from .appenders import Appender, ConsoleAppender, FileAppender, RollingFileAppender, RollingPolicy
from .layouts import JsonLayout, Layout, PatternLayout


class PluginRegistry:
    """Extensible registry for Python appenders, layouts, filters, and processors."""

    _appenders: dict[str, Callable[[AppenderConfig, Layout], Appender]] = {}
    _layouts: dict[str, Callable[[AppenderConfig], Layout]] = {}
    _filters: dict[str, Callable[[FilterConfig, LoggingConfiguration], LogFilter]] = {}
    _processors: dict[str, Callable[[ProcessorConfig, LoggingConfiguration], LogEventProcessor]] = {}

    @classmethod
    def register_appender(cls, appender_type: str, factory: Callable[[AppenderConfig, Layout], Appender]) -> None:
        cls._appenders[appender_type.strip().lower()] = factory

    @classmethod
    def register_layout(cls, layout_type: str, factory: Callable[[AppenderConfig], Layout]) -> None:
        cls._layouts[layout_type.strip().lower()] = factory

    @classmethod
    def register_filter(cls, filter_type: str, factory: Callable[[FilterConfig, LoggingConfiguration], LogFilter]) -> None:
        cls._filters[filter_type.strip().lower()] = factory

    @classmethod
    def register_processor(
        cls,
        processor_type: str,
        factory: Callable[[ProcessorConfig, LoggingConfiguration], LogEventProcessor],
    ) -> None:
        cls._processors[processor_type.strip().lower()] = factory

    @classmethod
    def create_layout(cls, config: AppenderConfig) -> Layout:
        factory = cls._layouts.get(config.layout.strip().lower())
        if factory is None:
            raise ValueError(f"Unsupported logging layout: {config.layout}")
        return factory(config)

    @classmethod
    def create_appender(cls, config: AppenderConfig, layout: Layout) -> Appender:
        factory = cls._appenders.get(config.appender_type.strip().lower())
        if factory is None:
            raise ValueError(f"Unsupported logging appender: {config.appender_type}")
        return factory(config, layout)

    @classmethod
    def create_filter(cls, config: FilterConfig, root_cfg: LoggingConfiguration) -> LogFilter:
        factory = cls._filters.get(config.filter_type.strip().lower())
        if factory is None:
            raise ValueError(f"Unsupported logging filter: {config.filter_type}")
        return factory(config, root_cfg)

    @classmethod
    def create_processor(cls, config: ProcessorConfig, root_cfg: LoggingConfiguration) -> LogEventProcessor:
        factory = cls._processors.get(config.processor_type.strip().lower())
        if factory is None:
            raise ValueError(f"Unsupported logging processor: {config.processor_type}")
        return factory(config, root_cfg)


def _register_defaults() -> None:
    PluginRegistry.register_layout("pattern", lambda cfg: PatternLayout(cfg.pattern))
    PluginRegistry.register_layout("json", lambda _cfg: JsonLayout())

    PluginRegistry.register_appender("console", lambda cfg, layout: ConsoleAppender(cfg.name, layout, sys.stdout))
    PluginRegistry.register_appender(
        "file",
        lambda cfg, layout: FileAppender(cfg.file_path, layout, name=cfg.name, append=cfg.append),
    )
    PluginRegistry.register_appender(
        "rolling-file",
        lambda cfg, layout: RollingFileAppender(
            cfg.file_path,
            layout,
            RollingPolicy.from_config(cfg.rolling_policy),
            name=cfg.name,
            append=cfg.append,
        ),
    )

    PluginRegistry.register_filter("level", lambda _cfg, root_cfg: LevelFilter(root_cfg))
    PluginRegistry.register_filter(
        "marker",
        lambda cfg, _root: MarkerFilter(
            str(cfg.options.get("marker", "")),
            str(cfg.options.get("mode", "ALLOW")),
        ),
    )
    PluginRegistry.register_filter(
        "field",
        lambda cfg, _root: FieldFilter(
            str(cfg.options.get("field", "")),
            cfg.options.get("equals") if cfg.options.get("equals") is None else str(cfg.options.get("equals")),
            str(cfg.options.get("mode", "ALLOW")),
        ),
    )

    PluginRegistry.register_processor(
        "correlation",
        lambda _cfg, root_cfg: CorrelationProcessor(root_cfg.correlation_key),
    )
    PluginRegistry.register_processor(
        "redact",
        lambda cfg, _root: RedactProcessor(
            [str(k) for k in cfg.options.get("redactKeys", [])],
            str(cfg.options.get("mask", "***")),
        ),
    )


_register_defaults()
