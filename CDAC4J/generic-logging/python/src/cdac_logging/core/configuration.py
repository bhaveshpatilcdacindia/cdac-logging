from __future__ import annotations

import os
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Protocol, runtime_checkable

from ..api.levels import LogLevel
from .yaml_parser import parse_yaml_object

DEFAULT_PATTERN = "%d{yyyy-MM-dd HH:mm:ss} [%level] [%thread] %logger - %msg%n"
DEFAULT_FILE_PATH = "logs/application.log"
DEFAULT_CORRELATION_KEY = "correlationId"


@dataclass(frozen=True)
class RollingPolicyConfig:
    max_file_size: str = "10MB"
    max_history: int = 5
    file_name_pattern: str | None = None
    roll_on_date: bool = False


@dataclass(frozen=True)
class AppenderConfig:
    name: str
    appender_type: str = "console"
    enabled: bool = True
    level: LogLevel | None = None
    layout: str = "pattern"
    pattern: str = DEFAULT_PATTERN
    file_path: str = DEFAULT_FILE_PATH
    append: bool = True
    rolling_policy: RollingPolicyConfig = field(default_factory=RollingPolicyConfig)


@dataclass(frozen=True)
class FilterConfig:
    filter_type: str
    options: dict[str, Any] = field(default_factory=dict)


@dataclass(frozen=True)
class ProcessorConfig:
    processor_type: str
    options: dict[str, Any] = field(default_factory=dict)


@dataclass(frozen=True)
class LoggingConfiguration:
    root_level: LogLevel = LogLevel.INFO
    correlation_key: str = DEFAULT_CORRELATION_KEY
    logger_levels: dict[str, LogLevel] = field(default_factory=dict)
    appender_configs: tuple[AppenderConfig, ...] = (
        AppenderConfig(name="console", appender_type="console"),
    )
    filter_configs: tuple[FilterConfig, ...] = ()
    processor_configs: tuple[ProcessorConfig, ...] = ()
    pattern: str = DEFAULT_PATTERN
    file_path: str = DEFAULT_FILE_PATH

    def get_level(self, logger_name: str | None) -> LogLevel:
        if not logger_name or not self.logger_levels:
            return self.root_level
        if logger_name in self.logger_levels:
            return self.logger_levels[logger_name]
        candidate = logger_name
        while "." in candidate:
            candidate = candidate.rsplit(".", 1)[0]
            if candidate in self.logger_levels:
                return self.logger_levels[candidate]
        return self.root_level


@runtime_checkable
class ConfigurationProvider(Protocol):
    @property
    def name(self) -> str: ...
    @property
    def priority(self) -> int: ...
    def load(self) -> LoggingConfiguration | None: ...


