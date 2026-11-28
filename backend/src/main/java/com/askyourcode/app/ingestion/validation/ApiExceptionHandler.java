package com.askyourcode.app.ingestion.validation;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Gives every rejected request the same JSON shape:
 * {@code {"error": "...", "field": "...", "details": "..."}}.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<Map<String, String>> handleInvalid(InvalidRequestException ex) {
        String error = ex.status() == HttpStatus.NOT_FOUND ? "Not found" : "Invalid request";
        return body(ex.status(), error, ex.field(), ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleBeanValidation(MethodArgumentNotValidException ex) {
        var fieldError = ex.getBindingResult().getFieldError();
        String field = fieldError != null ? fieldError.getField() : null;
        String details = fieldError != null ? fieldError.getDefaultMessage() : "Request body is invalid.";
        return body(HttpStatus.BAD_REQUEST, "Invalid request", field, details);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, String>> handleMissingParameter(MissingServletRequestParameterException ex) {
        return body(HttpStatus.BAD_REQUEST, "Invalid request", ex.getParameterName(),
                ex.getParameterName() + " is required.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, String>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return body(HttpStatus.BAD_REQUEST, "Invalid request", ex.getName(),
                ex.getName() + " has an invalid value.");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleUnreadable(HttpMessageNotReadableException ex) {
        return body(HttpStatus.BAD_REQUEST, "Invalid request", null,
                "Request body is missing or is not valid JSON for this endpoint.");
    }

    private ResponseEntity<Map<String, String>> body(HttpStatus status, String error, String field, String details) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("error", error);
        if (field != null) body.put("field", field);
        body.put("details", details);
        return ResponseEntity.status(status).body(body);
    }
}
