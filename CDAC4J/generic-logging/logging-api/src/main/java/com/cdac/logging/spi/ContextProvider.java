package com.cdac.logging.spi;

import com.cdac.logging.MDC;

import java.util.Map;

/**
 * Extension point for supplying contextual key-value attributes (such as correlation IDs)
 * attached to log events on the active execution flow.
 */
@FunctionalInterface
public interface ContextProvider {

    Map<String, String> getContext();

    static ContextProvider mdcDefault() {
        return MDC::getCopyOfContextMap;
    }
}
