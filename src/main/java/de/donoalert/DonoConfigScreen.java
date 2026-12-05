package de.donoalert;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

public class DonoConfigScreen extends Screen {
    private static final String[] PRESETS = {
            "#55FF77", "#FFD23F", "#FF8C1A", "#FF4040", "#FF5FD2", "#E040FF", "#40C8FF", "#3DFFE0",
            "#FFFFFF", "#FFD700", DonoConfig.RAINBOW
    };

    private final Screen parent;
    private int tab = 0;
    private final List<EditBox> colorBoxes = new ArrayList<>();
    private final List<EditBox> thresholdBoxes = new ArrayList<>();
    private String status = "";
    private long statusUntil = 0;

    public DonoConfigScreen(Screen parent) {
        super(Component.literal("DonoAlert Einstellungen"));
        this.parent = parent;
    }

    private DonoConfig cfg() { return DonoAlertClient.config; }

    @Override
    protected void init() {
        colorBoxes.clear();
        thresholdBoxes.clear();
        int cx = width / 2;

        addRenderableWidget(Button.builder(Component.literal(tab == 0 ? "» Stufen & Farben «" : "Stufen & Farben"), b -> switchTab(0))
                .bounds(cx - 152, 22, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal(tab == 1 ? "» Allgemein «" : "Allgemein"), b -> switchTab(1))
                .bounds(cx + 2, 22, 150, 20).build());

        if (tab == 0) initTiers(); else initGeneral();

        int by = height - 28;
        addRenderableWidget(Button.builder(Component.literal("Demo abspielen"), b -> {
            applyAndSave();
            DonoAlertClient.playDemo();
            onClose();
        }).bounds(cx - 154, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Standard"), b -> {
            if (tab == 0) cfg().tiers = DonoConfig.defaultTiers();
            else resetGeneral();
            cfg().save();
            rebuildWidgets();
            showStatus("Auf Standard zurückgesetzt");
        }).tooltip(Tooltip.create(Component.literal("Setzt diesen Tab auf die Standardwerte zurück")))
                .bounds(cx - 50, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fertig"), b -> onClose())
                .bounds(cx + 54, by, 100, 20).build());
    }

    private void switchTab(int t) {
        applyAndSave();
        tab = t;
        rebuildWidgets();
    }

    // ------------------------------------------------------------------ Tab 1: Stufen

    private int rowX() { return width / 2 - 200; }

    private void initTiers() {
        int x0 = rowX();
        int y = 66;
        for (Donation.Tier tier : Donation.Tier.values()) {
            DonoConfig.TierSettings ts = cfg().tier(tier);

            EditBox th = new EditBox(font, x0 + 60, y, 72, 18, Component.literal("Ab Betrag"));
            th.setMaxLength(20);
            th.setValue(plain(ts.threshold));
            th.setTooltip(Tooltip.create(Component.literal("Ab diesem Betrag kommt diese Stufe. Auch 5k, 1.5m, 10mio möglich.")));
            th.setResponder(v -> {
                try { ts.threshold = DonationParser.parseAmount(v); th.setTextColor(0xFFE0E0E0); }
                catch (Exception e) { th.setTextColor(0xFFFF5555); }
            });
            addRenderableWidget(th);
            thresholdBoxes.add(th);

            EditBox col = new EditBox(font, x0 + 158, y, 62, 18, Component.literal("Farbe"));
            col.setMaxLength(9);
            col.setValue(ts.color);
            col.setTooltip(Tooltip.create(Component.literal("Farbe als #RRGGBB (z.B. #FF0000 = rot) oder 'rainbow'")));
            col.setResponder(v -> {
                if (DonoConfig.isValidColor(v)) { ts.color = v.trim(); col.setTextColor(0xFFE0E0E0); }
                else col.setTextColor(0xFFFF5555);
            });
            addRenderableWidget(col);
            colorBoxes.add(col);

            addRenderableWidget(Button.builder(Component.literal("◆"), b -> {
                int idx = 0;
                for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i].equalsIgnoreCase(ts.color)) idx = i + 1;
                col.setValue(PRESETS[idx % PRESETS.length]);
            }).tooltip(Tooltip.create(Component.literal("Nächste Farbe aus der Palette")))
                    .bounds(x0 + 222, y - 1, 20, 20).build());

            if (tier.hasBigAnimation()) {
                EditBox title = new EditBox(font, x0 + 246, y, 110, 18, Component.literal("Titel"));
                title.setMaxLength(40);
                title.setValue(ts.title);
                title.setTooltip(Tooltip.create(Component.literal("Großer Text über dem Betrag")));
                title.setResponder(v -> ts.title = v);
                addRenderableWidget(title);
            }

            addRenderableWidget(Button.builder(Component.literal("Test"), b -> {
                applyAndSave();
                double amount = Math.max(ts.threshold, 1);
                onClose();
                DonoAlertClient.trigger("TestSpieler", amount);
            }).tooltip(Tooltip.create(Component.literal("Schließt das Menü und zeigt diese Stufe")))
                    .bounds(x0 + 360, y - 1, 40, 20).build());

