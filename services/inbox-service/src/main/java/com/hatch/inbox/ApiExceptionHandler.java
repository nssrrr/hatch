package com.hatch.inbox;

import com.hatch.inbox.conversation.ConversationNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// inbox-service's one exception handler. Each answer's detail is written for the customer, because the frontend shows it.
@RestControllerAdvice
class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ConversationNotFoundException.class)
    ProblemDetail conversationNotFound(ConversationNotFoundException missing) {
        log.info(missing.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "This chat doesn't exist in this workspace.");
    }
}
