package ai.arena.apagent.web;

import ai.arena.apagent.cases.CaseNotFoundException;
import ai.arena.apagent.cases.WorkflowConflictException;
import ai.arena.apagent.cases.WorkflowValidationException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.List;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(CaseNotFoundException.class)
    ResponseEntity<ApiError> notFound(CaseNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, "CASE_NOT_FOUND", exception.getMessage(), List.of());
    }

    @ExceptionHandler(WorkflowConflictException.class)
    ResponseEntity<ApiError> conflict(WorkflowConflictException exception) {
        return response(HttpStatus.CONFLICT, "WORKFLOW_CONFLICT", exception.getMessage(), List.of());
    }

    @ExceptionHandler(WorkflowValidationException.class)
    ResponseEntity<ApiError> workflowValidation(WorkflowValidationException exception) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REVIEW_ACTION", exception.getMessage(), List.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> invalidRequest(MethodArgumentNotValidException exception) {
        List<String> details = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .toList();
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Request validation failed.", details);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiError> constraintViolation(ConstraintViolationException exception) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Request validation failed.",
                List.of(exception.getMessage()));
    }

    private static ResponseEntity<ApiError> response(HttpStatus status, String code, String message, List<String> details) {
        return ResponseEntity.status(status)
                .body(new ApiError(Instant.now(), status.value(), code, message, details));
    }
}
