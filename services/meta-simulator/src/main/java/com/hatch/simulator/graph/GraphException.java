package com.hatch.simulator.graph;

import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.HttpStatus;

// A Graph API call refused the way Meta refuses it: the same status, type, code and wording, so Hatch sees what it would see from Meta
public class GraphException extends RuntimeException {

    private final HttpStatus status;
    private final String type;
    private final int code;
    private final Integer subcode;

    private GraphException(HttpStatus status, String message, String type, int code, Integer subcode) {
        super(message);
        this.status = status;
        this.type = type;
        this.code = code;
        this.subcode = subcode;
    }

    static GraphException missingToken() {
        return new GraphException(HttpStatus.BAD_REQUEST, "An access token is required to request this resource.", "OAuthException", 104, null);
    }

    static GraphException invalidToken() {
        return new GraphException(HttpStatus.UNAUTHORIZED, "Invalid OAuth access token - Cannot parse access token", "OAuthException", 190, null);
    }

    static GraphException invalidParameter(String message) {
        return new GraphException(HttpStatus.BAD_REQUEST, message, "OAuthException", 100, null);
    }

    // A template message Meta won't send: its own codes in the 132000s
    static GraphException templateRefused(int code, String message) {
        return new GraphException(HttpStatus.BAD_REQUEST, message, "OAuthException", code, null);
    }

    // Meta answers this both for an object that doesn't exist and for one the token can't see
    static GraphException unsupported(String method, String objectId) {
        String message = "Unsupported " + method + " request. Object with ID '" + objectId + "' does not exist, cannot be loaded due to missing permissions, or does not support this operation. Please read the Graph API documentation at https://developers.facebook.com/docs/graph-api";
        return new GraphException(HttpStatus.BAD_REQUEST, message, "GraphMethodException", 100, 33);
    }

    public HttpStatus status() {
        return status;
    }

    public ErrorResponse body() {
        return new ErrorResponse(new Error(getMessage(), type, code, subcode, fbtraceId()));
    }

    private static String fbtraceId() {
        return "SIM" + Long.toString(ThreadLocalRandom.current().nextLong(Long.MAX_VALUE), 36);
    }

    public record ErrorResponse(Error error) {
    }

    public record Error(String message, String type, int code, Integer errorSubcode, String fbtraceId) {
    }
}
