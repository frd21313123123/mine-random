package com.speedrun.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.util.*;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class LanSpeedrun implements ModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("speedrun-lan");
    // All values are read/written on the integrated server's game thread.
    private static final Map<MinecraftServer, Session> GAMES = new WeakHashMap<>();
    private static List<Item> goals() { return List.of(Items.DIAMOND, Items.SHEARS, Items.COMPASS, Items.CLOCK,
            Items.PUMPKIN_PIE, Items.CAKE, Items.SADDLE, Items.BOOK, Items.BRICK, Items.PAPER,
            Items.BOWL, Items.FLOWER_POT, Items.ANVIL, Items.SHIELD, Items.GLASS_BOTTLE, Items.BUCKET,
            Items.LANTERN, Items.SPYGLASS, Items.FERMENTED_SPIDER_EYE, Items.PAINTING,
            Items.ITEM_FRAME, Items.LAPIS_LAZULI, Items.MAP, Items.GOLDEN_APPLE, Items.RABBIT_STEW,
            Items.COPPER_INGOT, Items.CAMPFIRE, Items.REDSTONE_TORCH, Items.BREAD, Items.ARROW); }

    @Override public void onInitialize() {
        HudNetworking.register();
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            dispatcher.register(literal("speedrun")
                    .requires(src -> !src.getServer().isDedicatedServer() && src.getPlayer() != null)
                    .executes(ctx -> help(ctx.getSource()))
                    .then(literal("join").executes(ctx -> join(ctx.getSource())))
                    .then(literal("leave").executes(ctx -> leave(ctx.getSource())))
                    .then(literal("status").executes(ctx -> state(ctx.getSource())))
                    .then(literal("start").requires(LanSpeedrun::owner)
                            .executes(ctx -> start(ctx.getSource(), "random"))
                            .then(argument("item", StringArgumentType.greedyString())
                                    .executes(ctx -> start(ctx.getSource(), StringArgumentType.getString(ctx, "item")))))
                    .then(literal("stop").requires(LanSpeedrun::owner).executes(ctx -> stop(ctx.getSource())))
                    .then(literal("pause").requires(LanSpeedrun::owner).executes(ctx -> pause(ctx.getSource(), true)))
                    .then(literal("resume").requires(LanSpeedrun::owner).executes(ctx -> pause(ctx.getSource(), false))));
        });
        // Keep the legacy hello channel, but LAN delivery follows Fabric's negotiated
        // receive capability, not a second handshake or a client's runner status.
        ServerPlayNetworking.registerGlobalReceiver(HudNetworking.HelloPayload.TYPE, (payload, context) -> {});

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var session = GAMES.get(server);
            if (session != null) session.tick();
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (!server.isDedicatedServer()) session(server).restore(handler.player);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var session = GAMES.get(server);
            if (session != null) {
                UUID id = handler.player.getUUID();
                session.lobby.remove(id);
                session.hud.disconnect(id);
                session.remove(handler.player, true);
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                var session = GAMES.get(player.level().getServer());
                if (session != null) session.remove(player, false);
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((previous, next, alive) -> {
            var server = next.level().getServer();
            var session = GAMES.get(server);
            if (session != null && !session.runners.contains(next.getUUID())) {
                server.execute(() -> session.restore(next));
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            var session = GAMES.remove(server);
            if (session != null) session.finish(null, "");
        });
    }

    private static boolean owner(CommandSourceStack src) {
        ServerPlayer player = src.getPlayer();
        return player != null && !src.getServer().isDedicatedServer() && src.getServer().isSingleplayerOwner(player.nameAndId());
    }

    private static Session session(MinecraftServer server) {
        return GAMES.computeIfAbsent(server, Session::new);
    }

    private static int help(CommandSourceStack src) {
        tell(src.getPlayer(), "Игрокам: /speedrun join, /speedrun leave, /speedrun status.",
                "Players: /speedrun join, /speedrun leave, /speedrun status.");
        if (owner(src)) tell(src.getPlayer(), "Ведущему: /speedrun start random, /speedrun pause, /speedrun resume, /speedrun stop.",
                "Host: /speedrun start random, /speedrun pause, /speedrun resume, /speedrun stop.");
        return 1;
    }

    private static int join(CommandSourceStack src) {
        var session = session(src.getServer());
        var p = src.getPlayer();
        if (session.clock != null) return tell(p, "Забег уже идёт.", "A run is already in progress.");
        if (Files.exists(LanSnapshot.file(src.getServer(), p.getUUID()))) {
            session.restore(p);
            if (Files.exists(LanSnapshot.file(src.getServer(), p.getUUID())))
                return tell(p, "Сначала нужно восстановить инвентарь.", "Restore your saved inventory first.");
        }
        session.lobby.add(p.getUUID());
        return tell(p, "Ты записался на следующий забег.", "You joined the next run.");
    }

    private static int leave(CommandSourceStack src) {
        var s = session(src.getServer());
        var p = src.getPlayer();
        s.lobby.remove(p.getUUID());
        s.remove(p, true);
        return tell(p, "Ты вышел из забега или лобби.", "You left the run or lobby.");
    }

    private static int state(CommandSourceStack src) {
        var s = session(src.getServer());
        return tell(src.getPlayer(), "Игроков: " + s.size(), "Players: " + s.size());
    }

    private static int start(CommandSourceStack src, String query) {
        if (!owner(src)) return 0;
        var s = session(src.getServer());
        var p = src.getPlayer();
        if (s.clock != null) return tell(p, "Забег уже идёт.", "A run is already in progress.");
        String key = query.trim().toLowerCase(Locale.ROOT);
        Item goal;
        List<Item> choices = List.of();
        if (key.equals("random") || key.equals("случайный")) {
            choices = goals().stream().filter(i -> i.isEnabled(p.level().enabledFeatures())).toList();
            if (choices.isEmpty()) return tell(p, "Нет доступных предметов.", "No eligible items.");
            goal = choices.get(s.random.nextInt(choices.size()));
        } else {
            Identifier id = Identifier.tryParse(key);
            goal = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
        }
        if (goal == null || goal == Items.AIR || goal == Items.BEDROCK || goal == Items.BARRIER || !goal.isEnabled(p.level().enabledFeatures())) {
            return tell(p, "Неизвестный или недоступный предмет.", "Unknown or unavailable item.");
        }
        return s.begin(p, goal, choices);
    }

    private static int stop(CommandSourceStack src) {
        if (!owner(src)) return 0;
        var s = session(src.getServer());
        if (s.clock == null) return tell(src.getPlayer(), "Забег не запущен.", "No run is active.");
        s.finish(null, "");
        return tell(src.getPlayer(), "Забег остановлен.", "Run stopped.");
    }

    private static int pause(CommandSourceStack src, boolean pause) {
        if (!owner(src)) return 0;
        var s = session(src.getServer());
        if (s.clock == null) return tell(src.getPlayer(), "Забег не запущен.", "No run is active.");
        if ((s.clock.phase() == HudState.PAUSED) == pause) return 0;
        if (pause) {
            s.clock.pause(System.nanoTime());
            s.players().forEach(s::enterSpectator);
        } else {
            s.clock.resume(System.nanoTime());
            if (s.clock.phase() == HudState.RUNNING) s.players().forEach(s::returnToPlay);
        }
        s.updateHud();
        return 1;
    }

    private static boolean ru(ServerPlayer p) { return p.clientInformation().language().startsWith("ru"); }

    private static int tell(ServerPlayer p, String russian, String english) {
        if (p != null) p.sendSystemMessage(Component.literal(ru(p) ? russian : english));
        return 1;
    }

    /** Called after vanilla marks an inventory change; no inventory mutation inside the callback. */
    public static void inventoryChanged(ServerPlayer p) {
        Session s = GAMES.get(p.level().getServer());
        if (s != null) s.observe(p);
    }

    private static final class Session {
        final MinecraftServer server;
        final Random random = new Random();
        final Set<UUID> lobby = new LinkedHashSet<>();
        final Set<UUID> runners = new LinkedHashSet<>();
        final LanHudAudience hud = new LanHudAudience();
        final Map<UUID, Spot> returnSpots = new HashMap<>();
        final Set<UUID> rouletteActionBar = new HashSet<>();
        Item goal;
        LanRoulette<Item> roulette;
        LanRoundClock clock;
        UUID winner;
        String winningName;
        long winningElapsed;
        int initialCount;
        int ticks;

        Session(MinecraftServer server) { this.server = server; }

        List<ServerPlayer> players() {
            return runners.stream().map(server.getPlayerList()::getPlayer).filter(Objects::nonNull).toList();
        }

        int size() { return clock == null ? lobby.size() : runners.size(); }

        int begin(ServerPlayer host, Item item, List<Item> choices) {
            lobby.add(host.getUUID());
            var selected = lobby.stream().map(server.getPlayerList()::getPlayer)
                    .filter(Objects::nonNull).filter(ServerPlayer::isAlive).toList();
            var saved = new ArrayList<ServerPlayer>();
            try {
                for (ServerPlayer p : selected) {
                    if (Files.exists(LanSnapshot.file(server, p.getUUID()))) {
                        throw new IllegalStateException("Player has an unrestored backup: " + p.getUUID());
                    }
                    p.closeContainer();
                    LanSnapshot.save(server, p);
                    saved.add(p);
                }
            } catch (Exception e) {
                LOG.error("Could not save LAN player inventories; run not started", e);
                for (var p : saved) removeBackup(p);
                return tell(host, "Не удалось сохранить инвентари. Забег не начат.", "Could not back up inventories. Run not started.");
            }
            if (saved.stream().noneMatch(p -> p.getUUID().equals(host.getUUID()))) {
                saved.forEach(this::removeBackup);
                return tell(host, "Хозяин мира должен быть жив.", "The host must be alive.");
            }
            goal = item;
            roulette = choices.isEmpty() ? null : new LanRoulette<>(choices, item, random);
            clock = new LanRoundClock(200);
            initialCount = saved.size();
            for (var p : saved) runners.add(p.getUUID());
            lobby.clear();
            try {
                saved.forEach(p -> {
                    enterSpectator(p);
                    LanSnapshot.begin(p);
                    if (roulette == null) announceGoal(p);
                });
            } catch (RuntimeException e) {
                LOG.error("Could not prepare LAN round; restoring players", e);
                finish(null, "");
                return tell(host, "Забег отменён.", "Run cancelled.");
            }
            updateHud();
            return 1;
        }

        private void announceGoal(ServerPlayer p) {
            p.sendSystemMessage(Component.literal(ru(p) ? "Цель: " : "Target: ")
                    .append(Component.translatable(goal.getDescriptionId())));
        }

        private record Spot(net.minecraft.server.level.ServerLevel level, double x, double y, double z, float yaw, float pitch) {}

        void enterSpectator(ServerPlayer p) {
            returnSpots.putIfAbsent(p.getUUID(), new Spot(p.level(), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot()));
            p.closeContainer();
            p.setGameMode(GameType.SPECTATOR);
        }

        void returnToSpot(ServerPlayer p) {
            Spot spot = returnSpots.remove(p.getUUID());
            if (spot != null && p.isAlive()) {
                p.teleportTo(spot.level, spot.x, spot.y, spot.z, Set.of(), spot.yaw, spot.pitch, true);
            }
        }

        void returnToPlay(ServerPlayer p) {
            returnToSpot(p);
            p.setGameMode(GameType.SURVIVAL);
        }

        void observe(ServerPlayer p) {
            if (clock == null || clock.phase() != HudState.RUNNING || winner != null
                    || !runners.contains(p.getUUID()) || !p.isAlive()) return;
            if (p.getInventory().contains(stack -> stack.is(goal))) {
                winner = p.getUUID();
                winningName = p.getGameProfile().name();
                winningElapsed = clock.elapsed(System.nanoTime());
            }
        }

        void tick() {
            if (roulette != null) {
                int oldFrame = roulette.frameMillis();
                Item oldCenter = roulette.center();
                if (clock.phase() != HudState.PAUSED && roulette.tick()) {
                    roulette = null;
                    players().forEach(this::announceGoal);
                    updateHud();
                } else if (oldFrame != roulette.frameMillis() || oldCenter != roulette.center() || ++ticks % 10 == 0) {
                    updateHud();
                }
                return;
            }
            if (clock != null) {
                if (clock.tick(System.nanoTime())) {
                    for (var p : players()) {
                        returnToPlay(p);
                        tell(p, "Старт!", "Go!");
                    }
                }
                if (clock.phase() == HudState.RUNNING) {
                    for (var p : players()) observe(p);
                    if (winner != null) finish(winningName, time(winningElapsed));
                }
            }
            if (++ticks % 10 == 0) updateHud();
        }

        void remove(ServerPlayer p, boolean restoreNow) {
            var id = p.getUUID();
            if (!runners.remove(id)) return;
            clearTab(p);
            clearRouletteBar(p);
            if (restoreNow) { returnToSpot(p); restore(p); }
            else returnSpots.remove(id);
            if (clock == null || winner != null) return;
            if (runners.isEmpty()) finish(null, "");
            else if (initialCount > 1 && clock.phase() == HudState.RUNNING && runners.size() == 1) {
                ServerPlayer survivor = server.getPlayerList().getPlayer(runners.iterator().next());
                if (survivor != null) finish(survivor.getGameProfile().name(), time(clock.elapsed(System.nanoTime())));
            }
        }

        void finish(String victor, String duration) {
            var participants = players();
            runners.clear();
            clock = null;
            goal = null;
            roulette = null;
            winner = null;
            winningName = null;
            for (var p : participants) {
                clearTab(p);
                returnToSpot(p);
                restore(p);
                if (victor != null) tell(p, "Победитель: " + victor + " (" + duration + ")",
                        "Winner: " + victor + " (" + duration + ")");
            }
            updateHud();
        }

        void restore(ServerPlayer p) {
            try {
                if (LanSnapshot.restore(server, p)) {
                    server.getPlayerList().saveAll();
                    if (server.getPlayerList().getPlayer(p.getUUID()) == p) {
                        Files.deleteIfExists(LanSnapshot.file(server, p.getUUID()));
                    }
                }
            } catch (Exception e) {
                LOG.error("Could not restore LAN inventory {}", p.getUUID(), e);
                tell(p, "Не удалось вернуть инвентарь. Резервная копия осталась в папке мира.",
                        "Could not restore inventory. The backup remains in the world folder.");
            }
        }

        void removeBackup(ServerPlayer p) {
            try { Files.deleteIfExists(LanSnapshot.file(server, p.getUUID())); }
            catch (Exception e) { LOG.warn("Could not clear unused LAN snapshot", e); }
        }

        void updateHud() {
            long elapsed = clock == null ? 0 : clock.elapsed(System.nanoTime());
            Item visibleItem = roulette == null ? goal : roulette.center();
            for (var p : players()) {
                boolean capable = ServerPlayNetworking.canSend(p, HudNetworking.StatePayload.TYPE);
                String label = roulette == null ? (ru(p) ? "Цель: " : "Target: ")
                        : roulette.revealed() ? (ru(p) ? "Выпало: " : "Selected: ")
                        : (ru(p) ? "Рулетка: " : "Roulette: ");
                var target = Component.literal(label).append(Component.translatable(visibleItem.getDescriptionId()));
                String display = switch (clock.phase()) {
                    case HudState.COUNTDOWN -> roulette == null
                            ? (ru(p) ? "Старт через " : "Starts in ") + clock.countdownSeconds()
                            : (ru(p) ? "Выбор цели" : "Choosing a target");
                    case HudState.PAUSED -> (ru(p) ? "Пауза  " : "Paused  ") + time(elapsed);
                    default -> time(elapsed);
                };
                p.connection.send(new ClientboundTabListPacket(target, Component.literal(display)));
                if (roulette != null && !capable) {
                    p.connection.send(new ClientboundSetActionBarTextPacket(target));
                    rouletteActionBar.add(p.getUUID());
                } else {
                    clearRouletteBar(p);
                }
            }

            HudState state = null;
            if (roulette != null) {
                int phase = clock.phase() == HudState.PAUSED ? HudState.ROULETTE_PAUSED
                        : roulette.revealed() ? HudState.REVEALED : HudState.ROLLING;
                String cards = String.join(",", roulette.cards().stream()
                        .map(item -> BuiltInRegistries.ITEM.getKey(item).toString()).toList());
                state = new HudState(phase, roulette.frameMillis(), visibleItem.getDescriptionId(), cards);
            } else if (clock != null) {
                state = new HudState(clock.phase(),
                        clock.phase() == HudState.COUNTDOWN ? clock.countdownSeconds() * 1000L : elapsed,
                        goal.getDescriptionId(), "");
            }
            // Participants and late-joining modded spectators see the same server-selected strip.
            for (var p : server.getPlayerList().getPlayers()) {
                boolean capable = ServerPlayNetworking.canSend(p, HudNetworking.StatePayload.TYPE);
                HudState packet = hud.next(p.getUUID(), capable, state);
                if (packet != null) {
                    ServerPlayNetworking.send(p, new HudNetworking.StatePayload(packet));
                }
                if (roulette == null) clearRouletteBar(p);
            }
        }

        private void clearRouletteBar(ServerPlayer p) {
            if (rouletteActionBar.remove(p.getUUID()) && p.connection != null) {
                p.connection.send(new ClientboundSetActionBarTextPacket(Component.empty()));
            }
        }

        private void clearTab(ServerPlayer p) {
            if (p.connection != null) p.connection.send(new ClientboundTabListPacket(Component.empty(), Component.empty()));
        }
    }

    private static String time(long millis) {
        long seconds = millis / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
