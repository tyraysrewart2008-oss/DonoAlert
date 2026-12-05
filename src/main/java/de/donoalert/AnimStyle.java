package de.donoalert;

import net.minecraft.network.chat.Component;

/** Welche Animation eine Stufe abspielt. Neue Stile immer HINTEN anhaengen (Config speichert den Namen). */
public enum AnimStyle {
    NONE("Nur Alert", 0, "▭", "#55FF77", "", 500, "Nur der Alert oben in der Ecke"),
    GLOW("Leuchtend", 0, "✦", "#FFD23F", "", 25_000, "Pulsierender, leuchtender Alert"),
    BURST("Explosion", 4500, "✸", "#FF8C1A", "GROSSE SPENDE!", 150_000, "Blitz + Münz-Explosion"),
    PARTY("Konfetti-Party", 7000, "✿", DonoConfig.RAINBOW, "MEGA SPENDE!!!", 1_500_000, "Konfetti, Totem, Feuerwerk"),
    JACKPOT("Jackpot", 10500, "7", "#FFD700", "JACKPOT!!!", 5_000_000, "Spielautomat mit Walzen"),
    LEGEND("Legendär", 13000, "♛", DonoConfig.RAINBOW, "LEGENDÄRE SPENDE!!!", 10_000_000, "Risse, Lichtstrahl, Krone"),
    GALAXY("Galaxie", 16500, "✺", "#B46CFF", "GOTT-MODUS", 20_000_000, "Hyperraum, schwarzes Loch"),
    ROCKET("Raketenstart", 8500, "➶", "#FF4A4A", "ABGEHOBEN!", 2_000_000, "Rakete startet und explodiert"),
    MONEY_RAIN("Geldregen", 8500, "$", "#3DDC5A", "GELDREGEN!", 3_000_000, "Geldscheine regnen herab"),
    THUNDER("Gewitter", 9000, "⚡", "#7FD4FF", "BLITZEINSCHLAG!", 7_500_000, "Sturm und Blitzeinschläge"),
    INFERNO("Inferno", 8500, "♨", "#FF6A00", "INFERNO!!!", 15_000_000, "Flammenwand und Glut"),
    SCHOKO("Schoko-Explosion", 9500, "■", "#C8823C", "SCHOKO-SPENDE!", 50_000_000, "SchokoBube + Schoko-Tropfen");

    public final String label;
    public final long durationMs;
    public final String icon;
    public final String defaultColor;
    public final String defaultTitle;
    public final double exampleAmount;
    public final String shortDesc;

    AnimStyle(String label, long durationMs, String icon, String defaultColor, String defaultTitle,
              double exampleAmount, String shortDesc) {
        this.label = label;
        this.durationMs = durationMs;
        this.icon = icon;
        this.defaultColor = defaultColor;
        this.defaultTitle = defaultTitle;
        this.exampleAmount = exampleAmount;
        this.shortDesc = shortDesc;
    }

    public boolean isBig() { return ordinal() >= BURST.ordinal(); }

    /** Wie "gross" der Alert oben in der Ecke leuchten soll (0-4). */
    public int glowLevel() { return Math.min(ordinal(), 4); }

    public Component component() { return Component.literal(label); }

    public String describe() {
        return switch (this) {
            case NONE -> "Nur der Alert oben in der Ecke mit Sound.";
            case GLOW -> "Leuchtender, pulsierender Alert mit Level-up-Sound.";
            case BURST -> "Blitz, riesiger Betrag und eine Münz-Explosion.";
            case PARTY -> "Konfetti-Regen, Totem-Animation und Feuerwerk.";
            case JACKPOT -> "Ein Spielautomat fällt herunter, der Hebel wird gezogen, die Walzen drehen sich und stoppen einzeln. Dann JACKPOT mit Glühbirnen und Münzregen.";
            case LEGEND -> "Herzschlag im Dunkeln, der Bildschirm reißt, ein Lichtstrahl kommt vom Himmel und eine Krone schlägt ein.";
            case GALAXY -> "Hyperraum-Sprung, ein schwarzes Loch saugt alles ein, dann eine SUPERNOVA mit Glitch-Text und kreisenden Planeten.";
            case ROCKET -> "Countdown, eine Rakete startet mit Rauchspur und explodiert oben in einem riesigen Feuerwerk.";
            case MONEY_RAIN -> "Hunderte Geldscheine flattern herab und stapeln sich unten. Der Betrag steht auf einem goldenen Banner.";
            case THUNDER -> "Sturmwolken, Regen und Blitze, die in den Betrag einschlagen. Der Text knistert elektrisch.";
            case INFERNO -> "Eine Flammenwand steigt vom Boden auf, dazu Glut, Hitzeflimmern und brennender Text.";
            case SCHOKO -> "Schokolade tropft vom Bildschirmrand und SchokoBube mit Sonnenbrille hüpft ins Bild.";
        };
    }
}
