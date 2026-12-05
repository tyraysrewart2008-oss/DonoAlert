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
    private static final float TAU = (float) (Math.PI * 2);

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

    /** Partikel mit fester Flugbahn: Position wird direkt aus der Zeit berechnet. */
    private static final class P {
        float ox, oy;      // Startpunkt (Anteil der Bildschirmbreite/-hoehe)
        float vx, vy;      // Pixel pro Sekunde
        float t0, life;    // Startzeit und Lebensdauer in Sekunden
        float grav = 260;
        float size;
        int color;
        boolean coin;
    }

    /** Konfetti/Muenzen, die endlos von oben fallen. */
    private static final class Rain {
        float x0, speed, phase, size;
        int color;
        boolean coin;
    }

    private static final class Big {
        final Donation d;
        final long start;
        final long duration;
        final List<P> parts = new ArrayList<>();
        final List<Rain> rain = new ArrayList<>();
        Big(Donation d, long start, long duration) { this.d = d; this.start = start; this.duration = duration; }
    }

    private interface CharStyle {
        /** @return ARGB-Farbe, Alpha < 5 = Zeichen nicht zeichnen */
        int color(int index);
        float dy(int index);
    }

    public void add(Donation d) {
        DonoConfig cfg = DonoAlertClient.config;
        long now = System.currentTimeMillis();
        sessionTotal += d.amount();
        long dur = (long) (cfg.toastSeconds * 1000) + d.tier().ordinal() * 1500L;
        toasts.add(new Toast(d, now, dur));
        while (toasts.size() > Math.max(1, cfg.maxToasts)) toasts.remove(0);
        if (d.tier().hasBigAnimation()) bigQueue.add(d);
    }

    public void clear() {
        toasts.clear();
        bigQueue.clear();
        currentBig = null;
    }

    // =====================================================================================
    // Haupt-Render
    // =====================================================================================

    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (currentBig != null && now - currentBig.start > currentBig.duration) currentBig = null;
        if (currentBig == null && !bigQueue.isEmpty()) startBig(bigQueue.poll(), now);
        if (currentBig != null) {
            switch (currentBig.d.tier()) {
                case ULTRA -> renderUltra(g, mc.font, now);
                case LEGENDARY -> renderLegendary(g, mc.font, now);
                default -> renderClassic(g, mc.font, now);
            }
        }
        renderToasts(g, mc, now);
    }

    // =====================================================================================
    // Aufbau der Partikel je Stufe
    // =====================================================================================

    private void startBig(Donation d, long now) {
        DonoConfig cfg = DonoAlertClient.config;
        Donation.Tier tier = d.tier();
        boolean rainbow = cfg.isRainbow(tier);
        int base = cfg.color(tier, 0) & 0xFFFFFF;
        long duration = switch (tier) {
            case BIG -> 4500; case MEGA -> 7000; case ULTRA -> 9000; default -> 12500;
        };
        Big b = new Big(d, now, duration);
        switch (tier) {
            case BIG -> burst(b, 0.5f, 0.36f, 0f, 70, 80, 300, rainbow, base, 0.45f, 3f);
            case MEGA -> {
                burst(b, 0.5f, 0.36f, 0f, 160, 80, 400, rainbow, base, 0.35f, 3.5f);
                rain(b, 140, true, base, 0.25f);
            }
            case ULTRA -> {
                burst(b, 0.5f, 0.36f, 0.6f, 130, 100, 450, rainbow, base, 0.5f, 3.5f);
                fountain(b, 0.12f, 0.6f, 4.8f, 110, rainbow, base);
                fountain(b, 0.88f, 0.6f, 4.8f, 110, rainbow, base);
                rain(b, 70, false, 0xFFD700, 0.9f);
            }
            default -> {
                burst(b, 0.5f, 0.36f, 1.2f, 260, 120, 600, true, base, 0.3f, 4f);
                for (int i = 0; i < 16; i++) {
                    float fx = 0.1f + random.nextFloat() * 0.8f;
                    float fy = 0.12f + random.nextFloat() * 0.5f;
                    int hue = hsv(random.nextFloat(), 0.8f, 1f) & 0xFFFFFF;
                    burst(b, fx, fy, 1.7f + i * 0.6f, 40, 60, 220, false, hue, 0.1f, 1.8f);
                }
                fountain(b, 0.08f, 1.3f, 8f, 130, true, base);
                fountain(b, 0.92f, 1.3f, 8f, 130, true, base);
                rain(b, 180, true, base, 0.3f);
            }
        }
        currentBig = b;
        DonoAlertClient.onBigStart(d);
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

    private void fountain(Big b, float fx, float from, float to, int n, boolean rainbow, int rgb) {
        for (int i = 0; i < n; i++) {
            P p = new P();
            p.ox = fx; p.oy = 1.03f;
            p.t0 = from + random.nextFloat() * (to - from);
            p.vx = (random.nextFloat() - 0.5f) * 160 + (fx < 0.5f ? 60 : -60);
            p.vy = -(300 + random.nextFloat() * 250);
            p.grav = 380;
            p.life = 2.4f;
            p.size = 2 + random.nextInt(3);
            p.coin = random.nextFloat() < 0.55f;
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

    private int particleColor(boolean rainbow, int rgb) {
        if (rainbow) return hsv(random.nextFloat(), 0.85f, 1f);
        float mix = random.nextFloat() * 0.5f;
        return 0xFF000000 | lerpRgb(rgb, 0xFFFFFF, mix);
    }

    // =====================================================================================
    // Stufe GROSS + MEGA
    // =====================================================================================

    private void renderClassic(GuiGraphics g, Font font, long now) {
        Big b = currentBig;
        DonoConfig cfg = DonoAlertClient.config;
        Donation.Tier tier = b.d.tier();
        boolean mega = tier == Donation.Tier.MEGA;
        boolean rainbow = cfg.isRainbow(tier);
        float S = cfg.animationScale;
        int sw = g.guiWidth(), sh = g.guiHeight();
        float t = (now - b.start) / 1000f, total = b.duration / 1000f;
        float fade = fade(t, total);
        float cx = sw / 2f, cy = sh * 0.36f;
        int main = cfg.color(tier, t) & 0xFFFFFF;

        if (cfg.screenFlash && t < 0.4f) g.fill(0, 0, sw, sh, argb((1 - t / 0.4f) * (mega ? 0.8f : 0.5f), 0xFFFFFF));

        float pulse = (0.35f + 0.25f * (float) Math.sin(t * 9)) * fade;
        vignette(g, sw, sh, argb(pulse, main));

        drawRain(g, font, b, t, sw, sh, fade);
        drawParticles(g, font, b, t, sw, sh, fade);

        float pop = t < 0.7f ? easeOutElastic(t / 0.7f) : 1f;
        float shake = Math.max(0, 1 - t / 1.2f) * (mega ? 7 : 4);
        float sx = (random.nextFloat() - 0.5f) * 2 * shake, sy = (random.nextFloat() - 0.5f) * 2 * shake;

        String header = cfg.tier(tier).title;
        int headerColor = rainbow ? hsv((t * 1.5f) % 1f, 0.7f, 1f) : ((int) (t * 8) % 2 == 0 ? 0xFFFFFF : lerpRgb(main, 0xFFFFFF, 0.5f));
        drawCentered(g, font, header, cx + sx * 0.5f, cy - (34 + (mega ? 14 : 6)) * S * Math.max(pop, 0.01f), 2.2f * S * pop, argb(fade, headerColor), false, t, false);

        String amountText = "+" + DonationParser.format(b.d.amount() * easeOutCubic(clamp(t / 1.6f)), cfg);
        float scale = (mega ? 5.0f : 3.6f) * S * pop * (1 + 0.05f * (float) Math.sin(t * 11));
        scale = Math.min(scale, sw * 0.92f / Math.max(1, font.width(amountText)));
        drawCentered(g, font, amountText, cx + sx, cy + sy, scale, argb(fade, main), rainbow, t, true);

        drawCentered(g, font, "von " + b.d.player(), cx, cy + 5 * scale + 14 * S, 1.8f * S * Math.min(1, pop), argb(fade, 0xFFFFFF), false, t, false);
    }

    // =====================================================================================
    // Stufe ULTRA (ab 5 Mio): Gewitter, goldene Strahlen, Schockwellen, Muenzfontaenen
    // =====================================================================================

    private void renderUltra(GuiGraphics g, Font font, long now) {
        Big b = currentBig;
        DonoConfig cfg = DonoAlertClient.config;
        Donation.Tier tier = b.d.tier();
        boolean rainbow = cfg.isRainbow(tier);
        float S = cfg.animationScale;
        int sw = g.guiWidth(), sh = g.guiHeight();
        float t = (now - b.start) / 1000f, total = b.duration / 1000f;
        float fade = fade(t, total);
        float cx = sw / 2f, cy = sh * 0.38f;
        int main = cfg.color(tier, t) & 0xFFFFFF;
        float boom = 0.6f;

        // Abdunkeln
        g.fill(0, 0, sw, sh, argb(clamp(t / 0.5f) * 0.55f * fade, 0x000000));

        // Blitze vor der Explosion, dann grosser Flash
        if (cfg.screenFlash) {
            for (float ft : new float[]{0.05f, 0.22f, 0.4f}) {
                if (t >= ft && t < ft + 0.07f) g.fill(0, 0, sw, sh, argb(0.55f, 0xEEF4FF));
            }
            if (t >= boom && t < boom + 0.5f) g.fill(0, 0, sw, sh, argb((1 - (t - boom) / 0.5f) * 0.85f, 0xFFFFFF));
        }

        if (t > boom) {
            float e = t - boom;
            float rayA = clamp(e / 0.5f) * fade * (0.22f + 0.08f * (float) Math.sin(t * 4));
            rays(g, cx, cy, 18, Math.max(sw, sh), 9 * S, e * 0.35f, i -> rainbow ? hsv(i / 18f, 0.7f, 1f) & 0xFFFFFF : main, rayA);
            rays(g, cx, cy, 9, Math.max(sw, sh) * 0.6f, 4 * S, -e * 0.6f, i -> 0xFFFFFF, rayA * 0.8f);
            for (float st : new float[]{0f, 0.3f, 0.6f}) {
                float le = e - st;
                if (le > 0 && le < 1.3f) ring(g, cx, cy, le * 520 * S, 4 * S, argb((1 - le / 1.3f) * fade, lerpRgb(main, 0xFFFFFF, 0.4f)));
            }
        }

        float pulse = (0.4f + 0.3f * (float) Math.sin(t * 7)) * fade;
        vignette(g, sw, sh, argb(pulse, main));

        drawRain(g, font, b, t, sw, sh, fade * clamp((t - boom) / 0.6f));
        drawParticles(g, font, b, t, sw, sh, fade);

        // Titel: Buchstaben fallen einzeln herein
        String title = cfg.tier(tier).title;
        float titleScale = 2.5f * S;
        drawChars(g, font, title, cx, cy - 46 * S, titleScale, new CharStyle() {
            public int color(int i) {
                float lt = t - (boom + i * 0.05f);
                if (lt < 0) return 0;
                int c = rainbow ? hsv((t * 0.8f + i * 0.06f) % 1f, 0.7f, 1f) : (((int) (t * 10) + i) % 6 == 0 ? 0xFFFFFF : lerpRgb(main, 0xFFFFFF, 0.25f));
                return argb(fade * clamp(lt / 0.15f), c & 0xFFFFFF);
            }
            public float dy(int i) {
                float lt = clamp((t - (boom + i * 0.05f)) / 0.55f);
                return -50 * (1 - easeOutBounce(lt));
            }
        }, true);

        // Betrag
        float at = t - 0.75f;
        if (at > 0) {
            float pop = at < 0.8f ? easeOutElastic(at / 0.8f) : 1f;
            float shake = Math.max(0, 1 - at / 1.5f) * 8;
            float sx = (random.nextFloat() - 0.5f) * 2 * shake, sy = (random.nextFloat() - 0.5f) * 2 * shake;
            String amountText = "+" + DonationParser.format(b.d.amount() * easeOutCubic(clamp(at / 2f)), cfg);
            float scale = 5.5f * S * pop * (1 + 0.04f * (float) Math.sin(t * 9));
            scale = Math.min(scale, sw * 0.92f / Math.max(1, font.width(amountText)));
            int col = rainbow ? main : (((int) (t * 6)) % 2 == 0 ? main : lerpRgb(main, 0xFFFFFF, 0.45f));
            drawCentered(g, font, amountText, cx + sx, cy + sy, scale, argb(fade, col), rainbow, t, true);
            drawCentered(g, font, "von " + b.d.player(), cx, cy + 5 * scale + 16 * S, 2f * S * Math.min(1, pop), argb(fade, 0xFFFFFF), false, t, true);
        }
    }

    // =====================================================================================
    // Stufe LEGENDAER (ab 10 Mio): Herzschlag-Aufbau, Explosion, Krone, Feuerwerk, alles
    // =====================================================================================

    private void renderLegendary(GuiGraphics g, Font font, long now) {
        Big b = currentBig;
        DonoConfig cfg = DonoAlertClient.config;
        Donation.Tier tier = b.d.tier();
        boolean rainbow = cfg.isRainbow(tier);
        float S = cfg.animationScale;
        int sw = g.guiWidth(), sh = g.guiHeight();
        float t = (now - b.start) / 1000f, total = b.duration / 1000f;
        float fade = fade(t, total);
        float cx = sw / 2f, cy = sh * 0.42f;
        int main = cfg.color(tier, t) & 0xFFFFFF;
        float boom = 1.2f;

        // Aufbau: Bildschirm wird schwarz, Energie sammelt sich in der Mitte
        float darkness = t < boom ? clamp(t / 0.6f) * 0.88f : 0.88f - clamp((t - boom) / 2.5f) * 0.3f;
        g.fill(0, 0, sw, sh, argb(darkness * fade, 0x000000));

        if (t < boom) {
            float beat = (float) Math.pow(Math.abs(Math.sin(t * Math.PI * 2.2)), 8);
            for (int k = 0; k < 3; k++) {
                float ph = ((t * 1.8f) + k / 3f) % 1f;
                ring(g, cx, cy, (1 - ph) * 220 * S, 3 * S, argb(ph * 0.8f, k == 1 ? 0xFFFFFF : main));
            }
            rays(g, cx, cy, 12, 40 * S + beat * 30 * S, 3 * S, t * 3, i -> 0xFFFFFF, 0.5f + beat * 0.5f);
            float core = (6 + beat * 10 + t * 10) * S;
            g.fill((int) (cx - core / 2), (int) (cy - core / 2), (int) (cx + core / 2), (int) (cy + core / 2), argb(0.9f, 0xFFFFFF));
            String dots = ".".repeat(1 + (int) (t * 3) % 3);
            drawCentered(g, font, dots, cx, cy + 50 * S, 3 * S, argb(0.8f, 0xFFFFFF), false, t, false);
        } else {
            float e = t - boom;
            if (cfg.screenFlash && e < 0.7f) g.fill(0, 0, sw, sh, argb((1 - e / 0.7f), 0xFFFFFF));

            float rayA = clamp(e / 0.4f) * fade;
            rays(g, cx, cy, 24, Math.max(sw, sh), 10 * S, e * 0.5f, i -> rainbow ? hsv((i / 24f + t * 0.2f) % 1f, 0.75f, 1f) & 0xFFFFFF : main, rayA * 0.28f);
            rays(g, cx, cy, 12, Math.max(sw, sh) * 0.7f, 5 * S, -e * 0.8f, i -> 0xFFFFFF, rayA * 0.22f);
            for (float st : new float[]{0f, 0.2f, 0.4f, 0.6f}) {
                float le = e - st;
                if (le > 0 && le < 1.6f) {
                    int rc = rainbow ? hsv((st * 1.7f) % 1f, 0.8f, 1f) & 0xFFFFFF : lerpRgb(main, 0xFFFFFF, st);
                    ring(g, cx, cy, le * 650 * S, 6 * S, argb((1 - le / 1.6f) * fade, rc));
                }
            }
            // Nachbeben: alle 2 Sekunden eine kleine Welle
            float after = (e - 2f) % 2f;
            if (e > 2f && after < 1f) ring(g, cx, cy, after * 400 * S, 3 * S, argb((1 - after) * 0.6f * fade, 0xFFFFFF));
        }

        float pulse = (0.45f + 0.35f * (float) Math.sin(t * 8)) * fade;
        vignette(g, sw, sh, argb(t < boom ? pulse * 0.4f : pulse, rainbow ? hsv((t * 0.5f) % 1f, 0.9f, 1f) & 0xFFFFFF : main));

        if (t < boom) return;
        float e = t - boom;

        drawRain(g, font, b, t, sw, sh, fade * clamp(e / 0.8f));
        drawParticles(g, font, b, t, sw, sh, fade);

        // Krone
        float crownPop = e < 0.6f ? easeOutBack(clamp(e / 0.6f)) : 1f;
        float bob = (float) Math.sin(t * 3) * 3 * S;
        drawCrown(g, cx, cy - 92 * S + bob, 4.2f * S * crownPop, fade);

        // Titel: Buchstaben fallen rein und wellen dann im Regenbogen
        String title = cfg.tier(tier).title;
        drawChars(g, font, title, cx, cy - 50 * S, 2.7f * S, new CharStyle() {
            public int color(int i) {
                float lt = e - 0.1f - i * 0.04f;
                if (lt < 0) return 0;
                int c = rainbow ? hsv((t * 0.9f + i * 0.07f) % 1f, 0.75f, 1f) : lerpRgb(main, 0xFFFFFF, 0.5f + 0.5f * (float) Math.sin(t * 6 + i));
                return argb(fade * clamp(lt / 0.15f), c & 0xFFFFFF);
            }
            public float dy(int i) {
                float lt = clamp((e - 0.1f - i * 0.04f) / 0.5f);
                return -60 * (1 - easeOutBounce(lt)) + (float) Math.sin(t * 5 + i * 0.5f) * 3 * lt;
            }
        }, true);

        // Riesiger Betrag
        float at = e - 0.25f;
        if (at > 0) {
            float pop = at < 0.9f ? easeOutElastic(at / 0.9f) : 1f;
            float shake = Math.max(0, 1 - at / 2f) * 10;
            float sx = (random.nextFloat() - 0.5f) * 2 * shake, sy = (random.nextFloat() - 0.5f) * 2 * shake;
            String amountText = "+" + DonationParser.format(b.d.amount() * easeOutCubic(clamp(at / 2.6f)), cfg);
            float scale = 6.2f * S * pop * (1 + 0.05f * (float) Math.sin(t * 10));
            scale = Math.min(scale, sw * 0.94f / Math.max(1, font.width(amountText)));
            drawCentered(g, font, amountText, cx + sx, cy + sy, scale, argb(fade, main), rainbow, t, true);

            float subY = cy + 5 * scale + 18 * S;
            drawCentered(g, font, "von " + b.d.player(), cx, subY, 2.2f * S * Math.min(1, pop), argb(fade, 0xFFFFFF), false, t, true);
            if (at > 1.2f && ((int) (t * 3)) % 2 == 0) {
                drawCentered(g, font, "★ ★ ★", cx, subY + 22 * S, 2f * S, argb(fade, 0xFFD700), false, t, true);
            }
        }
    }

    // =====================================================================================
    // Zeichen-Helfer
    // =====================================================================================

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

    private interface ColorFn { int rgb(int i); }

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
        if (((color >>> 24) & 0xFF) < 4 || r < 1) return;
        Matrix3x2fStack pose = g.pose();
        int seg = 72;
        int half = (int) Math.ceil(Math.PI * r / seg) + 1;
        int th = Math.max(1, (int) thick);
        for (int i = 0; i < seg; i++) {
            pose.pushMatrix();
            pose.translate(cx, cy);
            pose.rotate(i * TAU / seg);
            g.fill((int) r, -half, (int) r + th, half, color);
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

    /** Zeichnet Text zentriert, jedes Zeichen mit eigener Farbe/Versatz. */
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

    // =====================================================================================
    // Benachrichtigungen oben rechts/links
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
            int color = cfg.color(d.tier(), ts);
            boolean rainbow = cfg.isRainbow(d.tier());
            int level = d.tier().ordinal();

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
