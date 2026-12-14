package com.omkar.durablejobs.common.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Handle common exceptions and return appropriate error responses
     */
    @ExceptionHandler({jakarta.validation.ValidationException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> badRequest(Exception exception) {
        return ResponseEntity.badRequest().body(new ErrorResponse(400, "Invalid request"));
    }

    /**
     * Handle JobNotFoundException and return a 404 Not Found response
     */
    @ExceptionHandler(JobNotFoundException.class)
    public ResponseEntity<ErrorResponse> notFound(JobNotFoundException exception) {
        return ResponseEntity.status(404).body(new ErrorResponse(404, exception.getMessage()));
    }


    // internal server error
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> unexpected(Exception exception) {
        return ResponseEntity.internalServerError().body(new ErrorResponse(500, "Internal server error"));
    }
}

