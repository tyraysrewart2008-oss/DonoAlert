package de.donoalert;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

public class DonoConfigScreen extends Screen {
    static final String MOD_TITLE = "SchokoBube's Payment Mod";
    static final String VERSION = "v1.2.0";

    // Schoko-Farben
    static final int GOLD = 0xFFE8B04A, GOLD_LIGHT = 0xFFFFE3A0, CREAM = 0xFFF5E6C8, MUTED = 0xFFB89A78;
    static final int BG_TOP = 0xFF1C110A, BG_BOTTOM = 0xFF2E1C10, CARD = 0xB0472C18, CARD_DARK = 0xB0301D0F;

    private static final String[] NEW_COLORS = {"#FF3B3B", "#40C8FF", "#FF5FD2", "#3DFFE0", "#B46CFF", "#FFD23F"};

    private static final int ROW_H = 24, LIST_TOP = 92;

    private final Screen parent;
    private int tab = 0;
    private int scroll = 0;
    private String status = "";
    private long statusUntil = 0;
    private final List<RowInfo> rows = new ArrayList<>();
    private int visibleRows = 0;

    private record RowInfo(DonoConfig.TierSettings tier, int y, Button colorButton) {}

    public DonoConfigScreen(Screen parent) {
        super(Component.literal(MOD_TITLE));
        this.parent = parent;
    }

    private DonoConfig cfg() { return DonoAlertClient.config; }

    private int x0() { return width / 2 - 196; }

    // =====================================================================================
    // Aufbau
    // =====================================================================================

    @Override
    protected void init() {
        rows.clear();
        int cx = width / 2;
        addRenderableWidget(Button.builder(Component.literal(tab == 0 ? "§6§l★ Stufen & Animationen" : "Stufen & Animationen"), b -> switchTab(0))
                .bounds(cx - 152, 44, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal(tab == 1 ? "§6§l★ Allgemein" : "Allgemein"), b -> switchTab(1))
                .bounds(cx + 2, 44, 150, 20).build());

        if (tab == 0) initTiers(); else initGeneral();

        int by = height - 26;
        addRenderableWidget(Button.builder(Component.literal("▶ Demo"), b -> {
            save();
            onClose();
            DonoAlertClient.playDemo();
        }).tooltip(Tooltip.create(Component.literal("Spielt alle Stufen nacheinander ab")))
                .bounds(cx - 154, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("↺ Standard"), b -> {
            if (tab == 0) { cfg().tiers = DonoConfig.defaultTiers(); scroll = 0; }
            else resetGeneral();
            save();
            rebuildWidgets();
            showStatus("Auf Standard zurückgesetzt");
        }).tooltip(Tooltip.create(Component.literal("Setzt diesen Tab auf die Standardwerte zurück")))
                .bounds(cx - 50, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§a✔ Fertig"), b -> onClose())
                .bounds(cx + 54, by, 100, 20).build());
    }

    private void switchTab(int t) {
        save();
        tab = t;
        rebuildWidgets();
    }

    // ------------------------------------------------------------------ Tab: Stufen

    private void initTiers() {
        List<DonoConfig.TierSettings> tiers = cfg().tiers;
        visibleRows = Math.max(1, (height - 34 - 26 - LIST_TOP) / ROW_H);
        scroll = Mth.clamp(scroll, 0, Math.max(0, tiers.size() - visibleRows));
        int x0 = x0();
        int y = LIST_TOP;

        for (int idx = scroll; idx < Math.min(tiers.size(), scroll + visibleRows); idx++) {
            DonoConfig.TierSettings ts = tiers.get(idx);

            EditBox th = new EditBox(font, x0 + 6, y + 3, 68, 16, Component.literal("Ab Betrag"));
            th.setMaxLength(20);
            th.setValue(plain(ts.threshold));
            th.setTooltip(Tooltip.create(Component.literal("Ab diesem Betrag kommt diese Stufe.\nAuch 5k, 1.5m oder 10mio möglich.")));
            th.setResponder(v -> {
                try { ts.threshold = DonationParser.parseAmount(v); th.setTextColor(0xFFE0E0E0); }
                catch (Exception e) { th.setTextColor(0xFFFF5555); }
            });
            addRenderableWidget(th);

            Button colorBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
                save();
                minecraft.setScreen(new ColorPickerScreen(this, ts.color, c -> { ts.color = c; save(); }));
            }).tooltip(Tooltip.create(Component.literal("Klicken, um die Farbe zu wählen")))
                    .bounds(x0 + 78, y + 2, 40, 18).build());

