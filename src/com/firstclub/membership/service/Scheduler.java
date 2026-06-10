package com.firstclub.membership.service;

import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class Scheduler {
    private final MembershipService service;
    private final ScheduledExecutorService executor;

    public Scheduler(MembershipService service) {
        this.service = service;
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            var t = new Thread(r, "membership-scheduler");
            t.setDaemon(true);
            return t;
        });
    }

    public void start() {
        executor.scheduleAtFixedRate(this::tick, 30, 30, TimeUnit.SECONDS);
    }

    private void tick() {
        try {
            var now = LocalDateTime.now();
            int expired = service.expireMemberships();
            int renewed = service.processAutoRenewals();
            if (expired > 0 || renewed > 0) {
                System.out.println("[" + now + "] Expired: " + expired + ", Renewed: " + renewed);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void stop() {
        executor.shutdown();
    }
}
