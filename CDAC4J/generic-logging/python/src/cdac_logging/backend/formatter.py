from __future__ import annotations

from typing import Any


def format_message(template: str | None, arguments: tuple[Any, ...] | list[Any] | None) -> str:
    """Formats {} placeholders with \\{} and \\\\{} escaping matching MessageFormatter.java."""
    if template is None:
        return "None"
    if not arguments or "{}" not in template:
        return template

    out: list[str] = []
    arg_idx = 0
    cursor = 0
    length = len(template)

    while cursor < length:
        ph = template.find("{}", cursor)
        if ph == -1 or arg_idx >= len(arguments):
            out.append(template[cursor:])
            break

        if ph > 0 and template[ph - 1] == "\\":
            if ph > 1 and template[ph - 2] == "\\":
                out.append(template[cursor : ph - 1])
                out.append(_format_arg(arguments[arg_idx]))
                arg_idx += 1
            else:
                out.append(template[cursor : ph - 1])
                out.append("{}")
        else:
            out.append(template[cursor:ph])
            out.append(_format_arg(arguments[arg_idx]))
            arg_idx += 1
        cursor = ph + 2

    return "".join(out)


def _format_arg(arg: Any) -> str:
    if isinstance(arg, bool):
        return "true" if arg else "false"
    if arg is None:
        return "null"
    return str(arg)
