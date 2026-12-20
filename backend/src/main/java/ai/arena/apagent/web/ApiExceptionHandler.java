package ai.arena.apagent.web;

import ai.arena.apagent.cases.domain.CaseNotFoundException;
import ai.arena.apagent.cases.domain.InvalidIdempotencyKeyException;
import ai.arena.apagent.cases.domain.WorkflowConflictException;
import ai.arena.apagent.cases.domain.WorkflowValidationException;
import ai.arena.apagent.documents.PdfExtractionException;
import com.mongodb.MongoException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.List;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(CaseNotFoundException.class)
    ResponseEntity<ApiError> notFound(CaseNotFoundException exception, HttpServletRequest request) {
        return response(HttpStatus.NOT_FOUND, "CASE_NOT_FOUND", exception.getMessage(), List.of(), request);
    }

    @ExceptionHandler(WorkflowConflictException.class)
    ResponseEntity<ApiError> conflict(WorkflowConflictException exception, HttpServletRequest request) {
        return response(HttpStatus.CONFLICT, "WORKFLOW_CONFLICT", exception.getMessage(), List.of(), request);
    }

    @ExceptionHandler(InvalidIdempotencyKeyException.class)
    ResponseEntity<ApiError> invalidIdempotencyKey(InvalidIdempotencyKeyException exception, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY", exception.getMessage(), List.of(), request);
    }

    @ExceptionHandler(WorkflowValidationException.class)
    ResponseEntity<ApiError> workflowValidation(WorkflowValidationException exception, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REVIEW_ACTION", exception.getMessage(), List.of(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> invalidRequest(MethodArgumentNotValidException exception, HttpServletRequest request) {
        List<String> details = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .toList();
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Request validation failed.", details, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> unreadableRequest(HttpMessageNotReadableException exception, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Request body is missing or malformed.", List.of(), request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ApiError> missingParameter(MissingServletRequestParameterException exception, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "A required request parameter is missing.", List.of(), request);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    ResponseEntity<ApiError> missingRequestPart(MissingServletRequestPartException exception, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "A required multipart file part is missing.", List.of(), request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiError> unsupportedMediaType(HttpMediaTypeNotSupportedException exception, HttpServletRequest request) {
        return response(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                "Use a supported request content type.", List.of(), request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> unsupportedMethod(HttpRequestMethodNotSupportedException exception, HttpServletRequest request) {
        return response(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "This HTTP method is not supported for the requested path.", List.of(), request);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiError> authenticationRequired(AuthenticationException exception, HttpServletRequest request) {
        return response(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "Valid authentication is required.", List.of(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> accessDenied(AccessDeniedException exception, HttpServletRequest request) {
        return response(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You do not have permission to perform this action.", List.of(), request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiError> constraintViolation(ConstraintViolationException exception, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Request validation failed.",
                List.of(exception.getMessage()), request);
    }

    @ExceptionHandler(PdfExtractionException.class)
    ResponseEntity<ApiError> pdfExtraction(PdfExtractionException exception, HttpServletRequest request) {
        return response(exception.status(), exception.code(), exception.getMessage(), List.of(), request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiError> uploadTooLarge(MaxUploadSizeExceededException exception, HttpServletRequest request) {
        return response(HttpStatus.PAYLOAD_TOO_LARGE, "PDF_TOO_LARGE",
                "This demo accepts PDF uploads up to 2,000,000 bytes.", List.of(), request);
    }

    @ExceptionHandler({DataAccessException.class, MongoException.class})
    ResponseEntity<ApiError> persistenceFailure(Exception exception, HttpServletRequest request) {
        String requestId = requestId(request);
        LOGGER.warn("Persistence operation failed; requestId={}, exceptionType={}",
                requestId, exception.getClass().getSimpleName());
        return response(HttpStatus.SERVICE_UNAVAILABLE, "PERSISTENCE_UNAVAILABLE",
                "The database did not confirm this operation. Check case history before retrying; submissions can be safely retried with the same Idempotency-Key.",
                List.of(), request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpectedFailure(Exception exception, HttpServletRequest request) {
        String requestId = requestId(request);
        LOGGER.error("Unhandled API failure; requestId={}, exceptionType={}",
                requestId, exception.getClass().getSimpleName());
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "The request could not be completed. Use the request ID when checking server logs.", List.of(), request);
    }

    private static ResponseEntity<ApiError> response(
            HttpStatus status,
            String code,
            String message,
            List<String> details,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(status)
                .body(new ApiError(Instant.now(), status.value(), code, message, requestId(request), details));
    }

    private static String requestId(HttpServletRequest request) {
        Object value = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        return value instanceof String requestId ? requestId : null;
    }
}
