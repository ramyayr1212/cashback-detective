package com.cashbackdetective;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import java.util.UUID;

final class ApiError extends RuntimeException {
    final HttpStatus status;
    final String code;

    ApiError(HttpStatus status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }

    static ApiError missing() {
        return new ApiError(HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    static ApiError conflict(String code) {
        return new ApiError(HttpStatus.CONFLICT, code);
    }

    static ApiError invalid(String code) {
        return new ApiError(HttpStatus.UNPROCESSABLE_ENTITY, code);
    }
}

@RestControllerAdvice
class ApiExceptionAdvice {
    @ExceptionHandler(ApiError.class)
    ResponseEntity<ProblemDetail> apiError(ApiError error, HttpServletRequest request) {
        var response = ResponseEntity.status(error.status);
        if (error.status == HttpStatus.TOO_MANY_REQUESTS) {
            response.header("Retry-After", "60");
        }
        return response.body(problem(error.status, error.code, request));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail limit(HttpServletRequest request) {
        return problem(HttpStatus.PAYLOAD_TOO_LARGE, "UPLOAD_LIMIT", request);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
        MissingServletRequestPartException.class, org.springframework.web.bind.MissingServletRequestParameterException.class})
    ProblemDetail malformed(HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException validation, HttpServletRequest request) {
        var error = problem(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", request);
        error.setProperty("errors", validation.getBindingResult().getFieldErrors().stream()
                .map(field -> java.util.Map.of("field", field.getField(), "code", "INVALID_VALUE")).distinct().toList());
        return error;
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    ResponseEntity<ProblemDetail> databaseFailure(HttpServletRequest request) {
        return ResponseEntity.status(503).body(problem(HttpStatus.SERVICE_UNAVAILABLE, "DATA_UNAVAILABLE", request));
    }

    static ProblemDetail problem(HttpStatus status, String code, HttpServletRequest request) {
        var detail = ProblemDetail.forStatus(status);
        detail.setProperty("code", code);
        detail.setProperty("requestId", UUID.randomUUID().toString());
        return detail;
    }
}
