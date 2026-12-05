package com.hatch.simulator;

import com.hatch.simulator.graph.GraphException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// The simulator's one exception handler. Graph API refusals answer in Meta's error format; the page's errors answer
// with a ProblemDetail whose detail the page shows as it is.
@RestControllerAdvice
class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(GraphException.class)
    ResponseEntity<GraphException.ErrorResponse> graphRefused(GraphException refused) {
        log.info("Refused a Graph API call: {}", refused.getMessage());
        return ResponseEntity.status(refused.status()).body(refused.body());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badRequest(IllegalArgumentException invalid) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, invalid.getMessage());
    }

    // The simulator is missing a setting, like its app secret
    @ExceptionHandler(IllegalStateException.class)
    ProblemDetail misconfigured(IllegalStateException misconfigured) {
        log.error("The simulator can't do this: {}", misconfigured.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, misconfigured.getMessage());
    }
}
