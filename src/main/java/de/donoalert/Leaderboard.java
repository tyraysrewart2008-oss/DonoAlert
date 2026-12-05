package de.donoalert;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Speichert, wer insgesamt wie viel gespendet hat (config/donoalert/leaderboard.json). */
public final class Leaderboard {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("donoalert").resolve("leaderboard.json");

    public static final class Entry {
        public String name;
        public double total;
        public int count;
        public double biggest;
        public long last;

        Entry() {}
        Entry(String name) { this.name = name; }
    }

    /** Ergebnis einer neuen Spende. */
    public record Result(Entry entry, int rank, boolean newLeader, String previousLeader) {}

    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public static Leaderboard load() {
        Leaderboard lb = new Leaderboard();
        try {
            if (Files.exists(FILE)) {
                List<Entry> list = GSON.fromJson(Files.readString(FILE), new TypeToken<List<Entry>>() {}.getType());
                if (list != null) for (Entry e : list) {
                    if (e != null && e.name != null && !e.name.isBlank()) lb.entries.put(key(e.name), e);
                }
            }
        } catch (Exception ex) {
            DonoAlertClient.LOG.warn("Top-Liste konnte nicht geladen werden", ex);
        }
        return lb;
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(sorted()));
        } catch (Exception ex) {
            DonoAlertClient.LOG.warn("Top-Liste konnte nicht gespeichert werden", ex);
        }
    }

    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }

    /** Traegt eine Spende ein und sagt, ob es jetzt einen neuen Top-Spender gibt. */
    public Result record(String name, double amount) {
        Entry before = leader();
        String prevName = before == null ? null : before.name;
        Entry e = entries.computeIfAbsent(key(name), k -> new Entry(name));
        e.name = name; // aktuelle Schreibweise uebernehmen
        e.total += amount;
        e.count++;
        e.biggest = Math.max(e.biggest, amount);
        e.last = System.currentTimeMillis();
        save();
        Entry now = leader();
        boolean changed = now == e && (prevName == null || !key(prevName).equals(key(e.name)));
        return new Result(e, rank(e), changed, prevName);
    }

    public List<Entry> sorted() {
        List<Entry> list = new ArrayList<>(entries.values());
        list.sort(Comparator.comparingDouble((Entry x) -> -x.total).thenComparingLong(x -> x.last));
        return list;
    }

    public Entry leader() {
        Entry best = null;
        for (Entry e : entries.values()) {
            // Bei Gleichstand bleibt der, der den Betrag zuerst erreicht hat
            if (best == null || e.total > best.total || (e.total == best.total && e.last < best.last)) best = e;
        }
        return best;
    }

    public int rank(Entry e) { return sorted().indexOf(e) + 1; }

    public int size() { return entries.size(); }

    public double sum() { return entries.values().stream().mapToDouble(x -> x.total).sum(); }

    public void remove(String name) {
        entries.remove(key(name));
        save();
    }

    public void clear() {
        entries.clear();
        save();
    }
}
