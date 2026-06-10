package com.firstclub.membership.model;

public class Benefit {
    private BenefitType type;
    private String config;

    public Benefit() {}

    public Benefit(BenefitType type, String config) {
        this.type = type;
        this.config = config;
    }

    public BenefitType type() { return type; }
    public void type(BenefitType type) { this.type = type; }
    public String config() { return config; }
    public void config(String config) { this.config = config; }
}
