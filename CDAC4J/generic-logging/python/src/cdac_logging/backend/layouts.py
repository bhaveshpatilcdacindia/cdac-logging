from __future__ import annotations

import json
import os
from datetime import datetime, timezone
from typing import Callable, Protocol, runtime_checkable

from ..api.event import LogEvent
from .formatter import format_message

DEFAULT_PATTERN = "%d{yyyy-MM-dd HH:mm:ss} [%level] [%thread] %logger - %msg%n"
DEFAULT_DATE_FORMAT = "yyyy-MM-dd HH:mm:ss"


@runtime_checkable
class Layout(Protocol):
    @property
    def content_type(self) -> str: ...
    def format(self, event: LogEvent) -> str: ...


def _format_canonical_date(dt: datetime, canonical_fmt: str) -> str:
    local_dt = dt.astimezone()
    fmt = canonical_fmt or DEFAULT_DATE_FORMAT
    millis = f"{local_dt.microsecond // 1000:03d}"
    result = fmt.replace("'T'", "T")
    result = result.replace("yyyy", f"{local_dt.year:04d}")
    result = result.replace("MM", f"{local_dt.month:02d}")
    result = result.replace("dd", f"{local_dt.day:02d}")
    result = result.replace("HH", f"{local_dt.hour:02d}")
    result = result.replace("mm", f"{local_dt.minute:02d}")
    result = result.replace("ss", f"{local_dt.second:02d}")
    result = result.replace("SSS", millis)
    if "XXX" in result:
        offset = local_dt.strftime("%z")
        iso_off = f"{offset[:3]}:{offset[3:]}" if len(offset) == 5 else "Z"
        result = result.replace("XXX", iso_off)
    if "Z" in result and fmt.endswith("Z"):
        result = result.replace("Z", local_dt.strftime("%z") or "Z")
    return result


class PatternLayout:
    """Token-compiled pattern layout matching spec/pattern-spec.md."""

    def __init__(self, pattern: str | None = None) -> None:
        self._pattern = pattern if pattern else DEFAULT_PATTERN
        self._suppress_throwable = "%nopex" in self._pattern
        self._tokens = self._compile(self._pattern)

    @property
    def content_type(self) -> str:
        return "text/plain"

    @property
    def pattern(self) -> str:
        return self._pattern

    def format(self, event: LogEvent) -> str:
        parts = [writer(event) for writer in self._tokens]
        rendered = "".join(parts)
        if not self._suppress_throwable and event.error is not None and event.error.stacktrace:
            if rendered and not rendered.endswith("\n"):
                rendered += os.linesep
            rendered += event.error.stacktrace + os.linesep
        return rendered

    @classmethod
    def _compile(cls, pattern: str) -> list[Callable[[LogEvent], str]]:
        tokens: list[Callable[[LogEvent], str]] = []
        literal: list[str] = []
        i = 0
        n = len(pattern)

        while i < n:
            ch = pattern[i]
            if ch != "%":
                literal.append(ch)
                i += 1
                continue
            if i + 1 < n and pattern[i + 1] == "%":
                literal.append("%")
                i += 2
                continue
            if literal:
                text = "".join(literal)
                tokens.append(lambda _e, t=text: t)
                literal.clear()

            t_start = i + 1
            t_end = t_start
            while t_end < n and pattern[t_end].isalpha():
                t_end += 1
            name = pattern[t_start:t_end]
            option: str | None = None
            if t_end < n and pattern[t_end] == "{":
                close = pattern.find("}", t_end + 1)
                if close != -1:
                    option = pattern[t_end + 1 : close]
                    i = close + 1
                else:
                    i = t_end
            else:
                i = t_end

            tokens.append(cls._build_writer(name, option))

        if literal:
            text = "".join(literal)
            tokens.append(lambda _e, t=text: t)
        return tokens

    @staticmethod
    def _build_writer(name: str, option: str | None) -> Callable[[LogEvent], str]:
        if name in ("d", "date"):
            fmt = option if option else DEFAULT_DATE_FORMAT
            return lambda e, f=fmt: _format_canonical_date(e.timestamp, f)
        if name in ("level", "p"):
            return lambda e: e.level.name
        if name in ("thread", "t"):
            return lambda e: e.thread_name
        if name in ("logger", "c"):
            return lambda e: e.logger_name
        if name in ("msg", "m"):
            return lambda e: format_message(e.message, e.arguments)
        if name == "marker":
            return lambda e: e.marker.name if e.marker is not None else ""
        if name == "correlationId":
            return lambda e: e.correlation_id or ""
        if name == "fields":
            return lambda e: _format_sorted_map(e.fields) if e.fields else ""
        if name in ("mdc", "X"):
            if not option:
                return lambda e: _format_sorted_map(e.context) if e.context else ""
            return lambda e, k=option: e.context.get(k, "")
        if name == "n":
            return lambda _e: os.linesep
        if name == "nopex":
            return lambda _e: ""
        raw = f"%{name}" + (f"{{{option}}}" if option is not None else "")
        return lambda _e, r=raw: r


def _format_sorted_map(data: dict[str, object]) -> str:
    items = ", ".join(f"{k}={data[k]}" for k in sorted(data.keys()))
    return "{" + items + "}"


class JsonLayout:
    """Canonical NDJSON layout matching spec/log-event-schema.json."""

    @property
    def content_type(self) -> str:
        return "application/x-ndjson"

    def format(self, event: LogEvent) -> str:
        ts = event.timestamp.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")
        payload: dict[str, object] = {
            "schemaVersion": "1.0",
            "timestamp": ts,
            "level": event.level.name,
            "logger": event.logger_name,
            "message": format_message(event.message, event.arguments),
        }
        if event.message is not None and event.arguments:
            payload["template"] = event.message
        if event.correlation_id:
            payload["correlationId"] = event.correlation_id
        if event.marker is not None:
            payload["marker"] = event.marker.name
        if event.context:
            payload["context"] = event.context
        if event.fields:
            payload["fields"] = event.fields
        if event.error is not None:
            payload["error"] = {
                "type": event.error.error_type,
                "message": event.error.message,
                "stacktrace": event.error.stacktrace,
            }
        payload["runtime"] = {
            "language": "python",
            "thread": event.thread_name,
        }
        return json.dumps(payload, separators=(",", ":"), ensure_ascii=False) + os.linesep
