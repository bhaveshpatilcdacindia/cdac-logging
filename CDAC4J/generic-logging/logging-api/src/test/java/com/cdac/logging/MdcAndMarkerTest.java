package com.cdac.logging;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MdcAndMarkerTest {

    @AfterEach
    void cleanup() {
        MDC.clear();
    }

    @Test
    void mdcPutCloseableRestoresPreviousValue() {
        MDC.put("traceId", "outer");
        try (MDC.CloseableEntry ignored = MDC.putCloseable("traceId", "inner")) {
            assertEquals("inner", MDC.get("traceId"));
            Map<String, String> snapshot = MDC.getCopyOfContextMap();
            assertEquals("inner", snapshot.get("traceId"));
        }
        assertEquals("outer", MDC.get("traceId"));
    }

    @Test
    void markerSupportsReferences() {
        Marker sql = Marker.of("SQL");
        Marker audit = Marker.of("AUDIT");
        audit.add(sql);

        assertTrue(audit.contains(audit));
        assertTrue(audit.contains(sql));
        assertFalse(sql.contains(audit));
    }
}
