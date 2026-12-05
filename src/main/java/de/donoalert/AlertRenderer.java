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
    private static final int SMALL_COLOR = 0xFF55FF77;
    private static final int MEDIUM_COLOR = 0xFFFFD23F;
    private static final int BIG_COLOR = 0xFFFF8C1A;
    private static final int MEGA_COLOR = 0xFFE040FF;

    private final List<Toast> toasts = new ArrayList<>();
    private final ArrayDeque<Donation> bigQueue = new ArrayDeque<>();
    private Big currentBig;
    private final Random random = new Random();
    public double sessionTotal = 0;

    private static final class Toast {
        final Donation d;
        final long start;
        final long duration;
        float smoothY = -1;
        Toast(Donation d, long start, long duration) { this.d = d; this.start = start; this.duration = duration; }
    }

    private static final class Particle {
        float vx, vy, size, phase, speed, x0;
        int color;
        boolean coin;
    }

    private static final class Big {
        final Donation d;
        final long start;
        final long duration;
        final Particle[] burst;
        final Particle[] rain;
        Big(Donation d, long start, long duration, Particle[] burst, Particle[] rain) {
            this.d = d; this.start = start; this.duration = duration; this.burst = burst; this.rain = rain;
        }
    }

    public void add(Donation d) {
        DonoConfig cfg = DonoAlertClient.config;
        long now = System.currentTimeMillis();
        sessionTotal += d.amount();
        long dur = (long) (cfg.toastSeconds * 1000) + switch (d.tier()) {
            case SMALL -> 0; case MEDIUM -> 1500; case BIG -> 3000; case MEGA -> 5000;
        };
        toasts.add(new Toast(d, now, dur));
        while (toasts.size() > Math.max(1, cfg.maxToasts)) toasts.remove(0);
        if (d.tier() == Donation.Tier.BIG || d.tier() == Donation.Tier.MEGA) bigQueue.add(d);
    }

    public void clear() {
        toasts.clear();
        bigQueue.clear();
        currentBig = null;
    }

    // ------------------------------------------------------------------ render

    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (currentBig != null && now - currentBig.start > currentBig.duration) currentBig = null;
        if (currentBig == null && !bigQueue.isEmpty()) startBig(bigQueue.poll(), now);
        if (currentBig != null) renderBig(g, mc.font, now);
        renderToasts(g, mc, now);
    }

    private void startBig(Donation d, long now) {
        boolean mega = d.tier() == Donation.Tier.MEGA;
        int n = mega ? 160 : 70;
        Particle[] burst = new Particle[n];
        for (int i = 0; i < n; i++) {
            Particle p = new Particle();
            double ang = random.nextDouble() * Math.PI * 2;
            double sp = 80 + random.nextDouble() * (mega ? 320 : 220);
            p.vx = (float) (Math.cos(ang) * sp);
            p.vy = (float) (Math.sin(ang) * sp) - 120;
            p.size = 2 + random.nextInt(3);
            p.coin = random.nextFloat() < 0.45f;
            p.color = mega ? hsv(random.nextFloat(), 0.85f, 1f) : (random.nextBoolean() ? 0xFFFFD700 : 0xFFFFF4A0);
            p.phase = random.nextFloat() * 6.28f;
            burst[i] = p;
        }
        Particle[] rain = new Particle[mega ? 140 : 0];
        for (int i = 0; i < rain.length; i++) {
            Particle p = new Particle();
            p.x0 = random.nextFloat();
            p.speed = 60 + random.nextFloat() * 120;
            p.phase = random.nextFloat() * 1000;
            p.size = 2 + random.nextInt(3);
            p.color = hsv(random.nextFloat(), 0.8f, 1f);
            p.coin = random.nextFloat() < 0.25f;
            rain[i] = p;
        }
        currentBig = new Big(d, now, mega ? 7000 : 4500, burst, rain);
        DonoAlertClient.onBigStart(d);
    }

    private void renderBig(GuiGraphics g, Font font, long now) {
        Big b = currentBig;
        boolean mega = b.d.tier() == Donation.Tier.MEGA;
        int sw = g.guiWidth(), sh = g.guiHeight();
        float t = (now - b.start) / 1000f;
        float total = b.duration / 1000f;
        float fade = clamp((total - t) / 0.8f) * clamp(t / 0.08f);
        float cx = sw / 2f, cy = sh * 0.36f;

        // Weisser Flash
        if (t < 0.4f) {
            float a = (1 - t / 0.4f) * (mega ? 0.8f : 0.5f);
            g.fill(0, 0, sw, sh, argb(a, 0xFFFFFF));
        }

        // Pulsierender Rand (Vignette)
        int edgeRgb = mega ? hsv((t * 0.4f) % 1f, 0.9f, 1f) : 0xFFB000;
        float pulse = (0.35f + 0.25f * (float) Math.sin(t * 9)) * fade;
        int edge = argb(pulse, edgeRgb);
        int none = argb(0, edgeRgb);
        g.fillGradient(0, 0, sw, sh / 4, edge, none);
        g.fillGradient(0, sh - sh / 4, sw, sh, none, edge);

        // Konfetti-Regen (nur MEGA)
        for (Particle p : b.rain) {
            float y = ((t * p.speed + p.phase) % (sh + 20)) - 10;
            float x = p.x0 * sw + (float) Math.sin(t * 3 + p.phase) * 12;
            drawParticle(g, font, p, x, y, fade);
        }

        // Explosion aus der Mitte
        float grav = 260;
        for (Particle p : b.burst) {
            float x = cx + p.vx * t;
            float y = cy + p.vy * t + 0.5f * grav * t * t;
            if (y > sh + 10) continue;
            drawParticle(g, font, p, x, y, fade * clamp(1.6f - t / total));
        }

        // Texte
        float pop = t < 0.7f ? easeOutElastic(t / 0.7f) : 1f;
        float shakeAmt = Math.max(0, 1 - t / 1.2f) * (mega ? 7 : 4);
        float sx = (random.nextFloat() - 0.5f) * 2 * shakeAmt;
        float sy = (random.nextFloat() - 0.5f) * 2 * shakeAmt;

        String header = mega ? "MEGA SPENDE!!!" : "GROSSE SPENDE!";
        float hs = 2.2f * pop;
        int headerColor = mega ? hsv((t * 1.5f) % 1f, 0.7f, 1f) : ((int) (t * 8) % 2 == 0 ? 0xFFFFFF : 0xFFE27A);
        drawCentered(g, font, header, cx + sx * 0.5f, cy - 34 * Math.max(pop, 0.01f) - (mega ? 14 : 6), hs, argb(fade, headerColor), false, t);

        float countUp = easeOutCubic(clamp(t / 1.6f));
        String amountText = "+" + DonationParser.format(b.d.amount() * countUp, DonoAlertClient.config);
        float base = mega ? 5.0f : 3.6f;
        float scale = base * pop * (1 + 0.05f * (float) Math.sin(t * 11));
        scale = Math.min(scale, sw * 0.92f / Math.max(1, font.width(amountText)));
        drawCentered(g, font, amountText, cx + sx, cy + sy, scale, argb(fade, mega ? 0xFFFFFF : 0xFFD700), mega, t);

        String from = "von " + b.d.player();
        drawCentered(g, font, from, cx, cy + 10 * scale / 2 + 14, 1.8f * Math.min(1, pop), argb(fade, 0xFFFFFF), false, t);
    }

    private void drawParticle(GuiGraphics g, Font font, Particle p, float x, float y, float alpha) {
        if (alpha <= 0.02f) return;
        if (p.coin) {
            g.drawString(font, "$", (int) x, (int) y, argb(alpha, 0xFFD700), true);
        } else {
            int s = (int) p.size;
            g.fill((int) x, (int) y, (int) x + s, (int) y + s, argb(alpha, p.color & 0xFFFFFF));
        }
    }

    private void drawCentered(GuiGraphics g, Font font, String text, float x, float y, float scale, int color, boolean rainbow, float t) {
        if (((color >>> 24) & 0xFF) < 5 || scale <= 0.01f) return;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        int w = font.width(text);
        if (rainbow) {
            int alpha = color & 0xFF000000;
            int cx = -w / 2;
            for (int i = 0; i < text.length(); i++) {
                String ch = String.valueOf(text.charAt(i));
                int c = hsv((t * 0.8f + i * 0.07f) % 1f, 0.75f, 1f) & 0xFFFFFF;
                g.drawString(font, ch, cx, -4, alpha | c, true);
                cx += font.width(ch);
            }
        } else {
            g.drawString(font, text, -w / 2, -4, color, true);
        }
        pose.popMatrix();
    }

    // ------------------------------------------------------------------ toasts

    private void renderToasts(GuiGraphics g, Minecraft mc, long now) {
        DonoConfig cfg = DonoAlertClient.config;
        Font font = mc.font;
        int sw = g.guiWidth();
        float targetY = 6;
        Iterator<Toast> it = toasts.iterator();
        while (it.hasNext()) {
            Toast toast = it.next();
            long el = now - toast.start;
            if (el > toast.duration) { it.remove(); continue; }
            Donation d = toast.d;
            int color = tierColor(d.tier(), el);
            boolean fancy = d.tier() != Donation.Tier.SMALL;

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
            int x = (int) (sw - w - 6 + off);
            int y = (int) toast.smoothY;

            // Glow fuer groessere Spenden
            if (fancy) {
                float gp = 0.35f + 0.3f * (float) Math.sin(el / 120.0);
                int glow = argb(gp, color & 0xFFFFFF);
                g.fill(x - 2, y - 2, x + w + 2, y, glow);
                g.fill(x - 2, y + h, x + w + 2, y + h + 2, glow);
                g.fill(x - 2, y, x, y + h, glow);
                g.fill(x + w, y, x + w + 2, y + h, glow);
            }
            g.fill(x, y, x + w, y + h, 0xE0101018);
            // Aufblitzen beim Erscheinen
            if (el < 250) g.fill(x, y, x + w, y + h, argb((1 - el / 250f) * 0.6f, 0xFFFFFF));
            g.fill(x, y, x + 2, y + h, color);

            PlayerInfo info = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(name) : null;
            if (info != null) {
                PlayerFaceRenderer.draw(g, info.getSkin(), x + 6, y + 4, 24);
            } else {
                g.fill(x + 6, y + 4, x + 30, y + 28, 0xFF2A2A35);
                g.drawString(font, "$", x + 15, y + 12, 0xFFFFD700, true);
            }

            g.drawString(font, name, x + 36, y + 6, 0xFFFFFFFF, true);
            if (d.tier() == Donation.Tier.MEGA) {
                int cx = x + 36;
                for (int i = 0; i < amountStr.length(); i++) {
                    String ch = String.valueOf(amountStr.charAt(i));
                    g.drawString(font, ch, cx, y + 18, hsv((el / 900f + i * 0.08f) % 1f, 0.75f, 1f), true);
                    cx += font.width(ch);
                }
            } else {
                g.drawString(font, amountStr, x + 36, y + 18, color, true);
            }

            // Fortschrittsbalken
            float rem = 1 - el / (float) toast.duration;
            g.fill(x, y + h - 1, x + (int) (w * rem), y + h, color);

            targetY += h + 5;
        }

        if (cfg.showSessionTotal && !toasts.isEmpty()) {
            String s = "Session: " + DonationParser.format(sessionTotal, cfg);
            g.drawString(font, s, sw - font.width(s) - 8, (int) targetY + 1, 0xFFAAAAAA, true);
        }
    }

    private static int tierColor(Donation.Tier tier, long el) {
        return switch (tier) {
            case SMALL -> SMALL_COLOR;
            case MEDIUM -> MEDIUM_COLOR;
            case BIG -> BIG_COLOR;
            case MEGA -> hsv((el / 1500f) % 1f, 0.8f, 1f);
        };
    }

    // ------------------------------------------------------------------ helpers

    static int hsv(float h, float s, float v) {
        return 0xFF000000 | (Mth.hsvToRgb(h, s, v) & 0xFFFFFF);
    }

    static int argb(float alpha, int rgb) {
        int a = (int) (clamp(alpha) * 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    static float clamp(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    static float easeOutCubic(float x) { return 1 - (float) Math.pow(1 - x, 3); }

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
}
