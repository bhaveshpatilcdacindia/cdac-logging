from __future__ import annotations

import os
import sys
from datetime import date
from pathlib import Path
from threading import RLock
from typing import IO, Protocol, runtime_checkable

from ..api.event import LogEvent
from ..core.configuration import RollingPolicyConfig
from .layouts import Layout, PatternLayout


@runtime_checkable
class Appender(Protocol):
    @property
    def name(self) -> str: ...
    @property
    def layout(self) -> Layout: ...
    def start(self) -> None: ...
    def stop(self) -> None: ...
    @property
    def is_started(self) -> bool: ...
    def append(self, event: LogEvent) -> None: ...


class ConsoleAppender:
    def __init__(
        self,
        name: str = "CONSOLE",
        layout: Layout | None = None,
        stream: IO[str] | None = None,
    ) -> None:
        self._name = name
        self._layout = layout or PatternLayout()
        self._stream = stream or sys.stdout
        self._lock = RLock()
        self._started = False

    @property
    def name(self) -> str:
        return self._name

    @property
    def layout(self) -> Layout:
        return self._layout

    @property
    def is_started(self) -> bool:
        return self._started

    def start(self) -> None:
        self._started = True

    def stop(self) -> None:
        self._started = False
        with self._lock:
            self._stream.flush()

    def append(self, event: LogEvent) -> None:
        if not self._started:
            return
        formatted = self._layout.format(event)
        with self._lock:
            self._stream.write(formatted)
            self._stream.flush()


class FileAppender:
    def __init__(
        self,
        file_path: str | Path,
        layout: Layout | None = None,
        name: str = "FILE",
        append: bool = True,
    ) -> None:
        self._name = name
        self._file_path = Path(file_path)
        self._layout = layout or PatternLayout()
        self._append = append
        self._lock = RLock()
        self._started = False
        self._fp: IO[str] | None = None

    @property
    def name(self) -> str:
        return self._name

    @property
    def layout(self) -> Layout:
        return self._layout

    @property
    def is_started(self) -> bool:
        return self._started

    def start(self) -> None:
        with self._lock:
            if self._started:
                return
            self._file_path.parent.mkdir(parents=True, exist_ok=True)
            mode = "a" if self._append else "w"
            self._fp = self._file_path.open(mode, encoding="utf-8", newline="")
            self._started = True

    def stop(self) -> None:
        with self._lock:
            self._started = False
            if self._fp is not None:
                self._fp.flush()
                self._fp.close()
                self._fp = None

    def append(self, event: LogEvent) -> None:
        if not self._started:
            return
        formatted = self._layout.format(event)
        with self._lock:
            if not self._started or self._fp is None:
                return
            self._fp.write(formatted)
            self._fp.flush()


class RollingPolicy:
    def __init__(
        self,
        max_file_size_bytes: int = 10 * 1024 * 1024,
        max_history: int = 5,
        file_name_pattern: str | None = None,
        roll_on_date: bool = False,
    ) -> None:
        self.max_file_size_bytes = max_file_size_bytes if max_file_size_bytes > 0 else 10 * 1024 * 1024
        self.max_history = max_history if max_history > 0 else 5
        self.file_name_pattern = file_name_pattern
        self.roll_on_date = roll_on_date

    @classmethod
    def from_config(cls, config: RollingPolicyConfig | None) -> RollingPolicy:
        cfg = config or RollingPolicyConfig()
        return cls(
            max_file_size_bytes=cls.parse_byte_size(cfg.max_file_size),
            max_history=cfg.max_history,
            file_name_pattern=cfg.file_name_pattern,
            roll_on_date=cfg.roll_on_date,
        )

    def resolve_archive_path(self, active_file: Path, index: int, active_date: date) -> Path:
        if not self.file_name_pattern:
            stem = active_file.stem
            suffix = active_file.suffix
            return active_file.parent / f"{stem}-{index}{suffix}"
        resolved = self.file_name_pattern.replace("%i", str(index))
        d_start = resolved.find("%d{")
        if d_start >= 0:
            d_end = resolved.find("}", d_start + 3)
            if d_end > d_start:
                fmt = resolved[d_start + 3 : d_end]
                py_fmt = fmt.replace("yyyy", "%Y").replace("MM", "%m").replace("dd", "%d")
                resolved = resolved[:d_start] + active_date.strftime(py_fmt) + resolved[d_end + 1 :]
        return Path(resolved)

    @staticmethod
    def parse_byte_size(raw: str | None) -> int:
        if not raw or not raw.strip():
            return 10 * 1024 * 1024
        norm = raw.strip().upper()
        mult = 1
        num_part = norm
        for suffix, factor in (("GB", 1024**3), ("MB", 1024**2), ("KB", 1024), ("B", 1)):
            if norm.endswith(suffix):
                mult = factor
                num_part = norm[: -len(suffix)]
                break
        value = int(num_part.strip())
        if value <= 0:
            raise ValueError(f"maxFileSize must be positive: {raw}")
        return value * mult


