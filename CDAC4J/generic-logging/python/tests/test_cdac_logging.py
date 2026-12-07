from __future__ import annotations

import asyncio
import json
import logging
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "python" / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

from cdac_logging import LogContext, LogLevel, LoggerFactory, LoggingManager, Marker, install_stdlib_bridge
from cdac_logging.backend import BackendConfigurer, PluginRegistry
from cdac_logging.compat_runner import execute_vector
from cdac_logging.core import ConfigurationLoader


class PythonLoggingTest(unittest.TestCase):
    def tearDown(self) -> None:
        LogContext.clear()
        LoggerFactory.reset()

    def test_asyncio_context_isolation(self) -> None:
        captured: list[tuple[str, str | None]] = []

        class CaptureHandler:
            def handle(self, event) -> None:
                captured.append((event.message, event.correlation_id))

            def close(self) -> None:
                pass

        cfg = ConfigurationLoader.from_yaml_string("schemaVersion: 1\nlogging:\n  level: INFO\n")
        mgr = LoggingManager(cfg)
        mgr.context.add_handler(CaptureHandler())

        async def worker(cid: str) -> None:
            with LogContext.bind(correlationId=cid):
                await asyncio.sleep(0.01)
                mgr.get_logger("async.Worker").info(f"msg-{cid}")

        async def run_all() -> None:
            await asyncio.gather(worker("c1"), worker("c2"))

        asyncio.run(run_all())
        self.assertEqual({("msg-c1", "c1"), ("msg-c2", "c2")}, set(captured))
        mgr.shutdown()

    def test_stdlib_logging_bridge(self) -> None:
        captured: list[tuple[LogLevel, str]] = []

        class CaptureHandler:
            def handle(self, event) -> None:
                captured.append((event.level, event.message))

            def close(self) -> None:
                pass

        cfg = ConfigurationLoader.from_yaml_string("schemaVersion: 1\nlogging:\n  level: DEBUG\n")
        mgr = LoggingManager(cfg)
        mgr.context.add_handler(CaptureHandler())

        std_logger = logging.getLogger("cdac.stdlib.test")
        std_logger.propagate = False
        install_stdlib_bridge(mgr, root_logger=std_logger)
        std_logger.warning("stdlib warning %s", "ok")

        self.assertEqual([(LogLevel.WARN, "stdlib warning ok")], captured)
        mgr.shutdown()

    def test_custom_plugin_registration(self) -> None:
        seen: list[str] = []

        class MemoryAppender:
            def __init__(self, name, layout):
                self._name = name
                self._layout = layout
                self._started = False

            @property
            def name(self):
                return self._name

            @property
            def layout(self):
                return self._layout

            @property
            def is_started(self):
                return self._started

            def start(self):
                self._started = True

            def stop(self):
                self._started = False

            def append(self, event):
                seen.append(self._layout.format(event).strip())

        PluginRegistry.register_appender("py-mem", lambda cfg, layout: MemoryAppender(cfg.name, layout))
        cfg = ConfigurationLoader.from_yaml_string(
            "schemaVersion: 1\nlogging:\n  level: INFO\n  appenders:\n    m:\n      type: py-mem\n      pattern: '%level:%msg'\n"
        )
        mgr = LoggingManager(cfg)
        BackendConfigurer.configure(mgr, cfg)
        mgr.get_logger("PyCustom").info("works")
        self.assertEqual(["INFO:works"], seen)
        mgr.shutdown()

    def test_shared_compatibility_vectors(self) -> None:
        vectors_dir = ROOT / "spec" / "compatibility-vectors"
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            for name in (
                "01-level-filtering.json",
                "02-logger-hierarchy.json",
                "04-structured-json.json",
                "05-correlation-context.json",
                "06-exception-semantics.json",
                "08-filters-and-processors.json",
            ):
                out_dir = tmp_path / name
                vec = execute_vector(vectors_dir / name, out_dir)
                lines = [ln for ln in (out_dir / "events.jsonl").read_text(encoding="utf-8").splitlines() if ln.strip()]
                expected = vec["expected"]
                self.assertEqual(len(expected), len(lines), f"Count mismatch in {name}")
                for exp, raw_line in zip(expected, lines):
                    actual = json.loads(raw_line)
                    self.assertEqual("1.0", actual["schemaVersion"])
                    self.assertTrue(actual["timestamp"].endswith("Z"))
                    for k, v in exp.items():
                        if k == "error":
                            self.assertEqual(v["message"], actual["error"]["message"])
                            self.assertTrue(actual["error"]["type"])
                            self.assertTrue(actual["error"]["stacktrace"])
                        elif v is None:
                            self.assertNotIn(k, actual)
                        elif v == {}:
                            self.assertTrue(k not in actual or actual[k] == {})
                        else:
                            self.assertEqual(v, actual.get(k), f"Mismatch {k} in {name}")

            # Vector 03: YAML line output
            out3 = tmp_path / "v3"
            vec3 = execute_vector(vectors_dir / "03-yaml-config-vector.json", out3)
            actual_lines = [ln for ln in (out3 / "output.log").read_text(encoding="utf-8").splitlines() if ln.strip()]
            self.assertEqual(vec3["expectedLines"], actual_lines)

            # Vector 07: Rolling file
            out7 = tmp_path / "v7"
            vec7 = execute_vector(vectors_dir / "07-rolling-file.json", out7)
            ef = vec7["expectedFiles"]
            self.assertTrue((out7 / ef["activeFile"]).is_file())
            total = len((out7 / ef["activeFile"]).read_text(encoding="utf-8").splitlines())
            for b in ef["expectedBackupFiles"]:
                self.assertTrue((out7 / b).is_file())
                total += len((out7 / b).read_text(encoding="utf-8").splitlines())
            for fb in ef["forbiddenBackupFiles"]:
                self.assertFalse((out7 / fb).exists())
            self.assertEqual(ef["totalExpectedEvents"], total)


if __name__ == "__main__":
    unittest.main()
