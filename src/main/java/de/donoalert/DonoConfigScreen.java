package de.donoalert;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

public class DonoConfigScreen extends Screen {
    static final String MOD_TITLE = "SchokoBube's Payment Mod";
    static final String VERSION = "v1.7.1";

    // Schoko-Farben
    static final int GOLD = 0xFFE8B04A, GOLD_LIGHT = 0xFFFFE3A0, CREAM = 0xFFF5E6C8, MUTED = 0xFFB89A78;
    static final int BG_TOP = 0xFF1C110A, BG_BOTTOM = 0xFF2E1C10, CARD = 0xB0472C18, CARD_DARK = 0xB0301D0F;

    private static final String[] NEW_COLORS = {"#FF3B3B", "#40C8FF", "#FF5FD2", "#3DFFE0", "#B46CFF", "#FFD23F"};

    private static final int ROW_H = 24, LIST_TOP = 92;

    static final String TWITCH_URL = "https://www.twitch.tv/schokobubbe";
    static final String TIKTOK_URL = "https://www.tiktok.com/@schokobube";
    private static final Identifier MASCOT = Identifier.fromNamespaceAndPath("donoalert", "textures/gui/schokobube.png");
    private static final int ICON = 22;

    private static final String[] TWITCH_ICON = {
            "XXXXXXXXXX",
            "X........X",
            "X..X..X..X",
            "X..X..X..X",
            "X..X..X..X",
            "X........X",
            "X.......X.",
            "X......X..",
            "XXX.XXX...",
            "..X.X.....",
            "..XX......"
    };
    private static final String[] TIKTOK_ICON = {
            "....XX....",
            "....XXX...",
            "....X.XX..",
            "....X..XX.",
            "....X.....",
            "....X.....",
            "....X.....",
            ".XXXX.....",
            "XX..X.....",
            "X...X.....",
            "XX.XX.....",
            ".XXX......"
    };

    private final long openTime = System.currentTimeMillis();
    private long tabTime = System.currentTimeMillis();
    private long toggleTime = 0;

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

    private int x0() { return width / 2 - 208; }
    private static final int ROW_W = 416;

    // =====================================================================================
    // Aufbau
    // =====================================================================================

    @Override
    protected void init() {
        rows.clear();
        int cx = width / 2;
        String[] tabs = {"Stufen & Animationen", "Allgemein", "Templates", "Top-Liste", "Socials"};
        int[] tw = {136, 70, 74, 72, 66};
        int tx = cx - (136 + 70 + 74 + 72 + 66 + 16) / 2;
        for (int i = 0; i < tabs.length; i++) {
            int idx = i;
            addRenderableWidget(Button.builder(Component.literal(tab == i ? "§6§l★ " + tabs[i] : tabs[i]), b -> switchTab(idx))
                    .bounds(tx, 44, tw[i], 20).build());
            tx += tw[i] + 4;
        }

        if (tab == 0) initTiers();
        else if (tab == 1) initGeneral();
        else if (tab == 2) initTemplates();
        else if (tab == 3) initTop();
        else initSocials();

        int by = height - 26;
        int bx = cx - 158;
        boolean on = cfg().enabled;
        addRenderableWidget(Button.builder(Component.literal(on ? "§a● Mod: AN" : "§c● Mod: AUS"), b -> {
            DonoAlertClient.setEnabled(!cfg().enabled);
            toggleTime = System.currentTimeMillis();
            rebuildWidgets();
            showStatus(cfg().enabled ? "Mod ist jetzt AN" : "Mod ist jetzt AUS - Zahlungen werden ignoriert");
        }).tooltip(Tooltip.create(Component.literal(on
                ? "Die Mod ist aktiv. Klicken zum Ausschalten.\nDann werden Zahlungen nicht mehr angezeigt."
                : "Die Mod ist aus. Klicken zum Einschalten.\nTests und Demo funktionieren trotzdem.")))
                .bounds(bx, by, 76, 20).build());
        addRenderableWidget(Button.builder(Component.literal("▶ Demo"), b -> {
            save();
            onClose();
            DonoAlertClient.playDemo();
        }).tooltip(Tooltip.create(Component.literal("Spielt alle Stufen nacheinander ab")))
                .bounds(bx + 80, by, 76, 20).build());
        addRenderableWidget(Button.builder(Component.literal("↺ Standard"), b -> {
            if (tab == 0) { cfg().tiers = DonoConfig.defaultTiers(); scroll = 0; }
            else resetGeneral();
            save();
            rebuildWidgets();
            showStatus("Auf Standard zurückgesetzt");
        }).tooltip(Tooltip.create(Component.literal("Setzt diesen Tab auf die Standardwerte zurück")))
                .bounds(bx + 160, by, 76, 20).build()).active = tab <= 1;
        addRenderableWidget(Button.builder(Component.literal("§a✔ Fertig"), b -> onClose())
                .bounds(bx + 240, by, 76, 20).build());
    }

    private void switchTab(int t) {
        save();
        if (tab != t) tabTime = System.currentTimeMillis();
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

            addRenderableWidget(Button.builder(Component.literal(ts.enabled ? "§a✔" : "§c✕"), b -> {
                ts.enabled = !ts.enabled;
                save();
                rebuildWidgets();
            }).tooltip(Tooltip.create(Component.literal(ts.enabled ? "Stufe ist AN (klicken zum Ausschalten)" : "Stufe ist AUS (klicken zum Einschalten)\nSpenden in diesem Bereich nutzen dann die nächstkleinere Stufe.")))
                    .bounds(x0 + 2, y + 2, 20, 18).build());

            EditBox th = new EditBox(font, x0 + 26, y + 3, 58, 16, Component.literal("Ab Betrag"));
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
                    .bounds(x0 + 88, y + 2, 30, 18).build());

            EditBox title = new EditBox(font, x0 + 122, y + 3, 88, 16, Component.literal("Titel"));
            title.setMaxLength(40);
            title.setValue(ts.title);
            title.setHint(Component.literal("§8Titel..."));
            title.setTooltip(Tooltip.create(Component.literal("Großer Text bei der Animation (nur ab 'Explosion')")));
            title.setResponder(v -> ts.title = v);
            addRenderableWidget(title);

