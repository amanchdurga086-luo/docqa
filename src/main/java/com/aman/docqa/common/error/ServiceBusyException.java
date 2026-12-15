package com.aman.docqa.common.error;

/**
 * Thrown when a bounded background queue cannot accept additional work.
 */
public class ServiceBusyException extends RuntimeException {

    public ServiceBusyException(String message, Throwable cause) {
        super(message, cause);
    }
}
