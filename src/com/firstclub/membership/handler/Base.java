package com.firstclub.membership.handler;

import com.firstclub.membership.service.MembershipService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public abstract class Base implements HttpHandler {
    protected final MembershipService svc;

    public Base(MembershipService svc) {
        this.svc = svc;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try {
            route(ex);
        } catch (IllegalArgumentException e) {
            json(ex, 400, error(e.getMessage()));
        } catch (IllegalStateException e) {
            json(ex, 409, error(e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            json(ex, 500, error("Internal error"));
        }
    }

    abstract void route(HttpExchange ex) throws IOException;

    protected void json(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    protected void ok(HttpExchange ex, String body) throws IOException {
        json(ex, 200, body);
    }

    protected void notFound(HttpExchange ex) throws IOException {
        json(ex, 404, error("Not found"));
    }

    protected String body(HttpExchange ex) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(ex.getRequestBody(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    protected Long pathId(HttpExchange ex, int segmentIndex) {
        String path = ex.getRequestURI().getPath();
        String[] parts = path.split("/");
        if (parts.length <= segmentIndex) return null;
        try {
            return Long.parseLong(parts[segmentIndex]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    protected String error(String msg) {
        return "{\"error\":\"" + msg.replace("\"", "\\\"") + "\"}";
    }

    protected Map<String, String> parseSimpleJson(String json) {
        Map<String, String> result = new HashMap<>();
        json = json.trim();
        if (json.startsWith("{")) json = json.substring(1);
        if (json.endsWith("}")) json = json.substring(0, json.length() - 1);

        for (String pair : json.split(",")) {
            String[] kv = pair.split(":");
            if (kv.length == 2) {
                String k = kv[0].trim().replace("\"", "");
                String v = kv[1].trim().replace("\"", "");
                result.put(k, v);
            }
        }
        return result;
    }

    protected Long requireLong(Map<String, String> params, String key) {
        String val = params.get(key);
        if (val == null) throw new IllegalArgumentException("Missing required field: " + key);
        return Long.parseLong(val);
    }

    protected String requireString(Map<String, String> params, String key) {
        String val = params.get(key);
        if (val == null || val.isBlank()) throw new IllegalArgumentException("Missing required field: " + key);
        return val;
    }
}
