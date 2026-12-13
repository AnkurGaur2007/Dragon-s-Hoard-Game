package com.dragonshoard.web;

import com.fasterxml.jackson.databind.JsonNode;

/** An error with an HTTP status, a stable machine code, and optional structured details. */
public final class ApiException extends RuntimeException {
    private final int status;
    private final String code;
    private final JsonNode details;

    public ApiException(int status, String code, String message) {
        this(status, code, message, null);
    }

    public ApiException(int status, String code, String message, JsonNode details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public JsonNode details() {
        return details;
    }
}
