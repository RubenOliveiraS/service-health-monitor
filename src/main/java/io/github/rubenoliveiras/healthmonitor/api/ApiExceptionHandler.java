package io.github.rubenoliveiras.healthmonitor.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Errors are answered as RFC 9457 "problem details" JSON. Validation errors
 * (for example days=0) are converted by Spring itself, because
 * spring.mvc.problemdetails.enabled is on.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ServiceNotFoundException.class)
    ProblemDetail notFound(ServiceNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Service not found");
        return problem;
    }

    @ExceptionHandler(CheckRunInProgressException.class)
    ProblemDetail busy(CheckRunInProgressException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Check run in progress");
        return problem;
    }
}
