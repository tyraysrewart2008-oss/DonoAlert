package de.donoalert;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public final class AlertRenderer {
    static final float TAU = (float) (Math.PI * 2);

    private final List<Toast> toasts = new ArrayList<>();
    private final ArrayDeque<Donation> bigQueue = new ArrayDeque<>();
    private Big currentBig;
    private final Random random = new Random();
    public double sessionTotal = 0;

    // ------------------------------------------------------------------ Datentypen

    private static final class Toast {
        final Donation d;
        final long start;
        final long duration;
        float smoothY = -1;
        Toast(Donation d, long start, long duration) { this.d = d; this.start = start; this.duration = duration; }
    }

    /** Partikel mit fester Flugbahn: Position wird direkt aus der Zeit berechnet. */
    private static final class P {
        float ox, oy, vx, vy, t0, life, grav = 260, size;
        int color;
        boolean coin;
    }

    private static final class Rain {
        float x0, speed, phase, size;
        int color;
        boolean coin;
    }

    /** Stern fuer den Hyperraum-Effekt / Spiral-Teilchen fuer das schwarze Loch. */
    private static final class Star {
        float angle, r0, speed, twinkle;
        int color;
    }

    /** Ein Riss im Bildschirm: Liste von Punkten (relativ zur Mitte). */
    private static final class Crack {
        float appear;
        float[] xs, ys;
    }

    private static final class Big {
        final Donation d;
        final long start;
        final long duration;
        final List<P> parts = new ArrayList<>();
        final List<Rain> rain = new ArrayList<>();
        final List<Star> stars = new ArrayList<>();
        final List<Star> spiral = new ArrayList<>();
        final List<Crack> cracks = new ArrayList<>();
        String amountText = "";
        float[] reelStops = new float[0];
        float hit;
        Big(Donation d, long start, long duration) { this.d = d; this.start = start; this.duration = duration; }
    }

    private interface CharStyle {
        int color(int index);
        float dy(int index);
    }

    private interface ColorFn { int rgb(int i); }

    // ------------------------------------------------------------------ API

    public void add(Donation d) {
        DonoConfig cfg = DonoAlertClient.config;
        long now = System.currentTimeMillis();
        sessionTotal += d.amount();
        long dur = d.tier().duration > 0 ? (long) (d.tier().duration * 1000)
                : (long) (cfg.toastSeconds * 1000) + d.style().ordinal() * 1500L;
        toasts.add(new Toast(d, now, dur));
        while (toasts.size() > Math.max(1, cfg.maxToasts)) toasts.remove(0);
        if (d.style().isBig()) bigQueue.add(d);
    }

    public void clear() {
        toasts.clear();
        bigQueue.clear();
        currentBig = null;
    }

    /** Zeitpunkte, an denen die Walzen der Jackpot-Maschine stoppen (Sekunden). */
    public static float[] jackpotStops(String amountText) {
        int reels = 0;
        for (char c : amountText.toCharArray()) if (Character.isDigit(c)) reels++;
        float[] stops = new float[reels];
        for (int i = 0; i < reels; i++) stops[i] = 1.4f + i * 0.22f;
        return stops;
    }

    public static float jackpotHit(String amountText) {
        float[] s = jackpotStops(amountText);
        return (s.length == 0 ? 1.4f : s[s.length - 1]) + 0.25f;
    }

    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (currentBig != null && now - currentBig.start > currentBig.duration) currentBig = null;
        if (currentBig == null && !bigQueue.isEmpty()) startBig(bigQueue.poll(), now);
        if (currentBig != null) {
            switch (currentBig.d.style()) {
                case JACKPOT -> renderJackpot(g, mc.font, now);
                case LEGEND -> renderLegend(g, mc.font, now);
                case GALAXY -> renderGalaxy(g, mc.font, now);
                default -> renderClassic(g, mc.font, now);
            }
        }
        renderToasts(g, mc, now);
    }

    // =====================================================================================
    // Aufbau
    // =====================================================================================

    private void startBig(Donation d, long now) {
        DonoConfig.TierSettings tier = d.tier();
        boolean rb = tier.isRainbow();
        int base = tier.color(0) & 0xFFFFFF;
        String amountText = DonationParser.format(d.amount(), DonoAlertClient.config);
        long duration = d.style().durationMs;
        if (tier.duration > 0) {
            // Mindestdauer, damit der Hoehepunkt noch zu sehen ist
            float min = switch (d.style()) {
                case JACKPOT -> jackpotHit(amountText) + 1.5f;
                case LEGEND -> 3.8f;
                case GALAXY -> 5.8f;
                case PARTY -> 2f;
                default -> 1.5f;
            };
            duration = (long) (Math.max(min, tier.duration) * 1000);
        }
        Big b = new Big(d, now, duration);
        b.amountText = amountText;
        switch (d.style()) {
            case BURST -> burst(b, 0.5f, 0.36f, 0f, 70, 80, 300, rb, base, 0.45f, 3f);
            case PARTY -> {
                burst(b, 0.5f, 0.36f, 0f, 160, 80, 400, rb, base, 0.35f, 3.5f);
                rain(b, 140, true, base, 0.25f);
            }
            case JACKPOT -> {
                b.reelStops = jackpotStops(b.amountText);
                b.hit = jackpotHit(b.amountText);
                burst(b, 0.5f, 0.5f, b.hit, 120, 120, 420, false, 0xFFD700, 0.85f, 3.2f);
                fountain(b, 0.1f, b.hit, b.hit + 5f, 120, false, 0xFFD700, 0.9f);
                fountain(b, 0.9f, b.hit, b.hit + 5f, 120, false, 0xFFD700, 0.9f);
                for (int i = 0; i < 6; i++) {
                    burst(b, 0.15f + random.nextFloat() * 0.7f, 0.1f + random.nextFloat() * 0.3f,
                            b.hit + 0.8f + i * 0.9f, 35, 60, 200, rb, base, 0.3f, 1.8f);
                }
            }
            case LEGEND -> {
                b.hit = 2.3f;
                makeCracks(b);
                burst(b, 0.5f, 0.42f, b.hit, 220, 140, 620, true, base, 0.3f, 4f);
                for (int i = 0; i < 16; i++) {
                    int hue = hsv(random.nextFloat(), 0.8f, 1f) & 0xFFFFFF;
                    burst(b, 0.1f + random.nextFloat() * 0.8f, 0.1f + random.nextFloat() * 0.45f,
                            b.hit + 0.6f + i * 0.6f, 42, 60, 230, false, hue, 0.1f, 1.8f);
                }
                fountain(b, 0.06f, b.hit + 0.2f, 11f, 120, true, base, 0.4f);
                fountain(b, 0.94f, b.hit + 0.2f, 11f, 120, true, base, 0.4f);
                rain(b, 160, true, base, 0.3f);
            }
            case GALAXY -> {
                b.hit = 4.2f;
                for (int i = 0; i < 240; i++) {
                    Star s = new Star();
                    s.angle = random.nextFloat() * TAU;
                    s.r0 = random.nextFloat();
                    s.speed = 0.6f + random.nextFloat() * 0.8f;
                    s.twinkle = random.nextFloat() * TAU;
                    s.color = random.nextFloat() < 0.2f ? hsv(0.55f + random.nextFloat() * 0.2f, 0.4f, 1f) : 0xFFFFFFFF;
                    b.stars.add(s);
                }
                for (int i = 0; i < 280; i++) {
                    Star s = new Star();
                    s.angle = random.nextFloat() * TAU;
                    s.r0 = random.nextFloat();
                    s.speed = 0.35f + random.nextFloat() * 0.5f;
                    s.color = hsv(0.68f + random.nextFloat() * 0.27f, 0.75f, 1f);
                    b.spiral.add(s);
                }
                burst(b, 0.5f, 0.42f, b.hit + 0.05f, 320, 150, 720, true, base, 0.2f, 4.5f);
                for (int i = 0; i < 18; i++) {
                    int hue = hsv(random.nextFloat(), 0.8f, 1f) & 0xFFFFFF;
                    burst(b, 0.08f + random.nextFloat() * 0.84f, 0.08f + random.nextFloat() * 0.5f,
                            b.hit + 0.9f + i * 0.6f, 45, 60, 240, false, hue, 0.1f, 1.8f);
                }
            }
            default -> {}
        }
        currentBig = b;
        DonoAlertClient.onBigStart(d, b.amountText);
    }

    private void burst(Big b, float fx, float fy, float t0, int n, float minSp, float maxSp,
                       boolean rainbow, int rgb, float coinChance, float life) {
        for (int i = 0; i < n; i++) {
            P p = new P();
            double ang = random.nextDouble() * TAU;
            double sp = minSp + random.nextDouble() * (maxSp - minSp);
            p.ox = fx; p.oy = fy; p.t0 = t0;
            p.vx = (float) (Math.cos(ang) * sp);
            p.vy = (float) (Math.sin(ang) * sp) - 120;
            p.life = life * (0.7f + random.nextFloat() * 0.5f);
            p.size = 2 + random.nextInt(3);
            p.coin = random.nextFloat() < coinChance;
            p.color = particleColor(rainbow, rgb);
            b.parts.add(p);
        }
    }

    private void fountain(Big b, float fx, float from, float to, int n, boolean rainbow, int rgb, float coinChance) {
        for (int i = 0; i < n; i++) {
            P p = new P();
            p.ox = fx; p.oy = 1.03f;
            p.t0 = from + random.nextFloat() * (to - from);
            p.vx = (random.nextFloat() - 0.5f) * 160 + (fx < 0.5f ? 70 : -70);
            p.vy = -(300 + random.nextFloat() * 260);
            p.grav = 380;
            p.life = 2.4f;
            p.size = 2 + random.nextInt(3);
            p.coin = random.nextFloat() < coinChance;
            p.color = particleColor(rainbow, rgb);
            b.parts.add(p);
        }
    }

    private void rain(Big b, int n, boolean rainbow, int rgb, float coinChance) {
        for (int i = 0; i < n; i++) {
            Rain r = new Rain();
            r.x0 = random.nextFloat();
            r.speed = 60 + random.nextFloat() * 130;
            r.phase = random.nextFloat() * 1000;
            r.size = 2 + random.nextInt(3);
            r.coin = random.nextFloat() < coinChance;
            r.color = particleColor(rainbow, rgb);
            b.rain.add(r);
        }
    }

    private void makeCracks(Big b) {
        float[] appear = {0.45f, 0.85f, 1.2f};
        for (int grp = 0; grp < 3; grp++) {
            for (int k = 0; k < 3; k++) {
                Crack c = new Crack();
                c.appear = appear[grp];
                int n = 7 + random.nextInt(5);
                c.xs = new float[n];
                c.ys = new float[n];
                float a = random.nextFloat() * TAU;
                float x = (float) Math.cos(a) * 12, y = (float) Math.sin(a) * 12;
                for (int i = 0; i < n; i++) {
                    c.xs[i] = x; c.ys[i] = y;
                    a += (random.nextFloat() - 0.5f) * 1.1f;
                    float len = 14 + random.nextFloat() * 26;
                    x += (float) Math.cos(a) * len;
                    y += (float) Math.sin(a) * len;
                }
                b.cracks.add(c);
            }
        }
    }

    private int particleColor(boolean rainbow, int rgb) {
        if (rainbow) return hsv(random.nextFloat(), 0.85f, 1f);
        return 0xFF000000 | lerpRgb(rgb, 0xFFFFFF, random.nextFloat() * 0.5f);
    }

    // =====================================================================================
    // EXPLOSION + KONFETTI-PARTY
    // =====================================================================================

    private void renderClassic(GuiGraphics g, Font font, long now) {
        Big b = currentBig;
        DonoConfig cfg = DonoAlertClient.config;
        DonoConfig.TierSettings tier = b.d.tier();
        boolean party = b.d.style() == AnimStyle.PARTY;
        boolean rb = tier.isRainbow();
        float S = cfg.animationScale;
        int sw = g.guiWidth(), sh = g.guiHeight();
        float t = (now - b.start) / 1000f, total = b.duration / 1000f;
        float fade = fade(t, total);
        float cx = sw / 2f, cy = sh * 0.36f;
        int main = tier.color(t) & 0xFFFFFF;

        if (cfg.screenFlash && t < 0.4f) g.fill(0, 0, sw, sh, argb((1 - t / 0.4f) * (party ? 0.8f : 0.5f), 0xFFFFFF));
        vignette(g, sw, sh, argb((0.35f + 0.25f * (float) Math.sin(t * 9)) * fade, main));
        drawRain(g, font, b, t, sw, sh, fade);
        drawParticles(g, font, b, t, sw, sh, fade);

        float pop = t < 0.7f ? easeOutElastic(t / 0.7f) : 1f;
        float shake = Math.max(0, 1 - t / 1.2f) * (party ? 7 : 4);
        float sx = jitter(shake), sy = jitter(shake);

        int headerColor = rb ? hsv((t * 1.5f) % 1f, 0.7f, 1f) : ((int) (t * 8) % 2 == 0 ? 0xFFFFFF : lerpRgb(main, 0xFFFFFF, 0.5f));
        drawCentered(g, font, tier.title, cx + sx * 0.5f, cy - (34 + (party ? 14 : 6)) * S * Math.max(pop, 0.01f),
                2.2f * S * pop, argb(fade, headerColor), false, t, false);

        String amountText = "+" + DonationParser.format(b.d.amount() * easeOutCubic(clamp(t / 1.6f)), cfg);
        float scale = fit((party ? 5.0f : 3.6f) * S * pop * (1 + 0.05f * (float) Math.sin(t * 11)), font, amountText, sw);
        drawCentered(g, font, amountText, cx + sx, cy + sy, scale, argb(fade, main), rb, t, true);
        drawCentered(g, font, "von " + b.d.player(), cx, cy + 5 * scale + 14 * S, 1.8f * S * Math.min(1, pop), argb(fade, 0xFFFFFF), false, t, false);
    }

    // =====================================================================================
    // JACKPOT (5 Mio): Einarmiger Bandit faellt herunter, Hebel, Walzen, Gluehbirnen, Muenzregen
    // =====================================================================================

    private void renderJackpot(GuiGraphics g, Font font, long now) {
        Big b = currentBig;
        DonoConfig cfg = DonoAlertClient.config;
        DonoConfig.TierSettings tier = b.d.tier();
        boolean rb = tier.isRainbow();
        float S = cfg.animationScale;
        int sw = g.guiWidth(), sh = g.guiHeight();
        float t = (now - b.start) / 1000f, total = b.duration / 1000f;
        float fade = fade(t, total);
        float cx = sw / 2f;
        int main = tier.color(t) & 0xFFFFFF;
        boolean won = t >= b.hit;
        float e = t - b.hit;

        g.fill(0, 0, sw, sh, argb(clamp(t / 0.35f) * 0.6f * fade, 0x000000));

        // Goldene Strahlen hinter der Maschine nach dem Gewinn
        float cy = sh * 0.48f;
        if (won) {
            rays(g, cx, cy, 20, Math.max(sw, sh), 10 * S, e * 0.4f, i -> i % 2 == 0 ? main : 0xFFF2A0, clamp(e / 0.4f) * 0.25f * fade);
            if (cfg.screenFlash && e < 0.5f) g.fill(0, 0, sw, sh, argb((1 - e / 0.5f) * 0.7f, 0xFFF4C0));
            for (float st : new float[]{0f, 0.25f}) {
                float le = e - st;
                if (le > 0 && le < 1.2f) ring(g, cx, cy, le * 500 * S, 4 * S, argb((1 - le / 1.2f) * fade, 0xFFE070));
            }
        }

        // --- Maschine ---------------------------------------------------------------
        String text = b.amountText;
        int cw = 12, chH = 20, gap = 2;
        int innerW = text.length() * (cw + gap) - gap;
        int W = innerW + 16, H = chH + 16;
        float k = Math.min(3.3f * S, sw * 0.8f / (W + 30));
        float drop = t < 0.45f ? easeOutBounce(clamp(t / 0.45f)) : 1f;
        float machineY = -H * k + (cy + H * k) * drop;
        if (won && e < 0.6f) machineY += jitter(6 * (1 - e / 0.6f));

        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, machineY);
        pose.scale(k, k);
        int x0 = -W / 2, y0 = -H / 2;

        // Rahmen
        g.fill(x0 - 8, y0 - 8, x0 + W + 8, y0 + H + 8, argb(fade, 0x5A3A0C));
        g.fill(x0 - 6, y0 - 6, x0 + W + 6, y0 + H + 6, argb(fade, 0xC8901E));
        g.fillGradient(x0, y0, x0 + W, y0 + H, argb(fade, 0x7A1010), argb(fade, 0x2A0404));

        // Gluehbirnen rundherum
        int bulb = 0;
        int perim = 2 * (W + 12) + 2 * (H + 12);
        for (int d = 0; d < perim; d += 6, bulb++) {
            int bx, by;
            if (d < W + 12) { bx = x0 - 6 + d; by = y0 - 7; }
            else if (d < W + 12 + H + 12) { bx = x0 + W + 5; by = y0 - 6 + (d - W - 12); }
            else if (d < 2 * (W + 12) + H + 12) { bx = x0 + W + 6 - (d - W - 12 - H - 12); by = y0 + H + 5; }
            else { bx = x0 - 7; by = y0 + H + 6 - (d - 2 * (W + 12) - H - 12); }
            boolean on;
            int col;
            if (won) {
                on = ((int) (t * 8)) % 2 == 0 || bulb % 2 == 0;
                col = hsv((bulb * 0.05f + t) % 1f, 0.6f, 1f) & 0xFFFFFF;
            } else {
                on = (bulb + (int) (t * 14)) % 3 == 0;
                col = 0xFFF4B0;
            }
            g.fill(bx, by, bx + 2, by + 2, argb(fade * (on ? 1f : 0.25f), on ? col : 0x6A5020));
        }

        // Hebel rechts
        float pull = t < 0.45f ? 0 : t < 0.75f ? easeOutCubic((t - 0.45f) / 0.3f) : t < 1.2f ? 1 - easeOutCubic((t - 0.75f) / 0.45f) : 0;
        int lx = x0 + W + 10;
        g.fill(lx, y0 + H / 2 - 2, lx + 6, y0 + H / 2 + 2, argb(fade, 0x8A8A8A));
        float knobY = y0 - 10 + pull * (H + 4);
        g.fill(lx + 4, (int) Math.min(knobY, y0 + H / 2), lx + 6, (int) Math.max(knobY, y0 + H / 2), argb(fade, 0xB0B0B0));
        g.fill(lx + 2, (int) knobY - 3, lx + 8, (int) knobY + 3, argb(fade, 0xE02020));

        // Walzen
        int reel = 0;
        int x = x0 + 8;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean digit = Character.isDigit(c);
            int top = y0 + 8;
            if (digit) {
                float stop = reel < b.reelStops.length ? b.reelStops[reel] : 0;
                g.fillGradient(x, top, x + cw, top + chH / 2, argb(fade, 0xC9BFA6), argb(fade, 0xFFF8E8));
                g.fillGradient(x, top + chH / 2, x + cw, top + chH, argb(fade, 0xFFF8E8), argb(fade, 0xC9BFA6));
                String shown;
                float dy;
                int col = 0x1A1A1A;
                if (t < stop) {
                    float spin = t < 0.75f ? 0 : (t - 0.75f) * 22 + reel * 3.7f;
                    shown = String.valueOf((int) spin % 10);
                    dy = ((spin % 1f) - 0.5f) * 9;
                } else {
                    shown = String.valueOf(c);
                    float st = clamp((t - stop) / 0.3f);
                    dy = -5 * (1 - easeOutBounce(st));
                    if (t - stop < 0.15f) g.fill(x, top, x + cw, top + chH, argb(0.8f * fade, 0xFFFFFF));
                    if (won) col = rb ? hsv((t + i * 0.08f) % 1f, 0.8f, 0.8f) & 0xFFFFFF : lerpRgb(main, 0x000000, 0.35f);
                }
                g.drawString(font, shown, x + (cw - font.width(shown)) / 2, (int) (top + chH / 2 - 4 + dy), argb(fade, col), false);
                reel++;
            } else {
                g.drawString(font, String.valueOf(c), x + (cw - font.width(String.valueOf(c))) / 2, top + chH / 2 - 4, argb(fade, 0xFFD54A), true);
            }
            x += cw + gap;
        }
        // Gewinnlinie
        if (won && ((int) (t * 6)) % 2 == 0) g.fill(x0 + 4, y0 + H / 2, x0 + W - 4, y0 + H / 2 + 1, argb(0.7f * fade, 0xFF3030));
        pose.popMatrix();

        drawParticles(g, font, b, t, sw, sh, fade);

        // Titel und Name
        float boxTop = machineY - (H / 2f + 10) * k;
        float boxBottom = machineY + (H / 2f + 10) * k;
        if (won) {
            float pop = e < 0.7f ? easeOutElastic(e / 0.7f) : 1f;
            int tc = rb || ((int) (t * 10)) % 2 == 0 ? hsv((t * 1.2f) % 1f, 0.6f, 1f) & 0xFFFFFF : 0xFFFFFF;
            float ts = fit(3.0f * S * pop * (1 + 0.06f * (float) Math.sin(t * 12)), font, tier.title, sw);
            drawCentered(g, font, tier.title, cx, boxTop - 8 * ts, ts, argb(fade, tc), false, t, true);
            drawCentered(g, font, "von " + b.d.player(), cx, boxBottom + 14 * S, 2f * S * Math.min(1, pop), argb(fade, 0xFFFFFF), false, t, true);
        } else if (t > 0.5f) {
            String spinText = "DREH...";
            drawCentered(g, font, spinText.substring(0, Math.min(spinText.length(), 4 + ((int) (t * 4)) % 4)), cx, boxTop - 12 * S,
                    1.8f * S, argb(fade, 0xFFE070), false, t, true);
        }
    }

    // =====================================================================================
    // LEGENDAER (10 Mio): Herzschlag, Bildschirm reisst, Lichtstrahl vom Himmel, Krone schlaegt ein
    // =====================================================================================

    private void renderLegend(GuiGraphics g, Font font, long now) {
        Big b = currentBig;
        DonoConfig cfg = DonoAlertClient.config;
        DonoConfig.TierSettings tier = b.d.tier();
        boolean rb = tier.isRainbow();
        float S = cfg.animationScale;
        int sw = g.guiWidth(), sh = g.guiHeight();
        float t = (now - b.start) / 1000f, total = b.duration / 1000f;
        float fade = fade(t, total);
        float cx = sw / 2f, cy = sh * 0.44f;
        int main = tier.color(t) & 0xFFFFFF;
        float beamStart = 1.4f, hit = b.hit;

        float darkness = t < hit ? clamp(t / 0.6f) * 0.9f : 0.9f - clamp((t - hit) / 2.5f) * 0.3f;
        g.fill(0, 0, sw, sh, argb(darkness * fade, 0x000000));
        vignette(g, sw, sh, argb((0.45f + 0.35f * (float) Math.sin(t * 8)) * fade * (t < hit ? 0.35f : 1f),
                rb ? hsv((t * 0.5f) % 1f, 0.9f, 1f) & 0xFFFFFF : main));

        float crownTargetY = cy - 92 * S;

        if (t < hit) {
            float beat = (float) Math.pow(Math.abs(Math.sin(t * Math.PI * 2.2)), 8);
            float shake = beat * 3;
            // Energie-Kern
            if (t < beamStart + 0.3f) {
                for (int k = 0; k < 3; k++) {
                    float ph = ((t * 1.8f) + k / 3f) % 1f;
                    ring(g, cx, cy, (1 - ph) * 200 * S, 3 * S, argb(ph * 0.7f, k == 1 ? 0xFFFFFF : main));
                }
                float core = (6 + beat * 10 + t * 8) * S;
                g.fill((int) (cx - core / 2 + jitter(shake)), (int) (cy - core / 2), (int) (cx + core / 2), (int) (cy + core / 2), argb(0.9f, 0xFFFFFF));
            }
            drawCracks(g, b, cx, cy, t, 1f, S);
            // Lichtstrahl + herabfallende Krone
            if (t >= beamStart) {
                float bt = clamp((t - beamStart) / 0.3f);
                float bw = (30 + beat * 6) * S * bt;
                g.fill((int) (cx - bw * 1.6f), 0, (int) (cx + bw * 1.6f), sh, argb(0.12f * bt, main));
                g.fill((int) (cx - bw), 0, (int) (cx + bw), sh, argb(0.22f * bt, lerpRgb(main, 0xFFFFFF, 0.5f)));
                g.fill((int) (cx - bw * 0.35f), 0, (int) (cx + bw * 0.35f), sh, argb(0.75f * bt, 0xFFFFFF));
                float ft = clamp((t - beamStart) / (hit - beamStart));
                float y = -60 * S + (crownTargetY + 60 * S) * (ft * ft);
                drawCrown(g, cx, y, 4.2f * S, 1f);
                for (int i = 0; i < 14; i++) {
                    float sp = ((t * 0.9f + i * 0.071f) % 1f);
                    float px = cx + (float) Math.sin(i * 12.7f + t * 2) * bw * 0.9f;
                    g.fill((int) px, (int) (sh * (1 - sp)), (int) px + 2, (int) (sh * (1 - sp)) + 2, argb(0.8f * (1 - sp), 0xFFFFFF));
                }
            }
            return;
        }

        float e = t - hit;
        if (cfg.screenFlash && e < 0.7f) g.fill(0, 0, sw, sh, argb(1 - e / 0.7f, 0xFFFFFF));
        drawCracks(g, b, cx, cy, t, 1 - clamp(e / 0.5f), S);

        float rayA = clamp(e / 0.4f) * fade;
        rays(g, cx, cy, 24, Math.max(sw, sh), 10 * S, e * 0.5f, i -> rb ? hsv((i / 24f + t * 0.2f) % 1f, 0.75f, 1f) & 0xFFFFFF : main, rayA * 0.28f);
        rays(g, cx, cy, 12, Math.max(sw, sh) * 0.7f, 5 * S, -e * 0.8f, i -> 0xFFFFFF, rayA * 0.2f);
        for (float st : new float[]{0f, 0.2f, 0.4f, 0.6f}) {
            float le = e - st;
            if (le > 0 && le < 1.6f) {
                int rc = rb ? hsv((st * 1.7f) % 1f, 0.8f, 1f) & 0xFFFFFF : lerpRgb(main, 0xFFFFFF, st);
                ring(g, cx, cy, le * 650 * S, 6 * S, argb((1 - le / 1.6f) * fade, rc));
            }
        }
        float after = (e - 2f) % 2f;
        if (e > 2f && after < 1f) ring(g, cx, cy, after * 400 * S, 3 * S, argb((1 - after) * 0.6f * fade, 0xFFFFFF));

        drawRain(g, font, b, t, sw, sh, fade * clamp(e / 0.8f));
        drawParticles(g, font, b, t, sw, sh, fade);

        // Krone mit eigenem Glanz
        float bob = (float) Math.sin(t * 3) * 3 * S;
        float crownY = crownTargetY + bob + (e < 0.3f ? jitter(5) : 0);
        rays(g, cx, crownY, 10, 34 * S, 2 * S, t * 1.5f, i -> 0xFFE45C, 0.5f * fade);
        drawCrown(g, cx, crownY, 4.2f * S, fade);

        // Titel
        drawChars(g, font, tier.title, cx, cy - 50 * S, fitScale(2.7f * S, font, tier.title, sw), new CharStyle() {
            public int color(int i) {
                float lt = e - 0.1f - i * 0.04f;
                if (lt < 0) return 0;
                int c = rb ? hsv((t * 0.9f + i * 0.07f) % 1f, 0.75f, 1f) : lerpRgb(main, 0xFFFFFF, 0.5f + 0.5f * (float) Math.sin(t * 6 + i));
                return argb(fade * clamp(lt / 0.15f), c & 0xFFFFFF);
            }
            public float dy(int i) {
                float lt = clamp((e - 0.1f - i * 0.04f) / 0.5f);
                return -60 * (1 - easeOutBounce(lt)) + (float) Math.sin(t * 5 + i * 0.5f) * 3 * lt;
            }
        }, true);

        // Betrag + kreisende Edelsteine
        float at = e - 0.25f;
        if (at > 0) {
            float pop = at < 0.9f ? easeOutElastic(at / 0.9f) : 1f;
            float sh2 = Math.max(0, 1 - at / 2f) * 10;
            String amountText = "+" + DonationParser.format(b.d.amount() * easeOutCubic(clamp(at / 2.6f)), cfg);
            float scale = fit(6.2f * S * pop * (1 + 0.05f * (float) Math.sin(t * 10)), font, amountText, sw);
            float halfW = font.width(amountText) * scale / 2f;
            orbit(g, font, cx, cy, halfW + 18 * S, 14 * S + scale * 4, t, 8, fade, true, rb, main, false);
            drawCentered(g, font, amountText, cx + jitter(sh2), cy + jitter(sh2), scale, argb(fade, main), rb, t, true);
            orbit(g, font, cx, cy, halfW + 18 * S, 14 * S + scale * 4, t, 8, fade, true, rb, main, true);

            float subY = cy + 5 * scale + 20 * S;
            drawCentered(g, font, "von " + b.d.player(), cx, subY, 2.2f * S * Math.min(1, pop), argb(fade, 0xFFFFFF), false, t, true);
        }
    }

    private void drawCracks(GuiGraphics g, Big b, float cx, float cy, float t, float alpha, float S) {
        if (alpha <= 0.02f) return;
        Matrix3x2fStack pose = g.pose();
        for (Crack c : b.cracks) {
            float vis = clamp((t - c.appear) / 0.25f);
            if (vis <= 0) continue;
            int segs = c.xs.length - 1;
            float upto = vis * segs;
            for (int i = 0; i < segs && i < upto; i++) {
                float x1 = cx + c.xs[i] * S, y1 = cy + c.ys[i] * S;
                float x2 = cx + c.xs[i + 1] * S, y2 = cy + c.ys[i + 1] * S;
                float part = Math.min(1, upto - i);
                float len = (float) Math.hypot(x2 - x1, y2 - y1) * part;
                pose.pushMatrix();
                pose.translate(x1, y1);
                pose.rotate((float) Math.atan2(y2 - y1, x2 - x1));
                g.fill(0, -1, (int) Math.ceil(len), 2, argb(alpha * 0.5f, 0x8FD8FF));
                g.fill(0, 0, (int) Math.ceil(len), 1, argb(alpha, 0xFFFFFF));
                pose.popMatrix();
            }
        }
    }

    // =====================================================================================
    // GALAXIE (20 Mio): Hyperraum-Sprung, schwarzes Loch, Supernova, Glitch-Text, Umlaufbahnen
    // =====================================================================================

    private void renderGalaxy(GuiGraphics g, Font font, long now) {
        Big b = currentBig;
        DonoConfig cfg = DonoAlertClient.config;
        DonoConfig.TierSettings tier = b.d.tier();
        boolean rb = tier.isRainbow();
        float S = cfg.animationScale;
        int sw = g.guiWidth(), sh = g.guiHeight();
        float t = (now - b.start) / 1000f, total = b.duration / 1000f;
        float fade = fade(t, total);
        float cx = sw / 2f, cy = sh * 0.44f;
        int main = tier.color(t) & 0xFFFFFF;
        float warpEnd = 2.0f, nova = b.hit;
        float maxR = (float) Math.hypot(sw / 2f, sh / 2f);

        // Weltraum-Hintergrund
        float space = t < nova ? clamp(t / 0.4f) * 0.94f : 0.94f - clamp((t - nova) / 4f) * 0.3f;
        g.fillGradient(0, 0, sw, sh, argb(space * fade, 0x0A0520), argb(space * fade, 0x02010A));

        // Sterne: erst Hyperraum-Streifen, dann funkelnd
        Matrix3x2fStack pose = g.pose();
        float warp = t < warpEnd ? easeInCubic(t / warpEnd) : 0;
        for (Star s : b.stars) {
            float travel = t < warpEnd ? s.r0 + s.speed * t * t * 0.35f : s.r0 + s.speed * warpEnd * warpEnd * 0.35f;
            float pos = travel % 1f;
            float r = pos * pos * maxR;
            float len = 1 + warp * 50 * S * pos;
            float tw = t < warpEnd ? 1 : 0.5f + 0.5f * (float) Math.sin(t * 4 + s.twinkle);
            int a = (int) (clamp(fade * tw * Math.min(1, pos * 3)) * 255);
            if (a < 5) continue;
            pose.pushMatrix();
            pose.translate(cx, cy);
            pose.rotate(s.angle);
            g.fill((int) r, 0, (int) (r + len), t < warpEnd ? 1 : 2, (a << 24) | (s.color & 0xFFFFFF));
            pose.popMatrix();
        }

        // Schwarzes Loch saugt alles ein
        if (t >= warpEnd && t < nova + 0.25f) {
            float bt = t - warpEnd;
            float holeR = t < nova ? Math.min(1, bt / 1.6f) * 26 * S * (1 + 0.1f * (float) Math.sin(t * 20)) : 26 * S * (1 - (t - nova) / 0.25f);
            for (Star s : b.spiral) {
                float u = (s.r0 + bt * s.speed) % 1f;
                float r = holeR + (1 - u) * maxR * 0.55f;
                float ang = s.angle + (1 - u) * 5f + t * 2.2f;
                float px = cx + (float) Math.cos(ang) * r, py = cy + (float) Math.sin(ang) * r * 0.75f;
                int a = (int) (clamp(u * 1.4f) * 255 * clamp(bt / 0.5f));
                if (a > 5) g.fill((int) px, (int) py, (int) px + 2, (int) py + 2, (a << 24) | (s.color & 0xFFFFFF));
            }
            ringColored(g, cx, cy, holeR + 2, 4 * S, i -> hsv((i / 72f + t * 0.8f) % 1f, 0.8f, 1f), 1f);
            disk(g, cx, cy, holeR, 0xFF000000);
            float sx = jitter(clamp(bt / 2f) * 4);
            if (t < nova) drawCentered(g, font, "!", cx + sx, cy - holeR - 20 * S, 2 * S, argb(((int) (t * 6)) % 2 == 0 ? 1 : 0.3f, 0xFF4060), false, t, true);
        }

        if (t < nova) return;
        float e = t - nova;

        // SUPERNOVA
        if (cfg.screenFlash && e < 0.9f) g.fill(0, 0, sw, sh, argb(1 - e / 0.9f, 0xFFFFFF));
        float rayA = clamp(e / 0.5f) * fade;
        rays(g, cx, cy, 32, maxR, 9 * S, e * 0.3f, i -> hsv((i / 32f + t * 0.15f) % 1f, 0.7f, 1f) & 0xFFFFFF, rayA * 0.22f);
        rays(g, cx, cy, 8, maxR * 0.5f, 3 * S, -e * 0.9f, i -> 0xFFFFFF, rayA * 0.25f);
        for (int k = 0; k < 5; k++) {
            float le = e - k * 0.15f;
            if (le > 0 && le < 2f) {
                int c = k;
                ringColored(g, cx, cy, le * 700 * S, 7 * S, i -> hsv((i / 72f + c * 0.2f + t * 0.5f) % 1f, 0.8f, 1f), (1 - le / 2f) * fade);
            }
        }
        float after = (e - 2.5f) % 1.8f;
        if (e > 2.5f && after < 1.2f) ringColored(g, cx, cy, after * 380 * S, 3 * S, i -> hsv((i / 72f + t) % 1f, 0.6f, 1f), (1 - after / 1.2f) * 0.7f * fade);

        drawParticles(g, font, b, t, sw, sh, fade);

        // Titel mit Glitch-Effekt
        String title = tier.title;
        float ts = fitScale(3f * S, font, title, sw);
        boolean bigGlitch = (t % 0.9f) < 0.08f;
        float gx = bigGlitch ? jitter(8 * S) : 0;
        float split = (bigGlitch ? 3 : 1.2f) * S;
        for (int layer = 0; layer < 3; layer++) {
            int lay = layer;
            float off = layer == 0 ? -split : layer == 1 ? split : 0;
            drawChars(g, font, title, cx + gx + off, cy - 58 * S, ts, new CharStyle() {
                public int color(int i) {
                    float lt = e - 0.3f - i * 0.05f;
                    if (lt < 0) return 0;
                    float a = fade * clamp(lt / 0.15f);
                    if (lay == 0) return argb(a * 0.7f, 0xFF2050);
                    if (lay == 1) return argb(a * 0.7f, 0x20E0FF);
                    int c = rb ? hsv((t * 0.7f + i * 0.08f) % 1f, 0.6f, 1f) & 0xFFFFFF : lerpRgb(main, 0xFFFFFF, 0.55f);
                    return argb(a, c);
                }
                public float dy(int i) {
                    float lt = clamp((e - 0.3f - i * 0.05f) / 0.6f);
                    return -80 * (1 - easeOutBounce(lt)) + (float) Math.sin(t * 4 + i * 0.6f) * 2 * lt;
                }
            }, layer == 2);
        }

        float at = e - 0.6f;
        if (at > 0) {
            float pop = at < 1f ? easeOutElastic(at) : 1f;
            String amountText = "+" + DonationParser.format(b.d.amount() * easeOutCubic(clamp(at / 3f)), cfg);
            float scale = fit(6.6f * S * pop * (1 + 0.05f * (float) Math.sin(t * 8)), font, amountText, sw);
            float halfW = font.width(amountText) * scale / 2f;
            float rgbSplit = ((t % 1.3f) < 0.1f ? 4 : 1.5f) * S;
            orbit(g, font, cx, cy, halfW + 26 * S, 18 * S + scale * 5, t * 1.3f, 12, fade, false, true, main, false);
            drawCentered(g, font, amountText, cx - rgbSplit, cy, scale, argb(fade * 0.6f, 0xFF2050), false, t, false);
            drawCentered(g, font, amountText, cx + rgbSplit, cy, scale, argb(fade * 0.6f, 0x20E0FF), false, t, false);
            drawCentered(g, font, amountText, cx, cy, scale, argb(fade, rb ? 0xFFFFFF : main), rb, t, true);
            orbit(g, font, cx, cy, halfW + 26 * S, 18 * S + scale * 5, t * 1.3f, 12, fade, false, true, main, true);

            float subY = cy + 5 * scale + 22 * S;
            drawCentered(g, font, "von " + b.d.player(), cx, subY, 2.3f * S * Math.min(1, pop), argb(fade, 0xFFFFFF), false, t, true);
        }
    }

    // =====================================================================================
    // Zeichen-Helfer
    // =====================================================================================

    /** Objekte, die auf einer Ellipse um den Betrag kreisen (hinten = kleiner/dunkler). */
    private void orbit(GuiGraphics g, Font font, float cx, float cy, float rx, float ry, float t, int n,
                       float fade, boolean gems, boolean rb, int main, boolean front) {
        Matrix3x2fStack pose = g.pose();
        for (int i = 0; i < n; i++) {
            float a = t * 1.4f + i * TAU / n;
            float depth = (float) Math.sin(a);
            if ((depth > 0) != front) continue;
            float x = cx + (float) Math.cos(a) * rx;
            float y = cy + depth * ry * 0.5f;
            float sc = 0.75f + 0.35f * depth;
            int col = rb ? hsv((i / (float) n + t * 0.2f) % 1f, 0.7f, 1f) & 0xFFFFFF : (i % 2 == 0 ? main : 0xFFFFFF);
            float alpha = fade * (0.55f + 0.45f * (depth + 1) / 2f);
            pose.pushMatrix();
            pose.translate(x, y);
            pose.scale(sc * 2.2f, sc * 2.2f);
            if (gems) {
                pose.rotate((float) (Math.PI / 4));
                g.fill(-2, -2, 2, 2, argb(alpha, col));
                g.fill(-1, -1, 1, 1, argb(alpha, 0xFFFFFF));
            } else if (i % 3 == 0) {
                g.drawString(font, "$", -2, -4, argb(alpha, 0xFFD700), true);
            } else {
                g.fill(-2, -2, 2, 2, argb(alpha, col));
            }
            pose.popMatrix();
        }
    }

    private void drawParticles(GuiGraphics g, Font font, Big b, float t, int sw, int sh, float fade) {
        for (P p : b.parts) {
            float lt = t - p.t0;
            if (lt < 0 || lt > p.life) continue;
            float x = p.ox * sw + p.vx * lt;
            float y = p.oy * sh + p.vy * lt + 0.5f * p.grav * lt * lt;
            if (y > sh + 10 || x < -10 || x > sw + 10) continue;
            float a = fade * (1 - Math.max(0, (lt - p.life * 0.6f) / (p.life * 0.4f)));
            drawDot(g, font, p.coin, p.size, p.color, x, y, a);
        }
    }

    private void drawRain(GuiGraphics g, Font font, Big b, float t, int sw, int sh, float fade) {
        for (Rain r : b.rain) {
            float y = ((t * r.speed + r.phase) % (sh + 20)) - 10;
            float x = r.x0 * sw + (float) Math.sin(t * 3 + r.phase) * 12;
            drawDot(g, font, r.coin, r.size, r.color, x, y, fade);
        }
    }

    private void drawDot(GuiGraphics g, Font font, boolean coin, float size, int color, float x, float y, float alpha) {
        if (alpha <= 0.02f) return;
        if (coin) {
            g.drawString(font, "$", (int) x, (int) y, argb(alpha, 0xFFD700), true);
        } else {
            int s = (int) size;
            g.fill((int) x, (int) y, (int) x + s, (int) y + s, argb(alpha, color & 0xFFFFFF));
        }
    }

    private void vignette(GuiGraphics g, int sw, int sh, int edge) {
        int none = edge & 0x00FFFFFF;
        g.fillGradient(0, 0, sw, sh / 4, edge, none);
        g.fillGradient(0, sh - sh / 4, sw, sh, none, edge);
    }

    private void rays(GuiGraphics g, float cx, float cy, int count, float len, float width, float rot, ColorFn fn, float alpha) {
        if (alpha <= 0.01f) return;
        Matrix3x2fStack pose = g.pose();
        int w = Math.max(1, (int) width);
        for (int i = 0; i < count; i++) {
            int rgb = fn.rgb(i);
            pose.pushMatrix();
            pose.translate(cx, cy);
            pose.rotate(rot + i * TAU / count);
            g.fillGradient(-w, 0, w, (int) len, argb(alpha, rgb), argb(0, rgb));
            pose.popMatrix();
        }
    }

    private void ring(GuiGraphics g, float cx, float cy, float r, float thick, int color) {
        int a = (color >>> 24) & 0xFF;
        ringColored(g, cx, cy, r, thick, i -> color, a / 255f);
    }

    private void ringColored(GuiGraphics g, float cx, float cy, float r, float thick, ColorFn fn, float alpha) {
        if (alpha <= 0.015f || r < 1) return;
        Matrix3x2fStack pose = g.pose();
        int seg = 72;
        int half = (int) Math.ceil(Math.PI * r / seg) + 1;
        int th = Math.max(1, (int) thick);
        for (int i = 0; i < seg; i++) {
            pose.pushMatrix();
            pose.translate(cx, cy);
            pose.rotate(i * TAU / seg);
            g.fill((int) r, -half, (int) r + th, half, argb(alpha, fn.rgb(i) & 0xFFFFFF));
            pose.popMatrix();
        }
    }

    private void disk(GuiGraphics g, float cx, float cy, float r, int color) {
        if (r < 1) return;
        Matrix3x2fStack pose = g.pose();
        int seg = 36;
        int half = (int) Math.ceil(Math.PI * r / seg) + 1;
        for (int i = 0; i < seg; i++) {
            pose.pushMatrix();
            pose.translate(cx, cy);
            pose.rotate(i * TAU / seg);
            g.fill(0, -half, (int) r, half, color);
            pose.popMatrix();
        }
    }

    private static final String[] CROWN = {
            "X...X...X",
            "XX..X..XX",
            "XXX.X.XXX",
            "XXXXXXXXX",
            "XRXXBXXRX",
            "XXXXXXXXX"
    };

    private void drawCrown(GuiGraphics g, float cx, float cy, float px, float alpha) {
        if (px <= 0.05f || alpha <= 0.02f) return;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx - CROWN[0].length() * px / 2f, cy - CROWN.length * px / 2f);
        pose.scale(px, px);
        for (int y = 0; y < CROWN.length; y++) {
            for (int x = 0; x < CROWN[y].length(); x++) {
                char c = CROWN[y].charAt(x);
                if (c == '.') continue;
                int rgb = c == 'R' ? 0xFF3040 : c == 'B' ? 0x40A0FF : (y < 3 ? 0xFFE45C : 0xFFC400);
                g.fill(x, y, x + 1, y + 1, argb(alpha, rgb));
            }
        }
        pose.popMatrix();
    }

    private void drawCentered(GuiGraphics g, Font font, String text, float x, float y, float scale, int color,
                              boolean rainbow, float t, boolean outline) {
        if (text == null || text.isEmpty() || ((color >>> 24) & 0xFF) < 5 || scale <= 0.01f) return;
        int alpha = color & 0xFF000000;
        drawChars(g, font, text, x, y, scale, new CharStyle() {
            public int color(int i) {
                return rainbow ? alpha | (hsv((t * 0.8f + i * 0.07f) % 1f, 0.75f, 1f) & 0xFFFFFF) : color;
            }
            public float dy(int i) { return 0; }
        }, outline);
    }

    private void drawChars(GuiGraphics g, Font font, String text, float x, float y, float scale, CharStyle style, boolean outline) {
        if (text == null || text.isEmpty() || scale <= 0.01f) return;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        int cx = -font.width(text) / 2;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            int c = style.color(i);
            int a = (c >>> 24) & 0xFF;
            if (a >= 5) {
                int dy = Math.round(style.dy(i) / scale) - 4;
                if (outline) {
                    int o = ((a * 3 / 4) << 24);
                    g.drawString(font, ch, cx - 1, dy, o, false);
                    g.drawString(font, ch, cx + 1, dy, o, false);
                    g.drawString(font, ch, cx, dy - 1, o, false);
                    g.drawString(font, ch, cx, dy + 1, o, false);
                }
                g.drawString(font, ch, cx, dy, c, true);
            }
            cx += font.width(ch);
        }
        pose.popMatrix();
    }

    private float fit(float scale, Font font, String text, int sw) {
        return Math.min(scale, sw * 0.92f / Math.max(1, font.width(text)));
    }

    private float fitScale(float scale, Font font, String text, int sw) { return fit(scale, font, text, sw); }

    private float jitter(float amount) { return (random.nextFloat() - 0.5f) * 2 * amount; }

    // =====================================================================================
    // Benachrichtigungen
    // =====================================================================================

    private void renderToasts(GuiGraphics g, Minecraft mc, long now) {
        DonoConfig cfg = DonoAlertClient.config;
        Font font = mc.font;
        int sw = g.guiWidth();
        boolean left = cfg.toastsLeft;
        float targetY = 6;
        Iterator<Toast> it = toasts.iterator();
        while (it.hasNext()) {
            Toast toast = it.next();
            long el = now - toast.start;
            if (el > toast.duration) { it.remove(); continue; }
            Donation d = toast.d;
            float ts = el / 1000f;
            int color = d.tier().color(ts);
            boolean rainbow = d.tier().isRainbow();
            int level = d.style().ordinal();

            String amountStr = "+" + DonationParser.format(d.amount() * easeOutCubic(clamp(el / 900f)), cfg);
            String fullAmount = "+" + DonationParser.format(d.amount(), cfg);
            String name = d.player();
            int textW = Math.max(font.width(name), font.width(fullAmount));
            int w = Math.max(130, 4 + 24 + 8 + textW + 10);
            int h = 32;

            float in = clamp(el / 380f);
            float out = clamp((toast.duration - el) / 380f);
            float off = (1 - easeOutBack(in)) * (w + 12) + (1 - easeOutCubic(out)) * (w + 12);
            if (toast.smoothY < 0) toast.smoothY = targetY;
            toast.smoothY += (targetY - toast.smoothY) * 0.25f;
            int x = left ? (int) (6 - off) : (int) (sw - w - 6 + off);
            int y = (int) toast.smoothY;

            if (level >= 1) {
                int gw = level >= 4 ? 3 : 2;
                float gp = 0.35f + 0.3f * (float) Math.sin(el / (level >= 4 ? 70.0 : 120.0));
                int glow = argb(gp, color & 0xFFFFFF);
                g.fill(x - gw, y - gw, x + w + gw, y, glow);
                g.fill(x - gw, y + h, x + w + gw, y + h + gw, glow);
                g.fill(x - gw, y, x, y + h, glow);
                g.fill(x + w, y, x + w + gw, y + h, glow);
            }
            g.fill(x, y, x + w, y + h, 0xE0101018);
            if (el < 250) g.fill(x, y, x + w, y + h, argb((1 - el / 250f) * 0.6f, 0xFFFFFF));
            if (left) g.fill(x + w - 2, y, x + w, y + h, color); else g.fill(x, y, x + 2, y + h, color);

            PlayerInfo info = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(name) : null;
            if (info != null) {
                PlayerFaceRenderer.draw(g, info.getSkin(), x + 6, y + 4, 24);
            } else {
                g.fill(x + 6, y + 4, x + 30, y + 28, 0xFF2A2A35);
                g.drawString(font, "$", x + 15, y + 12, 0xFFFFD700, true);
            }

            g.drawString(font, name, x + 36, y + 6, 0xFFFFFFFF, true);
            if (rainbow) {
                int cx = x + 36;
                for (int i = 0; i < amountStr.length(); i++) {
                    String ch = String.valueOf(amountStr.charAt(i));
                    g.drawString(font, ch, cx, y + 18, hsv((el / 900f + i * 0.08f) % 1f, 0.75f, 1f), true);
                    cx += font.width(ch);
                }
            } else {
                g.drawString(font, amountStr, x + 36, y + 18, color, true);
            }

            float rem = 1 - el / (float) toast.duration;
            g.fill(x, y + h - 1, x + (int) (w * rem), y + h, color);
            targetY += h + 5;
        }

        if (cfg.showSessionTotal && !toasts.isEmpty()) {
            String s = "Session: " + DonationParser.format(sessionTotal, cfg);
            int sx = left ? 8 : sw - font.width(s) - 8;
            g.drawString(font, s, sx, (int) targetY + 1, 0xFFAAAAAA, true);
        }
    }

    // =====================================================================================
    // Mathe
    // =====================================================================================

    private static float fade(float t, float total) { return clamp((total - t) / 0.8f) * clamp(t / 0.08f); }

    static int hsv(float h, float s, float v) { return 0xFF000000 | (Mth.hsvToRgb(h, s, v) & 0xFFFFFF); }

    static int argb(float alpha, int rgb) { return ((int) (clamp(alpha) * 255) << 24) | (rgb & 0xFFFFFF); }

    static int lerpRgb(int a, int b, float f) {
        f = clamp(f);
        int r = (int) Mth.lerp(f, (a >> 16) & 0xFF, (b >> 16) & 0xFF);
        int gg = (int) Mth.lerp(f, (a >> 8) & 0xFF, (b >> 8) & 0xFF);
        int bb = (int) Mth.lerp(f, a & 0xFF, b & 0xFF);
        return (r << 16) | (gg << 8) | bb;
    }

    static float clamp(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    static float easeOutCubic(float x) { return 1 - (float) Math.pow(1 - x, 3); }

    static float easeInCubic(float x) { return x * x * x; }

    static float easeOutBack(float x) {
        float c1 = 1.70158f, c3 = c1 + 1;
        return 1 + c3 * (float) Math.pow(x - 1, 3) + c1 * (float) Math.pow(x - 1, 2);
    }

    static float easeOutElastic(float x) {
        if (x <= 0) return 0;
        if (x >= 1) return 1;
        double c4 = (2 * Math.PI) / 3;
        return (float) (Math.pow(2, -10 * x) * Math.sin((x * 10 - 0.75) * c4) + 1);
    }

    static float easeOutBounce(float x) {
        float n1 = 7.5625f, d1 = 2.75f;
        if (x < 1 / d1) return n1 * x * x;
        if (x < 2 / d1) { x -= 1.5f / d1; return n1 * x * x + 0.75f; }
        if (x < 2.5f / d1) { x -= 2.25f / d1; return n1 * x * x + 0.9375f; }
        x -= 2.625f / d1;
        return n1 * x * x + 0.984375f;
    }
}
