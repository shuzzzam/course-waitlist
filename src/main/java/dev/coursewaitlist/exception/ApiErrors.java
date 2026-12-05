package dev.coursewaitlist.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Instant;
import java.util.TreeMap;
import org.slf4j.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiErrors {
    private static final Logger LOG = LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handle(Exception exception, HttpServletRequest request) {
        var headers = new HttpHeaders();
        var problem = switch (exception) {
            case RegistrationFailure failure -> ProblemDetail.forStatusAndDetail(switch (failure.reason()) {
                case INVALID_ID -> HttpStatus.BAD_REQUEST;
                case UNKNOWN_LEARNER -> HttpStatus.NOT_FOUND;
                case PREREQUISITE, NO_SEAT -> HttpStatus.CONFLICT;
            }, failure.getMessage());
            case MethodArgumentNotValidException invalid -> {
                var errors = new TreeMap<String, String>();
                invalid.getBindingResult().getFieldErrors().forEach(error ->
                        errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
                var body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed.");
                body.setProperty("fieldErrors", errors);
                yield body;
            }
            case PessimisticLockingFailureException busy -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, "The offering is busy. Retry the request.");
            case org.springframework.http.converter.HttpMessageNotReadableException malformed ->
                    ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Malformed enrollment request.");
            case org.springframework.web.method.annotation.MethodArgumentTypeMismatchException mismatch ->
                    ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid path parameter.");
            case ErrorResponse transport -> {
                headers.putAll(transport.getHeaders());
                yield transport.getBody();
            }
            default -> {
                LOG.atError().setCause(exception).addKeyValue("path", request.getRequestURI())
                        .log("Registration request failed");
                yield ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error.");
            }
        };
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("timestamp", Instant.now());
        headers.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return new ResponseEntity<>(problem, headers, HttpStatusCode.valueOf(problem.getStatus()));
    }
}
