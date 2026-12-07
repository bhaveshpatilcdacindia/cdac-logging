# Canonical Pattern & Date Token Specification (v1.0)

`PatternLayout` across Java, Python, and Go MUST interpret the following conversion specifiers identically.

## 1. Conversion Specifiers

| Token | Alias | Output |
| --- | --- | --- |
| `%d{fmt}` / `%date{fmt}` | `%d` (defaults to `yyyy-MM-dd HH:mm:ss`) | Event timestamp formatted using canonical date tokens below |
| `%level` | `%p` | Uppercase level name (`TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR`) |
| `%thread` | `%t` | Thread / task / goroutine label |
| `%logger` | `%c` | Logger name |
| `%msg` | `%m` | Formatted message (`{}` placeholders resolved) |
| `%marker` | — | Marker name, or empty string if absent |
| `%mdc{key}` | `%X{key}` | Context value for `key`, or empty string if absent |
| `%mdc` | `%X` | Context map formatted deterministically with sorted keys (`{k1=v1, k2=v2}`), or empty if empty |
| `%correlationId` | — | Event `correlationId`, or empty string if absent |
| `%fields` | — | Structured fields formatted deterministically with sorted keys (`{k1=v1, k2=v2}`), or empty if empty |
| `%n` | — | Platform line separator (`\n` on POSIX, `\r\n` or `\n` consistently configured; normalized in tests) |
| `%nopex` | — | Suppresses automatic trailing stack-trace output |
| `%%` | — | Literal `%` |

## 2. Canonical Date Format Tokens

Configs use Java-style canonical date tokens (never language-specific `strftime` or Go `2006-01-02`):

| Canonical Token | Meaning | Java | Python (`strftime` equiv.) | Go (`time.Layout` equiv.) |
| --- | --- | --- | --- | --- |
| `yyyy` | 4-digit year | `yyyy` | `%Y` | `2006` |
| `MM` | 2-digit month | `MM` | `%m` | `01` |
| `dd` | 2-digit day of month | `dd` | `%d` | `02` |
| `HH` | 2-digit hour (00-23) | `HH` | `%H` | `15` |
| `mm` | 2-digit minute | `mm` | `%M` | `04` |
| `ss` | 2-digit second | `ss` | `%S` | `05` |
| `SSS` | 3-digit millisecond | `SSS` | `%f[:3]` | `.000` (when preceded by `.`) |
| `'T'` | Literal `T` | `'T'` | `T` | `T` |
| `Z` / `XXX` | UTC `Z` or offset | `XXX` | `%z` / `Z` | `Z07:00` |

Default pattern across all three languages:
```text
%d{yyyy-MM-dd HH:mm:ss} [%level] [%thread] %logger - %msg%n
```
