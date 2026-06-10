package com.firstclub.membership.handler;

import com.firstclub.membership.service.MembershipService;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Map;
import java.util.stream.Collectors;

public class MembershipHandler extends Base {
    public MembershipHandler(MembershipService svc) { super(svc); }

    @Override
    void route(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();

        if (method.equals("POST") && path.equals("/api/memberships")) {
            create(ex);
        } else if (method.equals("GET") && path.startsWith("/api/memberships/")) {
            if (path.contains("/benefits")) {
                benefits(ex);
            } else {
                get(ex);
            }
        } else if (method.equals("PUT") && path.contains("/upgrade")) {
            upgrade(ex);
        } else if (method.equals("PUT") && path.contains("/downgrade")) {
            downgrade(ex);
        } else if (method.equals("PUT") && path.contains("/cancel")) {
            cancel(ex);
        } else if (method.equals("PUT") && path.contains("/renew")) {
            renew(ex);
        } else {
            notFound(ex);
        }
    }

    private void create(HttpExchange ex) throws IOException {
        String body = body(ex);
        Map<String, String> params = parseSimpleJson(body);

        Long userId = requireLong(params, "userId");
        Long planId = requireLong(params, "planId");
        Long tierId = requireLong(params, "tierId");
        boolean autoRenew = Boolean.parseBoolean(params.getOrDefault("autoRenew", "false"));

        var membership = svc.subscribe(userId, planId, tierId, autoRenew);
        ok(ex, toJson(membership));
    }

    private void get(HttpExchange ex) throws IOException {
        Long userId = pathId(ex, 3);
        if (userId == null) { notFound(ex); return; }

        var membership = svc.currentMembership(userId);
        if (membership == null) {
            json(ex, 404, error("No active membership"));
            return;
        }
        ok(ex, toJson(membership));
    }

    private void upgrade(HttpExchange ex) throws IOException {
        Long id = pathId(ex, 3);
        String body = body(ex);
        Map<String, String> params = parseSimpleJson(body);
        Long tierId = requireLong(params, "tierId");

        var membership = svc.upgrade(id, tierId);
        ok(ex, toJson(membership));
    }

    private void downgrade(HttpExchange ex) throws IOException {
        Long id = pathId(ex, 3);
        String body = body(ex);
        Map<String, String> params = parseSimpleJson(body);
        Long tierId = requireLong(params, "tierId");

        var membership = svc.downgrade(id, tierId);
        ok(ex, toJson(membership));
    }

    private void cancel(HttpExchange ex) throws IOException {
        Long id = pathId(ex, 3);
        var membership = svc.cancel(id);
        ok(ex, toJson(membership));
    }

    private void renew(HttpExchange ex) throws IOException {
        Long id = pathId(ex, 3);
        var membership = svc.renew(id);
        ok(ex, toJson(membership));
    }

    private void benefits(HttpExchange ex) throws IOException {
        Long userId = pathId(ex, 3);
        var list = svc.benefitsForUser(userId);
        String items = list.stream()
            .map(b -> String.format("{\"type\":\"%s\",\"config\":\"%s\"}", b.type(), b.config()))
            .collect(Collectors.joining(","));
        ok(ex, "[" + items + "]");
    }

    private String toJson(com.firstclub.membership.model.Membership m) {
        return String.format(
            "{\"id\":%d,\"userId\":%d,\"planId\":%d,\"tierId\":%d," +
            "\"status\":\"%s\",\"startedAt\":\"%s\",\"endsAt\":\"%s\",\"autoRenew\":%b}",
            m.id(), m.userId(), m.planId(), m.tierId(),
            m.status(), m.startedAt(), m.endsAt(), m.autoRenew());
    }
}
