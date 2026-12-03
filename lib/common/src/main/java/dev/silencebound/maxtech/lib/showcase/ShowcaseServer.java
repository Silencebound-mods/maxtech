package dev.silencebound.maxtech.lib.showcase;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.net.Payloads;
import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.platform.Platform;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The server side of the showcase: checks who may use it, handles the client's requests ({@link ShowcaseRequest}) and
 * sends each player their view ({@link ShowcaseState}). Every request is checked here: the player must be an op or in
 * creative, the station must exist and be available, the argument in range, and a player may send at most {@link #RATE}
 * requests a second. Also {@link Showcases}' service. Server thread.
 */
public final class ShowcaseServer implements Showcases.Service {
    /** Requests a player may send per {@link #WINDOW} ticks; more are dropped. */
    static final int RATE = 20;
    private static final int WINDOW = 20;
    private static final Map<UUID, long[]> RECENT = new HashMap<>();
    /** The station each player in screenshot mode has hidden the signs of. */
    private static final Map<UUID, ResourceLocation> SCREENSHOTS = new HashMap<>();
    private static volatile Consumer<ShowcaseState> client = state -> {
    };
    private static volatile BiConsumer<ServerPlayer, ShowcaseState> sender = Payloads::sendToPlayer;

    /** Registers the payloads, the service and the tick hooks; called once from {@link MaxtechLib#init}. */
    public static void register() {
        Payloads.registerToServer(MaxtechLib.MOD_ID, ShowcaseRequest.TYPE, ShowcaseRequest.CODEC, (request, player) -> {
            if (player instanceof ServerPlayer serverPlayer) {
                receive(request, serverPlayer);
            }
        });
        Payloads.registerToClient(MaxtechLib.MOD_ID, ShowcaseState.TYPE, ShowcaseState.CODEC,
                (state, player) -> client.accept(state));
        Showcases.setService(new ShowcaseServer());
        Platform.get().lifecycle().onCommonSetup(MaxtechLib.MOD_ID, Showcases::freeze);
        Platform.get().lifecycle().onServerTickEnd(SmokeTests::tick);
        Platform.get().lifecycle().onServerLevelTickEnd(Showroom::checkBackPad);
        Platform.get().lifecycle().onServerStopped(server -> {
            SmokeTests.stop();
            RECENT.clear();
            SCREENSHOTS.clear();
        });
    }

    /** Sets where states received on the client go; the client glue calls it. */
    public static void setClient(Consumer<ShowcaseState> handler) {
        client = handler;
    }

    /** Sets how states reach players; the loader glue skips clients without the channel (GameTest mock players). */
    public static void setSender(BiConsumer<ServerPlayer, ShowcaseState> send) {
        sender = send;
    }

    /** Whether {@code player} may use the showcase: an op or in creative. */
    public static boolean permitted(ServerPlayer player) {
        return player.hasPermissions(Commands.LEVEL_GAMEMASTERS) || player.isCreative();
    }

    /**
     * Handles one request from {@code player}'s client. Returns whether it was carried out; a refused or malformed
     * request changes nothing.
     */
    public static boolean receive(ShowcaseRequest request, ServerPlayer player) {
        if (!permitted(player)) {
            player.sendSystemMessage(Component.translatable(ShowcaseTexts.REFUSED));
            return false;
        }
        if (!withinRate(player)) {
            return false;
        }
        Optional<ShowcaseStation> station = request.station().flatMap(Showcases::station);
        if (request.station().isPresent() && (station.isEmpty() || !Showcases.available(station.get()))) {
            return false;
        }
        int arg = request.arg();
        return switch (request.action()) {
            case ShowcaseRequest.OPEN -> {
                sendState(player, ShowcaseState.MENU, request.station());
                yield true;
            }
            case ShowcaseRequest.REFRESH -> {
                sendState(player, ShowcaseState.NONE, Optional.empty());
                yield true;
            }
            case ShowcaseRequest.CHECKLIST -> {
                if (station.isEmpty()) {
                    yield false;
                }
                sendState(player, ShowcaseState.CHECKLIST, request.station());
                yield true;
            }
            case ShowcaseRequest.BUILD -> station.isPresent() && visit(player, station.get(), true);
            case ShowcaseRequest.GOTO -> station.isPresent() && visit(player, station.get(), false);
            case ShowcaseRequest.NEXT -> station.isPresent() && visit(player, next(station.get()), false);
            case ShowcaseRequest.RESET -> station.isPresent() && reset(player.server, station.get(), player);
            case ShowcaseRequest.GIVE -> station.isPresent() && give(player, station.get());
            case ShowcaseRequest.TICK -> station.isPresent() && tick(player, station.get(), arg);
            case ShowcaseRequest.TEST -> test(player, station, arg);
            case ShowcaseRequest.LEAVE -> {
                screenshot(player, Optional.empty(), false);
                boolean left = Showroom.leave(player);
                if (!left) {
                    player.sendSystemMessage(Component.translatable(ShowcaseTexts.NOT_IN_HALL));
                }
                yield left;
            }
            case ShowcaseRequest.CAMERA -> station.isPresent() && camera(player, station.get(), arg);
            case ShowcaseRequest.SCREENSHOT -> arg >= 0 && arg <= 1 && screenshot(player, station, arg == 1);
            case ShowcaseRequest.RESET_STEPS -> resetSteps(player);
            default -> false;
        };
    }

    private static boolean withinRate(ServerPlayer player) {
        long now = player.server.getTickCount();
        long[] window = RECENT.computeIfAbsent(player.getUUID(), id -> new long[2]);
        if (now - window[0] >= WINDOW) {
            window[0] = now;
            window[1] = 0;
        }
        return ++window[1] <= RATE;
    }

    /** Takes the player to the station, building it when {@code rebuild} or when it is stale; marks it seen. */
    static boolean visit(ServerPlayer player, ShowcaseStation station, boolean rebuild) {
        Optional<Showroom.Hall> hall = Showroom.hall(player.server);
        if (hall.isEmpty()) {
            player.sendSystemMessage(Component.translatable(ShowcaseTexts.NO_HALL));
            return false;
        }
        Showroom.ensure(hall.get());
        Optional<Showroom.Built> built = rebuild
                ? Optional.of(Showroom.build(hall.get(), station, player))
                : Showroom.buildIfStale(hall.get(), station, player);
        Showroom.toStation(hall.get(), player, station);
        ShowcasePlayer.save(player, ShowcasePlayer.of(player).withSeen(station.id(), station.version()));
        built.ifPresent(result -> warn(player, result.pad().warnings));
        sendState(player, ShowcaseState.NONE, Optional.of(station.id()));
        return true;
    }

    private static boolean reset(MinecraftServer server, ShowcaseStation station, @Nullable ServerPlayer player) {
        Optional<Showroom.Hall> hall = Showroom.hall(server);
        if (hall.isEmpty()) {
            if (player != null) {
                player.sendSystemMessage(Component.translatable(ShowcaseTexts.NO_HALL));
            }
            return false;
        }
        Showroom.ensure(hall.get());
        Showroom.Built built = Showroom.build(hall.get(), station, player);
        if (player != null) {
            player.sendSystemMessage(Component.translatable(ShowcaseTexts.RESET, station.title()));
            warn(player, built.pad().warnings);
            sendState(player, ShowcaseState.NONE, Optional.of(station.id()));
        }
        return true;
    }

    private static boolean give(ServerPlayer player, ShowcaseStation station) {
        for (ItemStack stack : station.items()) {
            if (!player.getInventory().add(stack) && !stack.isEmpty()) {
                player.drop(stack, false);
            }
        }
        player.sendSystemMessage(Component.translatable(ShowcaseTexts.GIVEN, station.title()));
        return true;
    }

    private static boolean tick(ServerPlayer player, ShowcaseStation station, int arg) {
        int steps = Math.min(station.steps().size(), ShowcasePlayer.MAX_STEPS);
        int step = Math.abs(arg);
        if (step < 1 || step > steps) {
            return false;
        }
        ShowcasePlayer.save(player,
                ShowcasePlayer.of(player).withTick(station.id(), station.version(), step - 1, arg > 0));
        sendState(player, ShowcaseState.NONE, Optional.of(station.id()));
        return true;
    }

    private static boolean test(ServerPlayer player, Optional<ShowcaseStation> station, int flags) {
        if (flags < 0 || flags > (ShowcaseRequest.CONFIRMED | ShowcaseRequest.FAILED_ONLY)) {
            return false;
        }
        Optional<Showroom.Hall> hall = Showroom.hall(player.server);
        if (hall.isEmpty()) {
            player.sendSystemMessage(Component.translatable(ShowcaseTexts.NO_HALL));
            return false;
        }
        if (SmokeTests.running()) {
            player.sendSystemMessage(Component.translatable(ShowcaseTexts.TEST_BUSY));
            return false;
        }
        int others = Showroom.others(hall.get(), player);
        if (others > 0 && (flags & ShowcaseRequest.CONFIRMED) == 0) {
            sendState(player, ShowcaseState.CONFIRM, station.map(ShowcaseStation::id));
            return false;
        }
        List<ShowcaseStation> stations = new ArrayList<>();
        if (station.isPresent()) {
            stations.add(station.get());
        } else {
            HallData data = hall.get().data();
            for (ShowcaseStation each : Showcases.stations()) {
                boolean failed = data.result(each.id()).map(r -> r.status() == HallData.Result.FAIL).orElse(false);
                if ((flags & ShowcaseRequest.FAILED_ONLY) == 0 || failed) {
                    stations.add(each);
                }
            }
        }
        SmokeTests.start(hall.get(), stations, player);
        player.sendSystemMessage(Component.translatable(ShowcaseTexts.TEST_STARTED, stations.size()));
        sendState(player, ShowcaseState.RESULTS, Optional.empty());
        return true;
    }

    private static boolean camera(ServerPlayer player, ShowcaseStation station, int index) {
        if (index < 0 || index >= station.cameras().size()) {
            return false;
        }
        Optional<Showroom.Hall> hall = Showroom.hall(player.server);
        if (hall.isEmpty()) {
            return false;
        }
        Showroom.ensure(hall.get());
        Showroom.buildIfStale(hall.get(), station, player);
        if (SCREENSHOTS.containsKey(player.getUUID())) {
            screenshot(player, Optional.of(station), true);
        }
        Showroom.toCamera(hall.get(), player, station, index);
        sendState(player, ShowcaseState.NONE, Optional.of(station.id()));
        return true;
    }

    /**
     * Turns the player's screenshot mode on (hiding the sign, post and markers of {@code station}, if given) or off
     * (putting back what they hid).
     */
    static boolean screenshot(ServerPlayer player, Optional<ShowcaseStation> station, boolean on) {
        Optional<Showroom.Hall> hall = Showroom.hall(player.server);
        ResourceLocation previous = SCREENSHOTS.remove(player.getUUID());
        if (hall.isEmpty()) {
            return false;
        }
        if (previous != null && (!on || station.isEmpty() || !station.get().id().equals(previous))) {
            Showcases.station(previous).ifPresent(old -> Showroom.hideSigns(hall.get(), old, false));
        }
        if (on) {
            SCREENSHOTS.put(player.getUUID(), station.map(ShowcaseStation::id).orElse(MaxtechLib.id("none")));
            station.ifPresent(target -> Showroom.hideSigns(hall.get(), target, true));
        }
        sendState(player, ShowcaseState.NONE, station.map(ShowcaseStation::id));
        return true;
    }

    private static boolean resetSteps(ServerPlayer player) {
        if (!ShowcaseEnvironment.dev()) {
            player.sendSystemMessage(Component.translatable(ShowcaseTexts.DEV_ONLY));
            return false;
        }
        ShowcasePlayer.save(player, ShowcasePlayer.of(player).withoutTicks());
        player.sendSystemMessage(Component.translatable(ShowcaseTexts.STEPS_RESET));
        sendState(player, ShowcaseState.NONE, Optional.empty());
        return true;
    }

    /** The next available station after {@code station} in registration order, wrapping round. */
    private static ShowcaseStation next(ShowcaseStation station) {
        List<ShowcaseStation> available = Showcases.available();
        int index = available.indexOf(station);
        return available.get((index + 1) % available.size());
    }

    private static void warn(ServerPlayer player, List<String> warnings) {
        for (String warning : warnings) {
            player.sendSystemMessage(Component.translatable(ShowcaseTexts.WARNING, warning));
        }
    }

    /**
     * A player used the block at {@code pos}: the hub's lectern opens the menu, a pad's checklist post the station's
     * checklist. Returns whether it was one of those, so the use does nothing else.
     */
    public static boolean useBlock(ServerPlayer player, BlockPos pos) {
        Optional<Showroom.Hall> hall = Showroom.hall(player.server);
        if (hall.isEmpty() || !hall.get().contains(player)) {
            return false;
        }
        Optional<ResourceLocation> station = Optional.empty();
        if (!pos.equals(hall.get().origin().offset(HallLayout.LECTERN))) {
            station = hall.get().stationAt(pos);
            Optional<BlockPos> pad = station.flatMap(hall.get()::pad);
            if (pad.isEmpty() || !pos.equals(pad.get().offset(PadTemplate.POST_X, 0, 0))) {
                return false;
            }
        }
        if (permitted(player)) {
            sendState(player, station.isPresent() ? ShowcaseState.CHECKLIST : ShowcaseState.MENU, station);
        } else {
            player.sendSystemMessage(Component.translatable(ShowcaseTexts.REFUSED));
        }
        return true;
    }

    /** Puts back the signs a leaving player hid and forgets their rate window. */
    public static void forget(ServerPlayer player) {
        if (SCREENSHOTS.containsKey(player.getUUID())) {
            screenshot(player, Optional.empty(), false);
        }
        RECENT.remove(player.getUUID());
    }

    /** Sends {@code player} their view of the showcase, asking the client to open {@code open}. */
    public static void sendState(ServerPlayer player, int open) {
        sendState(player, open, Optional.empty());
    }

    static void sendState(ServerPlayer player, int open, Optional<ResourceLocation> focus) {
        sender.accept(player, state(player, open, focus));
    }

    /** {@code player}'s view of the showcase. */
    static ShowcaseState state(ServerPlayer player, int open, Optional<ResourceLocation> focus) {
        Optional<Showroom.Hall> hall = Showroom.hall(player.server);
        HallData data = hall.map(Showroom.Hall::data).orElse(null);
        ShowcasePlayer marks = ShowcasePlayer.of(player);
        List<ShowcaseState.Entry> entries = new ArrayList<>();
        for (ShowcaseStation station : Showcases.stations()) {
            int built = 0;
            int status = 0;
            int failStep = 0;
            Component message = Component.empty();
            BlockPos pad = BlockPos.ZERO;
            boolean hidden = false;
            if (data != null) {
                built = data.builtVersion(station.id());
                Optional<HallData.Result> result = data.result(station.id());
                if (result.isPresent()) {
                    status = result.get().status();
                    failStep = result.get().step();
                    message = result.get().message();
                }
                pad = hall.get().pad(station.id()).orElse(BlockPos.ZERO);
                hidden = data.hidden(station.id());
            }
            entries.add(new ShowcaseState.Entry(station.id(), built, marks.isNew(station.id(), station.version()),
                    marks.ticks(station.id(), station.version()), status, failStep, message, pad, hidden));
        }
        int[] progress = SmokeTests.progress().orElse(new int[]{-1, 0});
        long lastRun = data == null || data.lastRun() < 0 ? -1 : hall.get().level().getGameTime() - data.lastRun();
        return new ShowcaseState(open, focus, ShowcaseEnvironment.dev(), hall.map(h -> h.level().dimension()),
                hall.map(h -> Showroom.others(h, player)).orElse(0), progress[0], progress[1], lastRun, entries);
    }

    // Showcases.Service

    @Override
    public boolean modLoaded(String modId) {
        return ShowcaseEnvironment.loaded(modId);
    }

    @Override
    public boolean allowed(ServerPlayer player) {
        return permitted(player);
    }

    @Override
    public boolean visit(ServerPlayer player, ResourceLocation id) {
        Optional<ShowcaseStation> station = Showcases.station(id);
        return station.isPresent() && Showcases.available(station.get()) && visit(player, station.get(), false);
    }

    @Override
    public boolean reset(MinecraftServer server, ResourceLocation id) {
        Optional<ShowcaseStation> station = Showcases.station(id);
        return station.isPresent() && Showcases.available(station.get()) && reset(server, station.get(), null);
    }

    @Override
    public void openMenu(ServerPlayer player) {
        sendState(player, ShowcaseState.MENU);
    }

    @Override
    public boolean leave(ServerPlayer player) {
        screenshot(player, Optional.empty(), false);
        return Showroom.leave(player);
    }

    @Override
    public List<String> checkLayout(MinecraftServer server, ResourceLocation id) {
        Optional<ShowcaseStation> station = Showcases.station(id);
        Optional<Showroom.Hall> hall = Showroom.hall(server);
        if (station.isEmpty() || hall.isEmpty()) {
            return List.of("no station " + id + " or no hall");
        }
        Showroom.ensure(hall.get());
        return LayoutCheck.check(hall.get(), station.get());
    }
}