            addRenderableWidget(CycleButton.builder(AnimStyle::component, ts.style)
                    .withValues(AnimStyle.values())
                    .withTooltip(st -> Tooltip.create(Component.literal(st.describe())))
                    .displayOnlyValue()
                    .create(x0 + 214, y + 2, 84, 18, Component.literal("Animation"), (b, v) -> ts.style = v));

            EditBox dur = new EditBox(font, x0 + 302, y + 3, 34, 16, Component.literal("Dauer"));
            dur.setMaxLength(4);
            dur.setValue(ts.duration > 0 ? plain(ts.duration) : "");
            dur.setHint(Component.literal("§8auto"));
            dur.setTooltip(Tooltip.create(Component.literal("Wie lange diese Spende angezeigt wird (Sekunden).\nLeer = automatisch. Maximal 60.")));
            dur.setResponder(v -> {
                if (v.isBlank()) { ts.duration = 0; dur.setTextColor(0xFFE0E0E0); return; }
                try {
                    ts.duration = Mth.clamp(Float.parseFloat(v.replace(',', '.')), 0, 60);
                    dur.setTextColor(0xFFE0E0E0);
                } catch (Exception e) { dur.setTextColor(0xFFFF5555); }
            });
            addRenderableWidget(dur);

            boolean hasSound = CustomSounds.exists(ts.sound);
            addRenderableWidget(Button.builder(Component.literal(hasSound ? "§d♪" : "§7♪"), b -> {
                save();
                minecraft.setScreen(new SoundPickerScreen(this, ts));
            }).tooltip(Tooltip.create(Component.literal(hasSound ? "Eigener Sound: " + ts.sound + "\nKlicken zum Ändern" : "Eigenen Sound hochladen / wählen")))
                    .bounds(x0 + 340, y + 2, 24, 18).build());

            addRenderableWidget(Button.builder(Component.literal("▶"), b -> {
                save();
                DonoAlertClient.trigger("TestSpieler", Math.max(1, ts.threshold));
            }).tooltip(Tooltip.create(Component.literal(ts.enabled ? "Diese Stufe testen" : "Stufe ist aus - zum Testen erst einschalten")))
                    .bounds(x0 + 368, y + 2, 22, 18).build()).active = ts.enabled;

            Button del = addRenderableWidget(Button.builder(Component.literal("§c✕"), b -> {
                if (cfg().tiers.size() > 1) {
                    cfg().tiers.remove(ts);
                    save();
                    rebuildWidgets();
                    showStatus("Stufe gelöscht");
                }
            }).tooltip(Tooltip.create(Component.literal("Stufe löschen")))
                    .bounds(x0 + 394, y + 2, 22, 18).build());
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

    // ------------------------------------------------------------------ Tab: Templates

    private static final int CARD_W = 200, CARD_H = 42, CARD_GAP = 6, TPL_TOP = 74;
    private int templateScroll = 0;
    private int templateRows = 1;

    private int tplX(int col) { return width / 2 - CARD_W - CARD_GAP / 2 + col * (CARD_W + CARD_GAP); }
    private int tplY(int row) { return TPL_TOP + row * (CARD_H + CARD_GAP); }

    private void initTemplates() {
        previewButtons.clear();
        stopButton = null;
        AnimStyle[] all = AnimStyle.values();
        int totalRows = (all.length + 1) / 2;
        templateRows = Math.max(1, (height - 34 - TPL_TOP) / (CARD_H + CARD_GAP));
        templateScroll = Mth.clamp(templateScroll, 0, Math.max(0, totalRows - templateRows));
        for (int i = templateScroll * 2; i < Math.min(all.length, (templateScroll + templateRows) * 2); i++) {
            AnimStyle st = all[i];
            int row = i / 2 - templateScroll, col = i % 2;
            int x = tplX(col), y = tplY(row);
            Button pb = addRenderableWidget(Button.builder(Component.literal("▶ Vorschau"), b -> {
                        if (DonoAlertClient.RENDERER.isPlaying(st)) {
                            DonoAlertClient.stopAll();
                            showStatus("Vorschau abgebrochen");
                        } else {
                            DonoAlertClient.stopAll(); // laufende Vorschau ersetzen statt anstellen
                            DonoAlertClient.preview(st);
                        }
                    })
                    .tooltip(Tooltip.create(Component.literal(st.describe() + "\n\nNochmal klicken oder ESC bricht die Vorschau ab.")))
                    .bounds(x + CARD_W - 124, y + CARD_H - 19, 62, 16).build());
            previewButtons.add(new PreviewButton(st, pb));
            addRenderableWidget(Button.builder(Component.literal("§a+ Stufe"), b -> addTemplateTier(st))
                    .tooltip(Tooltip.create(Component.literal("Fügt eine neue Stufe mit dieser Animation hinzu")))
                    .bounds(x + CARD_W - 60, y + CARD_H - 19, 56, 16).build());
        }
        if (totalRows > templateRows) {
            addRenderableWidget(Button.builder(Component.literal("▲"), b -> { templateScroll--; rebuildWidgets(); })
                    .bounds(width / 2 + CARD_W + 8, TPL_TOP, 16, 16).build()).active = templateScroll > 0;
            addRenderableWidget(Button.builder(Component.literal("▼"), b -> { templateScroll++; rebuildWidgets(); })
                    .bounds(width / 2 + CARD_W + 8, TPL_TOP + 20, 16, 16).build()).active = templateScroll < totalRows - templateRows;
        }
        stopButton = addRenderableWidget(Button.builder(Component.literal("§c■ Abbrechen"), b -> {
                    DonoAlertClient.stopAll();
                    showStatus("Vorschau abgebrochen");
                })
                .tooltip(Tooltip.create(Component.literal("Laufende Vorschau sofort beenden (oder ESC)")))
                .bounds(width / 2 - CARD_W - CARD_GAP / 2 - 72, TPL_TOP, 66, 20).build());
        updatePreviewButtons();
    }

