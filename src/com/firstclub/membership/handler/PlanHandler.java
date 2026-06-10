package com.firstclub.membership.handler;

import com.firstclub.membership.service.MembershipService;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.stream.Collectors;

public class PlanHandler extends Base {
    public PlanHandler(MembershipService svc) { super(svc); }

    @Override
    void route(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();

        if (method.equals("GET") && path.equals("/api/plans")) {
            list(ex);
        } else if (method.equals("GET") && path.startsWith("/api/plans/")) {
            get(ex);
        } else {
            notFound(ex);
        }
    }

    private void list(HttpExchange ex) throws IOException {
        String items = svc.allPlans().stream()
            .map(p -> String.format(
                "{\"id\":%d,\"name\":\"%s\",\"cycle\":\"%s\",\"price\":%.2f,\"currency\":\"%s\"}",
                p.id(), p.name(), p.cycle(), p.price(), p.currency()))
            .collect(Collectors.joining(","));
        ok(ex, "[" + items + "]");
    }

    private void get(HttpExchange ex) throws IOException {
        Long id = pathId(ex, 3);
        if (id == null) { notFound(ex); return; }

        var plan = svc.planById(id);
        if (plan == null) { notFound(ex); return; }

        ok(ex, String.format(
            "{\"id\":%d,\"name\":\"%s\",\"cycle\":\"%s\",\"price\":%.2f,\"currency\":\"%s\",\"active\":%b}",
            plan.id(), plan.name(), plan.cycle(), plan.price(), plan.currency(), plan.active()));
    }
}
