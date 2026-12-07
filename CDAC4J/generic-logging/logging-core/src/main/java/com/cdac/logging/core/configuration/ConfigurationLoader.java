package com.cdac.logging.core.configuration;

import com.cdac.logging.LogLevel;
import com.cdac.logging.exception.LoggingException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Loads {@link LoggingConfiguration} from registered
 * {@link ConfigurationProvider}s,
 * YAML/JSON files, properties files, classpath resources, or programmatic
 * builders,
 * following the canonical precedence defined in {@code spec/logging-spec.md}.
 */
public final class ConfigurationLoader {

    public static final String CONFIG_FILE_SYSTEM_PROPERTY = "cdac.logging.config";
    public static final String LEGACY_CONFIG_FILE_SYSTEM_PROPERTY = "generic.logging.config";
    public static final String ENV_CONFIG_PATH = "CDAC_LOGGING_CONFIG";

    private static final List<String> CLASSPATH_CANDIDATES = List.of(
            "cdac-logging.yaml",
            "cdac-logging.yml",
            "cdac-logging.properties",
            "generic-logging.properties");

    private static final List<ConfigurationProvider> PROVIDERS = new CopyOnWriteArrayList<>();

    private ConfigurationLoader() {
    }

    public static void registerProvider(ConfigurationProvider provider) {
        Objects.requireNonNull(provider, "provider must not be null");
        PROVIDERS.add(provider);
    }

    public static void clearProviders() {
        PROVIDERS.clear();
    }

    public static LoggingConfiguration loadDefault() {
        if (!PROVIDERS.isEmpty()) {
            List<ConfigurationProvider> sorted = PROVIDERS.stream()
                    .sorted(Comparator.comparingInt(ConfigurationProvider::getPriority).reversed())
                    .toList();
            for (ConfigurationProvider provider : sorted) {
                Optional<LoggingConfiguration> loaded = provider.load();
                if (loaded.isPresent()) {
                    return loaded.get();
                }
            }
        }

        String externalPath = firstNonBlank(
                System.getProperty(CONFIG_FILE_SYSTEM_PROPERTY),
                System.getProperty(LEGACY_CONFIG_FILE_SYSTEM_PROPERTY),
                System.getenv(ENV_CONFIG_PATH));
        if (externalPath != null) {
            return applyRuntimeOverrides(load(Path.of(externalPath.trim())));
        }

        ClassLoader cl = resolveClassLoader();
        for (String resource : CLASSPATH_CANDIDATES) {
            if (cl != null) {
                try (InputStream in = cl.getResourceAsStream(resource)) {
                    if (in != null) {
                        LoggingConfiguration base = isYamlResource(resource) ? loadYaml(in) : load(in);
                        return applyRuntimeOverrides(base);
                    }
                } catch (IOException ex) {
                    throw new LoggingException("Failed to read classpath configuration: " + resource, ex);
                }
            }
            Path cwdPath = Path.of(resource);
            if (Files.isRegularFile(cwdPath)) {
                return applyRuntimeOverrides(load(cwdPath));
            }
        }

        return applyRuntimeOverrides(DefaultConfiguration.defaults());
    }

