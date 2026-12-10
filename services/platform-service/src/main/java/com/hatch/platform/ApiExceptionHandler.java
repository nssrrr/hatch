package com.hatch.platform;

import com.hatch.platform.flow.FlowNotFoundException;
import com.hatch.platform.flow.FlowProblemsException;
import com.hatch.platform.flow.InvalidFlowException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// platform-service's one exception handler. Each answer's detail is written for the customer, because the frontend shows it.
@RestControllerAdvice
class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(FlowNotFoundException.class)
    ProblemDetail flowNotFound(FlowNotFoundException missing) {
        log.info(missing.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "This bot doesn't exist in this workspace.");
    }

    @ExceptionHandler(InvalidFlowException.class)
    ProblemDetail invalidFlow(InvalidFlowException invalid) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, invalid.getMessage());
    }

    // problems: [{ nodeId, message }], so the builder can show each one on its step
    @ExceptionHandler(FlowProblemsException.class)
    ProblemDetail flowProblems(FlowProblemsException refused) {
        log.info(refused.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Your bot isn't ready to go live yet.");
        problem.setProperty("problems", refused.problems());
        return problem;
    }
}
