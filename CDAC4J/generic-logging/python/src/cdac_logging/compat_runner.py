from __future__ import annotations

import argparse
from pathlib import Path
from typing import Any

from .api.context import LogContext
from .api.factory import LoggerFactory
from .api.levels import LogLevel
from .api.marker import Marker
from .backend.provider import GenericLoggingProvider
from .core.configuration import ConfigurationLoader
from .core.yaml_parser import parse_yaml_object


def execute_vector(vector_path: Path, out_dir: Path) -> dict[str, Any]:
    out_dir.mkdir(parents=True, exist_ok=True)
    norm_out = str(out_dir.resolve()).replace("\\", "/")
    raw = vector_path.read_text(encoding="utf-8").replace("${OUT_DIR}", norm_out)
    vector = parse_yaml_object(raw)

    if "yamlConfigFile" in vector and isinstance(vector["yamlConfigFile"], str):
        yaml_path = vector_path.parent / vector["yamlConfigFile"]
        yaml_raw = yaml_path.read_text(encoding="utf-8").replace("${OUT_DIR}", norm_out)
        cfg = ConfigurationLoader.from_yaml_string(yaml_raw)
    else:
        cfg = ConfigurationLoader.from_map(vector["config"])

    provider = LoggerFactory.get_provider()
    assert isinstance(provider, GenericLoggingProvider)
    provider.reconfigure(cfg)

    for op in vector["operations"]:
        logger_name = str(op["logger"])
        level = LogLevel.parse(str(op["level"]), LogLevel.INFO) or LogLevel.INFO
        message = str(op["message"])
        marker = Marker.of(op["marker"]) if op.get("marker") else None
        args = op.get("args") or []
        fields = op.get("fields") or {}
        exc = RuntimeError(op["errorMessage"]) if op.get("errorMessage") else None
        if exc is not None:
            try:
                raise exc
            except RuntimeError as captured:
                exc = captured

        ctx_map = op.get("context") or {}
        with LogContext.bind(**{str(k): str(v) for k, v in ctx_map.items()}):
            LoggerFactory.get_logger(logger_name).log(
                level, message, *args, fields=fields, marker=marker, exc_info=exc
            )

    provider.shutdown()
    return vector


def main() -> None:
    parser = argparse.ArgumentParser(description="Execute CDAC logging compatibility vector in Python")
    parser.add_argument("--vector", required=True)
    parser.add_argument("--out", required=True)
    ns = parser.parse_args()
    execute_vector(Path(ns.vector), Path(ns.out))


if __name__ == "__main__":
    main()
