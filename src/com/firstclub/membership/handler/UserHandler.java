package com.firstclub.membership.handler;

import com.firstclub.membership.service.MembershipService;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Map;

public class UserHandler extends Base {
    public UserHandler(MembershipService svc) { super(svc); }

    @Override
    void route(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();

        if (method.equals("POST") && path.equals("/api/users")) {
            create(ex);
        } else if (method.equals("GET") && path.startsWith("/api/users/") && path.endsWith("/stats")) {
            stats(ex);
        } else if (method.equals("POST") && path.startsWith("/api/users/") && path.endsWith("/orders")) {
            recordOrder(ex);
        } else if (method.equals("POST") && path.equals("/api/orders")) {
            recordOrderLegacy(ex);
        } else {
            notFound(ex);
        }
    }

    private void create(HttpExchange ex) throws IOException {
        String body = body(ex);
        Map<String, String> params = parseSimpleJson(body);

        String name = requireString(params, "name");
        String email = requireString(params, "email");
        String cohort = params.getOrDefault("cohort", null);

        var user = svc.createUser(name, email, cohort);
        String cohortJson = user.cohort() != null ? "\"" + user.cohort() + "\"" : "null";
        ok(ex, String.format(
            "{\"id\":%d,\"name\":\"%s\",\"email\":\"%s\",\"joinedAt\":\"%s\",\"cohort\":%s}",
            user.id(), user.name(), user.email(), user.joinedAt(), cohortJson));
    }

    private void stats(HttpExchange ex) throws IOException {
        Long userId = pathId(ex, 3);
        if (userId == null) { notFound(ex); return; }

        var s = svc.statsByUser(userId);
        if (s == null) { notFound(ex); return; }

        ok(ex, String.format(
            "{\"userId\":%d,\"totalOrders\":%d,\"totalSpent\":%.2f," +
            "\"thisMonthOrders\":%d,\"thisMonthSpent\":%.2f}",
            s.userId(), s.totalOrders(), s.totalSpent(),
            s.thisMonthOrders(), s.thisMonthSpent()));
    }

    private void recordOrder(HttpExchange ex) throws IOException {
        Long userId = pathId(ex, 3);
        if (userId == null) { notFound(ex); return; }

        String body = body(ex);
        Map<String, String> params = parseSimpleJson(body);
        double amount = parseAmount(params);

        svc.recordOrder(userId, amount);
        var tier = svc.evaluateTier(userId);

        ok(ex, String.format(
            "{\"userId\":%d,\"orderAmount\":%.2f,\"evaluatedTier\":{\"id\":%d,\"name\":\"%s\"}}",
            userId, amount, tier.id(), tier.name()));
    }

    private void recordOrderLegacy(HttpExchange ex) throws IOException {
        String body = body(ex);
        Map<String, String> params = parseSimpleJson(body);
        Long userId = requireLong(params, "userId");
        double amount = parseAmount(params);

        svc.recordOrder(userId, amount);
        var tier = svc.evaluateTier(userId);

        ok(ex, String.format(
            "{\"userId\":%d,\"orderAmount\":%.2f,\"evaluatedTier\":{\"id\":%d,\"name\":\"%s\"}}",
            userId, amount, tier.id(), tier.name()));
    }

    private double parseAmount(Map<String, String> params) {
        String val = params.get("amount");
        if (val == null) throw new IllegalArgumentException("Missing required field: amount");
        return Double.parseDouble(val);
    }
}
