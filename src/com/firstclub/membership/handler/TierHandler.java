package com.firstclub.membership.handler;

import com.firstclub.membership.service.MembershipService;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.stream.Collectors;

public class TierHandler extends Base {
    public TierHandler(MembershipService svc) { super(svc); }

    @Override
    void route(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equals("GET") || !ex.getRequestURI().getPath().equals("/api/tiers")) {
            notFound(ex);
            return;
        }

        var items = svc.allTiers().stream()
            .map(t -> String.format(
                "{\"id\":%d,\"name\":\"%s\",\"rank\":%d," +
                "\"criteria\":{\"minOrders\":%d,\"minMonthlySpend\":%.2f}}",
                t.id(), t.name(), t.rank(),
                t.criteria().minOrders(), t.criteria().minMonthlySpend()))
            .collect(Collectors.joining(","));
        ok(ex, "[" + items + "]");
    }
}
