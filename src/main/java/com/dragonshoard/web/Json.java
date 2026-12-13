package com.dragonshoard.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.javalin.http.Context;

import java.nio.charset.StandardCharsets;

/** JSON envelope helpers: {@code {"ok":true,"data":...}} or {@code {"ok":false,"error":{...}}}. */
public final class Json {
    public static final ObjectMapper MAPPER = new ObjectMapper();
    public static final int MAX_BODY_BYTES = 8 * 1024;
    /** Set once an envelope is written, so Javalin's status fallbacks never overwrite it. */
    public static final String WRITTEN = "hoard.envelopeWritten";

    private Json() {
    }

    public static ObjectNode ok(Object data) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("ok", true);
        root.set("data", MAPPER.valueToTree(data));
        return root;
    }

    public static ObjectNode error(String code, String message, JsonNode details) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("ok", false);
        ObjectNode err = root.putObject("error");
        err.put("code", code);
        err.put("message", message);
        if (details != null) {
            err.set("details", details);
        }
        return root;
    }

    public static void send(Context ctx, int status, JsonNode body) {
        ctx.attribute(WRITTEN, Boolean.TRUE);
        ctx.status(status);
        ctx.header("Content-Type", "application/json; charset=utf-8");
        try {
            ctx.result(MAPPER.writeValueAsString(body));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not serialize a response envelope", e);
        }
    }

    /** Sends an ApiException as the standard error envelope. Leaves a committed response alone. */
    public static void sendError(Context ctx, ApiException e) {
        if (ctx.res().isCommitted()) {
            return;
        }
        send(ctx, e.status(), error(e.code(), e.getMessage(), e.details()));
    }

    public static void sendError(Context ctx, int status, String code, String message) {
        if (ctx.res().isCommitted()) {
            return;
        }
        send(ctx, status, error(code, message, null));
    }

    /** Writes a fallback only when no envelope has been written yet. */
    public static void fallback(Context ctx, int status, String code, String message) {
        if (ctx.res().isCommitted() || ctx.attribute(WRITTEN) != null) {
            return;
        }
        send(ctx, status, error(code, message, null));
    }

    public static JsonNode parse(byte[] body) {
        if (body.length > MAX_BODY_BYTES) {
            throw new ApiException(413, "PAYLOAD_TOO_LARGE", "request body must be at most 8 KiB");
        }
        try {
            return MAPPER.readTree(new String(body, StandardCharsets.UTF_8));
        } catch (JsonProcessingException e) {
            throw new ApiException(400, "MALFORMED_JSON", "request body is not valid JSON");
        }
    }
}
