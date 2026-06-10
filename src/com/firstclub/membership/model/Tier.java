package com.firstclub.membership.model;

import java.util.List;

public class Tier {
    private Long id;
    private String name;
    private int rank;
    private Criteria criteria;
    private List<Benefit> benefits;

    public Tier() {}

    public Tier(Long id, String name, int rank, Criteria criteria, List<Benefit> benefits) {
        this.id = id;
        this.name = name;
        this.rank = rank;
        this.criteria = criteria;
        this.benefits = benefits;
    }

    public Long id() { return id; }
    public void id(Long id) { this.id = id; }
    public String name() { return name; }
    public void name(String name) { this.name = name; }
    public int rank() { return rank; }
    public void rank(int rank) { this.rank = rank; }
    public Criteria criteria() { return criteria; }
    public void criteria(Criteria criteria) { this.criteria = criteria; }
    public List<Benefit> benefits() { return benefits; }
    public void benefits(List<Benefit> benefits) { this.benefits = benefits; }

    public static class Criteria {
        private int minOrders;
        private double minMonthlySpend;
        private String cohort; // null = any cohort

        public Criteria() {}
        public Criteria(int minOrders, double minMonthlySpend) {
            this.minOrders = minOrders;
            this.minMonthlySpend = minMonthlySpend;
        }
        public Criteria(int minOrders, double minMonthlySpend, String cohort) {
            this(minOrders, minMonthlySpend);
            this.cohort = cohort;
        }

        public int minOrders() { return minOrders; }
        public void minOrders(int v) { this.minOrders = v; }
        public double minMonthlySpend() { return minMonthlySpend; }
        public void minMonthlySpend(double v) { this.minMonthlySpend = v; }
        public String cohort() { return cohort; }
        public void cohort(String v) { this.cohort = v; }
    }
}
