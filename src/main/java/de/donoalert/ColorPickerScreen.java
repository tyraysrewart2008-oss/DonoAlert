package de.donoalert;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;
import java.util.function.Consumer;

/** Farbwaehler: Feld (Saettigung/Helligkeit) + Farbton-Leiste + Palette. */
public class ColorPickerScreen extends Screen {
    private static final int SQ = 120, BAR_W = 14, PANEL_W = 316, PANEL_H = 206;
    private static final String[] PALETTE = {
            "#FF3B3B", "#FF8C1A", "#FFD23F", "#55FF77", "#3DFFE0", "#40C8FF",
            "#4A6BFF", "#B46CFF", "#FF5FD2", "#FFFFFF", "#FFD700", "#C0C0C0"
    };

    private final Screen parent;
    private final String original;
    private final Consumer<String> onDone;
    private float hue, sat, val;
    private boolean rainbow;
    private int drag = 0; // 0 nichts, 1 Feld, 2 Farbton
    private EditBox hexBox;
    private Button rainbowButton;
    private boolean updatingHex = false;

    public ColorPickerScreen(Screen parent, String current, Consumer<String> onDone) {
        super(Component.literal("Farbe wählen"));
        this.parent = parent;
        this.original = current;
        this.onDone = onDone;
        this.rainbow = DonoConfig.RAINBOW.equalsIgnoreCase(current.trim());
        Integer rgb = DonoConfig.tryParseHex(current);
        setFromRgb(rgb == null ? 0x55FF77 : rgb);
    }

    private int px() { return width / 2 - PANEL_W / 2; }
    private int py() { return height / 2 - PANEL_H / 2; }
    private int sqX() { return px() + 12; }
    private int sqY() { return py() + 30; }
    private int barX() { return sqX() + SQ + 8; }
    private int rightX() { return barX() + BAR_W + 12; }

    @Override
    protected void init() {
        hexBox = new EditBox(font, rightX(), sqY() + 52, 80, 18, Component.literal("Hex"));
        hexBox.setMaxLength(7);
        hexBox.setValue(hex());
        hexBox.setResponder(v -> {
            if (updatingHex) return;
            Integer rgb = DonoConfig.tryParseHex(v);
            if (rgb != null) { setFromRgb(rgb); rainbow = false; updateRainbowButton(); hexBox.setTextColor(0xFFE0E0E0); }
            else hexBox.setTextColor(0xFFFF5555);
        });
        addRenderableWidget(hexBox);

        rainbowButton = Button.builder(Component.empty(), b -> { rainbow = !rainbow; updateRainbowButton(); })
                .bounds(rightX(), sqY() + 74, 132, 20).build();
        updateRainbowButton();
        addRenderableWidget(rainbowButton);

        int by = py() + PANEL_H - 28;
        addRenderableWidget(Button.builder(Component.literal("✔ Übernehmen"), b -> {
            onDone.accept(result());
            minecraft.setScreen(parent);
        }).bounds(px() + PANEL_W / 2 - 104, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Abbrechen"), b -> minecraft.setScreen(parent))
                .bounds(px() + PANEL_W / 2 + 4, by, 100, 20).build());
    }

    private void updateRainbowButton() {
        if (rainbowButton != null) rainbowButton.setMessage(Component.literal("Regenbogen: " + (rainbow ? "AN" : "AUS")));
    }

    private String result() { return rainbow ? DonoConfig.RAINBOW : hex(); }

    private int rgb() { return Mth.hsvToRgb(hue, sat, val) & 0xFFFFFF; }

    private String hex() { return String.format(Locale.ROOT, "#%06X", rgb()); }

    private void setFromRgb(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h = 0;
        if (d > 0) {
            if (max == r) h = ((g - b) / d) % 6;
            else if (max == g) h = (b - r) / d + 2;
            else h = (r - g) / d + 4;
            h /= 6;
            if (h < 0) h += 1;
        }
        hue = h;
        sat = max == 0 ? 0 : d / max;
        val = max;
    }

    private void pickedChanged() {
        rainbow = false;
        updateRainbowButton();
        updatingHex = true;
        hexBox.setValue(hex());
        hexBox.setTextColor(0xFFE0E0E0);
        updatingHex = false;
    }

    // ------------------------------------------------------------------ Maus

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        double mx = e.x(), my = e.y();
        if (in(mx, my, sqX(), sqY(), SQ, SQ)) { drag = 1; pick(mx, my); return true; }
        if (in(mx, my, barX(), sqY(), BAR_W, SQ)) { drag = 2; pick(mx, my); return true; }
        for (int i = 0; i < PALETTE.length; i++) {
            int x = rightX() + (i % 6) * 22, y = sqY() + 100 + (i / 6) * 22;
            if (in(mx, my, x, y, 18, 18)) {
                Integer rgb = DonoConfig.tryParseHex(PALETTE[i]);
                if (rgb != null) { setFromRgb(rgb); pickedChanged(); }
                return true;
            }
        }
        return super.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (drag != 0) { pick(e.x(), e.y()); return true; }
        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        drag = 0;
        return super.mouseReleased(e);
    }

