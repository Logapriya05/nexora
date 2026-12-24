package com.nexora.common.api;

import com.nexora.common.ratelimit.TooManyRequestsException;
import java.net.URI;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Every error leaves the API as RFC 7807 Problem Details (application/problem+json).
 * The parent class already maps Spring MVC errors (bad parameter types, validation of
 * @Min/@Max request params, unknown routes) to Problem Details; here we add our own.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final int RETRY_AFTER_SECONDS = 5;
    /** PostgreSQL has no NUL character in texts; it is invisible, so nobody types it by accident. */
    private static final String UNSTORABLE_TEXT = "22021";

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail handleNotFound(ResourceNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Resource not found");
        problem.setType(URI.create("https://nexora.local/problems/not-found"));
        return problem;
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail handleConflict(ConflictException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Conflict");
        problem.setType(URI.create("https://nexora.local/problems/conflict"));
        return problem;
    }

    /** Two people saved the same row at the same moment, and this one was second. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail handleStaleChange(OptimisticLockingFailureException ex) {
        return handleConflict(new ConflictException("Somebody else changed this at the same time; reload and try again"));
    }

    @ExceptionHandler(TooManyRequestsException.class)
    ResponseEntity<ProblemDetail> handleTooManyRequests(TooManyRequestsException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
        problem.setTitle("Too many requests");
        problem.setType(URI.create("https://nexora.local/problems/too-many-requests"));
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds())).body(problem);
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail handleInvalidRequest(InvalidRequestException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Invalid request");
        problem.setType(URI.create("https://nexora.local/problems/validation"));
        return problem;
    }

    /** One message for wrong password, unknown email and disabled account, so login does not reveal which emails exist. */
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handleUnauthenticated(AuthenticationException ex) {
        if (isDatabaseUnavailable(ex)) { // the password could not be checked, which does not make it wrong
            return databaseUnavailable(ex);
        }
        boolean failedLogin = ex instanceof BadCredentialsException || ex instanceof AccountStatusException;
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,
                failedLogin ? "Email or password is incorrect" : "Log in to use this endpoint");
        problem.setTitle("Unauthorized");
        problem.setType(URI.create("https://nexora.local/problems/unauthorized"));
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleForbidden(AccessDeniedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex instanceof CsrfException
                ? "The CSRF token is missing or out of date; send the XSRF-TOKEN cookie value as X-XSRF-TOKEN"
                : "Your account does not have the role this endpoint needs");
        problem.setTitle("Forbidden");
        problem.setType(URI.create("https://nexora.local/problems/forbidden"));
        return problem;
    }

    /** Request parameter constraints (@Min, @Max, @Size): report which parameter failed and why. */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        // A @Valid request body arrives here as ParameterErrors when the controller also validates path or
        // query parameters; report its field names (quantity: ...) rather than the parameter name (request: ...).
        List<String> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result instanceof ParameterErrors body
                        ? body.getFieldErrors().stream()
                                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                                .sorted()
                        : result.getResolvableErrors().stream()
                                .map(error -> result.getMethodParameter().getParameterName() + ": "
                                        + error.getDefaultMessage()))
                .toList();
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
        problem.setTitle("Invalid request");
        problem.setType(URI.create("https://nexora.local/problems/validation"));
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Request body constraints (@Valid DTOs): one "field: message" entry per violation. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        List<String> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .sorted()
                .toList();
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
        problem.setTitle("Invalid request");
        problem.setType(URI.create("https://nexora.local/problems/validation"));
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Last resort: log the cause, but never leak stack traces or SQL to the client. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        if (hasSqlState(ex, UNSTORABLE_TEXT)) {
            return ResponseEntity.badRequest().body(handleInvalidRequest(
                    new InvalidRequestException("The text contains a character that cannot be stored")));
        }
        if (isDatabaseUnavailable(ex)) {
            return databaseUnavailable(ex);
        }
        log.error("Unhandled error", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");
        problem.setTitle("Internal error");
        return ResponseEntity.internalServerError().body(problem);
    }

    /** No connection in time, or it broke: SQL state class 08, or 57P01 to 57P03 while PostgreSQL stops or starts. */
    private static boolean isDatabaseUnavailable(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLTransientConnectionException) {
                return true;
            }
            if (cause instanceof SQLException sql && sql.getSQLState() != null
                    && (sql.getSQLState().startsWith("08") || sql.getSQLState().startsWith("57P0"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasSqlState(Throwable ex, String state) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && state.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    /** Not a fault of the request: say that trying again helps. One line in the log, because every request ends up here. */
    private static ResponseEntity<ProblemDetail> databaseUnavailable(Exception ex) {
        log.warn("The database is not available: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "NEXORA cannot reach its data right now. Please try again in a moment.");
        problem.setTitle("Temporarily unavailable");
        problem.setType(URI.create("https://nexora.local/problems/unavailable"));
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(RETRY_AFTER_SECONDS)).body(problem);
    }
}
