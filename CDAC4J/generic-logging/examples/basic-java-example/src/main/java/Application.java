import com.cdac.logging.Logger;
import com.cdac.logging.LoggerFactory;
import com.cdac.logging.MDC;

/**
 * Minimal example application demonstrating usage of the Generic Logging Framework
 * through the public {@code com.cdac.logging} abstraction layer.
 */
public class Application {

    private static final Logger logger =
            LoggerFactory.getLogger(Application.class);

    public static void main(String[] args) {
        logger.info("Hello from Generic Logging Framework");
        logger.info("Application started");
        logger.debug("Debugging application (hidden when level=INFO)");
        logger.warn("Something unexpected happened for module {}", "auth-service");

        try (MDC.CloseableEntry ignored = MDC.putCloseable("requestId", "req-1042")) {
            logger.info("Processing request with MDC context");
            simulateFailure();
        } catch (IllegalStateException ex) {
            logger.error("Application failed", ex);
        }
    }

    private static void simulateFailure() {
        throw new IllegalStateException("Simulated downstream timeout");
    }
}
