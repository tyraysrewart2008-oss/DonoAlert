package de.donoalert;

public record Donation(String player, double amount, Tier tier) {
    public enum Tier {
        SMALL("Klein"), MEDIUM("Mittel"), BIG("Groß"), MEGA("Mega"), ULTRA("Ultra"), LEGENDARY("Legendär");

        public final String label;
        Tier(String label) { this.label = label; }

        public boolean hasBigAnimation() { return ordinal() >= BIG.ordinal(); }
    }
}