            EditBox title = new EditBox(font, x0 + 122, y + 3, 106, 16, Component.literal("Titel"));
            title.setMaxLength(40);
            title.setValue(ts.title);
            title.setHint(Component.literal("§8Titel..."));
            title.setTooltip(Tooltip.create(Component.literal("Großer Text bei der Animation (nur ab 'Explosion')")));
            title.setResponder(v -> ts.title = v);
            addRenderableWidget(title);

            addRenderableWidget(CycleButton.builder(AnimStyle::component, ts.style)
                    .withValues(AnimStyle.values())
                    .withTooltip(s -> Tooltip.create(Component.literal(describe(s))))
                    .displayOnlyValue()
                    .create(x0 + 232, y + 2, 94, 18, Component.literal("Animation"), (b, v) -> ts.style = v));

            addRenderableWidget(Button.builder(Component.literal("▶"), b -> {
                save();
                onClose();
                DonoAlertClient.trigger("TestSpieler", Math.max(1, ts.threshold));
            }).tooltip(Tooltip.create(Component.literal("Diese Stufe testen")))
                    .bounds(x0 + 330, y + 2, 28, 18).build());

            Button del = addRenderableWidget(Button.builder(Component.literal("§c✕"), b -> {
                if (cfg().tiers.size() > 1) {
                    cfg().tiers.remove(ts);
                    save();
                    rebuildWidgets();
                    showStatus("Stufe gelöscht");
                }
            }).tooltip(Tooltip.create(Component.literal("Stufe löschen")))
                    .bounds(x0 + 362, y + 2, 28, 18).build());
            del.active = tiers.size() > 1;

