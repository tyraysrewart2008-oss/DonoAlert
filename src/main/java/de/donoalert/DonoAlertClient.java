package de.donoalert;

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
import com.mojang.blaze3d.platform.InputConstants;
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

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class DonoAlertClient implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("DonoAlert");
    public static DonoConfig config;
    public static final DonationParser PARSER = new DonationParser();
    public static final AlertRenderer RENDERER = new AlertRenderer();

    private record Scheduled(long at, Runnable action) {}
    private static final List<Scheduled> SCHEDULED = new ArrayList<>();

    private static KeyMapping menuKey;
    private static boolean openMenuNextTick = false;
    private static String lastKey = "";
    private static long lastTime = 0;

    @Override
    public void onInitializeClient() {
        config = DonoConfig.load();
        PARSER.load(config);

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> onServerMessage(message.getString(), overlay));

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
                        .then(literal("demo").executes(ctx -> { playDemo(); return 1; }))
                        .then(literal("debug").executes(ctx -> {
                            config.debug = !config.debug;
                            config.save();
                            ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Debug: " + (config.debug ? "AN - jede Server-Nachricht wird angezeigt" : "AUS")).withStyle(ChatFormatting.GOLD));
                            return 1;
                        }))
                        .then(literal("reload").executes(ctx -> {
                            reloadConfig();
                            ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Config neu geladen (" + config.patterns.size() + " Patterns)").withStyle(ChatFormatting.GREEN));
                            return 1;
                        }))
                        .then(literal("reset").executes(ctx -> {
                            RENDERER.sessionTotal = 0;
                            RENDERER.clear();
                            ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Session zurueckgesetzt").withStyle(ChatFormatting.GREEN));
                            return 1;
                        }))
        ));

        LOG.info("[DonoAlert] geladen - {} Patterns", config.patterns.size());
    }

    public static void reloadConfig() {
        config = DonoConfig.load();
        PARSER.load(config);
    }

    /** Spielt jede Stufe einmal ab (grosse Animationen laufen nacheinander). */
    public static void playDemo() {
        String[] names = {"Kleiner_Fan", "Unterstuetzer", "Grosszuegig", "Millionaer", "Ultra_Boss", "LEGENDE"};
        long delay = 0;
        for (Donation.Tier t : Donation.Tier.values()) {
            double amount = Math.max(1, config.tier(t).threshold) * 1.5;
            String name = names[t.ordinal()];
            schedule(delay, () -> trigger(name, amount));
            delay += t.ordinal() < 2 ? 1500 : 400;
        }
    }

    private static int test(CommandContext<FabricClientCommandSource> ctx, String name) {
        try {
            double amount = DonationParser.parseAmount(StringArgumentType.getString(ctx, "betrag"));
            trigger(name, amount);
        } catch (Exception e) {
            ctx.getSource().sendError(Component.literal("Ungueltiger Betrag, z.B. 5000, 100k, 1.5m"));
        }
        return 1;
    }

    private static void onServerMessage(String raw, boolean overlay) {
        Object[] res = PARSER.parse(raw);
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
        // Doppelte Nachricht (Chat + Actionbar) ignorieren
        String key = player.toLowerCase() + "|" + amount;
        long now = System.currentTimeMillis();
        if (key.equals(lastKey) && now - lastTime < (overlay ? 3000 : 400)) return;
        lastKey = key;
        lastTime = now;
        trigger(player, amount);
    }

    public static void trigger(String player, double amount) {
        Donation.Tier tier = config.tierFor(amount);
        if (tier == null) return;
        Donation d = new Donation(player, amount, tier);
        RENDERER.add(d);
        switch (d.tier()) {
            case SMALL -> {
                sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f, 0.8f);
                sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 1f);
            }
            case MEDIUM -> {
                sound(SoundEvents.PLAYER_LEVELUP, 1.4f, 0.8f);
                schedule(150, () -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6f, 1f));
                schedule(300, () -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.9f, 1f));
            }
            default -> { /* Sound kommt, wenn die grosse Animation startet */ }
        }
    }

    /** Wird vom Renderer aufgerufen, wenn eine grosse Animation tatsaechlich startet. */
    static void onBigStart(Donation d) {
        Minecraft mc = Minecraft.getInstance();
        switch (d.tier()) {
            case LEGENDARY -> {
                // Herzschlag-Aufbau ...
                sound(SoundEvents.WARDEN_HEARTBEAT, 0.8f, 1f);
                schedule(450, () -> sound(SoundEvents.WARDEN_HEARTBEAT, 0.9f, 1f));
                schedule(850, () -> sound(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 1f));
                schedule(1000, () -> sound(SoundEvents.BEACON_POWER_SELECT, 0.6f, 1f));
                // ... dann die Explosion
                schedule(1200, () -> {
                    sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.8f, 0.8f);
                    sound(SoundEvents.ENDER_DRAGON_GROWL, 1.0f, 0.6f);
                    sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                    sound(SoundEvents.TOTEM_USE, 1f, 1f);
                    sound(SoundEvents.GENERIC_EXPLODE.value(), 0.7f, 0.7f);
                    totem(mc, 60);
                });
                schedule(2400, () -> { sound(SoundEvents.TOTEM_USE, 1.2f, 0.8f); totem(mc, 40); });
                schedule(1600, () -> sound(SoundEvents.RAID_HORN.value(), 1.2f, 0.5f));
                for (int i = 0; i < 16; i++) {
                    int idx = i;
                    schedule(1700 + i * 600L, () -> {
                        sound(idx % 2 == 0 ? SoundEvents.FIREWORK_ROCKET_LARGE_BLAST : SoundEvents.FIREWORK_ROCKET_BLAST, 0.85f + (idx % 4) * 0.1f, 0.9f);
                        schedule(260, () -> sound(SoundEvents.FIREWORK_ROCKET_TWINKLE, 1f, 0.7f));
                    });
                }
                arpeggio(1300, 10, 90, 0.9f, 0.12f);
                schedule(2600, () -> sound(SoundEvents.PLAYER_LEVELUP, 0.8f, 1f));
                schedule(4000, () -> sound(SoundEvents.PLAYER_LEVELUP, 1.0f, 1f));
            }
            case ULTRA -> {
                sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 1.1f, 0.7f);
                schedule(220, () -> sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 1.3f, 0.5f));
                schedule(600, () -> {
                    sound(SoundEvents.BEACON_ACTIVATE, 1.2f, 1f);
                    sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.1f, 1f);
                    sound(SoundEvents.TOTEM_USE, 1.1f, 0.9f);
                    totem(mc, 40);
                });
                for (int i = 0; i < 8; i++) {
                    int idx = i;
                    schedule(1000 + i * 500L, () -> sound(idx % 2 == 0 ? SoundEvents.FIREWORK_ROCKET_LARGE_BLAST : SoundEvents.FIREWORK_ROCKET_BLAST, 1f + idx * 0.04f, 0.9f));
                }
                arpeggio(700, 8, 100, 1.0f, 0.12f);
                schedule(1800, () -> sound(SoundEvents.PLAYER_LEVELUP, 1.1f, 1f));
            }
            case MEGA -> {
                sound(SoundEvents.TOTEM_USE, 1f, 1f);
                sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                totem(mc, 40);
                for (int i = 0; i < 8; i++) {
                    int idx = i;
                    schedule(400 + i * 420L, () -> {
                        sound(idx % 2 == 0 ? SoundEvents.FIREWORK_ROCKET_LARGE_BLAST : SoundEvents.FIREWORK_ROCKET_BLAST, 0.9f + idx * 0.05f, 1f);
                        schedule(250, () -> sound(SoundEvents.FIREWORK_ROCKET_TWINKLE, 1f, 0.8f));
                    });
                }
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
        SCHEDULED.add(new Scheduled(System.currentTimeMillis() + delayMs, r));
    }

    static void sound(SoundEvent event, float pitch, float volume) {
        if (!config.sounds) return;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume * config.volume));
    }
}
