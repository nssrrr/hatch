package com.hatch.inbox;

import com.hatch.inbox.conversation.ConversationNotFoundException;
import com.hatch.inbox.conversation.InvalidPageException;
import com.hatch.inbox.conversation.InvalidReplyException;
import com.hatch.inbox.conversation.MessageNotFoundException;
import com.hatch.inbox.conversation.ReplyWindowClosedException;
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

    @ExceptionHandler(MessageNotFoundException.class)
    ProblemDetail messageNotFound(MessageNotFoundException missing) {
        log.info(missing.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "This message isn't in this chat.");
    }

    @ExceptionHandler(InvalidPageException.class)
    ProblemDetail invalidPage(InvalidPageException invalid) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, invalid.getMessage());
    }

    @ExceptionHandler(InvalidReplyException.class)
    ProblemDetail invalidReply(InvalidReplyException invalid) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, invalid.getMessage());
    }

    @ExceptionHandler(ReplyWindowClosedException.class)
    ProblemDetail replyWindowClosed(ReplyWindowClosedException closed) {
        log.info(closed.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ReplyWindowClosedException.FOR_THE_AGENT);
    }
}