            rows.add(new RowInfo(ts, y, colorBtn));
            y += ROW_H;
        }

        int addY = LIST_TOP + visibleRows * ROW_H + 4;
        addRenderableWidget(Button.builder(Component.literal("§a+ Neue Stufe"), b -> addTier())
                .tooltip(Tooltip.create(Component.literal("Fügt eine eigene Stufe hinzu")))
                .bounds(width / 2 - 60, addY, 120, 20).build());
        if (tiers.size() > visibleRows) {
            addRenderableWidget(Button.builder(Component.literal("▲"), b -> { scroll--; rebuildWidgets(); })
                    .bounds(width / 2 + 66, addY, 20, 20).build()).active = scroll > 0;
            addRenderableWidget(Button.builder(Component.literal("▼"), b -> { scroll++; rebuildWidgets(); })
                    .bounds(width / 2 + 88, addY, 20, 20).build()).active = scroll < tiers.size() - visibleRows;
        }
    }

    private void addTier() {
        save();
        List<DonoConfig.TierSettings> tiers = cfg().tiers;
        double last = tiers.isEmpty() ? 500 : tiers.get(tiers.size() - 1).threshold;
        String color = NEW_COLORS[tiers.size() % NEW_COLORS.length];
        DonoConfig.TierSettings t = new DonoConfig.TierSettings(Math.max(1000, last * 2), color, "NEUE STUFE!", AnimStyle.PARTY);
        tiers.add(t);
        save();
        scroll = Math.max(0, tiers.indexOf(t) - visibleRows + 1);
        rebuildWidgets();
        showStatus("Neue Stufe hinzugefügt - stell Betrag, Farbe und Animation ein");
    }

    private static String describe(AnimStyle s) {
        return switch (s) {
            case NONE -> "Nur der Alert oben in der Ecke mit Sound.";
            case GLOW -> "Leuchtender, pulsierender Alert mit Level-up-Sound.";
            case BURST -> "Blitz, riesiger Betrag und eine Münz-Explosion.";
            case PARTY -> "Konfetti-Regen, Totem-Animation und Feuerwerk.";
            case JACKPOT -> "Ein Spielautomat fällt herunter, der Hebel wird gezogen, die Walzen drehen sich und stoppen einzeln. Dann JACKPOT mit Glühbirnen und Münzregen.";
            case LEGEND -> "Herzschlag im Dunkeln, der Bildschirm reißt, ein Lichtstrahl kommt vom Himmel und eine Krone schlägt ein. Dazu Explosion, Feuerwerk und kreisende Edelsteine.";
            case GALAXY -> "Hyperraum-Sprung, ein schwarzes Loch saugt alles ein, dann eine SUPERNOVA mit Glitch-Text und kreisenden Planeten.";
        };
    }

    // ------------------------------------------------------------------ Tab: Allgemein

    private void initGeneral() {
        DonoConfig c = cfg();
        int cx = width / 2;
        int lx = cx - 155, rx = cx + 5, w = 150;
        int y = 76;
        int step = 22;

        addRenderableWidget(CycleButton.onOffBuilder(c.sounds)
                .create(lx, y, w, 20, Component.literal("Sounds"), (b, v) -> c.sounds = v));
        addRenderableWidget(new Slider(rx, y, w, 20, c.volume, 0, 1,
                v -> "Lautstärke: " + Math.round(v * 100) + "%", v -> c.volume = (float) v));
        y += step;

        addRenderableWidget(new Slider(lx, y, w, 20, c.toastSeconds, 2, 15,
                v -> "Anzeigedauer: " + Math.round(v) + " s", v -> c.toastSeconds = Math.round(v)));
        addRenderableWidget(new Slider(rx, y, w, 20, c.animationScale, 0.5, 1.5,
                v -> "Animationsgröße: " + Math.round(v * 100) + "%", v -> c.animationScale = (float) v));
        y += step;

        addRenderableWidget(CycleButton.booleanBuilder(Component.literal("Links"), Component.literal("Rechts"), c.toastsLeft)
                .create(lx, y, w, 20, Component.literal("Position"), (b, v) -> c.toastsLeft = v));
        addRenderableWidget(new Slider(rx, y, w, 20, c.maxToasts, 1, 10,
                v -> "Max. Alerts: " + Math.round(v), v -> c.maxToasts = (int) Math.round(v)));
        y += step;

        addRenderableWidget(CycleButton.onOffBuilder(c.screenFlash)
                .create(lx, y, w, 20, Component.literal("Bildschirm-Blitz"), (b, v) -> c.screenFlash = v));
        addRenderableWidget(CycleButton.onOffBuilder(c.totemAnimation)
                .create(rx, y, w, 20, Component.literal("Totem-Animation"), (b, v) -> c.totemAnimation = v));
        y += step;

        addRenderableWidget(CycleButton.onOffBuilder(c.showSessionTotal)
                .create(lx, y, w, 20, Component.literal("Session-Summe"), (b, v) -> c.showSessionTotal = v));
        addRenderableWidget(CycleButton.onOffBuilder(c.debug)
                .create(rx, y, w, 20, Component.literal("Debug-Modus"), (b, v) -> c.debug = v));
        y += step;

        EditBox cur = new EditBox(font, lx + 80, y + 2, 70, 16, Component.literal("Währung"));
        cur.setMaxLength(6);
        cur.setValue(c.currency);
        cur.setResponder(v -> c.currency = v);
        addRenderableWidget(cur);
        addRenderableWidget(CycleButton.booleanBuilder(Component.literal("vor Betrag"), Component.literal("nach Betrag"), c.currencyBeforeAmount)
                .create(rx, y, w, 20, Component.literal("Währung"), (b, v) -> c.currencyBeforeAmount = v));
        y += step + 4;

        addRenderableWidget(Button.builder(Component.literal("Session-Summe auf 0"), b -> {
            DonoAlertClient.RENDERER.sessionTotal = 0;
            showStatus("Session-Summe ist jetzt 0");
        }).bounds(lx, y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Config neu laden"), b -> {
            DonoAlertClient.reloadConfig();
            rebuildWidgets();
            showStatus("Config-Datei neu geladen");
        }).bounds(rx, y, w, 20).build());
    }

    private void resetGeneral() {
        DonoConfig d = new DonoConfig();
        DonoConfig c = cfg();
        c.toastSeconds = d.toastSeconds; c.maxToasts = d.maxToasts; c.toastsLeft = d.toastsLeft;
        c.animationScale = d.animationScale; c.sounds = d.sounds; c.volume = d.volume;
        c.screenFlash = d.screenFlash; c.currency = d.currency; c.currencyBeforeAmount = d.currencyBeforeAmount;
        c.showSessionTotal = d.showSessionTotal; c.totemAnimation = d.totemAnimation; c.debug = d.debug;
    }

    // =====================================================================================
    // Zeichnen
    // =====================================================================================

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        float t = System.currentTimeMillis() / 1000f;
        g.fillGradient(0, 0, width, height, BG_TOP, BG_BOTTOM);
        // Schoko-Tafel-Muster
        int tile = 28;
        for (int x = 0; x < width; x += tile) {
            for (int y = 70; y < height; y += tile) {
                g.fill(x + 1, y + 1, x + tile - 1, y + tile - 1, 0x10FFFFFF);
                g.fill(x + 2, y + tile - 3, x + tile - 1, y + tile - 1, 0x18000000);
            }
        }
        // schwebende Muenzen
        for (int i = 0; i < 18; i++) {
            float speed = 8 + (i * 37 % 13);
            float y = height - ((t * speed + i * 71) % (height + 20));
            float x = (i * 97 % Math.max(1, width)) + (float) Math.sin(t + i) * 6;
            int a = 0x30 + (i * 13 % 0x30);
            g.drawString(font, "$", (int) x, (int) y, (a << 24) | 0xFFD700, false);
        }
        // Kopfbereich
        g.fillGradient(0, 0, width, 40, 0xFF120A05, 0xFF24160C);
        g.fill(0, 40, width, 41, GOLD);
        g.fill(0, 41, width, 42, 0x66000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        float t = System.currentTimeMillis() / 1000f;
        drawTitle(g, t);

        if (tab == 0) renderTierCards(g, t);
        else renderGeneralCard(g);

        super.render(g, mouseX, mouseY, delta);

        if (tab == 0) {
            // Farbfelder auf die Farb-Knoepfe
            for (RowInfo r : rows) {
                Button b = r.colorButton();
                int c = r.tier().color(t);
                g.fill(b.getX() + 4, b.getY() + 4, b.getX() + b.getWidth() - 4, b.getY() + b.getHeight() - 4, 0xFF000000);
                g.fill(b.getX() + 5, b.getY() + 5, b.getX() + b.getWidth() - 5, b.getY() + b.getHeight() - 5, c);
            }
        }

        if (System.currentTimeMillis() < statusUntil) {
            int w = font.width(status) + 16;
            g.fill(width / 2 - w / 2, height - 48, width / 2 + w / 2, height - 34, 0xD0203A18);
            g.drawCenteredString(font, status, width / 2, height - 45, 0xFF7CFF8E);
        }
    }

    private void drawTitle(GuiGraphics g, float t) {
        float scale = Math.min(2f, (width - 20) / (float) font.width(MOD_TITLE));
        int tw = font.width(MOD_TITLE);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(width / 2f, 7);
        pose.scale(scale, scale);
        int x = -tw / 2;
        for (int i = 0; i < MOD_TITLE.length(); i++) {
            String ch = String.valueOf(MOD_TITLE.charAt(i));
            float shine = (float) Math.max(0, Math.cos((t * 2.2f - i * 0.25f) % 6.283f));
            int col = 0xFF000000 | AlertRenderer.lerpRgb(GOLD & 0xFFFFFF, 0xFFFFFF, (float) Math.pow(shine, 6));
            float bob = (float) Math.sin(t * 3 + i * 0.4f) * 0.6f;
            g.drawString(font, ch, x + 1, (int) (bob + 1), 0xFF3A1E08, false);
            g.drawString(font, ch, x, (int) bob, col, false);
            x += font.width(ch);
        }
        pose.popMatrix();
        String sub = "Spenden-Alerts  •  " + VERSION + "  •  Menü-Taste: K";
        g.drawCenteredString(font, sub, width / 2, 28, MUTED);
    }

    private void renderTierCards(GuiGraphics g, float t) {
        int x0 = x0();
        int right = x0 + 392;
        // Spaltenkoepfe
        g.drawString(font, "ab Betrag", x0 + 6, LIST_TOP - 12, GOLD_LIGHT, true);
        g.drawString(font, "Farbe", x0 + 82, LIST_TOP - 12, GOLD_LIGHT, true);
        g.drawString(font, "Titel", x0 + 122, LIST_TOP - 12, GOLD_LIGHT, true);
        g.drawString(font, "Animation", x0 + 232, LIST_TOP - 12, GOLD_LIGHT, true);
        g.drawString(font, "Test", x0 + 331, LIST_TOP - 12, GOLD_LIGHT, true);

        int i = 0;
        for (RowInfo r : rows) {
            int y = r.y();
            int c = r.tier().color(t);
            g.fill(x0 - 2, y, right + 2, y + ROW_H - 2, i % 2 == 0 ? CARD : CARD_DARK);
            g.fill(x0 - 2, y, x0, y + ROW_H - 2, c);
            i++;
        }
        if (rows.isEmpty()) g.drawCenteredString(font, "Keine Stufen - klick auf + Neue Stufe", width / 2, LIST_TOP + 6, MUTED);
        int listBottom = LIST_TOP + visibleRows * ROW_H;
        int total = cfg().tiers.size();
        if (total > visibleRows) {
            g.drawString(font, (scroll + 1) + "-" + Math.min(total, scroll + visibleRows) + " von " + total,
                    width / 2 + 112, listBottom + 10, MUTED, false);
        }
    }

    private void renderGeneralCard(GuiGraphics g) {
        int cx = width / 2;
        g.fill(cx - 163, 70, cx + 163, 76 + 22 * 6 + 28, CARD_DARK);
        g.fill(cx - 163, 70, cx + 163, 71, GOLD);
        g.drawString(font, "Währung:", cx - 155, 76 + 22 * 5 + 6, CREAM, true);
    }

    private void showStatus(String s) {
        status = s;
        statusUntil = System.currentTimeMillis() + 2500;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (tab == 0 && cfg().tiers.size() > visibleRows && sy != 0) {
            int before = scroll;
            scroll = Mth.clamp(scroll - (int) Math.signum(sy), 0, cfg().tiers.size() - visibleRows);
            if (scroll != before) rebuildWidgets();
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    private void save() {
        cfg().validate();
        cfg().save();
    }

    @Override
    public void onClose() {
        save();
        if (minecraft != null) minecraft.setScreen(parent);
    }

    private static String plain(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) return String.valueOf((long) Math.rint(v));
        return String.valueOf(v);
    }

    // ------------------------------------------------------------------ Slider

    private static final class Slider extends AbstractSliderButton {
        private final double min, max;
        private final DoubleFunction<String> label;
        private final DoubleConsumer apply;

        Slider(int x, int y, int w, int h, double current, double min, double max,
               DoubleFunction<String> label, DoubleConsumer apply) {
            super(x, y, w, h, Component.empty(), (Math.max(min, Math.min(max, current)) - min) / (max - min));
            this.min = min; this.max = max; this.label = label; this.apply = apply;
            updateMessage();
        }

        private double real() { return min + value * (max - min); }

        @Override protected void updateMessage() { setMessage(Component.literal(label.apply(real()))); }

        @Override protected void applyValue() { apply.accept(real()); }
    }
}
