package de.donoalert;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DonationParser {
    /** Optionaler Rang vor dem Namen, z.B. "[VIP] " (gehoert nicht zum Namen). */
    private static final String PLAYER = "(?:\\[[^\\]]{1,16}\\]\\s*)?(?<player>[A-Za-z0-9_.]{2,17})";
    /** Betrag, davor/danach eine beliebige Waehrung (Zeichen wie $ € ⛃ oder ein Wort wie Coins). */
    private static final String AMOUNT =
            "(?:[^\\sA-Za-z0-9]{1,2}\\s*)?(?<amount>\\d[\\d.,']*(?:\\s*(?:mrd|mio|tsd|k|m|b)\\b)?)"
            + "(?:\\s*[^\\sA-Za-z0-9]{1,2}|\\s*[A-Za-zÄÖÜäöüß]{1,12}(?=[\\s.!,]|$))?";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(player|amount)}");
    private static final Pattern FORMATTING = Pattern.compile("§.");
    /** Zeichen, mit denen Server ihr Praefix abschliessen, z.B. "HugoSMP » " */
    private static final String SEPARATORS = "»|┃│:>›➜➤►▶➠⇨→✦⋙•●-~]";

    private final List<Pattern> patterns = new ArrayList<>();
    private Pattern strictPrefix = Pattern.compile("");

    public void load(DonoConfig cfg) {
        load(cfg.patterns, cfg.allowedPrefixRegex);
    }

    public void load(List<String> templates, String prefixRegex) {
        patterns.clear();
        try {
            strictPrefix = Pattern.compile(prefixRegex == null ? "" : prefixRegex);
        } catch (Exception e) {
            strictPrefix = Pattern.compile("[^A-Za-z0-9]{0,8}");
        }
        for (String t : templates) {
            try {
                String body = t.startsWith("regex:") ? t.substring(6) : template(t);
                patterns.add(Pattern.compile("^(?<pre>.{0,48}?)" + body,
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
            } catch (Exception e) {
                DonoAlertClient.LOG.error("[DonoAlert] Ungueltiges Pattern: {}", t, e);
            }
        }
    }

    private static String template(String t) {
        StringBuilder sb = new StringBuilder();
        Matcher m = PLACEHOLDER.matcher(t);
        int last = 0;
        while (m.find()) {
            sb.append(literal(t.substring(last, m.start())));
            sb.append(m.group(1).equals("player") ? PLAYER : AMOUNT);
            last = m.end();
        }
        sb.append(literal(t.substring(last)));
        return sb.toString();
    }

    private static String literal(String s) {
        StringBuilder sb = new StringBuilder();
        String[] parts = s.split(" ", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append("\\s*");
            if (!parts[i].isEmpty()) sb.append(Pattern.quote(parts[i]));
        }
        return sb.toString();
    }

    public static String clean(String raw) {
        return FORMATTING.matcher(raw).replaceAll("").replace(' ', ' ').trim();
    }

    /**
     * Darf dieser Text vor der eigentlichen Nachricht stehen?
     * Erlaubt: nur Symbole, ein [Tag], oder ein Server-Praefix wie "HugoSMP » ".
     * Nicht erlaubt: etwas, das nach Spieler-Chat aussieht ("<Steve> ...", "Steve: ...").
     */
    private boolean prefixAllowed(String pre, Predicate<String> isOnlinePlayer) {
        String p = pre.trim();
        if (p.isEmpty() || strictPrefix.matcher(pre).matches()) return true;
        if (p.contains("<")) return false;                       // Vanilla-Chat "<Name> ..."
        if (SEPARATORS.indexOf(p.charAt(p.length() - 1)) < 0) return false;
        if (isOnlinePlayer == null) return false;
        // Steht ein Spielername im Praefix, ist es Chat von diesem Spieler
        for (String word : p.split("[^A-Za-z0-9_]+")) {
            if (word.length() >= 3 && isOnlinePlayer.test(word)) return false;
        }
        return true;
    }

    /** @return {name, amount} oder null */
    public Object[] parse(String raw) { return parse(raw, null); }

    /** @return {name, amount} oder null */
    public Object[] parse(String raw, Predicate<String> isOnlinePlayer) {
        String text = clean(raw);
        for (Pattern p : patterns) {
            Matcher m = p.matcher(text);
            if (m.find()) {
                try {
                    if (!prefixAllowed(m.group("pre"), isOnlinePlayer)) continue;
                    String player = m.group("player").replaceAll("\\.+$", "");
                    double amount = parseAmount(m.group("amount"));
                    if (player.length() >= 2 && amount > 0) return new Object[]{player, amount};
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    public static double parseAmount(String in) {
        String s = in.toLowerCase(Locale.ROOT).replace(" ", "").replace("'", "")
                .replace("$", "").replace("€", "");
        double mult = 1;
        String[][] suffixes = {{"mrd", "1e9"}, {"mio", "1e6"}, {"tsd", "1e3"}, {"k", "1e3"}, {"m", "1e6"}, {"b", "1e9"}};
        for (String[] suf : suffixes) {
            if (s.endsWith(suf[0])) {
                mult = Double.parseDouble(suf[1]);
                s = s.substring(0, s.length() - suf[0].length());
                break;
            }
        }
        s = s.replaceAll("[.,]+$", "");
        int dots = count(s, '.'), commas = count(s, ',');
        if (dots > 0 && commas > 0) {
            char dec = s.lastIndexOf('.') > s.lastIndexOf(',') ? '.' : ',';
            char thou = dec == '.' ? ',' : '.';
            s = s.replace(String.valueOf(thou), "").replace(dec, '.');
        } else if (dots + commas > 0) {
            char sep = dots > 0 ? '.' : ',';
            if (dots + commas > 1) {
                s = s.replace(String.valueOf(sep), "");
            } else {
                int after = s.length() - s.indexOf(sep) - 1;
                if (after == 3 && mult == 1) s = s.replace(String.valueOf(sep), "");
                else s = s.replace(sep, '.');
            }
        }
        return Double.parseDouble(s) * mult;
    }

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    private static final DecimalFormat WHOLE = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.GERMANY));
    private static final DecimalFormat FRACTION = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.GERMANY));

    public static String format(double amount, DonoConfig cfg) {
        String num = Math.abs(amount - Math.rint(amount)) < 0.005 ? WHOLE.format(Math.rint(amount)) : FRACTION.format(amount);
        return cfg.currencyBeforeAmount ? cfg.currency + num : num + cfg.currency;
    }
}