    public static LoggingConfiguration load(Path filePath) {
        Objects.requireNonNull(filePath, "filePath must not be null");
        if (!Files.exists(filePath)) {
            throw new LoggingException("Logging configuration file not found: " + filePath);
        }
        String fileName = filePath.getFileName().toString().toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".yaml") || fileName.endsWith(".yml") || fileName.endsWith(".json")) {
            try {
                return loadYamlString(Files.readString(filePath, StandardCharsets.UTF_8));
            } catch (IOException ex) {
                throw new LoggingException("Failed to read YAML configuration from " + filePath, ex);
            }
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(filePath)) {
            props.load(in);
        } catch (IOException ex) {
            throw new LoggingException("Failed to load logging configuration from " + filePath, ex);
        }
        return fromProperties(props);
    }

    public static LoggingConfiguration load(InputStream inputStream) {
        Objects.requireNonNull(inputStream, "inputStream must not be null");
        Properties props = new Properties();
        try {
            props.load(inputStream);
        } catch (IOException ex) {
            throw new LoggingException("Failed to read logging configuration stream", ex);
        }
        return fromProperties(props);
    }

    public static LoggingConfiguration loadYaml(InputStream inputStream) {
        Objects.requireNonNull(inputStream, "inputStream must not be null");
        try {
            String text = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            return loadYamlString(text);
        } catch (IOException ex) {
            throw new LoggingException("Failed to read YAML configuration stream", ex);
        }
    }

    public static LoggingConfiguration loadYamlString(String yamlOrJson) {
        Map<String, Object> root = YamlSubsetParser.parseObject(yamlOrJson);
        return fromMap(root);
    }

    @SuppressWarnings("unchecked")
    public static LoggingConfiguration fromMap(Map<String, Object> root) {
        Objects.requireNonNull(root, "root map must not be null");
        Map<String, Object> loggingSection = root.get("logging") instanceof Map<?, ?> m
                ? (Map<String, Object>) m
                : root;

        DefaultConfiguration.Builder builder = DefaultConfiguration.builder();
        String levelStr = asString(loggingSection.get("level"));
        if (levelStr != null) {
            builder.rootLevel(LogLevel.parse(levelStr, DefaultConfiguration.DEFAULT_LEVEL));
        }

        String correlationKey = asString(loggingSection.get("correlationKey"));
        if (correlationKey != null) {
            builder.correlationKey(correlationKey);
        }

        if (loggingSection.get("loggers") instanceof Map<?, ?> loggersMap) {
            for (Map.Entry<?, ?> entry : loggersMap.entrySet()) {
                LogLevel lvl = LogLevel.parse(asString(entry.getValue()), null);
                if (lvl != null) {
                    builder.loggerLevel(String.valueOf(entry.getKey()), lvl);
                }
            }
        }

        if (loggingSection.get("processors") instanceof List<?> procList) {
            for (Object item : procList) {
                if (item instanceof Map<?, ?> rawProc) {
                    Map<String, Object> copy = toStringKeyMap(rawProc);
                    String type = asString(copy.get("type"));
                    builder.addProcessorConfig(new ProcessorConfig(type, copy));
                }
            }
        }

        if (loggingSection.get("filters") instanceof List<?> filterList) {
            for (Object item : filterList) {
                if (item instanceof Map<?, ?> rawFilter) {
                    Map<String, Object> copy = toStringKeyMap(rawFilter);
                    String type = asString(copy.get("type"));
                    builder.addFilterConfig(new FilterConfig(type, copy));
                }
            }
        }

        if (loggingSection.get("appenders") instanceof Map<?, ?> appendersMap) {
            for (Map.Entry<?, ?> entry : appendersMap.entrySet()) {
                String name = String.valueOf(entry.getKey());
                if (!(entry.getValue() instanceof Map<?, ?> rawApp)) {
                    continue;
                }
                Map<String, Object> appMap = toStringKeyMap(rawApp);
                String type = asString(appMap.get("type"));
                boolean enabled = asBoolean(appMap.get("enabled"), true);
                LogLevel appLevel = LogLevel.parse(asString(appMap.get("level")), null);
                String layout = asString(appMap.get("layout"));
                String pattern = asString(appMap.get("pattern"));
                if (pattern == null) {
                    pattern = DefaultConfiguration.DEFAULT_PATTERN;
                }
                String filePath = asString(appMap.get("filePath"));
                if (filePath == null) {
                    filePath = DefaultConfiguration.DEFAULT_FILE_PATH;
                }
                boolean append = asBoolean(appMap.get("append"), true);

                RollingPolicyConfig rolling = RollingPolicyConfig.defaults();
                if (appMap.get("rollingPolicy") instanceof Map<?, ?> rawRolling) {
                    Map<String, Object> rMap = toStringKeyMap(rawRolling);
                    rolling = new RollingPolicyConfig(
                            asString(rMap.get("maxFileSize")),
                            asInt(rMap.get("maxHistory"), RollingPolicyConfig.DEFAULT_MAX_HISTORY),
                            asString(rMap.get("fileNamePattern")),
                            asBoolean(rMap.get("rollOnDate"), false));
                }
                builder.addAppenderConfig(new AppenderConfig(
                        name, type, enabled, appLevel, layout, pattern, filePath, append, rolling));
            }
        }

        return builder.build();
    }

    public static LoggingConfiguration fromProperties(Properties properties) {
        Objects.requireNonNull(properties, "properties must not be null");
        DefaultConfiguration.Builder builder = DefaultConfiguration.builder()
                .properties(properties);

        String levelProp = properties.getProperty(LoggingConfiguration.KEY_LEVEL);
        builder.rootLevel(LogLevel.parse(levelProp, DefaultConfiguration.DEFAULT_LEVEL));

        String appenderProp = properties.getProperty(LoggingConfiguration.KEY_APPENDER);
        if (appenderProp != null && !appenderProp.isBlank()) {
            List<String> appenders = Arrays.stream(appenderProp.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
            builder.appenders(appenders);
        }

        String patternProp = properties.getProperty(LoggingConfiguration.KEY_PATTERN);
        if (patternProp != null && !patternProp.isBlank()) {
            builder.pattern(patternProp);
        }

        String filePathProp = properties.getProperty(LoggingConfiguration.KEY_FILE_PATH);
        if (filePathProp != null && !filePathProp.isBlank()) {
            builder.filePath(filePathProp.trim());
        }

        String corrProp = properties.getProperty(LoggingConfiguration.KEY_CORRELATION_KEY);
        if (corrProp != null && !corrProp.isBlank()) {
            builder.correlationKey(corrProp.trim());
        }

        for (String name : properties.stringPropertyNames()) {
            if (name.startsWith(LoggingConfiguration.KEY_LOGGER_PREFIX)) {
                String loggerName = name.substring(LoggingConfiguration.KEY_LOGGER_PREFIX.length());
                LogLevel loggerLevel = LogLevel.parse(properties.getProperty(name), null);
                if (loggerLevel != null) {
                    builder.loggerLevel(loggerName, loggerLevel);
                }
            }
        }
        return builder.build();
    }

    private static LoggingConfiguration applyRuntimeOverrides(LoggingConfiguration base) {
        String levelOverride = firstNonBlank(
                System.getProperty(LoggingConfiguration.KEY_LEVEL),
                System.getenv("CDAC_LOGGING_LEVEL")
        );
        String appenderOverride = firstNonBlank(
                System.getProperty(LoggingConfiguration.KEY_APPENDER),
                System.getenv("CDAC_LOGGING_APPENDER")
        );
        String patternOverride = firstNonBlank(
                System.getProperty(LoggingConfiguration.KEY_PATTERN),
                System.getenv("CDAC_LOGGING_PATTERN")
        );
        String fileOverride = firstNonBlank(
                System.getProperty(LoggingConfiguration.KEY_FILE_PATH),
                System.getenv("CDAC_LOGGING_FILE_PATH")
        );

        if (levelOverride == null && appenderOverride == null
                && patternOverride == null && fileOverride == null) {
            return base;
        }

        DefaultConfiguration.Builder builder = DefaultConfiguration.builder()
                .rootLevel(levelOverride != null ? LogLevel.parse(levelOverride, base.getRootLevel()) : base.getRootLevel())
                .pattern(patternOverride != null ? patternOverride : base.getPattern())
                .filePath(fileOverride != null ? fileOverride : base.getFilePath())
                .correlationKey(base.getCorrelationKey())
                .properties(base.toProperties());

        base.getLoggerLevels().forEach(builder::loggerLevel);
        base.getFilterConfigs().forEach(builder::addFilterConfig);
        base.getProcessorConfigs().forEach(builder::addProcessorConfig);

        if (appenderOverride != null) {
            builder.appender(appenderOverride);
        } else if (!base.getAppenderConfigs().isEmpty()) {
            base.getAppenderConfigs().forEach(ac -> builder.addAppenderConfig(new AppenderConfig(
                    ac.name(),
                    ac.type(),
                    ac.enabled(),
                    ac.level(),
                    ac.layout(),
                    patternOverride != null ? patternOverride : ac.pattern(),
                    fileOverride != null ? fileOverride : ac.filePath(),
                    ac.append(),
                    ac.rollingPolicy()
            )));
        } else {
            builder.appenders(base.getAppenders());
        }
        return builder.build();
    }

    private static ClassLoader resolveClassLoader() {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        return cl != null ? cl : ConfigurationLoader.class.getClassLoader();
    }

    private static boolean isYamlResource(String resource) {
        String lower = resource.toLowerCase(Locale.ROOT);
        return lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".json");
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private static Map<String, Object> toStringKeyMap(Map<?, ?> raw) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            copy.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return copy;
    }

    private static String asString(Object val) {
        return val == null ? null : String.valueOf(val);
    }

    private static boolean asBoolean(Object val, boolean fallback) {
        if (val instanceof Boolean b) {
            return b;
        }
        if (val instanceof String s && !s.isBlank()) {
            return Boolean.parseBoolean(s.trim());
        }
        return fallback;
    }

    private static int asInt(Object val, int fallback) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
