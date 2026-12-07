from __future__ import annotations

from dataclasses import replace
from typing import Protocol, runtime_checkable

from ..api.event import LogEvent


@runtime_checkable
class LogEventProcessor(Protocol):
    def process(self, event: LogEvent) -> LogEvent | None: ...


class CorrelationProcessor:
    def __init__(self, correlation_key: str = "correlationId") -> None:
        self._correlation_key = correlation_key or "correlationId"

    def process(self, event: LogEvent) -> LogEvent | None:
        if event.correlation_id:
            return event
        cid = event.context.get(self._correlation_key)
        if not cid:
            return event
        return replace(event, correlation_id=cid)


class RedactProcessor:
    def __init__(self, redact_keys: list[str] | None = None, mask: str = "***") -> None:
        self._keys = {k.lower() for k in (redact_keys or [])}
        self._mask = mask or "***"

    def process(self, event: LogEvent) -> LogEvent | None:
        if not self._keys:
            return event

        new_fields = dict(event.fields)
        fields_changed = False
        for k in list(new_fields.keys()):
            if k.lower() in self._keys:
                new_fields[k] = self._mask
                fields_changed = True

        new_ctx = dict(event.context)
        ctx_changed = False
        for k in list(new_ctx.keys()):
            if k.lower() in self._keys:
                new_ctx[k] = self._mask
                ctx_changed = True

        if not fields_changed and not ctx_changed:
            return event
        return replace(event, fields=new_fields, context=new_ctx)
