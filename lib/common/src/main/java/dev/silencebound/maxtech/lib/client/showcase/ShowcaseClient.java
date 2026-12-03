package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.net.Payloads;
import dev.silencebound.maxtech.lib.api.showcase.ChecklistStep;
import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.showcase.ShowcaseEnvironment;
import dev.silencebound.maxtech.lib.showcase.ShowcaseRequest;
import dev.silencebound.maxtech.lib.showcase.ShowcaseState;
import dev.silencebound.maxtech.lib.showcase.ShowcaseTexts;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The client's showcase state: the last {@link ShowcaseState} the server sent, which station the player stands on, the
 * report line, and opening the right screen for the showcase key. Client thread only.
 */
public final class ShowcaseClient {
    private static @Nullable ShowcaseState state;

    private ShowcaseClient() {
    }

    /** Takes a state from the server and opens what it asks for. */
    public static void accept(ShowcaseState received) {
        state = received;
        Minecraft minecraft = Minecraft.getInstance();
        switch (received.open()) {
            case ShowcaseState.MENU -> minecraft.setScreen(new ShowcaseMenuScreen(false));
            case ShowcaseState.RESULTS -> {
                if (minecraft.screen instanceof ShowcaseMenuScreen menu) {
                    menu.showResults();
                } else {
                    minecraft.setScreen(new ShowcaseMenuScreen(true));
                }
            }
            case ShowcaseState.CONFIRM -> {
                ShowcaseMenuScreen menu = minecraft.screen instanceof ShowcaseMenuScreen open
                        ? open
                        : new ShowcaseMenuScreen(false);
                menu.askConfirm(received.focus(), received.others());
                if (minecraft.screen != menu) {
                    minecraft.setScreen(menu);
                }
            }
            case ShowcaseState.CHECKLIST -> received.focus().flatMap(Showcases::station)
                    .ifPresent(station -> minecraft.setScreen(new ChecklistScreen(station)));
            default -> {
            }
        }
    }

    public static Optional<ShowcaseState> state() {
        return Optional.ofNullable(state);
    }

    /** Forgets the state; on leaving a world. */
    public static void clear() {
        state = null;
        ScreenshotMode.reset();
    }

    public static void send(ShowcaseRequest request) {
        Payloads.sendToServer(request);
    }

    /** Whether the player is in the hall's dimension. */
    public static boolean inHall() {
        Minecraft minecraft = Minecraft.getInstance();
        ShowcaseState current = state;
        return current != null && minecraft.level != null && current.hall().isPresent()
                && minecraft.level.dimension().equals(current.hall().get());
    }

    /** The built station whose pad the player stands on, if any. */
    public static Optional<ShowcaseStation> stationHere() {
        LocalPlayer player = Minecraft.getInstance().player;
        ShowcaseState current = state;
        if (player == null || current == null || !inHall()) {
            return Optional.empty();
        }
        BlockPos feet = player.blockPosition();
        for (ShowcaseState.Entry entry : current.entries()) {
            BlockPos pad = entry.pad();
            int x = feet.getX() - pad.getX();
            int y = feet.getY() - pad.getY();
            int z = feet.getZ() - pad.getZ();
            if (entry.built() > 0 && x >= 0 && x < PadTemplate.SIZE && z >= 0 && z < PadTemplate.SIZE && y >= -1
                    && y <= PadTemplate.HEIGHT + 4) {
                return Showcases.station(entry.id());
            }
        }
        return Optional.empty();
    }

    /** The showcase key: screenshot toolbar, the station's checklist, or the menu. */
    public static void keyPressed() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null) {
            return;
        }
        if (ScreenshotMode.on()) {
            minecraft.setScreen(new ScreenshotScreen());
            return;
        }
        Optional<ShowcaseStation> here = stationHere();
        if (here.isPresent()) {
            minecraft.setScreen(new ChecklistScreen(here.get()));
        } else {
            send(ShowcaseRequest.of(ShowcaseRequest.OPEN));
        }
    }

    /** The player's ticked steps of the station's current version. */
    static int ticks(ShowcaseStation station) {
        ShowcaseState current = state;
        return current == null ? 0 : current.entry(station.id()).map(ShowcaseState.Entry::ticks).orElse(0);
    }

    /**
     * The one line "Report a problem" copies: mod and version, station and version, step number and text, and the
     * loaded optional mods any station needs, ready to paste into an issue.
     */
    static String report(ShowcaseStation station, int step) {
        String mod = station.mod();
        StringBuilder line = new StringBuilder();
        line.append(mod).append(' ').append(ShowcaseEnvironment.version(mod).orElse("?"));
        line.append(" | ").append(station.id().getPath()).append(" v").append(station.version());
        if (step >= 1 && step <= station.steps().size()) {
            ChecklistStep entry = station.steps().get(step - 1);
            line.append(" | step ").append(step).append(" \"").append(entry.tryText().getString()).append('"');
        }
        Set<String> optional = new TreeSet<>();
        for (ShowcaseStation each : Showcases.stations()) {
            for (String required : each.requiredMods()) {
                if (ShowcaseEnvironment.loaded(required)) {
                    optional.add(required);
                }
            }
        }
        line.append(" | ").append(optional.isEmpty() ? "no optional mods" : String.join(", ", optional));
        return line.toString();
    }

    /** Copies the report line to the clipboard and says so. */
    static void copyReport(ShowcaseStation station, int step) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.keyboardHandler.setClipboard(report(station, step));
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.translatable(ShowcaseTexts.COPIED), true);
        }
    }

    static void request(int action, ResourceLocation station, int arg) {
        send(ShowcaseRequest.of(action, station, arg));
    }
}