    private record PreviewButton(AnimStyle style, Button button) {}
    private final List<PreviewButton> previewButtons = new ArrayList<>();
    private Button stopButton;

    /** Knoepfe zeigen "Abbrechen", solange die jeweilige Vorschau laeuft. */
    private void updatePreviewButtons() {
        AlertRenderer r = DonoAlertClient.RENDERER;
        for (PreviewButton pb : previewButtons) {
            boolean playing = r.isPlaying(pb.style());
            pb.button().setMessage(Component.literal(playing ? "§c■ Stopp" : "▶ Vorschau"));
        }
        if (stopButton != null) {
            boolean any = r.isAnythingPlaying();
            stopButton.active = any;
            stopButton.visible = any;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (tab == 2) updatePreviewButtons();
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        // ESC bricht zuerst eine laufende Vorschau ab, erst beim naechsten Mal schliesst sich das Menue
        AlertRenderer r = DonoAlertClient.RENDERER;
        if (e.key() == GLFW.GLFW_KEY_ESCAPE && (r.isPlayingBig() || (tab == 2 && r.isAnythingPlaying()))) {
            DonoAlertClient.stopAll();
            if (tab == 2) updatePreviewButtons();
            showStatus("Vorschau abgebrochen - nochmal ESC schließt das Menü");
            return true;
        }
        return super.keyPressed(e);
    }

    private void addTemplateTier(AnimStyle st) {
        save();
        List<DonoConfig.TierSettings> tiers = cfg().tiers;
        double amount = st.exampleAmount;
        for (DonoConfig.TierSettings t : tiers) {
            if (Math.abs(t.threshold - amount) < 0.5) {
                double max = tiers.stream().mapToDouble(x -> x.threshold).max().orElse(amount);
                amount = max * 2;
                break;
            }
        }
        tiers.add(new DonoConfig.TierSettings(amount, st.defaultColor, st.defaultTitle, st));
        save();
        showStatus("Stufe '" + st.label + "' ab " + DonationParser.format(amount, cfg()) + " hinzugefügt");
    }

    private void renderTemplates(GuiGraphics g, int mx, int my, float t) {
        AnimStyle[] all = AnimStyle.values();
        float since = (System.currentTimeMillis() - tabTime) / 1000f;
        for (int i = templateScroll * 2; i < Math.min(all.length, (templateScroll + templateRows) * 2); i++) {
            AnimStyle st = all[i];
            int row = i / 2 - templateScroll, col = i % 2;
            int x = tplX(col), y = tplY(row);
            float in = AlertRenderer.easeOutBack(AlertRenderer.clamp((since - (i - templateScroll * 2) * 0.05f) / 0.4f));
            int off = (int) ((1 - in) * 30);
            int c = DonoConfig.parseColor(st.defaultColor, t + i * 0.3f);
            boolean hover = inRect(mx, my, x, y, CARD_W, CARD_H);
            g.fill(x - 1, y - 1 + off, x + CARD_W + 1, y + CARD_H + 1 + off, AlertRenderer.argb(hover ? 0.9f : 0.35f, c & 0xFFFFFF));
            g.fillGradient(x, y + off, x + CARD_W, y + CARD_H + off, 0xF0331F10, 0xF01C110A);
            // animiertes Symbol
            float pulse = 1 + 0.12f * (float) Math.sin(t * 4 + i);
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(x + 18, y + 21 + off);
            pose.scale(pulse, pulse);
            g.fill(-13, -13, 13, 13, AlertRenderer.argb(0.25f, c & 0xFFFFFF));
            g.fill(-11, -11, 11, 11, 0xFF120A05);
            pose.rotate((float) Math.sin(t * 2 + i) * 0.15f);
            pose.scale(2f, 2f);
            g.drawString(font, st.icon, -font.width(st.icon) / 2, -4, c, true);
            pose.popMatrix();
            g.drawString(font, "§l" + st.label, x + 36, y + 5 + off, GOLD_LIGHT, true);
            g.drawString(font, st.shortDesc, x + 36, y + 16 + off, MUTED, false);
            if (st.isBig()) g.drawString(font, (st.durationMs / 1000) + "s", x + 36, y + 29 + off, 0xFF8A7058, false);
        }
        int totalRows = (all.length + 1) / 2;
        if (totalRows > templateRows) {
            g.drawString(font, "Mausrad zum Scrollen", width / 2 + CARD_W + 8, TPL_TOP + 42, MUTED, false);
        }
    }

    // ------------------------------------------------------------------ Tab: Top-Liste

    private static final int TOP_LIST_Y = 172, TOP_ROW = 16;
    private int topScroll = 0, topRows = 1;
    private long clearArmed = 0;

    private void initTop() {
        DonoConfig c = cfg();
        int cx = width / 2;
        int bx = cx - 214, bw = 94;
        int y = 74;
        addRenderableWidget(CycleButton.onOffBuilder(c.showTopSpender)
                .withTooltip(v -> Tooltip.create(Component.literal("Zeigt oben in der Ecke dauerhaft, wer am meisten gespendet hat")))
                .create(bx, y, bw, 20, Component.literal("HUD"), (b, v) -> { c.showTopSpender = v; save(); }));
        addRenderableWidget(CycleButton.onOffBuilder(c.announceTopSpender)
                .withTooltip(v -> Tooltip.create(Component.literal("Große Ansage \"NEUER TOP-SPENDER!\", wenn jemand Platz 1 übernimmt")))
                .create(bx, y + 22, bw, 20, Component.literal("Ansage"), (b, v) -> { c.announceTopSpender = v; save(); }));
        addRenderableWidget(CycleButton.onOffBuilder(c.topCountTests)
                .withTooltip(v -> Tooltip.create(Component.literal("Wenn AN, zählen auch /donoalert test <betrag> <name> für die Top-Liste.\nPraktisch zum Ausprobieren.")))
                .create(bx, y + 44, bw, 20, Component.literal("Tests"), (b, v) -> { c.topCountTests = v; save(); }));
        boolean armed = System.currentTimeMillis() - clearArmed < 3000;
        addRenderableWidget(Button.builder(Component.literal(armed ? "§c§lWirklich?" : "§cListe leeren"), b -> {
            if (System.currentTimeMillis() - clearArmed < 3000) {
                DonoAlertClient.TOP.clear();
                clearArmed = 0;
                topScroll = 0;
                showStatus("Top-Liste geleert");
            } else {
                clearArmed = System.currentTimeMillis();
                showStatus("Nochmal klicken zum Leeren der Top-Liste");
            }
            rebuildWidgets();
        }).bounds(bx, y + 66, bw, 20).build());

        List<Leaderboard.Entry> list = DonoAlertClient.TOP.sorted();
        int rest = Math.max(0, list.size() - 3);
        topRows = Math.max(1, (height - 34 - TOP_LIST_Y) / TOP_ROW);
        topScroll = Mth.clamp(topScroll, 0, Math.max(0, rest - topRows));
        for (int i = 0; i < Math.min(topRows, rest - topScroll); i++) {
            Leaderboard.Entry e = list.get(3 + topScroll + i);
            addRenderableWidget(Button.builder(Component.literal("§c✕"), b -> removeTop(e))
                    .tooltip(Tooltip.create(Component.literal(e.name + " aus der Liste entfernen")))
                    .bounds(x0() + ROW_W - 14, TOP_LIST_Y + i * TOP_ROW + 1, 13, 13).build());
        }
        for (int i = 0; i < Math.min(3, list.size()); i++) {
            Leaderboard.Entry e = list.get(i);
            int px = podiumX(i);
            addRenderableWidget(Button.builder(Component.literal("§c✕"), b -> removeTop(e))
                    .tooltip(Tooltip.create(Component.literal(e.name + " aus der Liste entfernen")))
                    .bounds(px + PODIUM_W - 12, podiumTop(i) + 1, 11, 11).build());
        }
    }

    private void removeTop(Leaderboard.Entry e) {
        DonoAlertClient.TOP.remove(e.name);
        showStatus(e.name + " entfernt");
        rebuildWidgets();
    }

    private static final int PODIUM_W = 70, PODIUM_BASE = 160;
    private static final int[] PODIUM_H = {38, 26, 16};
    /** Platz 1 in der Mitte, 2 links, 3 rechts */
    private int podiumX(int place) {
        int slot = place == 0 ? 1 : place == 1 ? 0 : 2;
        return width / 2 - (PODIUM_W * 3 + 8) / 2 + slot * (PODIUM_W + 4);
    }
    private int podiumTop(int place) { return PODIUM_BASE - PODIUM_H[place]; }

    private void renderTop(GuiGraphics g, int mx, int my, float t) {
        DonoConfig c = cfg();
        List<Leaderboard.Entry> list = DonoAlertClient.TOP.sorted();
        float since = (System.currentTimeMillis() - tabTime) / 1000f;
        int[] medal = {0xFFFFD23F, 0xFFD8DEE6, 0xFFD08A4A};
        String[] place = {"1", "2", "3"};

        if (list.isEmpty()) {
            int cx = width / 2 + 40;
            g.drawCenteredString(font, "§lNoch keine Spenden", cx, 96, GOLD_LIGHT);
            g.drawCenteredString(font, "Sobald dir jemand Geld zahlt,", cx, 112, MUTED);
            g.drawCenteredString(font, "erscheint er hier in der Top-Liste.", cx, 122, MUTED);
            g.drawCenteredString(font, "Zum Ausprobieren: \"Tests\" auf AN und", cx, 140, 0xFF8A7058);
            g.drawCenteredString(font, "/donoalert test 5m Name", cx, 150, 0xFF8A7058);
            return;
        }

        // Podest
        for (int i = 0; i < Math.min(3, list.size()); i++) {
            Leaderboard.Entry e = list.get(i);
            int x = podiumX(i);
            float in = AlertRenderer.easeOutBack(AlertRenderer.clamp((since - (2 - i) * 0.12f) / 0.5f));
            int ph = (int) (PODIUM_H[i] * in);
            int top = PODIUM_BASE - ph;
            int col = medal[i];
            g.fill(x - 1, top - 1, x + PODIUM_W + 1, PODIUM_BASE + 1, AlertRenderer.argb(0.6f, col & 0xFFFFFF));
            g.fillGradient(x, top, x + PODIUM_W, PODIUM_BASE, 0xF0402810, 0xF01C110A);
            var pose = g.pose();
            if (ph > 14) {
                pose.pushMatrix();
                pose.translate(x + PODIUM_W / 2f, top + ph / 2f);
                pose.scale(2f, 2f);
                g.drawString(font, place[i], -font.width(place[i]) / 2, -4, col, true);
                pose.popMatrix();
            }
            // Kopf, Name, Betrag ueber dem Podest
            int hy = top - 46 + (int) (Math.sin(t * 2.5f + i) * (i == 0 ? 2 : 1));
            int head = 20;
            g.fill(x + PODIUM_W / 2 - head / 2 - 1, hy - 1, x + PODIUM_W / 2 + head / 2 + 1, hy + head + 1, col);
            AlertRenderer.drawHead(g, font, e.name, x + PODIUM_W / 2 - head / 2, hy, head);
            if (i == 0) {
                pose.pushMatrix();
                pose.translate(x + PODIUM_W / 2f, hy - 6);
                pose.rotate((float) Math.sin(t * 3) * 0.15f);
                pose.scale(1.6f, 1.6f);
                g.drawString(font, "♛", -font.width("♛") / 2, -5, 0xFF000000 | AlertRenderer.lerpRgb(0xFFD23F, 0xFFFFFF,
                        (float) Math.pow(Math.max(0, Math.sin(t * 2)), 6)), true);
                pose.popMatrix();
            }
            String name = font.plainSubstrByWidth(e.name, PODIUM_W - 2);
            g.drawCenteredString(font, name, x + PODIUM_W / 2, hy + head + 3, 0xFFFFFFFF);
            g.drawCenteredString(font, font.plainSubstrByWidth(DonationParser.format(e.total, c), PODIUM_W + 6),
                    x + PODIUM_W / 2, hy + head + 13, i == 0 ? 0xFF7CFF8E : CREAM);
            if (inRect(mx, my, x, hy, PODIUM_W, PODIUM_BASE - hy)) {
                g.setComponentTooltipForNextFrame(font, List.of(Component.literal("§l" + e.name),
                        Component.literal("Gesamt: §a" + DonationParser.format(e.total, c)),
                        Component.literal("Spenden: " + e.count),
                        Component.literal("Größte Spende: " + DonationParser.format(e.biggest, c))), mx, my);
            }
        }

        // Statistik rechts
        int sx = width / 2 + 120, sy = 76;
        g.fill(sx, sy, sx + 94, sy + 62, CARD_DARK);
        g.fill(sx, sy, sx + 94, sy + 1, GOLD);
        double biggest = list.stream().mapToDouble(x -> x.biggest).max().orElse(0);
        g.drawString(font, "Spender: §f" + list.size(), sx + 5, sy + 6, MUTED, false);
        g.drawString(font, "Gesamt:", sx + 5, sy + 18, MUTED, false);
        g.drawString(font, font.plainSubstrByWidth(DonationParser.format(DonoAlertClient.TOP.sum(), c), 86), sx + 5, sy + 28, 0xFF7CFF8E, false);
        g.drawString(font, "Größte Spende:", sx + 5, sy + 40, MUTED, false);
        g.drawString(font, font.plainSubstrByWidth(DonationParser.format(biggest, c), 86), sx + 5, sy + 50, CREAM, false);

        // Plaetze 4+
        int x0 = x0();
        g.drawString(font, "#", x0 + 4, TOP_LIST_Y - 10, GOLD_LIGHT, true);
        g.drawString(font, "Spieler", x0 + 40, TOP_LIST_Y - 10, GOLD_LIGHT, true);
        g.drawString(font, "Gesamt", x0 + 170, TOP_LIST_Y - 10, GOLD_LIGHT, true);
        g.drawString(font, "Spenden", x0 + 270, TOP_LIST_Y - 10, GOLD_LIGHT, true);
        g.drawString(font, "Größte", x0 + 320, TOP_LIST_Y - 10, GOLD_LIGHT, true);
        int rest = list.size() - 3;
        for (int i = 0; i < Math.min(topRows, rest - topScroll); i++) {
            int idx = 3 + topScroll + i;
            Leaderboard.Entry e = list.get(idx);
            int y = TOP_LIST_Y + i * TOP_ROW;
            float in = AlertRenderer.clamp((since - 0.3f - i * 0.04f) / 0.3f);
            int off = (int) ((1 - AlertRenderer.easeOutCubic(in)) * 40);
            g.fill(x0 - 2 + off, y, x0 + ROW_W + off, y + TOP_ROW - 1, i % 2 == 0 ? CARD : CARD_DARK);
            g.drawString(font, "#" + (idx + 1), x0 + 4 + off, y + 4, MUTED, false);
            AlertRenderer.drawHead(g, font, e.name, x0 + 26 + off, y + 2, 11);
            g.drawString(font, font.plainSubstrByWidth(e.name, 125), x0 + 40 + off, y + 4, 0xFFFFFFFF, false);
            g.drawString(font, font.plainSubstrByWidth(DonationParser.format(e.total, c), 96), x0 + 170 + off, y + 4, 0xFF7CFF8E, false);
            g.drawString(font, e.count + "x", x0 + 270 + off, y + 4, CREAM, false);
            g.drawString(font, font.plainSubstrByWidth(DonationParser.format(e.biggest, c), 76), x0 + 320 + off, y + 4, MUTED, false);
        }
        if (rest <= 0) g.drawCenteredString(font, "Ab Platz 4 erscheinen die Spender hier", width / 2, TOP_LIST_Y + 4, 0xFF8A7058);
        if (rest > topRows) {
            g.drawString(font, (topScroll + 4) + "-" + Math.min(list.size(), topScroll + 3 + topRows) + " von " + list.size()
                    + "  (Mausrad)", x0, height - 40, MUTED, false);
        }
    }

    // ------------------------------------------------------------------ Tab: Socials

    private int socialCardY(int i) { return 84 + i * 62; }
    private int socialCardX() { return width / 2 - 150; }

    private void initSocials() {
        int x = socialCardX();
        addRenderableWidget(Button.builder(Component.literal("§d▶ Twitch öffnen"), b -> ConfirmLinkScreen.confirmLinkNow(this, TWITCH_URL))
                .bounds(x + 190, socialCardY(0) + 17, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§b▶ TikTok öffnen"), b -> ConfirmLinkScreen.confirmLinkNow(this, TIKTOK_URL))
                .bounds(x + 190, socialCardY(1) + 17, 100, 20).build());
    }

    private void renderSocials(GuiGraphics g, int mx, int my, float t) {
        int x = socialCardX();
        String[][] data = {
                {"Twitch", "twitch.tv/schokobubbe", "Live-Streams & Clips"},
                {"TikTok", "@schokobube", "Kurze Videos"}
        };
        int[] colors = {0xFF9146FF, 0xFF25F4EE};
        for (int i = 0; i < 2; i++) {
            int y = socialCardY(i);
            float in = AlertRenderer.easeOutBack(AlertRenderer.clamp(((System.currentTimeMillis() - tabTime) / 1000f - i * 0.12f) / 0.45f));
            int off = (int) ((1 - in) * -40);
            boolean hover = inRect(mx, my, x, y, 300, 54);
            int glow = AlertRenderer.argb(hover ? 0.9f : 0.45f + 0.2f * (float) Math.sin(t * 3 + i), colors[i] & 0xFFFFFF);
            g.fill(x - 2 + off, y - 2, x + 302 + off, y + 56, glow);
            g.fillGradient(x + off, y, x + 300 + off, y + 54, 0xF02A1A0E, 0xF0160D06);
            // grosses Logo
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(x + 30 + off, y + 27 + (float) Math.sin(t * 2.5f + i) * 2);
            pose.scale(2f, 2f);
            int h = ICON / 2;
            g.fill(-h, -h, h, h, i == 0 ? 0xFF9146FF : 0xFF111111);
            if (i == 0) {
                drawPixels(g, TWITCH_ICON, -5, -5, 0xFFFFFFFF);
                drawPixelsOnly(g, TWITCH_ICON, -5, -5, 0xFF9146FF);
            } else {
                drawPixels(g, TIKTOK_ICON, -7, -7, 0xFF25F4EE);
                drawPixels(g, TIKTOK_ICON, -5, -5, 0xFFFE2C55);
                drawPixels(g, TIKTOK_ICON, -6, -6, 0xFFFFFFFF);
            }
            pose.popMatrix();
            g.drawString(font, "§l" + data[i][0], x + 62 + off, y + 10, colors[i], true);
            g.drawString(font, data[i][1], x + 62 + off, y + 23, CREAM, false);
            g.drawString(font, data[i][2], x + 62 + off, y + 36, MUTED, false);
        }
        g.drawCenteredString(font, "Folge SchokoBube für mehr! ♥", width / 2, socialCardY(2) + 4,
                0xFF000000 | AlertRenderer.lerpRgb(GOLD & 0xFFFFFF, 0xFF5FD2, 0.5f + 0.5f * (float) Math.sin(t * 2)));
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

        // wandernde Lichtflecken (Karamell/Gold)
        for (int i = 0; i < 3; i++) {
            float bx = width * (0.5f + 0.4f * (float) Math.sin(t * 0.13f + i * 2.1f));
            float by = height * (0.55f + 0.35f * (float) Math.cos(t * 0.11f + i * 1.7f));
            int col = i == 1 ? 0x8A4A1C : 0xC8902A;
            for (int r = 6; r > 0; r--) {
                int rad = r * 22;
                g.fill((int) bx - rad, (int) by - rad / 2, (int) bx + rad, (int) by + rad / 2, AlertRenderer.argb(0.025f, col));
            }
        }

        // Schoko-Tafel-Muster, das langsam schraeg wandert
        int tile = 28;
        int ox = (int) ((t * 6) % tile), oy = (int) ((t * 4) % tile);
        for (int x = -tile; x < width + tile; x += tile) {
            for (int y = 42 - tile; y < height + tile; y += tile) {
                int px = x + ox, py = y + oy;
                if (py + tile < 42) continue;
                int top = Math.max(42, py + 1);
                g.fill(px + 1, top, px + tile - 1, py + tile - 1, 0x0CFFFFFF);
                if (py + tile - 3 > 42) g.fill(px + 2, Math.max(42, py + tile - 3), px + tile - 1, py + tile - 1, 0x16000000);
            }
        }

        // schwebende, sich drehende Schoko-Stueckchen
        var pose = g.pose();
        for (int i = 0; i < 10; i++) {
            float speed = 6 + (i * 23 % 9);
            float y = height + 20 - ((t * speed + i * 113) % (height + 40));
            float x = (i * 151 % Math.max(1, width)) + (float) Math.sin(t * 0.7f + i) * 14;
            if (y < 44) continue;
            pose.pushMatrix();
            pose.translate(x, y);
            pose.rotate(t * (0.3f + i * 0.05f) * (i % 2 == 0 ? 1 : -1));
            int s = 4 + i % 4;
            g.fill(-s, -s, s, s, 0x50201008);
            g.fill(-s + 1, -s + 1, s - 1, s - 1, 0x506B3A1C);
            g.fill(-s + 1, -s + 1, 0, 0, 0x30A0623A);
            pose.popMatrix();
        }

        // schwebende Muenzen
        for (int i = 0; i < 18; i++) {
            float speed = 8 + (i * 37 % 13);
            float y = height - ((t * speed + i * 71) % (height + 20));
            float x = (i * 97 % Math.max(1, width)) + (float) Math.sin(t + i) * 6;
            if (y < 44) continue;
            int a = 0x30 + (i * 13 % 0x30);
            g.drawString(font, "$", (int) x, (int) y, (a << 24) | 0xFFD700, false);
        }

        // Funkeln
        for (int i = 0; i < 24; i++) {
            float ph = (t * 0.8f + i * 0.37f) % 1f;
            float a = (float) Math.sin(ph * Math.PI);
            int sx = (int) ((i * 211 + (int) (t * 0.8f + i * 0.37f) * 97) % Math.max(1, width));
            int sy = 46 + (int) ((i * 137 + (int) (t * 0.8f + i * 0.37f) * 53) % Math.max(1, height - 46));
            int c = AlertRenderer.argb(a * 0.7f, 0xFFF0B0);
            g.fill(sx, sy - 1, sx + 1, sy + 2, c);
            g.fill(sx - 1, sy, sx + 2, sy + 1, c);
        }

        // Kopfbereich
        g.fillGradient(0, 0, width, 40, 0xFF120A05, 0xFF24160C);
        g.fill(0, 40, width, 41, GOLD);
        float shineX = ((t * 0.35f) % 1.4f - 0.2f) * width;
        for (int i = 0; i < 60; i++) {
            float a = 1 - Math.abs(i - 30) / 30f;
            g.fill((int) shineX + i, 40, (int) shineX + i + 1, 41, ((int) (a * 255) << 24) | 0xFFFFFF);
        }
        g.fill(0, 41, width, 42, 0x66000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        float t = System.currentTimeMillis() / 1000f;
        float open = (System.currentTimeMillis() - openTime) / 1000f;
        drawTitle(g, t, open);
        drawMascot(g, t, open);
        drawSocials(g, mouseX, mouseY, t, open);

        if (tab == 0) renderTierCards(g, t);
        else if (tab == 1) renderGeneralCard(g);
        else if (tab == 2) renderTemplates(g, mouseX, mouseY, t);
        else if (tab == 3) renderTop(g, mouseX, mouseY, t);
        else renderSocials(g, mouseX, mouseY, t);

        super.render(g, mouseX, mouseY, delta);

        if (tab == 0) {
            // Farbfelder auf die Farb-Knoepfe
            for (RowInfo r : rows) {
                Button b = r.colorButton();
                int c = r.tier().enabled ? r.tier().color(t) : 0xFF555555;
                g.fill(b.getX() + 4, b.getY() + 4, b.getX() + b.getWidth() - 4, b.getY() + b.getHeight() - 4, 0xFF000000);
                g.fill(b.getX() + 5, b.getY() + 5, b.getX() + b.getWidth() - 5, b.getY() + b.getHeight() - 5, c);
            }
        }

        // Alerts/Animationen (Tests + Vorschau) direkt ueber dem Menue anzeigen
        DonoAlertClient.RENDERER.renderOverlay(g);

        // kurzer Farb-Blitz beim Umschalten
        float tf = (System.currentTimeMillis() - toggleTime) / 400f;
        if (tf < 1) g.fill(0, 0, width, height, AlertRenderer.argb((1 - tf) * 0.25f, cfg().enabled ? 0x40FF60 : 0xFF3030));

        if (System.currentTimeMillis() < statusUntil) {
            int w = font.width(status) + 16;
            g.fill(width / 2 - w / 2, height - 48, width / 2 + w / 2, height - 34, 0xD0203A18);
            g.drawCenteredString(font, status, width / 2, height - 45, 0xFF7CFF8E);
        }

        // Einblenden beim Oeffnen und beim Tab-Wechsel
        float fadeIn = Math.max(1 - open / 0.35f, 1 - (System.currentTimeMillis() - tabTime) / 250f);
        if (fadeIn > 0) g.fill(0, 42, width, height, AlertRenderer.argb(fadeIn * 0.9f, BG_TOP & 0xFFFFFF));
        if (open < 0.35f) g.fill(0, 0, width, 42, AlertRenderer.argb((1 - open / 0.35f) * 0.9f, BG_TOP & 0xFFFFFF));
    }

    // ------------------------------------------------------------------ Maskottchen + Socials

    private void drawMascot(GuiGraphics g, float t, float open) {
        if (width < 300) return;
        float in = AlertRenderer.easeOutBack(AlertRenderer.clamp(open / 0.6f));
        float size = 36;
        float x = 6 - (1 - in) * 60;
        float y = 3 + (float) Math.sin(t * 2.2f) * 1.5f;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x + size / 2, y + size / 2);
        pose.rotate((float) Math.sin(t * 1.6f) * 0.08f);
        pose.scale(size / 128f, size / 128f);
        g.blit(RenderPipelines.GUI_TEXTURED, MASCOT, -64, -64, 0f, 0f, 128, 128, 128, 128);
        pose.popMatrix();
    }

    private int twitchX() { return width - ICON * 2 - 14; }
    private int tiktokX() { return width - ICON - 8; }
    private static final int ICON_Y = 8;

    private void drawSocials(GuiGraphics g, int mx, int my, float t, float open) {
        float in = AlertRenderer.easeOutBack(AlertRenderer.clamp((open - 0.15f) / 0.5f));
        drawSocial(g, twitchX(), mx, my, t, in, 0xFF9146FF, TWITCH_ICON, false, "twitch.tv/schokobubbe");
        drawSocial(g, tiktokX(), mx, my, t + 0.7f, in, 0xFF111111, TIKTOK_ICON, true, "@schokobube");
    }

    private void drawSocial(GuiGraphics g, int x, int mx, int my, float t, float in, int bg, String[] icon, boolean tiktok, String label) {
        if (in <= 0.01f) return;
        boolean hover = inRect(mx, my, x, ICON_Y, ICON, ICON);
        float scale = in * (hover ? 1.18f : 1f + 0.04f * (float) Math.sin(t * 3));
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x + ICON / 2f, ICON_Y + ICON / 2f);
        pose.scale(scale, scale);
        int h = ICON / 2;
        if (hover) g.fill(-h - 2, -h - 2, h + 2, h + 2, AlertRenderer.argb(0.6f, tiktok ? 0x25F4EE : 0xB98CFF));
        g.fill(-h, -h, h, h, bg);
        int ox = -icon[0].length() + 0, oy = -icon.length + 0;
        pose.pushMatrix();
        pose.scale(1f, 1f);
        if (tiktok) {
            drawPixels(g, icon, ox * 1 - 1 + 4, oy + 5, 0xFF25F4EE);
            drawPixels(g, icon, ox * 1 + 1 + 4, oy + 7, 0xFFFE2C55);
            drawPixels(g, icon, ox * 1 + 4, oy + 6, 0xFFFFFFFF);
        } else {
            drawPixels(g, icon, ox + 5, oy + 6, 0xFFFFFFFF);
            // Augen in Lila
            drawPixelsOnly(g, icon, ox + 5, oy + 6, 0xFF9146FF);
        }
        pose.popMatrix();
        pose.popMatrix();
        if (hover) {
            int w = font.width(label);
            int lx = Math.min(width - w - 4, x + ICON / 2 - w / 2);
            g.fill(lx - 3, ICON_Y + ICON + 3, lx + w + 3, ICON_Y + ICON + 15, 0xE0000000);
            g.drawString(font, label, lx, ICON_Y + ICON + 5, tiktok ? 0xFF25F4EE : 0xFFB98CFF, false);
        }
    }

    private static void drawPixels(GuiGraphics g, String[] icon, int ox, int oy, int color) {
        for (int y = 0; y < icon.length; y++)
            for (int x = 0; x < icon[y].length(); x++)
                if (icon[y].charAt(x) == 'X') g.fill(ox + x, oy + y, ox + x + 1, oy + y + 1, color);
    }

    /** Twitch-Logo: Innenflaeche weiss fuellen, Rahmen und Augen lila lassen. */
    private static void drawPixelsOnly(GuiGraphics g, String[] icon, int ox, int oy, int purple) {
        for (int y = 1; y < icon.length - 3; y++) {
            String row = icon[y];
            for (int x = 1; x < row.length() - 1; x++) {
                if (row.charAt(x) == '.' && x < row.lastIndexOf('X')) g.fill(ox + x, oy + y, ox + x + 1, oy + y + 1, 0xFFFFFFFF);
                else if (row.charAt(x) == 'X' && y >= 2 && y <= 4) g.fill(ox + x, oy + y, ox + x + 1, oy + y + 1, purple);
            }
        }
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (inRect(e.x(), e.y(), twitchX(), ICON_Y, ICON, ICON)) {
            ConfirmLinkScreen.confirmLinkNow(this, TWITCH_URL);
            return true;
        }
        if (inRect(e.x(), e.y(), tiktokX(), ICON_Y, ICON, ICON)) {
            ConfirmLinkScreen.confirmLinkNow(this, TIKTOK_URL);
            return true;
        }
        return super.mouseClicked(e, doubleClick);
    }

    private void drawTitle(GuiGraphics g, float t, float open) {
        int tw = font.width(MOD_TITLE);
        float scale = Math.min(2f, (width - 2 * 72) / (float) tw);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(width / 2f, 7);
        pose.scale(scale, scale);
        int x = -tw / 2;
        for (int i = 0; i < MOD_TITLE.length(); i++) {
            String ch = String.valueOf(MOD_TITLE.charAt(i));
            float lt = AlertRenderer.clamp((open - i * 0.025f) / 0.45f);
            if (lt > 0) {
                float drop = -14 * (1 - AlertRenderer.easeOutBounce(lt));
                float shine = (float) Math.max(0, Math.cos((t * 2.2f - i * 0.25f) % 6.283f));
                int col = 0xFF000000 | AlertRenderer.lerpRgb(GOLD & 0xFFFFFF, 0xFFFFFF, (float) Math.pow(shine, 6));
                if (!cfg().enabled) col = 0xFF000000 | AlertRenderer.lerpRgb(col & 0xFFFFFF, 0x777777, 0.75f);
                float bob = (float) Math.sin(t * 3 + i * 0.4f) * 0.6f + drop;
                g.drawString(font, ch, x + 1, (int) (bob + 1), 0xFF3A1E08, false);
                g.drawString(font, ch, x, (int) bob, col, false);
            }
            x += font.width(ch);
        }
        pose.popMatrix();
        String sub = "Spenden-Alerts  •  " + VERSION + "  •  Menü-Taste: " + DonoAlertClient.menuKeyName();
        int subA = (int) (AlertRenderer.clamp((open - 0.4f) / 0.4f) * 255);
        if (!cfg().enabled) {
            String msg = "⚠ MOD DEAKTIVIERT - Zahlungen werden ignoriert ⚠";
            float pulse = 0.6f + 0.4f * (float) Math.sin(t * 4);
            int w = font.width(msg) + 10;
            g.fill(width / 2 - w / 2, 26, width / 2 + w / 2, 38, AlertRenderer.argb(0.85f, 0x5A0A0A));
            g.drawCenteredString(font, msg, width / 2, 28, AlertRenderer.argb(0.7f + 0.3f * pulse, 0xFF7070));
        } else if (subA > 4) {
            g.drawCenteredString(font, sub, width / 2, 28, (subA << 24) | (MUTED & 0xFFFFFF));
        }
    }

    private void renderTierCards(GuiGraphics g, float t) {
        int x0 = x0();
        int right = x0 + ROW_W;
        // Spaltenkoepfe
        int hy = LIST_TOP - 12;
        g.drawString(font, "An", x0 + 5, hy, GOLD_LIGHT, true);
        g.drawString(font, "ab Betrag", x0 + 26, hy, GOLD_LIGHT, true);
        g.drawString(font, "Farbe", x0 + 89, hy, GOLD_LIGHT, true);
        g.drawString(font, "Titel", x0 + 122, hy, GOLD_LIGHT, true);
        g.drawString(font, "Animation", x0 + 214, hy, GOLD_LIGHT, true);
        g.drawString(font, "Dauer", x0 + 302, hy, GOLD_LIGHT, true);
        g.drawString(font, "Sound", x0 + 339, hy, GOLD_LIGHT, true);
        g.drawString(font, "Test", x0 + 368, hy, GOLD_LIGHT, true);

        int i = 0;
        for (RowInfo r : rows) {
            int y = r.y();
            int c = r.tier().color(t);
            g.fill(x0 - 2, y, right + 2, y + ROW_H - 2, i % 2 == 0 ? CARD : CARD_DARK);
            if (!r.tier().enabled) g.fill(x0 - 2, y, right + 2, y + ROW_H - 2, 0x90000000);
            int barW = 2 + (int) (1.5f + 1.5f * (float) Math.sin(t * 4 + i));
            g.fill(x0 - 2, y, x0 - 2 + barW, y + ROW_H - 2, c);
            // Glanz, der ueber die Karten wandert
            float sweep = ((t * 0.5f - i * 0.08f) % 2.5f) * (right - x0 + 80) + x0 - 40;
            for (int k = 0; k < 24; k++) {
                int sx = (int) sweep + k;
                if (sx < x0 || sx > right) continue;
                float a = 1 - Math.abs(k - 12) / 12f;
                g.fill(sx, y, sx + 1, y + ROW_H - 2, ((int) (a * 0x22) << 24) | 0xFFFFFF);
            }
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
        if (tab == 3 && sy != 0) {
            int rest = Math.max(0, DonoAlertClient.TOP.size() - 3);
            int before = topScroll;
            topScroll = Mth.clamp(topScroll - (int) Math.signum(sy), 0, Math.max(0, rest - topRows));
            if (before != topScroll) rebuildWidgets();
            return true;
        }
        if (tab == 2 && sy != 0) {
            int totalRows = (AnimStyle.values().length + 1) / 2;
            int before = templateScroll;
            templateScroll = Mth.clamp(templateScroll - (int) Math.signum(sy), 0, Math.max(0, totalRows - templateRows));
            if (before != templateScroll) rebuildWidgets();
            return true;
        }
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
