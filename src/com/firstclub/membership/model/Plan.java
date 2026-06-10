package com.firstclub.membership.model;

import java.math.BigDecimal;

public class Plan {
    private Long id;
    private String name;
    private BillingCycle cycle;
    private BigDecimal price;
    private String currency;
    private boolean active;

    public Plan() {}

    public Plan(Long id, String name, BillingCycle cycle, BigDecimal price) {
        this.id = id;
        this.name = name;
        this.cycle = cycle;
        this.price = price;
        this.currency = "USD";
        this.active = true;
    }

    public Long id() { return id; }
    public void id(Long id) { this.id = id; }
    public String name() { return name; }
    public void name(String name) { this.name = name; }
    public BillingCycle cycle() { return cycle; }
    public void cycle(BillingCycle cycle) { this.cycle = cycle; }
    public BigDecimal price() { return price; }
    public void price(BigDecimal price) { this.price = price; }
    public String currency() { return currency; }
    public void currency(String currency) { this.currency = currency; }
    public boolean active() { return active; }
    public void active(boolean active) { this.active = active; }
}
