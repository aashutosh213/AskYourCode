package com.askyourcode.app.ingestion.validation;

import org.springframework.http.HttpStatus;

/**
 * Raised by request validation and repository lookup. The API exception
 * handler turns it into a JSON error body with the given status.
 */
public class InvalidRequestException extends RuntimeException {

    private final HttpStatus status;
    private final String field;

    public InvalidRequestException(HttpStatus status, String field, String message) {
        super(message);
        this.status = status;
        this.field = field;
    }

    public static InvalidRequestException badRequest(String field, String message) {
        return new InvalidRequestException(HttpStatus.BAD_REQUEST, field, message);
    }

    public static InvalidRequestException notFound(String field, String message) {
        return new InvalidRequestException(HttpStatus.NOT_FOUND, field, message);
    }

    public HttpStatus status() {
        return status;
    }

    public String field() {
        return field;
    }
}
