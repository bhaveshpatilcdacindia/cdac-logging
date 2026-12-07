package com.cdac.logging.exception;

/**
 * Unchecked exception thrown when the logging framework encounters a fatal configuration
 * or provider initialization error.
 */
public class LoggingException extends RuntimeException {

    public LoggingException(String message) {
        super(message);
    }

    public LoggingException(String message, Throwable cause) {
        super(message, cause);
    }

    public LoggingException(Throwable cause) {
        super(cause);
    }
}
