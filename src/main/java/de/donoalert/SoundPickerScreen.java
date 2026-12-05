package de.donoalert;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

import java.nio.file.Path;
import java.util.List;

/** Eigenen Sound fuer eine Stufe waehlen. Dateien kann man einfach ins Fenster ziehen. */
public class SoundPickerScreen extends Screen {
    private static final int PANEL_W = 300, ROW = 22;

    private final Screen parent;
    private final DonoConfig.TierSettings tier;
    private List<String> files = List.of();
    private int scroll = 0;
    private int visible = 5;
    private String status = "";
    private long statusUntil = 0;
    private final long openTime = System.currentTimeMillis();

    public SoundPickerScreen(Screen parent, DonoConfig.TierSettings tier) {
        super(Component.literal("Sound wählen"));
        this.parent = parent;
        this.tier = tier;
    }

    private int px() { return width / 2 - PANEL_W / 2; }
    private int panelH() { return Math.min(height - 20, 120 + visible * ROW + 40); }
    private int py() { return height / 2 - panelH() / 2; }

    @Override
    protected void init() {
        files = CustomSounds.list();
        visible = Mth.clamp((height - 20 - 160) / ROW, 2, 7);
        scroll = Mth.clamp(scroll, 0, Math.max(0, files.size() - visible));
        int x = px() + 10, y = py() + 56;

        addRenderableWidget(Button.builder(Component.literal(tier.sound.isBlank() ? "§a● Kein eigener Sound" : "○ Kein eigener Sound"), b -> {
            tier.sound = "";
            done();
        }).bounds(x, y, PANEL_W - 20, 20).build());
        y += ROW + 2;

        for (int i = scroll; i < Math.min(files.size(), scroll + visible); i++) {
            String f = files.get(i);
            boolean sel = f.equals(tier.sound);
            String label = (sel ? "§a● " : "○ ") + shorten(f, 30);
            addRenderableWidget(Button.builder(Component.literal(label), b -> {
                tier.sound = f;
                done();
            }).bounds(x, y, PANEL_W - 48, 20).build());
            addRenderableWidget(Button.builder(Component.literal("▶"), b -> {
                CustomSounds.stopAll();
                CustomSounds.play(f, DonoAlertClient.config.volume);
            }).tooltip(Tooltip.create(Component.literal("Anhören"))).bounds(x + PANEL_W - 44, y, 24, 20).build());
            y += ROW;
        }
        if (files.size() > visible) {
            addRenderableWidget(Button.builder(Component.literal("▲"), b -> { scroll--; rebuildWidgets(); })
                    .bounds(px() + PANEL_W - 54, y + 2, 20, 18).build()).active = scroll > 0;
            addRenderableWidget(Button.builder(Component.literal("▼"), b -> { scroll++; rebuildWidgets(); })
                    .bounds(px() + PANEL_W - 32, y + 2, 20, 18).build()).active = scroll < files.size() - visible;
        }

        int by = py() + panelH() - 50;
        addRenderableWidget(CycleButton.onOffBuilder(tier.keepDefaultSounds)
                .withTooltip(v -> Tooltip.create(Component.literal("Spielt die eingebauten Sounds zusätzlich zu deinem eigenen ab")))
                .create(x, by, 170, 20, Component.literal("Standard-Sounds dazu"), (b, v) -> tier.keepDefaultSounds = v));
        addRenderableWidget(Button.builder(Component.literal("Ordner öffnen"), b -> Util.getPlatform().openPath(CustomSounds.dir()))
                .tooltip(Tooltip.create(Component.literal("Öffnet den Sound-Ordner. Leg dort .mp3, .ogg oder .wav Dateien rein.")))
                .bounds(x + 174, by, PANEL_W - 194, 20).build());
        addRenderableWidget(Button.builder(Component.literal("■ Stopp"), b -> CustomSounds.stopAll())
                .bounds(x, by + 24, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§a✔ Fertig"), b -> done())
                .bounds(x + PANEL_W - 120, by + 24, 100, 20).build());
    }

    private void done() {
        DonoAlertClient.config.save();
        minecraft.setScreen(parent);
    }

    /** Dateien ins Minecraft-Fenster ziehen = hochladen */
    @Override
    public void onFilesDrop(List<Path> paths) {
        int n = CustomSounds.importFiles(paths);
        if (n > 0) {
            List<String> before = files;
            rebuildWidgets();
            for (Path p : paths) {
                String name = p.getFileName().toString();
                if (files.contains(name) && CustomSounds.isSupported(p)) { tier.sound = name; break; }
            }
            rebuildWidgets();
            showStatus("§a" + n + " Sound" + (n == 1 ? "" : "s") + " hinzugefügt und ausgewählt");
            if (before.size() != files.size()) DonoAlertClient.config.save();
        } else {
            showStatus("§cNur .mp3, .ogg oder .wav Dateien");
        }
    }

    private void showStatus(String s) {
        status = s;
        statusUntil = System.currentTimeMillis() + 3000;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (files.size() > visible && sy != 0) {
            int before = scroll;
            scroll = Mth.clamp(scroll - (int) Math.signum(sy), 0, files.size() - visible);
            if (before != scroll) rebuildWidgets();
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (parent != null) parent.renderBackground(g, mouseX, mouseY, delta);
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        float t = System.currentTimeMillis() / 1000f;
        float open = AlertRenderer.easeOutBack(AlertRenderer.clamp((System.currentTimeMillis() - openTime) / 300f));
        int px = px(), py = py(), ph = panelH();
        int grow = (int) ((1 - open) * 20);
        g.fill(px - 2 + grow, py - 2 + grow, px + PANEL_W + 2 - grow, py + ph + 2 - grow, DonoConfigScreen.GOLD);
        g.fillGradient(px + grow, py + grow, px + PANEL_W - grow, py + ph - grow, 0xFF3A2414, 0xFF22150C);

        // Lautsprecher-Wellen-Animation
        int c = DonoConfigScreen.GOLD_LIGHT;
        g.drawString(font, "♪ Sound für Stufe ab " + DonationParser.format(tier.threshold, DonoAlertClient.config), px + 12, py + 10, c, true);
        for (int i = 0; i < 12; i++) {
            float h = 2 + Math.abs((float) Math.sin(t * 6 + i * 0.7f)) * 8;
            int bx = px + PANEL_W - 70 + i * 5;
            g.fill(bx, (int) (py + 18 - h), bx + 3, py + 18, AlertRenderer.argb(0.8f, AlertRenderer.hsv((i / 12f + t * 0.2f) % 1f, 0.5f, 1f) & 0xFFFFFF));
        }
        g.drawString(font, "Zieh eine .mp3 / .ogg / .wav Datei ins", px + 12, py + 26, DonoConfigScreen.CREAM, false);
        g.drawString(font, "Minecraft-Fenster, um sie hochzuladen!", px + 12, py + 37, DonoConfigScreen.CREAM, false);
        if (files.isEmpty()) {
            g.drawCenteredString(font, "Noch keine Sounds hochgeladen", px + PANEL_W / 2, py + 56 + ROW + 8, DonoConfigScreen.MUTED);
        }
        super.render(g, mouseX, mouseY, delta);
        if (System.currentTimeMillis() < statusUntil) {
            int w = font.width(status) + 12;
            g.fill(width / 2 - w / 2, py + ph + 4, width / 2 + w / 2, py + ph + 18, 0xE0000000);
            g.drawCenteredString(font, status, width / 2, py + ph + 7, 0xFFFFFFFF);
        }
    }

    private static String shorten(String s, int max) { return s.length() <= max ? s : s.substring(0, max - 1) + "…"; }

    @Override
    public void onClose() { done(); }
}