    private void pick(double mx, double my) {
        if (drag == 1) {
            sat = Mth.clamp((float) (mx - sqX()) / (SQ - 1), 0, 1);
            val = 1 - Mth.clamp((float) (my - sqY()) / (SQ - 1), 0, 1);
        } else if (drag == 2) {
            hue = Mth.clamp((float) (my - sqY()) / SQ, 0, 0.999f);
        }
        pickedChanged();
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ------------------------------------------------------------------ Zeichnen

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (parent != null) parent.renderBackground(g, mouseX, mouseY, delta);
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        int px = px(), py = py();
        // Panel
        g.fill(px - 2, py - 2, px + PANEL_W + 2, py + PANEL_H + 2, 0xFFE8B04A);
        g.fillGradient(px, py, px + PANEL_W, py + PANEL_H, 0xFF3A2414, 0xFF22150C);
        g.drawString(font, "Farbe wählen", px + 12, py + 11, 0xFFFFD98A, true);

        // Saettigung/Helligkeits-Feld: oben links weiss, rechts volle Farbe, unten schwarz
        int sx = sqX(), sy = sqY();
        g.fill(sx - 1, sy - 1, sx + SQ + 1, sy + SQ + 1, 0xFF000000);
        for (int i = 0; i < SQ; i++) {
            int top = 0xFF000000 | (Mth.hsvToRgb(hue, i / (float) (SQ - 1), 1f) & 0xFFFFFF);
            g.fillGradient(sx + i, sy, sx + i + 1, sy + SQ, top, 0xFF000000);
        }
        int cxp = sx + Math.round(sat * (SQ - 1)), cyp = sy + Math.round((1 - val) * (SQ - 1));
        outline(g, cxp - 3, cyp - 3, 7, 7, 0xFF000000);
        outline(g, cxp - 2, cyp - 2, 5, 5, 0xFFFFFFFF);

        // Farbton-Leiste
        int bx = barX();
        g.fill(bx - 1, sy - 1, bx + BAR_W + 1, sy + SQ + 1, 0xFF000000);
        for (int j = 0; j < SQ; j++) {
            g.fill(bx, sy + j, bx + BAR_W, sy + j + 1, 0xFF000000 | (Mth.hsvToRgb(j / (float) SQ, 1f, 1f) & 0xFFFFFF));
        }
        int hy = sy + Math.round(hue * SQ);
        g.fill(bx - 3, hy - 1, bx + BAR_W + 3, hy + 2, 0xFF000000);
        g.fill(bx - 2, hy, bx + BAR_W + 2, hy + 1, 0xFFFFFFFF);

        // Vorschau: alt / neu
        int rx = rightX();
        float time = System.currentTimeMillis() / 1000f;
        g.drawString(font, "Vorher", rx, sy, 0xFFBBA888, false);
        g.drawString(font, "Neu", rx + 66, sy, 0xFFBBA888, false);
        g.fill(rx - 1, sy + 11, rx + 133, sy + 43, 0xFF000000);
        g.fill(rx, sy + 12, rx + 66, sy + 42, DonoConfig.parseColor(original, time));
        g.fill(rx + 66, sy + 12, rx + 132, sy + 42, rainbow ? DonoConfig.parseColor(DonoConfig.RAINBOW, time) : 0xFF000000 | rgb());
        g.drawString(font, "Hex", rx + 86, sy + 57, 0xFFBBA888, false);

        // Palette
        g.drawString(font, "Palette", rx, sy + 90, 0xFFBBA888, false);
        for (int i = 0; i < PALETTE.length; i++) {
            int x = rx + (i % 6) * 22, y = sy + 100 + (i / 6) * 22;
            boolean hover = in(mouseX, mouseY, x, y, 18, 18);
            g.fill(x - 1, y - 1, x + 19, y + 19, hover ? 0xFFFFFFFF : 0xFF000000);
            g.fill(x, y, x + 18, y + 18, DonoConfig.parseColor(PALETTE[i], time));
        }

        super.render(g, mouseX, mouseY, delta);
    }

    private static void outline(GuiGraphics g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y, x + 1, y + h, c);
        g.fill(x + w - 1, y, x + w, y + h, c);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
