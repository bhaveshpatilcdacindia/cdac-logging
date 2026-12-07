from __future__ import annotations

from threading import RLock


class Marker:
    """Hierarchical tag attached to log events independently of logger names."""

    def __init__(self, name: str) -> None:
        if not name or not name.strip():
            raise ValueError("Marker name must not be blank")
        self._name = name.strip()
        self._references: list[Marker] = []
        self._lock = RLock()

    @classmethod
    def of(cls, name: str) -> Marker:
        return cls(name)

    @property
    def name(self) -> str:
        return self._name

    def add(self, reference: Marker) -> None:
        if reference is None:
            raise ValueError("Marker reference must not be None")
        if reference is self:
            return
        with self._lock:
            if reference not in self._references:
                self._references.append(reference)

    def contains(self, target: Marker | None) -> bool:
        if target is None:
            return False
        if self == target:
            return True
        with self._lock:
            return any(ref.contains(target) for ref in self._references)

    def __eq__(self, other: object) -> bool:
        return isinstance(other, Marker) and self._name == other._name

    def __hash__(self) -> int:
        return hash(self._name)

    def __str__(self) -> str:
        return self._name
