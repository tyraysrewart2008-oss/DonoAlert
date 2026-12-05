package de.donoalert;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class DonoConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("donoalert.json");

    /** Hinweise fuer dich (werden nicht ausgewertet). */
    public List<String> _info = List.of(
            "patterns: {player} = Name des Spielers, {amount} = Betrag. Der Rest ist normaler Text.",
            "Mit 'regex:' am Anfang kannst du einen eigenen Regex mit (?<player>...) und (?<amount>...) schreiben.",
            "Ingame: /donoalert debug  -> zeigt dir jede Server-Nachricht, damit du das Format siehst.",
            "Ingame: /donoalert reload -> laedt diese Datei neu. /donoalert test 100k -> Test-Animation.");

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
            "{player} sent you {amount}"
    ));

    /** Erlaubter Text VOR der Nachricht (z.B. "[Money] " oder "» "). Schuetzt vor Fake-Nachrichten im Chat. */
    public String allowedPrefixRegex = "[^A-Za-z0-9]{0,8}(?:\\[[^\\]]{1,24}\\][^A-Za-z0-9]{0,4})?";

    public double minAmount = 1;
    public double mediumThreshold = 10_000;
    public double bigThreshold = 100_000;
    public double megaThreshold = 1_000_000;

    public float toastSeconds = 5f;
    public int maxToasts = 5;
    public boolean sounds = true;
    public float volume = 1.0f;
    public String currency = "$";
    public boolean currencyBeforeAmount = false;
    public boolean showSessionTotal = true;
    public boolean totemAnimationForMega = true;
    public boolean debug = false;

    public static DonoConfig load() {
        try {
            if (Files.exists(FILE)) {
                DonoConfig c = GSON.fromJson(Files.readString(FILE), DonoConfig.class);
                if (c != null) { c.save(); return c; }
            }
        } catch (Exception e) {
            DonoAlertClient.LOG.error("[DonoAlert] Konnte Config nicht lesen, nutze Standard", e);
        }
        DonoConfig c = new DonoConfig();
        c.save();
        return c;
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(this));
        } catch (Exception e) {
            DonoAlertClient.LOG.error("[DonoAlert] Konnte Config nicht speichern", e);
        }
    }

    public Donation.Tier tierFor(double amount) {
        if (amount >= megaThreshold) return Donation.Tier.MEGA;
        if (amount >= bigThreshold) return Donation.Tier.BIG;
        if (amount >= mediumThreshold) return Donation.Tier.MEDIUM;
        return Donation.Tier.SMALL;
    }
}