            y += 24;
        }
    }

    // ------------------------------------------------------------------ Tab 2: Allgemein

    private void initGeneral() {
        DonoConfig c = cfg();
        int cx = width / 2;
        int lx = cx - 155, rx = cx + 5, w = 150;
        int y = 54;

        addRenderableWidget(CycleButton.onOffBuilder(c.sounds)
                .create(lx, y, w, 20, Component.literal("Sounds"), (b, v) -> c.sounds = v));
        addRenderableWidget(new Slider(rx, y, w, 20, c.volume, 0, 1,
                v -> "Lautstärke: " + Math.round(v * 100) + "%", v -> c.volume = (float) v));
        y += 24;

        addRenderableWidget(new Slider(lx, y, w, 20, c.toastSeconds, 2, 15,
                v -> "Anzeigedauer: " + Math.round(v) + " s", v -> c.toastSeconds = Math.round(v)));
        addRenderableWidget(new Slider(rx, y, w, 20, c.animationScale, 0.5, 1.5,
                v -> "Animationsgröße: " + Math.round(v * 100) + "%", v -> c.animationScale = (float) v));
        y += 24;

        addRenderableWidget(CycleButton.booleanBuilder(Component.literal("Links"), Component.literal("Rechts"), c.toastsLeft)
                .create(lx, y, w, 20, Component.literal("Position"), (b, v) -> c.toastsLeft = v));
        addRenderableWidget(new Slider(rx, y, w, 20, c.maxToasts, 1, 10,
                v -> "Max. Alerts gleichzeitig: " + Math.round(v), v -> c.maxToasts = (int) Math.round(v)));
        y += 24;

        addRenderableWidget(CycleButton.onOffBuilder(c.screenFlash)
                .create(lx, y, w, 20, Component.literal("Bildschirm-Blitz"), (b, v) -> c.screenFlash = v));
        addRenderableWidget(CycleButton.onOffBuilder(c.totemAnimation)
                .create(rx, y, w, 20, Component.literal("Totem-Animation"), (b, v) -> c.totemAnimation = v));
        y += 24;

        addRenderableWidget(CycleButton.onOffBuilder(c.showSessionTotal)
                .create(lx, y, w, 20, Component.literal("Session-Summe"), (b, v) -> c.showSessionTotal = v));
        addRenderableWidget(CycleButton.onOffBuilder(c.debug)
                .create(rx, y, w, 20, Component.literal("Debug-Modus"), (b, v) -> c.debug = v));
        y += 24;

        EditBox cur = new EditBox(font, lx + 70, y + 1, 40, 18, Component.literal("Währung"));
        cur.setMaxLength(6);
        cur.setValue(c.currency);
        cur.setResponder(v -> c.currency = v);
        addRenderableWidget(cur);
        addRenderableWidget(CycleButton.booleanBuilder(Component.literal("vor Betrag"), Component.literal("nach Betrag"), c.currencyBeforeAmount)
                .create(rx, y, w, 20, Component.literal("Währung"), (b, v) -> c.currencyBeforeAmount = v));
        y += 28;

        addRenderableWidget(Button.builder(Component.literal("Session-Summe zurücksetzen"), b -> {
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

    // ------------------------------------------------------------------ Render

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(font, "DonoAlert Einstellungen", width / 2, 8, 0xFFFFD23F);
        float time = System.currentTimeMillis() / 1000f;

        if (tab == 0) {
            int x0 = rowX();
            g.drawString(font, "Stufe", x0, 52, 0xFFAAAAAA, true);
            g.drawString(font, "ab Betrag", x0 + 60, 52, 0xFFAAAAAA, true);
            g.drawString(font, "Farbe", x0 + 158, 52, 0xFFAAAAAA, true);
            g.drawString(font, "Titel (große Animation)", x0 + 246, 52, 0xFFAAAAAA, true);
            int y = 66;
            for (Donation.Tier tier : Donation.Tier.values()) {
                int color = cfg().color(tier, time);
                g.drawString(font, tier.label, x0, y + 5, color, true);
                g.fill(x0 + 138, y, x0 + 154, y + 18, 0xFF000000);
                g.fill(x0 + 139, y + 1, x0 + 153, y + 17, color);
                y += 24;
            }
            g.drawCenteredString(font, "Farben: #RRGGBB oder 'rainbow'. ◆ wechselt durch die Palette.", width / 2, y + 6, 0xFF888888);
        } else {
            int lx = width / 2 - 155;
            g.drawString(font, "Währung:", lx, 54 + 24 * 5 + 6, 0xFFFFFFFF, true);
            g.drawCenteredString(font, "Menü-Taste ändern: Optionen › Steuerung › Tastenbelegung › DonoAlert",
                    width / 2, height - 44, 0xFF888888);
        }

        if (System.currentTimeMillis() < statusUntil) {
            g.drawCenteredString(font, status, width / 2, height - 56, 0xFF55FF77);
        }
    }

    private void showStatus(String s) {
        status = s;
        statusUntil = System.currentTimeMillis() + 2500;
    }

    private void applyAndSave() {
        DonoConfig c = cfg();
        c.validate();
        c.save();
    }

    @Override
    public void onClose() {
        applyAndSave();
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
