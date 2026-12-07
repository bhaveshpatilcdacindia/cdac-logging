package com.cdac.logging.core.configuration;

import java.util.Optional;

/**
 * Pluggable configuration source abstraction (file, classpath, environment, remote, or programmatic).
 */
public interface ConfigurationProvider {

    String getName();

    default int getPriority() {
        return 0;
    }

    Optional<LoggingConfiguration> load();
}
