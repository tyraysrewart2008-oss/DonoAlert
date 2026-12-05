package de.donoalert;

public record Donation(String player, double amount, Tier tier) {
    public enum Tier { SMALL, MEDIUM, BIG, MEGA }
}
