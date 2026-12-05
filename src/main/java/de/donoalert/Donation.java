package de.donoalert;

public record Donation(String player, double amount, DonoConfig.TierSettings tier) {
    public AnimStyle style() { return tier.style; }
}
