package com.firstclub.membership.model;

import java.time.YearMonth;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.DoubleAdder;

public class Stats {
    private final Long userId;
    private final AtomicInteger totalOrders = new AtomicInteger();
    private final DoubleAdder totalSpent = new DoubleAdder();
    private final AtomicInteger monthOrders = new AtomicInteger();
    private final DoubleAdder monthSpent = new DoubleAdder();
    private volatile YearMonth currentMonth = YearMonth.now();

    public Stats(Long userId, int totalOrders, double totalSpent, int monthOrders, double monthSpent) {
        this.userId = userId;
        this.totalOrders.set(totalOrders);
        this.totalSpent.add(totalSpent);
        this.monthOrders.set(monthOrders);
        this.monthSpent.add(monthSpent);
    }

    public Long userId() { return userId; }
    public int totalOrders() { return totalOrders.get(); }
    public double totalSpent() { return totalSpent.sum(); }
    public int thisMonthOrders() { return monthOrders.get(); }
    public double thisMonthSpent() { return monthSpent.sum(); }

    public void addOrder(double amount) {
        if (amount <= 0) throw new IllegalArgumentException("Order amount must be positive");

        var now = YearMonth.now();
        if (!now.equals(currentMonth)) {
            synchronized (this) {
                if (!now.equals(currentMonth)) {
                    monthOrders.set(0);
                    monthSpent.reset();
                    currentMonth = now;
                }
            }
        }

        totalOrders.incrementAndGet();
        totalSpent.add(amount);
        monthOrders.incrementAndGet();
        monthSpent.add(amount);
    }
}
