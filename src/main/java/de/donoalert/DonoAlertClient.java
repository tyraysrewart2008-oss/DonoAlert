package de.donoalert;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

    private static String lastKey = "";
    private static long lastTime = 0;

    @Override
    public void onInitializeClient() {
        config = DonoConfig.load();
        PARSER.load(config);

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> onServerMessage(message.getString(), overlay));

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("donoalert", "alerts"), RENDERER::render);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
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
                        .then(literal("test")
                                .then(argument("betrag", StringArgumentType.word())
                                        .executes(ctx -> test(ctx, "TestSpieler"))
                                        .then(argument("name", StringArgumentType.word())
                                                .executes(ctx -> test(ctx, StringArgumentType.getString(ctx, "name"))))))
                        .then(literal("demo").executes(ctx -> {
                            schedule(0, () -> trigger("Kleiner_Fan", 500));
                            schedule(1500, () -> trigger("Unterstuetzer", 25_000));
                            schedule(3000, () -> trigger("Grosszuegig", 150_000));
                            schedule(8500, () -> trigger("Millionaer", 2_500_000));
                            return 1;
                        }))
                        .then(literal("debug").executes(ctx -> {
                            config.debug = !config.debug;
                            config.save();
                            ctx.getSource().sendFeedback(Component.literal("[DonoAlert] Debug: " + (config.debug ? "AN - jede Server-Nachricht wird angezeigt" : "AUS")).withStyle(ChatFormatting.GOLD));
                            return 1;
                        }))
                        .then(literal("reload").executes(ctx -> {
                            config = DonoConfig.load();
                            PARSER.load(config);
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
        if (amount < config.minAmount) return;
        Donation d = new Donation(player, amount, config.tierFor(amount));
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
        if (d.tier() == Donation.Tier.MEGA) {
            sound(SoundEvents.TOTEM_USE, 1f, 1f);
            sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            if (config.totemAnimationForMega) mc.gameRenderer.displayItemActivation(new ItemStack(Items.TOTEM_OF_UNDYING));
            if (mc.player != null) mc.particleEngine.createTrackingEmitter(mc.player, ParticleTypes.TOTEM_OF_UNDYING, 40);
            for (int i = 0; i < 8; i++) {
                int idx = i;
                schedule(400 + i * 420L, () -> {
                    sound(idx % 2 == 0 ? SoundEvents.FIREWORK_ROCKET_LARGE_BLAST : SoundEvents.FIREWORK_ROCKET_BLAST, 0.9f + idx * 0.05f, 1f);
                    schedule(250, () -> sound(SoundEvents.FIREWORK_ROCKET_TWINKLE, 1f, 0.8f));
                });
            }
            for (int i = 0; i < 6; i++) {
                float p = 1.0f + i * 0.15f;
                schedule(200 + i * 120L, () -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, p, 1f));
            }
            schedule(1500, () -> sound(SoundEvents.PLAYER_LEVELUP, 1f, 1f));
        } else {
            sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.1f, 1f);
            sound(SoundEvents.PLAYER_LEVELUP, 1.2f, 1f);
            if (mc.player != null) mc.particleEngine.createTrackingEmitter(mc.player, ParticleTypes.HAPPY_VILLAGER, 20);
            for (int i = 0; i < 5; i++) {
                float p = 1.0f + i * 0.2f;
                schedule(150 + i * 110L, () -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, p, 1f));
            }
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
