package com.hatch.connector;

import com.hatch.connector.account.NumberAlreadyConnectedException;
import com.hatch.connector.meta.MetaRejectedException;
import com.hatch.connector.template.TemplateSyncRefusedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;

// The connector's one exception handler. Each answer's detail is written for the customer, because the frontend shows it.
@RestControllerAdvice
class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(MetaRejectedException.class)
    ProblemDetail metaRejected(MetaRejectedException rejected) {
        log.info("Meta rejected a customer's details: {}", rejected.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Meta didn't accept these details: " + rejected.getMessage());
    }

    @ExceptionHandler(NumberAlreadyConnectedException.class)
    ProblemDetail numberAlreadyConnected(NumberAlreadyConnectedException taken) {
        log.info(taken.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "This number is already connected to another Hatch workspace.");
    }

    @ExceptionHandler(TemplateSyncRefusedException.class)
    ProblemDetail templateSyncRefused(TemplateSyncRefusedException refused) {
        log.info(refused.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Meta wouldn't share your templates: " + refused.getCause().getMessage() + " If your access token has expired, connect your number again in Settings with a new one.");
    }

    // Meta answered with a 5xx, or didn't answer at all
    @ExceptionHandler(RestClientException.class)
    ProblemDetail metaUnreachable(RestClientException failure) {
        log.warn("Couldn't reach Meta's Graph API", failure);
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "Couldn't reach Meta just now. Try again in a minute.");
    }
}
