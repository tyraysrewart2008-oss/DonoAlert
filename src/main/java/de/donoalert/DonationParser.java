package de.donoalert;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DonationParser {
    private static final String PLAYER = "(?<player>[A-Za-z0-9_.]{2,17})";
    private static final String AMOUNT =
            "[$€]?\\s*(?<amount>\\d[\\d.,']*(?:\\s*(?:mrd|mio|tsd|k|m|b)\\b)?)\\s*(?:[$€]|coins?|dollar|euro|geld)?";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(player|amount)}");
    private static final Pattern FORMATTING = Pattern.compile("§.");

    private final List<Pattern> patterns = new ArrayList<>();

    public void load(DonoConfig cfg) {
        patterns.clear();
        String prefix = cfg.allowedPrefixRegex == null ? "" : cfg.allowedPrefixRegex;
        for (String t : cfg.patterns) {
            try {
                String body = t.startsWith("regex:") ? t.substring(6) : template(t);
                patterns.add(Pattern.compile("^\\s*(?:" + prefix + ")\\s*" + body,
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

    /** @return {name, amount} oder null */
    public Object[] parse(String raw) {
        String text = clean(raw);
        for (Pattern p : patterns) {
            Matcher m = p.matcher(text);
            if (m.find()) {
                try {
                    String player = m.group("player").replaceAll("\\.+$", "");
                    double amount = parseAmount(m.group("amount"));
                    if (player != null && amount > 0) return new Object[]{player, amount};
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