class ConfigurationLoader:
    """Loads configuration with canonical precedence matching spec/logging-spec.md."""

    _providers: list[ConfigurationProvider] = []
    _CANDIDATES = (
        "cdac-logging.yaml",
        "cdac-logging.yml",
        "cdac-logging.properties",
        "generic-logging.properties",
    )

    @classmethod
    def register_provider(cls, provider: ConfigurationProvider) -> None:
        cls._providers.append(provider)

    @classmethod
    def clear_providers(cls) -> None:
        cls._providers.clear()

    @classmethod
    def load_default(cls) -> LoggingConfiguration:
        if cls._providers:
            for provider in sorted(cls._providers, key=lambda p: getattr(p, "priority", 0), reverse=True):
                loaded = provider.load()
                if loaded is not None:
                    return loaded

        external = os.environ.get("CDAC_LOGGING_CONFIG") or os.environ.get("GENERIC_LOGGING_CONFIG")
        if external and external.strip():
            return cls._apply_env_overrides(cls.load(Path(external.strip())))

        for candidate in cls._CANDIDATES:
            p = Path(candidate)
            if p.is_file():
                return cls._apply_env_overrides(cls.load(p))

        return cls._apply_env_overrides(LoggingConfiguration())

    @classmethod
    def load(cls, file_path: str | Path) -> LoggingConfiguration:
        p = Path(file_path)
        if not p.is_file():
            raise FileNotFoundError(f"Logging configuration file not found: {p}")
        text = p.read_text(encoding="utf-8")
        suffix = p.suffix.lower()
        if suffix in (".yaml", ".yml", ".json"):
            return cls.from_map(parse_yaml_object(text))
        return cls.from_properties_text(text)

    @classmethod
    def from_yaml_string(cls, text: str) -> LoggingConfiguration:
        return cls.from_map(parse_yaml_object(text))

    @classmethod
    def from_properties_text(cls, text: str) -> LoggingConfiguration:
        props: dict[str, str] = {}
        for raw_line in text.splitlines():
            line = raw_line.strip()
            if not line or line.startswith("#") or line.startswith("!"):
                continue
            sep = "=" if "=" in line else (":" if ":" in line else None)
            if sep is None:
                continue
            k, v = line.split(sep, 1)
            props[k.strip()] = v.strip()
        return cls.from_properties(props)

    @classmethod
    def from_properties(cls, props: dict[str, str]) -> LoggingConfiguration:
        root_level = LogLevel.parse(props.get("logging.level"), LogLevel.INFO) or LogLevel.INFO
        pattern = props.get("logging.pattern") or DEFAULT_PATTERN
        file_path = props.get("logging.file.path") or DEFAULT_FILE_PATH
        correlation_key = props.get("logging.correlationKey") or DEFAULT_CORRELATION_KEY

        logger_levels: dict[str, LogLevel] = {}
        for k, v in props.items():
            if k.startswith("logging.level."):
                lname = k[len("logging.level.") :].strip()
                lvl = LogLevel.parse(v)
                if lname and lvl is not None:
                    logger_levels[lname] = lvl

        appender_raw = props.get("logging.appender", "CONSOLE")
        appender_names = [a.strip().lower() for a in appender_raw.split(",") if a.strip()] or ["console"]
        appender_configs = tuple(
            AppenderConfig(
                name=name,
                appender_type=name,
                enabled=True,
                layout="pattern",
                pattern=pattern,
                file_path=file_path,
            )
            for name in appender_names
        )

        return LoggingConfiguration(
            root_level=root_level,
            correlation_key=correlation_key,
            logger_levels=logger_levels,
            appender_configs=appender_configs,
            pattern=pattern,
            file_path=file_path,
        )

    @classmethod
    def from_map(cls, root: dict[str, Any]) -> LoggingConfiguration:
        section = root.get("logging") if isinstance(root.get("logging"), dict) else root
        assert isinstance(section, dict)

        root_level = LogLevel.parse(section.get("level"), LogLevel.INFO) or LogLevel.INFO
        correlation_key = str(section.get("correlationKey") or DEFAULT_CORRELATION_KEY)

        logger_levels: dict[str, LogLevel] = {}
        raw_loggers = section.get("loggers")
        if isinstance(raw_loggers, dict):
            for k, v in raw_loggers.items():
                lvl = LogLevel.parse(str(v))
                if lvl is not None:
                    logger_levels[str(k)] = lvl

        proc_configs: list[ProcessorConfig] = []
        if isinstance(section.get("processors"), list):
            for item in section["processors"]:
                if isinstance(item, dict):
                    proc_configs.append(
                        ProcessorConfig(
                            processor_type=str(item.get("type", "correlation")).lower(),
                            options=dict(item),
                        )
                    )

        filter_configs: list[FilterConfig] = []
        if isinstance(section.get("filters"), list):
            for item in section["filters"]:
                if isinstance(item, dict):
                    filter_configs.append(
                        FilterConfig(
                            filter_type=str(item.get("type", "level")).lower(),
                            options=dict(item),
                        )
                    )

        appender_configs: list[AppenderConfig] = []
        if isinstance(section.get("appenders"), dict):
            for name, raw_app in section["appenders"].items():
                if not isinstance(raw_app, dict):
                    continue
                rolling_raw = raw_app.get("rollingPolicy")
                rolling = RollingPolicyConfig()
                if isinstance(rolling_raw, dict):
                    rolling = RollingPolicyConfig(
                        max_file_size=str(rolling_raw.get("maxFileSize") or "10MB"),
                        max_history=int(rolling_raw.get("maxHistory") or 5),
                        file_name_pattern=rolling_raw.get("fileNamePattern"),
                        roll_on_date=bool(rolling_raw.get("rollOnDate", False)),
                    )
                appender_configs.append(
                    AppenderConfig(
                        name=str(name),
                        appender_type=str(raw_app.get("type", "console")).lower(),
                        enabled=bool(raw_app.get("enabled", True)),
                        level=LogLevel.parse(raw_app.get("level")),
                        layout=str(raw_app.get("layout") or "pattern").lower(),
                        pattern=str(raw_app.get("pattern") or DEFAULT_PATTERN),
                        file_path=str(raw_app.get("filePath") or DEFAULT_FILE_PATH),
                        append=bool(raw_app.get("append", True)),
                        rolling_policy=rolling,
                    )
                )

        if not appender_configs:
            appender_configs.append(AppenderConfig(name="console", appender_type="console"))

        return LoggingConfiguration(
            root_level=root_level,
            correlation_key=correlation_key,
            logger_levels=logger_levels,
            appender_configs=tuple(appender_configs),
            filter_configs=tuple(filter_configs),
            processor_configs=tuple(proc_configs),
        )

    @classmethod
    def _apply_env_overrides(cls, base: LoggingConfiguration) -> LoggingConfiguration:
        lvl = os.environ.get("CDAC_LOGGING_LEVEL")
        app = os.environ.get("CDAC_LOGGING_APPENDER")
        pat = os.environ.get("CDAC_LOGGING_PATTERN")
        fp = os.environ.get("CDAC_LOGGING_FILE_PATH")
        if not any((lvl, app, pat, fp)):
            return base

        new_level = LogLevel.parse(lvl, base.root_level) or base.root_level
        new_pattern = pat or base.pattern
        new_file = fp or base.file_path

        if app:
            names = [a.strip().lower() for a in app.split(",") if a.strip()] or ["console"]
            new_appenders = tuple(
                AppenderConfig(
                    name=n,
                    appender_type=n,
                    pattern=new_pattern,
                    file_path=new_file,
                )
                for n in names
            )
        else:
            new_appenders = tuple(
                AppenderConfig(
                    name=ac.name,
                    appender_type=ac.appender_type,
                    enabled=ac.enabled,
                    level=ac.level,
                    layout=ac.layout,
                    pattern=pat or ac.pattern,
                    file_path=fp or ac.file_path,
                    append=ac.append,
                    rolling_policy=ac.rolling_policy,
                )
                for ac in base.appender_configs
            )

        return LoggingConfiguration(
            root_level=new_level,
            correlation_key=base.correlation_key,
            logger_levels=base.logger_levels,
            appender_configs=new_appenders,
            filter_configs=base.filter_configs,
            processor_configs=base.processor_configs,
            pattern=new_pattern,
            file_path=new_file,
        )
