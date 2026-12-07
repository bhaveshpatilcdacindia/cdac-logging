package com.cdac.logging;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Named tag used to enrich or filter log events independently of logger hierarchy.
 */
public final class Marker {

    private final String name;
    private final Set<Marker> references = new LinkedHashSet<>();

    private Marker(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Marker name must not be null or blank");
        }
        this.name = name;
    }

    /**
     * Creates a marker with the given non-blank name.
     */
    public static Marker of(String name) {
        return new Marker(name);
    }

    public String getName() {
        return name;
    }

    public synchronized void add(Marker reference) {
        Objects.requireNonNull(reference, "Marker reference must not be null");
        if (reference == this) {
            return;
        }
        references.add(reference);
    }

    public synchronized boolean contains(Marker target) {
        if (target == null) {
            return false;
        }
        if (this.equals(target)) {
            return true;
        }
        for (Marker ref : references) {
            if (ref.contains(target)) {
                return true;
            }
        }
        return false;
    }

    public synchronized Set<Marker> getReferences() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(references));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Marker marker)) {
            return false;
        }
        return name.equals(marker.name);
    }

    @Override
    public int hashCode() {
        return name.hashCode();
    }

    @Override
    public String toString() {
        return name;
    }
}
