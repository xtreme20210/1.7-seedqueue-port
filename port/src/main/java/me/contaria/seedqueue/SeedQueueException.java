package me.contaria.seedqueue;

/**
 * Thrown on the SeedQueue thread when creating a queued world fails.
 */
public class SeedQueueException extends RuntimeException {

    public SeedQueueException(String message) {
        super(message);
    }

    public SeedQueueException(String message, Throwable cause) {
        super(message, cause);
    }
}
