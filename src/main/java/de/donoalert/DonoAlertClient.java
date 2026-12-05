package de.donoalert;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class DonoAlertClient implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("DonoAlert");
    public static DonoConfig config;
    public static final DonationParser PARSER = new DonationParser();
    public static final AlertRenderer RENDERER = new AlertRenderer();
    public static Leaderboard TOP;
    private static final Random RANDOM = new Random();

    private record Scheduled(long at, Runnable action) {}
    private static final List<Scheduled> SCHEDULED = new ArrayList<>();

    private static KeyMapping menuKey;
    private static boolean openMenuNextTick = false;
    private static String lastKey = "";
    private static long lastTime = 0;

    @Override
    public void onInitializeClient() {
        config = DonoConfig.load();
        TOP = Leaderboard.load();
        PARSER.load(config);

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> safeOnMessage(message.getString(), overlay));
        // Manche Server schicken Zahlungen als Chat-Nachricht
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> safeOnMessage(message.getString(), false));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("donoalert", "alerts"), RENDERER::render);

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("donoalert", "main"));
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.donoalert.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (menuKey.consumeClick()) {
                if (client.screen == null) client.setScreen(new DonoConfigScreen(null));
            }
            if (openMenuNextTick) {
                openMenuNextTick = false;
                client.setScreen(new DonoConfigScreen(null));
            }
            long now = System.currentTimeMillis();
            List<Runnable> due = new ArrayList<>();
            for (Iterator<Scheduled> it = SCHEDULED.iterator(); it.hasNext(); ) {
                Scheduled s = it.next();
                if (now >= s.at()) { due.add(s.action()); it.remove(); }
            }
            due.forEach(Runnable::run);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                literal("donoalert")
                        .executes(ctx -> { openMenuNextTick = true; return 1; })
                        .then(literal("menu").executes(ctx -> { openMenuNextTick = true; return 1; }))
                        .then(literal("test")
                                .then(argument("betrag", StringArgumentType.word())
                                        .executes(ctx -> test(ctx, "TestSpieler"))
                                        .then(argument("name", StringArgumentType.word())
                                                .executes(ctx -> test(ctx, StringArgumentType.getString(ctx, "name"))))))
                        .then(literal("an").executes(ctx -> {
                            setEnabled(true);
                            ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Mod ist jetzt AN").withStyle(ChatFormatting.GREEN));
                            return 1;
                        }))
                        .then(literal("aus").executes(ctx -> {
                            setEnabled(false);
                            ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Mod ist jetzt AUS - Zahlungen werden ignoriert").withStyle(ChatFormatting.RED));
                            return 1;
                        }))
                        .then(literal("demo").executes(ctx -> { playDemo(); return 1; }))
                        .then(literal("top").executes(ctx -> {
                            List<Leaderboard.Entry> list = TOP.sorted();
                            if (list.isEmpty()) {
                                ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Die Top-Liste ist noch leer").withStyle(ChatFormatting.GRAY));
                                return 1;
                            }
                            ctx.getSource().sendFeedback(Component.literal("===== Top-Spender =====").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
                            for (int i = 0; i < Math.min(10, list.size()); i++) {
                                Leaderboard.Entry e = list.get(i);
                                ChatFormatting c = i == 0 ? ChatFormatting.GOLD : i == 1 ? ChatFormatting.WHITE : i == 2 ? ChatFormatting.RED : ChatFormatting.GRAY;
                                ctx.getSource().sendFeedback(Component.literal("#" + (i + 1) + "  " + e.name + "  -  " + DonationParser.format(e.total, config)
                                        + "  (" + e.count + "x)").withStyle(c));
                            }
                            return 1;
                        }))
                        .then(literal("debug").executes(ctx -> {
                            config.debug = !config.debug;
                            config.save();
                            ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Debug: " + (config.debug ? "AN - jede Server-Nachricht wird angezeigt" : "AUS")).withStyle(ChatFormatting.GOLD));
                            return 1;
                        }))
                        .then(literal("reload").executes(ctx -> {
                            reloadConfig();
                            ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Config neu geladen (" + config.tiers.size() + " Stufen, " + config.patterns.size() + " Patterns)").withStyle(ChatFormatting.GREEN));
                            return 1;
                        }))
                        .then(literal("reset").executes(ctx -> {
                            RENDERER.sessionTotal = 0;
                            RENDERER.clear();
                            CustomSounds.stopAll();
                            ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Session zurueckgesetzt").withStyle(ChatFormatting.GREEN));
                            return 1;
                        }))
        ));

        LOG.info("[DonoAlert] SchokoBube's Payment Mod geladen - {} Stufen", config.tiers.size());
    }

    /** Name der Taste, mit der das Menue aufgeht (so wie in den Steuerungs-Einstellungen). */
    public static String menuKeyName() {
        if (menuKey == null || menuKey.isUnbound()) return "keine";
        return menuKey.getTranslatedKeyMessage().getString();
    }

    /** Zeigt eine Animation als Vorschau (z.B. im Template-Tab), unabhaengig von den Stufen. */
    public static void preview(AnimStyle style) {
        DonoConfig.TierSettings t = new DonoConfig.TierSettings(style.exampleAmount, style.defaultColor, style.defaultTitle, style);
        showDonation(new Donation("SchokoBube", style.exampleAmount, t));
    }

    public static void reloadConfig() {
        config = DonoConfig.load();
        PARSER.load(config);
    }

    /** Spielt jede Stufe einmal ab (grosse Animationen laufen nacheinander). */
    public static void playDemo() {
        String[] names = {"Kleiner_Fan", "Unterstuetzer", "Grosszuegig", "Millionaer", "Gluecksritter", "LEGENDE", "Weltraum_Gott"};
        long delay = 0;
        int i = 0;
        for (DonoConfig.TierSettings t : new ArrayList<>(config.tiers)) {
            double amount = Math.max(1, t.threshold);
            String name = names[Math.min(i, names.length - 1)];
            schedule(delay, () -> trigger(name, amount));
            delay += t.style.isBig() ? 400 : 1500;
            i++;
        }
    }

    /** Traegt eine Spende in die Top-Liste ein und kuendigt einen neuen Top-Spender an. */
    public static void recordTop(String player, double amount, boolean bigAnimation) {
        Leaderboard.Result r = TOP.record(player, amount);
        if (!r.newLeader() || !config.announceTopSpender) return;
        // Bei grossen Animationen erst etwas spaeter, damit sich nichts ueberschneidet
        long delay = bigAnimation ? 1800 : 700;
        String name = r.entry().name;
        double total = r.entry().total;
        String prev = r.previousLeader();
        schedule(delay, () -> {
            RENDERER.announceLeader(name, total, prev);
            sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.9f);
            schedule(250, () -> sound(SoundEvents.BELL_BLOCK, 1.5f, 0.7f));
        });
    }

    private static int test(CommandContext<FabricClientCommandSource> ctx, String name) {
        try {
            double amount = DonationParser.parseAmount(StringArgumentType.getString(ctx, "betrag"));
            DonoConfig.TierSettings tier = config.tierFor(amount);
            trigger(name, amount);
            if (config.topCountTests) recordTop(name, amount, tier != null && tier.style.isBig());
        } catch (Exception e) {
            ctx.getSource().sendError(Component.literal("Ungueltiger Betrag, z.B. 5000, 100k, 1.5m"));
        }
        return 1;
    }

    /** Stoppt alle laufenden Animationen und Sounds. */
    public static void stopAll() {
        RENDERER.clear();
        CustomSounds.stopAll();
        SCHEDULED.clear();
    }

    /** Schaltet die ganze Mod an oder aus. */
    public static void setEnabled(boolean on) {
        config.enabled = on;
        config.save();
        if (!on) {
            RENDERER.clear();
            CustomSounds.stopAll();
            SCHEDULED.clear();
        }
    }

    private static boolean isOnlinePlayer(String name) {
        Minecraft mc = Minecraft.getInstance();
        return mc.getConnection() != null && mc.getConnection().getPlayerInfo(name) != null;
    }

    /** Fehler duerfen das Erkennen weiterer Zahlungen nie stoppen. */
    private static void safeOnMessage(String raw, boolean overlay) {
        try {
            onServerMessage(raw, overlay);
        } catch (Throwable t) {
            LOG.error("[DonoAlert] Fehler beim Verarbeiten von: {}", raw, t);
        }
    }

    private static void onServerMessage(String raw, boolean overlay) {
        if (!config.enabled) return;
        Object[] res = PARSER.parse(raw, DonoAlertClient::isOnlinePlayer);
        if (config.debug) {
            String clean = DonationParser.clean(raw);
            LOG.info("[DonoAlert DEBUG] {}{}", overlay ? "(Actionbar) " : "", clean);
            Minecraft mc = Minecraft.getInstance();
            mc.gui.getChat().addMessage(Component.literal("[Dono-Debug] " + (res != null ? "ERKANNT: " : "kein Treffer: ") + clean)
                    .withStyle(res != null ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
        }
        if (res == null) return;
        String player = (String) res[0];
        double amount = (double) res[1];
        String key = player.toLowerCase() + "|" + amount;
        long now = System.currentTimeMillis();
        if (key.equals(lastKey) && now - lastTime < (overlay ? 3000 : 400)) return;
        lastKey = key;
        lastTime = now;
        DonoConfig.TierSettings tier = config.tierFor(amount);
        trigger(player, amount);
        try {
            recordTop(player, amount, tier != null && tier.style.isBig());
        } catch (Throwable t) {
            LOG.error("[DonoAlert] Top-Liste konnte nicht aktualisiert werden", t);
        }
    }

    /** Wenn true, werden die eingebauten Sounds stumm geschaltet (eigener Sound laeuft). */
    private static boolean muteDefaults = false;

    private static boolean hasCustomSound(DonoConfig.TierSettings t) {
        return t.sound != null && !t.sound.isBlank() && CustomSounds.exists(t.sound);
    }

    private static void playCustom(DonoConfig.TierSettings t) {
        if (config.sounds && hasCustomSound(t)) CustomSounds.play(t.sound, config.volume);
    }

    public static void trigger(String player, double amount) {
        DonoConfig.TierSettings tier = config.tierFor(amount);
        if (tier == null) return;
        showDonation(new Donation(player, amount, tier));
    }

    private static void showDonation(Donation d) {
        DonoConfig.TierSettings tier = d.tier();
        RENDERER.add(d);
        if (d.style().isBig()) return; // Sound kommt, wenn die grosse Animation startet
        playCustom(tier);
        muteDefaults = hasCustomSound(tier) && !tier.keepDefaultSounds;
        try {
            playSmallSounds(d);
        } finally {
            muteDefaults = false;
        }
    }

    private static void playSmallSounds(Donation d) {
        switch (d.style()) {
            case NONE -> {
                sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f, 0.8f);
                sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 1f);
            }
            case GLOW -> {
                sound(SoundEvents.PLAYER_LEVELUP, 1.4f, 0.8f);
                schedule(150, () -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6f, 1f));
                schedule(300, () -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.9f, 1f));
            }
            default -> { /* Sound kommt, wenn die grosse Animation startet */ }
        }
    }

    /** Wird vom Renderer aufgerufen, wenn eine grosse Animation tatsaechlich startet. */
    static void onBigStart(Donation d, String amountText) {
        playCustom(d.tier());
        muteDefaults = hasCustomSound(d.tier()) && !d.tier().keepDefaultSounds;
        try {
            playBigSounds(d, amountText);
        } finally {
            muteDefaults = false;
        }
    }

    private static void playBigSounds(Donation d, String amountText) {
        Minecraft mc = Minecraft.getInstance();
        switch (d.style()) {
            case GALAXY -> galaxySounds(mc);
            case LEGEND -> legendSounds(mc);
            case JACKPOT -> jackpotSounds(mc, amountText);
            case ROCKET -> {
                for (int i = 0; i < 3; i++) {
                    float p = 1.0f + i * 0.25f;
                    schedule(i * 400L, () -> sound(SoundEvents.NOTE_BLOCK_PLING.value(), p, 1f));
                }
                schedule(1150, () -> { sound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.6f, 1f); sound(SoundEvents.FIRECHARGE_USE, 0.7f, 0.7f); });
                schedule(1400, () -> sound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.8f, 0.8f));
                schedule(2600, () -> {
                    sound(SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 0.7f, 1f);
                    sound(SoundEvents.GENERIC_EXPLODE.value(), 1.2f, 0.6f);
                    sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                    totem(mc, 30);
                });
                schedule(2900, () -> sound(SoundEvents.FIREWORK_ROCKET_TWINKLE, 1f, 1f));
                fireworks(3100, 7, 450);
                arpeggio(2700, 8, 90, 1f, 0.12f);
            }
            case MONEY_RAIN -> {
                sound(SoundEvents.NOTE_BLOCK_BELL.value(), 1.8f, 1f);
                schedule(120, () -> sound(SoundEvents.NOTE_BLOCK_BELL.value(), 2.0f, 1f));
                schedule(150, () -> sound(SoundEvents.CHAIN_PLACE, 1.4f, 0.8f));
                schedule(600, () -> { sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.1f, 1f); sound(SoundEvents.BUNDLE_DROP_CONTENTS, 1f, 1f); });
                for (int i = 0; i < 26; i++) {
                    float p = 0.8f + RANDOM.nextFloat() * 0.6f;
                    schedule(300 + i * 160L, () -> sound(SoundEvents.BOOK_PAGE_TURN, p, 0.6f));
                }
                for (int i = 0; i < 30; i++) {
                    float p = 1f + RANDOM.nextFloat() * 0.8f;
                    schedule(650 + i * 90L, () -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, p, 0.6f));
                }
                schedule(1200, () -> sound(SoundEvents.PLAYER_LEVELUP, 1.2f, 1f));
            }
            case THUNDER -> {
                sound(SoundEvents.WEATHER_RAIN, 0.8f, 0.6f);
                schedule(2500, () -> sound(SoundEvents.WEATHER_RAIN, 0.8f, 0.5f));
                schedule(5000, () -> sound(SoundEvents.WEATHER_RAIN, 0.8f, 0.4f));
                long[] strikes = {450, 950, 1500, 2700, 3800, 5000, 6200, 7300};
                for (long ms : strikes) {
                    boolean main = ms == 1500;
                    schedule(ms, () -> {
                        sound(SoundEvents.LIGHTNING_BOLT_IMPACT, main ? 0.8f : 1.1f, main ? 1f : 0.6f);
                        sound(SoundEvents.LIGHTNING_BOLT_THUNDER, main ? 0.9f : 1.2f, main ? 0.9f : 0.4f);
                    });
                }
                schedule(1500, () -> { sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1f); totem(mc, 30); });
                arpeggio(1600, 8, 90, 1.1f, 0.12f);
            }
            case INFERNO -> {
                sound(SoundEvents.FIRECHARGE_USE, 0.6f, 1f);
                sound(SoundEvents.FIRE_AMBIENT, 1f, 1f);
                schedule(300, () -> sound(SoundEvents.BLAZE_SHOOT, 0.7f, 0.8f));
                schedule(800, () -> {
                    sound(SoundEvents.GENERIC_EXPLODE.value(), 0.9f, 0.6f);
                    sound(SoundEvents.BLAZE_SHOOT, 0.5f, 1f);
                    sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1f);
                    totem(mc, 30);
                });
                for (int i = 0; i < 18; i++) {
                    float p = 0.6f + RANDOM.nextFloat() * 0.8f;
                    schedule(900 + i * 330L, () -> sound(RANDOM.nextBoolean() ? SoundEvents.LAVA_POP : SoundEvents.FIRE_AMBIENT, p, 0.7f));
                }
                arpeggio(900, 8, 100, 0.8f, 0.1f);
            }
            case SCHOKO -> {
                sound(SoundEvents.HONEY_BLOCK_SLIDE, 0.6f, 1f);
                schedule(500, () -> sound(SoundEvents.SLIME_JUMP, 0.8f, 1f));
                schedule(1000, () -> {
                    sound(SoundEvents.SLIME_SQUISH, 0.7f, 1f);
                    sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.1f, 1f);
                    totem(mc, 30);
                });
                schedule(1200, () -> { sound(SoundEvents.GENERIC_EAT.value(), 1f, 1f); sound(SoundEvents.PLAYER_LEVELUP, 1.2f, 1f); });
                schedule(1450, () -> sound(SoundEvents.GENERIC_EAT.value(), 1.1f, 1f));
                schedule(1700, () -> sound(SoundEvents.GENERIC_EAT.value(), 0.9f, 1f));
                schedule(2600, () -> sound(SoundEvents.PLAYER_BURP, 1f, 1f));
                arpeggio(1100, 8, 90, 1.0f, 0.12f);
            }
            case PARTY -> {
                sound(SoundEvents.TOTEM_USE, 1f, 1f);
                sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                totem(mc, 40);
                fireworks(400, 8, 420);
                arpeggio(200, 6, 120, 1.0f, 0.15f);
                schedule(1500, () -> sound(SoundEvents.PLAYER_LEVELUP, 1f, 1f));
            }
            default -> {
                sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.1f, 1f);
                sound(SoundEvents.PLAYER_LEVELUP, 1.2f, 1f);
                if (mc.player != null) mc.particleEngine.createTrackingEmitter(mc.player, ParticleTypes.HAPPY_VILLAGER, 20);
                arpeggio(150, 5, 110, 1.0f, 0.2f);
            }
        }
    }

    private static void jackpotSounds(Minecraft mc, String amountText) {
        float[] stops = AlertRenderer.jackpotStops(amountText);
        float hit = AlertRenderer.jackpotHit(amountText);
        sound(SoundEvents.VAULT_OPEN_SHUTTER, 1f, 1f);
        schedule(450, () -> sound(SoundEvents.CHAIN_PLACE, 0.8f, 1f));
        schedule(750, () -> sound(SoundEvents.CHAIN_PLACE, 1.2f, 1f));
        // Walzen rattern
        long end = (long) (hit * 1000);
        for (long ms = 800; ms < end - 200; ms += 75) {
            float p = 1.4f + RANDOM.nextFloat() * 0.4f;
            schedule(ms, () -> sound(SoundEvents.UI_BUTTON_CLICK.value(), p, 0.35f));
        }
        // Jede Walze stoppt mit einem Ton, immer hoeher
        for (int i = 0; i < stops.length; i++) {
            float p = 0.8f + i * (1.2f / Math.max(1, stops.length));
            schedule((long) (stops[i] * 1000), () -> {
                sound(SoundEvents.NOTE_BLOCK_PLING.value(), p, 1f);
                sound(SoundEvents.CHAIN_PLACE, 1.6f, 0.6f);
            });
        }
        // JACKPOT!
        schedule(end, () -> {
            sound(SoundEvents.BELL_BLOCK, 1f, 1f);
            sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            sound(SoundEvents.PLAYER_LEVELUP, 1.3f, 1f);
            sound(SoundEvents.VAULT_EJECT_ITEM, 1f, 1f);
            totem(mc, 40);
        });
        schedule(end + 300, () -> sound(SoundEvents.BELL_BLOCK, 1.3f, 0.8f));
        // Muenz-Kaskade
        for (int i = 0; i < 45; i++) {
            float p = 0.9f + RANDOM.nextFloat() * 1.0f;
            schedule(end + 150 + i * 70L, () -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, p, 0.7f));
        }
        // Fanfare
        float[] fanfare = {1.0f, 1.26f, 1.5f, 2.0f, 1.5f, 2.0f};
        for (int i = 0; i < fanfare.length; i++) {
            float p = fanfare[i];
            schedule(end + 200 + i * 140L, () -> sound(SoundEvents.NOTE_BLOCK_BELL.value(), p, 0.9f));
        }
        fireworks(end + 900, 6, 900);
    }

    private static void legendSounds(Minecraft mc) {
        sound(SoundEvents.WARDEN_HEARTBEAT, 0.8f, 1f);
        schedule(450, () -> { sound(SoundEvents.WARDEN_HEARTBEAT, 0.9f, 1f); sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.7f, 1f); });
        schedule(850, () -> { sound(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 1f); sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.6f, 1f); });
        schedule(1200, () -> { sound(SoundEvents.WARDEN_HEARTBEAT, 1.1f, 1f); sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.5f, 1f); });
        // Lichtstrahl vom Himmel
        schedule(1400, () -> {
            sound(SoundEvents.BEACON_ACTIVATE, 0.8f, 1f);
            sound(SoundEvents.CONDUIT_ACTIVATE, 1f, 1f);
        });
        // Krone schlaegt ein
        schedule(2300, () -> {
            sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.8f, 0.8f);
            sound(SoundEvents.ENDER_DRAGON_GROWL, 1.0f, 0.6f);
            sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            sound(SoundEvents.TOTEM_USE, 1f, 1f);
            sound(SoundEvents.GENERIC_EXPLODE.value(), 0.7f, 0.7f);
            sound(SoundEvents.ANVIL_LAND, 0.5f, 0.5f);
            totem(mc, 60);
        });
        schedule(2700, () -> sound(SoundEvents.RAID_HORN.value(), 1.2f, 0.5f));
        schedule(3500, () -> { sound(SoundEvents.TOTEM_USE, 1.2f, 0.8f); totem(mc, 40); });
        fireworks(2900, 16, 600);
        arpeggio(2400, 10, 90, 0.9f, 0.12f);
        schedule(3700, () -> sound(SoundEvents.PLAYER_LEVELUP, 0.8f, 1f));
        schedule(5000, () -> sound(SoundEvents.PLAYER_LEVELUP, 1.0f, 1f));
    }

    private static void galaxySounds(Minecraft mc) {
        // Hyperraum-Sprung
        sound(SoundEvents.PORTAL_TRIGGER, 1.4f, 0.6f);
        sound(SoundEvents.BEACON_ACTIVATE, 0.5f, 1f);
        for (int i = 0; i < 8; i++) {
            float p = 0.6f + i * 0.12f;
            schedule(i * 230L, () -> sound(SoundEvents.ILLUSIONER_CAST_SPELL, p, 0.4f));
        }
        // Schwarzes Loch laedt auf
        for (int i = 0; i < 9; i++) {
            float p = 0.6f + i * 0.15f;
            schedule(2000 + i * 240L, () -> sound(SoundEvents.RESPAWN_ANCHOR_CHARGE, p, 0.8f));
        }
        schedule(2000, () -> sound(SoundEvents.TRIAL_SPAWNER_OMINOUS_ACTIVATE, 0.7f, 1f));
        schedule(3500, () -> sound(SoundEvents.ELDER_GUARDIAN_CURSE, 1.5f, 0.4f));
        // SUPERNOVA
        schedule(4200, () -> {
            sound(SoundEvents.ENDER_DRAGON_DEATH, 1.2f, 0.45f);
            sound(SoundEvents.END_PORTAL_SPAWN, 1f, 0.9f);
            sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.6f, 0.8f);
            sound(SoundEvents.GENERIC_EXPLODE.value(), 0.5f, 0.8f);
            sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1f);
            sound(SoundEvents.TOTEM_USE, 0.9f, 1f);
            totem(mc, 80);
        });
        schedule(5000, () -> { sound(SoundEvents.TOTEM_USE, 1.1f, 0.8f); totem(mc, 40); });
        schedule(5800, () -> { sound(SoundEvents.TOTEM_USE, 1.3f, 0.8f); totem(mc, 40); });
        fireworks(5100, 18, 600);
        arpeggio(4400, 14, 80, 0.7f, 0.1f);
        schedule(6000, () -> sound(SoundEvents.PLAYER_LEVELUP, 0.7f, 1f));
        schedule(7500, () -> sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1f, 1f));
    }

    private static void fireworks(long start, int count, long step) {
        for (int i = 0; i < count; i++) {
            int idx = i;
            schedule(start + i * step, () -> {
                sound(idx % 2 == 0 ? SoundEvents.FIREWORK_ROCKET_LARGE_BLAST : SoundEvents.FIREWORK_ROCKET_BLAST, 0.85f + (idx % 4) * 0.1f, 0.9f);
                schedule(260, () -> sound(SoundEvents.FIREWORK_ROCKET_TWINKLE, 1f, 0.7f));
            });
        }
    }

    private static void totem(Minecraft mc, int particles) {
        if (config.totemAnimation) mc.gameRenderer.displayItemActivation(new ItemStack(Items.TOTEM_OF_UNDYING));
        if (mc.player != null) mc.particleEngine.createTrackingEmitter(mc.player, ParticleTypes.TOTEM_OF_UNDYING, particles);
    }

    private static void arpeggio(long start, int count, long step, float basePitch, float pitchStep) {
        for (int i = 0; i < count; i++) {
            float p = basePitch + i * pitchStep;
            schedule(start + i * step, () -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, p, 1f));
        }
    }

    static void schedule(long delayMs, Runnable r) {
        boolean muted = muteDefaults;
        SCHEDULED.add(new Scheduled(System.currentTimeMillis() + delayMs, () -> {
            boolean prev = muteDefaults;
            muteDefaults = muted;
            try { r.run(); } finally { muteDefaults = prev; }
        }));
    }

    static void sound(SoundEvent event, float pitch, float volume) {
        if (!config.sounds || muteDefaults) return;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume * config.volume));
    }
}
