package com.omkar.durablejobs.common.exception;

import java.sql.SQLException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler({ValidationException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> badRequest(Exception exception) {
        return ResponseEntity.badRequest().body(new ErrorResponse(400, "Invalid request"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> responseStatus(ResponseStatusException exception,
                                                         HttpServletRequest request) {
        if (exception.getStatusCode().value() == 400) {
            return badRequest(exception);
        }
        return unexpected(exception, request);
    }

    @ExceptionHandler(JobNotFoundException.class)
    public ResponseEntity<ErrorResponse> notFound(JobNotFoundException exception) {
        return ResponseEntity.status(404).body(new ErrorResponse(404, exception.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> unexpected(Exception exception, HttpServletRequest request) {
        Throwable rootCause = exception;
        while (rootCause.getCause() != null) {
            rootCause = rootCause.getCause();
        }
        String sqlState = rootCause instanceof SQLException sqlException ? sqlException.getSQLState() : null;
        log.error("Request failed method={} path={} status=500 errorType={} rootErrorType={} sqlState={}",
                request != null ? request.getMethod() : null,
                request != null ? request.getRequestURI() : null,
                exception.getClass().getSimpleName(),
                rootCause.getClass().getSimpleName(),
                sqlState);
        return ResponseEntity.internalServerError().body(new ErrorResponse(500, "Internal server error"));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> invalidMethod(HttpRequestMethodNotSupportedException exception, HttpServletResponse response) {
        response.setHeader("Allow", String.join(", ", exception.getSupportedMethods()));

        return ResponseEntity.status(405).body(new ErrorResponse(405, "Method not allowed"));
    }

}