class RollingFileAppender:
    def __init__(
        self,
        file_path: str | Path,
        layout: Layout | None = None,
        rolling_policy: RollingPolicy | None = None,
        name: str = "ROLLING_FILE",
        append: bool = True,
    ) -> None:
        self._name = name
        self._file_path = Path(file_path)
        self._layout = layout or PatternLayout()
        self._rolling_policy = rolling_policy or RollingPolicy()
        self._append = append
        self._lock = RLock()
        self._started = False
        self._fp: IO[str] | None = None
        self._current_bytes = 0
        self._active_date = date.today()

    @property
    def name(self) -> str:
        return self._name

    @property
    def layout(self) -> Layout:
        return self._layout

    @property
    def is_started(self) -> bool:
        return self._started

    def start(self) -> None:
        with self._lock:
            if self._started:
                return
            self._file_path.parent.mkdir(parents=True, exist_ok=True)
            mode = "a" if self._append else "w"
            self._fp = self._file_path.open(mode, encoding="utf-8", newline="")
            self._current_bytes = self._file_path.stat().st_size if (self._append and self._file_path.exists()) else 0
            self._active_date = date.today()
            self._started = True

    def stop(self) -> None:
        with self._lock:
            self._started = False
            self._close_fp()

    def append(self, event: LogEvent) -> None:
        if not self._started:
            return
        formatted = self._layout.format(event)
        byte_len = len(formatted.encode("utf-8"))
        with self._lock:
            if not self._started or self._fp is None:
                return
            today = date.today()
            size_exceeded = (
                self._current_bytes > 0
                and (self._current_bytes + byte_len) > self._rolling_policy.max_file_size_bytes
            )
            date_rolled = self._rolling_policy.roll_on_date and today != self._active_date
            if size_exceeded or date_rolled:
                self._rollover(today)
            self._fp.write(formatted)
            self._fp.flush()
            self._current_bytes += byte_len

    def _rollover(self, new_date: date) -> None:
        self._close_fp()
        max_hist = self._rolling_policy.max_history
        oldest = self._rolling_policy.resolve_archive_path(self._file_path, max_hist, self._active_date)
        if oldest.exists():
            oldest.unlink()

        for i in range(max_hist - 1, 0, -1):
            src = self._rolling_policy.resolve_archive_path(self._file_path, i, self._active_date)
            dst = self._rolling_policy.resolve_archive_path(self._file_path, i + 1, self._active_date)
            if src.exists():
                dst.parent.mkdir(parents=True, exist_ok=True)
                os.replace(src, dst)

        if self._file_path.exists():
            first_backup = self._rolling_policy.resolve_archive_path(self._file_path, 1, self._active_date)
            first_backup.parent.mkdir(parents=True, exist_ok=True)
            os.replace(self._file_path, first_backup)

        self._fp = self._file_path.open("w", encoding="utf-8", newline="")
        self._current_bytes = 0
        self._active_date = new_date

    def _close_fp(self) -> None:
        if self._fp is not None:
            self._fp.flush()
            self._fp.close()
            self._fp = None
