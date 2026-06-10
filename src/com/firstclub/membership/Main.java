package com.firstclub.membership;

import com.firstclub.membership.data.Store;
import com.firstclub.membership.handler.*;
import com.firstclub.membership.service.MembershipService;
import com.firstclub.membership.service.Scheduler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.TimeUnit;

public class Main {
    public static void main(String[] args) throws IOException {
        var store = new Store();
        store.seedAll();
        
        var svc = new MembershipService(store);
        var scheduler = new Scheduler(svc);
        scheduler.start();

        var server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/api/plans", new PlanHandler(svc));
        server.createContext("/api/tiers", new TierHandler(svc));
        server.createContext("/api/memberships", new MembershipHandler(svc));
        server.createContext("/api/users", new UserHandler(svc));
        server.createContext("/api/orders", new UserHandler(svc));

        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(10));
        server.start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\\nShutting down gracefully...");
            server.stop(0);
            scheduler.stop();
            System.out.println("Shutdown complete.");
        }));

        System.out.println("FirstClub Membership API running on http://localhost:8080");
        System.out.println("Background scheduler active (expires + auto-renewals every 30s)");
        System.out.println("Try: curl http://localhost:8080/api/plans");
    }
}
