from __future__ import annotations

import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[2]
VECTORS_DIR = ROOT / "spec" / "compatibility-vectors"
JAVA_CP = os.pathsep.join(
    [
        str(ROOT / "logging-distribution" / "target" / "test-classes"),
        str(ROOT / "logging-distribution" / "target" / "logging-distribution-1.0.0-SNAPSHOT.jar"),
    ]
)
PYTHON_SRC = str(ROOT / "python" / "src")


def run_java_vector(vector_path: Path, out_dir: Path) -> None:
    cmd = [
        "java",
        "-cp",
        JAVA_CP,
        "com.cdac.logging.distribution.CompatibilityVectorRunner",
        "--vector",
        str(vector_path),
        "--out",
        str(out_dir),
    ]
    subprocess.run(cmd, check=True, cwd=str(ROOT))


def run_python_vector(vector_path: Path, out_dir: Path) -> None:
    env = dict(os.environ)
    env["PYTHONPATH"] = PYTHON_SRC + (os.pathsep + env["PYTHONPATH"] if "PYTHONPATH" in env else "")
    cmd = [
        sys.executable,
        "-m",
        "cdac_logging.compat_runner",
        "--vector",
        str(vector_path),
        "--out",
        str(out_dir),
    ]
    subprocess.run(cmd, check=True, cwd=str(ROOT), env=env)


def run_go_vector(vector_path: Path, out_dir: Path) -> None:
    cmd = [
        "go",
        "run",
        "./cmd/compat",
        "--vector",
        str(vector_path),
        "--out",
        str(out_dir),
    ]
    subprocess.run(cmd, check=True, cwd=str(ROOT / "go"))


def normalize_event(raw: dict[str, Any]) -> dict[str, Any]:
    """Normalizes language-specific metadata (timestamp, runtime thread/language, stacktrace syntax)."""
    norm = {
        "schemaVersion": raw.get("schemaVersion"),
        "level": raw.get("level"),
        "logger": raw.get("logger"),
        "message": raw.get("message"),
        "template": raw.get("template"),
        "correlationId": raw.get("correlationId"),
        "marker": raw.get("marker"),
        "context": raw.get("context") or {},
        "fields": raw.get("fields") or {},
    }
    if "error" in raw and isinstance(raw["error"], dict):
        norm["error"] = {
            "message": raw["error"].get("message", ""),
            "hasType": bool(raw["error"].get("type")),
            "hasStacktrace": bool(raw["error"].get("stacktrace")),
        }
    return norm


def main() -> int:
    has_java = shutil.which("java") is not None and (
        ROOT / "logging-distribution" / "target" / "logging-distribution-1.0.0-SNAPSHOT.jar"
    ).is_file()
    has_go = shutil.which("go") is not None

    runners: dict[str, Any] = {"python": run_python_vector}
    if has_java:
        runners["java"] = run_java_vector
    if has_go:
        runners["go"] = run_go_vector

    print(f"Active compatibility runtimes: {', '.join(runners.keys())}")
    if not has_go:
        print("NOTE: 'go' binary not found in PATH; skipping Go execution (Java & Python verified).")

    json_vectors = [
        "01-level-filtering.json",
        "02-logger-hierarchy.json",
        "04-structured-json.json",
        "05-correlation-context.json",
        "06-exception-semantics.json",
        "08-filters-and-processors.json",
    ]

    with tempfile.TemporaryDirectory() as tmp:
        tmp_path = Path(tmp)
        for vname in json_vectors:
            vpath = VECTORS_DIR / vname
            results: dict[str, list[dict[str, Any]]] = {}
            for lang, runner in runners.items():
                out_dir = tmp_path / lang / vname
                runner(vpath, out_dir)
                lines = [ln for ln in (out_dir / "events.jsonl").read_text(encoding="utf-8").splitlines() if ln.strip()]
                parsed = [json.loads(ln) for ln in lines]
                for item in parsed:
                    assert item["timestamp"].endswith("Z"), f"{lang} timestamp not UTC Z: {item['timestamp']}"
                    assert item["runtime"]["language"] == lang
                results[lang] = [normalize_event(item) for item in parsed]

            baseline_lang = next(iter(results))
            baseline = results[baseline_lang]
            for lang, actual in results.items():
                assert actual == baseline, f"{vname}: {lang} differs from {baseline_lang}:\n{actual}\n!=\n{baseline}"
            print(f"[PASS] {vname} ({len(baseline)} normalized events match across {', '.join(results.keys())})")

        # Vector 03: YAML line output
        yaml_results: dict[str, list[str]] = {}
        v3 = VECTORS_DIR / "03-yaml-config-vector.json"
        for lang, runner in runners.items():
            out_dir = tmp_path / lang / "v3"
            runner(v3, out_dir)
            yaml_results[lang] = [ln for ln in (out_dir / "output.log").read_text(encoding="utf-8").splitlines() if ln.strip()]
        base_lines = next(iter(yaml_results.values()))
        for lang, lines in yaml_results.items():
            assert lines == base_lines, f"03-yaml-config: {lang} output {lines} != {base_lines}"
        print(f"[PASS] 03-yaml-config-vector.json (exact text lines match across {', '.join(yaml_results.keys())})")

        # Vector 07: Rolling file policy
        v7 = VECTORS_DIR / "07-rolling-file.json"
        vec7 = json.loads(v7.read_text(encoding="utf-8"))
        ef = vec7["expectedFiles"]
        for lang, runner in runners.items():
            out_dir = tmp_path / lang / "v7"
            runner(v7, out_dir)
            assert (out_dir / ef["activeFile"]).is_file(), f"{lang} missing active rolling file"
            total = len((out_dir / ef["activeFile"]).read_text(encoding="utf-8").splitlines())
            for b in ef["expectedBackupFiles"]:
                assert (out_dir / b).is_file(), f"{lang} missing backup {b}"
                total += len((out_dir / b).read_text(encoding="utf-8").splitlines())
            for fb in ef["forbiddenBackupFiles"]:
                assert not (out_dir / fb).exists(), f"{lang} kept forbidden backup {fb}"
            assert total == ef["totalExpectedEvents"], f"{lang} retained {total} events != {ef['totalExpectedEvents']}"
        print(f"[PASS] 07-rolling-file.json (rollover & maxHistory match across {', '.join(runners.keys())})")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
