from __future__ import annotations

import json
from dataclasses import dataclass
from typing import Any


@dataclass(frozen=True)
class _Line:
    line_number: int
    indent: int
    text: str


def parse_yaml_object(content: str) -> dict[str, Any]:
    """Zero-dependency parser for the canonical logging configuration YAML subset (and JSON)."""
    if not content or not content.strip():
        return {}
    trimmed = content.strip()
    if trimmed.startswith("{"):
        parsed = json.loads(trimmed)
        if not isinstance(parsed, dict):
            raise ValueError("Expected root JSON object")
        return parsed

    lines = _tokenize_lines(content)
    if not lines:
        return {}
    idx = [0]
    root = _parse_block(lines, idx, lines[0].indent)
    if not isinstance(root, dict):
        raise ValueError("Expected root YAML mapping")
    return root


def _parse_block(lines: list[_Line], idx: list[int], expected_indent: int) -> Any:
    if idx[0] >= len(lines):
        return {}
    first = lines[idx[0]]
    if first.text.startswith("- ") or first.text == "-":
        return _parse_list(lines, idx, expected_indent)
    return _parse_map(lines, idx, expected_indent)


def _parse_map(lines: list[_Line], idx: list[int], base_indent: int) -> dict[str, Any]:
    result: dict[str, Any] = {}
    while idx[0] < len(lines):
        line = lines[idx[0]]
        if line.indent < base_indent or line.text.startswith("- ") or line.text == "-":
            break
        if line.indent > base_indent:
            raise ValueError(f"Unexpected indentation on line {line.line_number}: {line.text}")
        idx[0] += 1
        colon = _find_unquoted_colon(line.text)
        if colon <= 0:
            raise ValueError(f"Invalid YAML key/value on line {line.line_number}: {line.text}")
        key = _unquote(line.text[:colon].strip())
        rest = line.text[colon + 1 :].strip()
        if rest:
            result[key] = _parse_inline_value(rest)
        elif idx[0] < len(lines) and lines[idx[0]].indent > base_indent:
            result[key] = _parse_block(lines, idx, lines[idx[0]].indent)
        elif idx[0] < len(lines) and lines[idx[0]].indent == base_indent and (
            lines[idx[0]].text.startswith("- ") or lines[idx[0]].text == "-"
        ):
            result[key] = _parse_list(lines, idx, base_indent)
        else:
            result[key] = {}
    return result


def _parse_list(lines: list[_Line], idx: list[int], base_indent: int) -> list[Any]:
    result: list[Any] = []
    while idx[0] < len(lines):
        line = lines[idx[0]]
        if line.indent < base_indent or (not line.text.startswith("- ") and line.text != "-"):
            break
        if line.indent > base_indent:
            break
        idx[0] += 1
        after_dash = "" if line.text == "-" else line.text[2:].strip()
        if not after_dash:
            if idx[0] < len(lines) and lines[idx[0]].indent > base_indent:
                result.append(_parse_block(lines, idx, lines[idx[0]].indent))
            else:
                result.append(None)
            continue

        colon = _find_unquoted_colon(after_dash)
        if colon > 0:
            item: dict[str, Any] = {}
            key = _unquote(after_dash[:colon].strip())
            val_str = after_dash[colon + 1 :].strip()
            item_indent = line.indent + 2
            if val_str:
                item[key] = _parse_inline_value(val_str)
            elif idx[0] < len(lines) and lines[idx[0]].indent > item_indent:
                item[key] = _parse_block(lines, idx, lines[idx[0]].indent)
            else:
                item[key] = {}
            if idx[0] < len(lines) and lines[idx[0]].indent >= item_indent and not lines[idx[0]].text.startswith("- "):
                item.update(_parse_map(lines, idx, lines[idx[0]].indent))
            result.append(item)
        else:
            result.append(_parse_inline_value(after_dash))
    return result


def _parse_inline_value(raw: str) -> Any:
    if raw.startswith("[") or raw.startswith("{"):
        return json.loads(raw)
    if (raw.startswith('"') and raw.endswith('"') and len(raw) >= 2) or (
        raw.startswith("'") and raw.endswith("'") and len(raw) >= 2
    ):
        return _unquote(raw)
    low = raw.lower()
    if low in ("null", "~"):
        return None
    if low == "true":
        return True
    if low == "false":
        return False
    try:
        if "." in raw:
            return float(raw)
        return int(raw)
    except ValueError:
        return raw


def _find_unquoted_colon(line: str) -> int:
    in_single = False
    in_double = False
    for i, c in enumerate(line):
        if c == "'" and not in_double:
            in_single = not in_single
        elif c == '"' and not in_single and (i == 0 or line[i - 1] != "\\"):
            in_double = not in_double
        elif c == ":" and not in_single and not in_double:
            if i + 1 == len(line) or line[i + 1].isspace():
                return i
    return -1


def _unquote(s: str) -> str:
    if len(s) >= 2 and s.startswith('"') and s.endswith('"'):
        inner = s[1:-1]
        return inner.replace('\\"', '"').replace("\\\\", "\\").replace("\\n", "\n").replace("\\t", "\t")
    if len(s) >= 2 and s.startswith("'") and s.endswith("'"):
        return s[1:-1].replace("''", "'")
    return s


def _tokenize_lines(content: str) -> list[_Line]:
    result: list[_Line] = []
    for num, raw in enumerate(content.splitlines(), start=1):
        stripped = _strip_comment(raw)
        if not stripped.strip():
            continue
        indent = len(stripped) - len(stripped.lstrip(" "))
        text = stripped[indent:].strip()
        if text in ("---", "..."):
            continue
        result.append(_Line(num, indent, text))
    return result


def _strip_comment(line: str) -> str:
    in_single = False
    in_double = False
    for i, c in enumerate(line):
        if c == "'" and not in_double:
            in_single = not in_single
        elif c == '"' and not in_single and (i == 0 or line[i - 1] != "\\"):
            in_double = not in_double
        elif c == "#" and not in_single and not in_double and (i == 0 or line[i - 1].isspace()):
            return line[:i]
    return line
