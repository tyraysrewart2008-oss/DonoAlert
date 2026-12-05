package de.donoalert;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Mth;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class DonoConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("donoalert.json");

    public static final String RAINBOW = "rainbow";

    /** Hinweise fuer dich (werden nicht ausgewertet). */
    public List<String> _info = List.of(
            "Am einfachsten stellst du alles ingame im Menue ein (Taste unter Optionen > Steuerung > DonoAlert, Standard: K).",
            "patterns: {player} = Name des Spielers, {amount} = Betrag. Der Rest ist normaler Text.",
            "Farben: #RRGGBB oder 'rainbow'.",
            "/donoalert debug zeigt jede Server-Nachricht, /donoalert reload laedt diese Datei neu.");

    public static class TierSettings {
        public double threshold;
        public String color;
        public String title;
        public AnimStyle style;
        public boolean enabled = true;
        /** Dauer in Sekunden, 0 = automatisch */
        public float duration = 0;
        /** Dateiname im Ordner config/donoalert/sounds, leer = kein eigener Sound */
        public String sound = "";
        /** Standard-Sounds zusaetzlich zum eigenen Sound abspielen */
        public boolean keepDefaultSounds = false;

        public TierSettings() {}
        public TierSettings(double threshold, String color, String title, AnimStyle style) {
            this.threshold = threshold; this.color = color; this.title = title; this.style = style;
        }

        public boolean isRainbow() { return color != null && RAINBOW.equalsIgnoreCase(color.trim()); }

        /** Farbe als ARGB; bei "rainbow" abhaengig von der Zeit. */
        public int color(float timeSeconds) { return parseColor(color, timeSeconds); }
    }

    public List<TierSettings> tiers = defaultTiers();

    public List<String> patterns = new ArrayList<>(List.of(
            "{player} hat dir {amount} gezahlt",
            "{player} hat dir {amount} bezahlt",
            "{player} hat dir {amount} überwiesen",
            "{player} hat dir {amount} gesendet",
            "{player} hat dir {amount} geschickt",
            "{player} hat dir {amount} gegeben",
            "Du hast {amount} von {player} erhalten",
            "Du hast {amount} von {player} bekommen",
            "Du hast von {player} {amount} erhalten",
            "Du hast von {player} {amount} bekommen",
            "{amount} von {player} erhalten",
            "{amount} has been received from {player}",
            "You received {amount} from {player}",
            "{player} paid you {amount}",
            "{player} has paid you {amount}",
            "{player} sent you {amount}",
            "{player} hat dir erfolgreich {amount} gezahlt",
            "{player} hat dir erfolgreich {amount} überwiesen",
            "{player} hat dir erfolgreich {amount} gesendet",
            "{player} hat {amount} an dich gezahlt",
            "{player} hat {amount} an dich überwiesen",
            "{player} hat {amount} an dich gesendet",
            "{player} hat {amount} an dich bezahlt",
            "{player} zahlt dir {amount}",
            "{player} überweist dir {amount}",
            "{player} gab dir {amount}",
            "Du hast {amount} von {player} empfangen",
            "Du hast von {player} {amount} empfangen",
            "Du hast {amount} erhalten von {player}",
            "Du hast eine Zahlung von {amount} von {player} erhalten",
            "Du hast eine Zahlung von {player} über {amount} erhalten",
            "Du hast eine Zahlung über {amount} von {player} erhalten",
            "Zahlung von {player} erhalten: {amount}",
            "Zahlung erhalten von {player}: {amount}",
            "{amount} wurden dir von {player} überwiesen",
            "{amount} wurden dir von {player} gezahlt",
            "{amount} wurde dir von {player} überwiesen",
            "{amount} wurde dir von {player} gezahlt",
            "Erhalten: {amount} von {player}",
            "+{amount} von {player}",
            "{player} gave you {amount}",
            "You have received {amount} from {player}",
            "Received {amount} from {player}"
    ));

    /** Erlaubter Text VOR der Nachricht (z.B. "[Money] " oder "» "). Schuetzt vor Fake-Nachrichten im Chat. */
    public String allowedPrefixRegex = "[^A-Za-z0-9]{0,8}(?:\\[[^\\]]{1,24}\\][^A-Za-z0-9]{0,4})?";

    /** Haupt-Schalter: false = echte Zahlungen werden ignoriert */
    public boolean enabled = true;
    public float toastSeconds = 5f;
    public int maxToasts = 5;
    public boolean toastsLeft = false;
    public float animationScale = 1.0f;
    public boolean sounds = true;
    public float volume = 1.0f;
    public boolean screenFlash = true;
    public String currency = "$";
    public boolean currencyBeforeAmount = false;
    public boolean showSessionTotal = true;
    /** Dauerhafte Anzeige "Top-Spender" im HUD */
    public boolean showTopSpender = true;
    /** Grosse Ansage, wenn jemand neuer Top-Spender wird */
    public boolean announceTopSpender = true;
    /** /donoalert test zaehlt fuer die Top-Liste mit */
    public boolean topCountTests = false;
    public boolean totemAnimation = true;
    public boolean debug = false;

    public static List<TierSettings> defaultTiers() {
        return new ArrayList<>(List.of(
                new TierSettings(1, "#55FF77", "", AnimStyle.NONE),
                new TierSettings(10_000, "#FFD23F", "", AnimStyle.GLOW),
                new TierSettings(100_000, "#FF8C1A", "GROSSE SPENDE!", AnimStyle.BURST),
                new TierSettings(1_000_000, RAINBOW, "MEGA SPENDE!!!", AnimStyle.PARTY),
                new TierSettings(5_000_000, "#FFD700", "JACKPOT!!!", AnimStyle.JACKPOT),
                new TierSettings(10_000_000, RAINBOW, "LEGENDÄRE SPENDE!!!", AnimStyle.LEGEND),
                new TierSettings(20_000_000, "#B46CFF", "GOTT-MODUS", AnimStyle.GALAXY)));
    }

    public static DonoConfig load() {
        try {
            if (Files.exists(FILE)) {
                DonoConfig c = GSON.fromJson(Files.readString(FILE), DonoConfig.class);
                if (c != null) { c.validate(); c.save(); return c; }
            }
        } catch (Exception e) {
            DonoAlertClient.LOG.error("[DonoAlert] Konnte Config nicht lesen, nutze Standard", e);
        }
        DonoConfig c = new DonoConfig();
        c.save();
        return c;
    }

    public void validate() {
        if (tiers == null) tiers = new ArrayList<>();
        tiers.removeIf(java.util.Objects::isNull);
        // Alte Config (Version 1.1) hatte noch keine Animations-Auswahl -> neue Standard-Stufen
        boolean old = !tiers.isEmpty() && tiers.stream().allMatch(t -> t.style == null);
        if (tiers.isEmpty() || old) tiers = defaultTiers();
        for (TierSettings t : tiers) {
            if (t.color == null || !isValidColor(t.color)) t.color = "#FFFFFF";
            if (t.title == null) t.title = "";
            if (t.style == null) t.style = AnimStyle.NONE;
            if (t.threshold < 0) t.threshold = 0;
            if (t.sound == null) t.sound = "";
            t.duration = Mth.clamp(t.duration, 0, 60);
        }
        tiers.sort(java.util.Comparator.comparingDouble(t -> t.threshold));
        if (patterns == null) patterns = new ArrayList<>();
        // Neue Standard-Muster aus Updates ergaenzen (eigene Muster bleiben erhalten)
        for (String p : new DonoConfig().patterns) if (!patterns.contains(p)) patterns.add(p);
        if (currency == null) currency = "$";
        animationScale = Mth.clamp(animationScale, 0.5f, 1.5f);
        volume = Mth.clamp(volume, 0f, 1f);
        toastSeconds = Mth.clamp(toastSeconds, 1f, 30f);
        maxToasts = Mth.clamp(maxToasts, 1, 10);
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(this));
        } catch (Exception e) {
            DonoAlertClient.LOG.error("[DonoAlert] Konnte Config nicht speichern", e);
        }
    }

    /** @return hoechste Stufe, deren Grenze erreicht ist, oder null wenn unter der kleinsten. */
    public TierSettings tierFor(double amount) {
        TierSettings best = null;
        for (TierSettings t : tiers) {
            if (t.enabled && amount >= t.threshold && (best == null || t.threshold >= best.threshold)) best = t;
        }
        return best;
    }

    public static int parseColor(String s, float timeSeconds) {
        if (s == null) return 0xFFFFFFFF;
        String c = s.trim();
        if (c.equalsIgnoreCase(RAINBOW)) return 0xFF000000 | (Mth.hsvToRgb((timeSeconds * 0.6f) % 1f, 0.8f, 1f) & 0xFFFFFF);
        Integer rgb = tryParseHex(c);
        return 0xFF000000 | (rgb == null ? 0xFFFFFF : rgb);
    }

    public static Integer tryParseHex(String s) {
        String c = s.trim().toLowerCase(Locale.ROOT);
        if (c.startsWith("#")) c = c.substring(1);
        if (c.startsWith("0x")) c = c.substring(2);
        if (c.length() == 3) c = "" + c.charAt(0) + c.charAt(0) + c.charAt(1) + c.charAt(1) + c.charAt(2) + c.charAt(2);
        if (c.length() != 6) return null;
        try { return Integer.parseInt(c, 16); } catch (NumberFormatException e) { return null; }
    }

    public static boolean isValidColor(String s) {
        return s != null && (s.trim().equalsIgnoreCase(RAINBOW) || tryParseHex(s) != null);
    }
}
