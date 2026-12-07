package com.cdac.logging.distribution;

import com.cdac.logging.LogLevel;
import com.cdac.logging.Logger;
import com.cdac.logging.LoggerFactory;
import com.cdac.logging.MDC;
import com.cdac.logging.Marker;
import com.cdac.logging.backend.GenericLoggingProvider;
import com.cdac.logging.core.configuration.ConfigurationLoader;
import com.cdac.logging.core.configuration.LoggingConfiguration;
import com.cdac.logging.core.configuration.YamlSubsetParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * CLI runner executing shared compatibility vectors from {@code spec/compatibility-vectors/}
 * against the real Java logging runtime.
 */
public final class CompatibilityVectorRunner {

    private CompatibilityVectorRunner() {
    }

    public static void main(String[] args) throws Exception {
        Path vectorPath = null;
        Path outDir = null;
        for (int i = 0; i < args.length - 1; i++) {
            if ("--vector".equals(args[i])) {
                vectorPath = Path.of(args[i + 1]);
            } else if ("--out".equals(args[i])) {
                outDir = Path.of(args[i + 1]);
            }
        }
        if (vectorPath == null || outDir == null) {
            throw new IllegalArgumentException("Usage: --vector <file> --out <dir>");
        }
        executeVector(vectorPath, outDir);
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> executeVector(Path vectorPath, Path outDir) throws Exception {
        Files.createDirectories(outDir);
        String raw = Files.readString(vectorPath, StandardCharsets.UTF_8);
        String normalizedOut = outDir.toAbsolutePath().toString().replace("\\", "/");
        String substituted = raw.replace("${OUT_DIR}", normalizedOut);
        Map<String, Object> vector = YamlSubsetParser.parseObject(substituted);

        LoggingConfiguration cfg;
        if (vector.get("yamlConfigFile") instanceof String yamlFileName) {
            Path yamlPath = vectorPath.getParent().resolve(yamlFileName);
            String yamlRaw = Files.readString(yamlPath, StandardCharsets.UTF_8)
                    .replace("${OUT_DIR}", normalizedOut);
            cfg = ConfigurationLoader.loadYamlString(yamlRaw);
        } else {
            Map<String, Object> configMap = (Map<String, Object>) vector.get("config");
            cfg = ConfigurationLoader.fromMap(configMap);
        }

        GenericLoggingProvider provider = (GenericLoggingProvider) LoggerFactory.getProvider();
        provider.reconfigure(cfg);

        List<Object> ops = (List<Object>) vector.get("operations");
        for (Object item : ops) {
            Map<String, Object> op = (Map<String, Object>) item;
            String loggerName = String.valueOf(op.get("logger"));
            LogLevel level = LogLevel.parse(String.valueOf(op.get("level")), LogLevel.INFO);
            String message = String.valueOf(op.get("message"));
            Marker marker = op.get("marker") instanceof String m ? Marker.of(m) : null;

            Object[] msgArgs = op.get("args") instanceof List<?> list ? list.toArray() : new Object[0];
            Map<String, Object> fields = op.get("fields") instanceof Map<?, ?> f
                    ? castStringObjectMap(f)
                    : Map.of();
            Throwable throwable = op.get("errorMessage") instanceof String errMsg
                    ? new IllegalStateException(errMsg)
                    : null;

            Map<String, String> previousMdc = MDC.getCopyOfContextMap();
            try {
                if (op.get("context") instanceof Map<?, ?> ctxMap) {
                    for (Map.Entry<?, ?> entry : ctxMap.entrySet()) {
                        MDC.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                    }
                }
                Logger logger = LoggerFactory.getLogger(loggerName);
                logger.log(level, marker, fields, throwable, message, msgArgs);
            } finally {
                MDC.setContextMap(previousMdc);
            }
        }
        provider.shutdown();
        return vector;
    }

    private static Map<String, Object> castStringObjectMap(Map<?, ?> raw) {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            result.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }
}
