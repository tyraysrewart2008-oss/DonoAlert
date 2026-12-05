package de.donoalert;

import net.minecraft.network.chat.Component;

/** Welche Animation eine Stufe abspielt. */
public enum AnimStyle {
    NONE("Nur Alert", 0),
    GLOW("Leuchtend", 0),
    BURST("Explosion", 4500),
    PARTY("Konfetti-Party", 7000),
    JACKPOT("Jackpot", 10500),
    LEGEND("Legendär", 13000),
    GALAXY("Galaxie", 16500);

    public final String label;
    public final long durationMs;

    AnimStyle(String label, long durationMs) {
        this.label = label;
        this.durationMs = durationMs;
    }

    public boolean isBig() { return ordinal() >= BURST.ordinal(); }

    public Component component() { return Component.literal(label); }
}
