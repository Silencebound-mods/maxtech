package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.showcase.ShowcaseRequest;
import dev.silencebound.maxtech.lib.showcase.ShowcaseState;
import dev.silencebound.maxtech.lib.showcase.ShowcaseTexts;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Screenshot mode of mockup (d): the station's sign, post and markers are hidden for this player only
 * ({@link HiddenSigns}), the checklist panel goes away, and a toolbar ({@link ScreenshotScreen}) moves the player to
 * the station's camera spots, hides the HUD and captures to {@code screenshots/showcase/<mod>/<station>-<spot>.png}.
 * The hall is always at noon with clear skies (its dimension has a fixed time and a biome without rain). Batch capture
 * (dev builds) walks every available station and spot. Leaving the hall in any way (the back pad, Leave, death, a
 * teleport) or the world ends the mode and puts everything back. Client thread.
 */
public final class ScreenshotMode {
    /** Ticks a capture waits after hiding the HUD, so the saved frame is drawn without it. */
    private static final int CAPTURE_DELAY = 3;
    /** Ticks batch capture waits at each spot for the chunks around it to be drawn. */
    private static final int SETTLE = 60;

    private static boolean on;
    private static int camera;
    private static @Nullable ResourceLocation station;
    /** Ticks until a pending capture is taken, or -1. */
    private static int captureIn = -1;
    private static boolean hudBefore;
    private static @Nullable Batch batch;

    private record Shot(ShowcaseStation station, int camera) {
    }

    private static final class Batch {
        final List<Shot> shots;
        int index = -1;
        int wait;

        Batch(List<Shot> shots) {
            this.shots = shots;
        }
    }

    private ScreenshotMode() {
    }

    public static boolean on() {
        return on;
    }

    /** The station the toolbar works on: the one the player stands on, else the last camera's. */
    static Optional<ShowcaseStation> station() {
        Optional<ShowcaseStation> here = ShowcaseClient.stationHere();
        if (here.isPresent()) {
            return here;
        }
        ResourceLocation last = station;
        return last == null ? Optional.empty() : Showcases.station(last);
    }

    static int camera() {
        return camera;
    }

    /** Turns the mode on (hiding the station's signs here) or off (putting them back). */
    static void set(boolean enable) {
        on = enable;
        Optional<ShowcaseStation> target = station();
        station = target.map(ShowcaseStation::id).orElse(null);
        if (enable) {
            target.ifPresent(HiddenSigns::hide);
        } else {
            batch = null;
            captureIn = -1;
            HiddenSigns.restore();
            Minecraft.getInstance().options.hideGui = false;
        }
    }

    /** Moves the player's eye to camera spot {@code index} of the toolbar's station. */
    static void toCamera(int index) {
        station().ifPresent(target -> {
            camera = index;
            station = target.id();
            ShowcaseClient.request(ShowcaseRequest.CAMERA, target.id(), index);
        });
    }

    static void toggleHud() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.options.hideGui = !minecraft.options.hideGui;
    }

    /** Captures the current view of the toolbar's station after hiding the HUD for a few frames. */
    static void capture() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.setScreen(null);
        hudBefore = minecraft.options.hideGui;
        minecraft.options.hideGui = true;
        captureIn = CAPTURE_DELAY;
    }

    /** Starts batch capture over every available station and its camera spots; dev builds only. */
    static void batch() {
        boolean dev = ShowcaseClient.state().map(ShowcaseState::dev).orElse(false);
        if (!dev) {
            return;
        }
        List<Shot> shots = new ArrayList<>();
        for (ShowcaseStation each : Showcases.available()) {
            for (int i = 0; i < each.cameras().size(); i++) {
                shots.add(new Shot(each, i));
            }
        }
        batch = new Batch(shots);
        Minecraft.getInstance().setScreen(null);
    }

    /** Client tick: ends the mode outside the hall, keeps the station's signs hidden, takes captures, walks a batch. */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (on && !ShowcaseClient.inHall()) {
            set(false);
            return;
        }
        if (on) {
            ResourceLocation target = station;
            if (target != null && !HiddenSigns.station().map(target::equals).orElse(false)) {
                Showcases.station(target).ifPresent(HiddenSigns::hide);
            }
            HiddenSigns.tick();
        }
        if (captureIn > 0) {
            captureIn--;
            if (captureIn == 0) {
                grab(minecraft);
                captureIn = -1;
                if (batch == null) {
                    minecraft.options.hideGui = hudBefore;
                }
            }
            return;
        }
        Batch current = batch;
        if (current == null || !on) {
            return;
        }
        if (current.wait > 0) {
            current.wait--;
            if (current.wait == 0) {
                hudBefore = false;
                minecraft.options.hideGui = true;
                captureIn = CAPTURE_DELAY;
            }
            return;
        }
        current.index++;
        if (current.index >= current.shots.size()) {
            batch = null;
            minecraft.options.hideGui = false;
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(
                        Component.translatable(ShowcaseTexts.BATCH_DONE, current.shots.size()), false);
            }
            return;
        }
        Shot shot = current.shots.get(current.index);
        camera = shot.camera();
        station = shot.station().id();
        ShowcaseClient.request(ShowcaseRequest.CAMERA, shot.station().id(), shot.camera());
        current.wait = SETTLE;
    }

    private static void grab(Minecraft minecraft) {
        ResourceLocation target = station;
        if (target == null) {
            return;
        }
        String name = "showcase/" + target.getNamespace() + "/" + target.getPath() + "-" + (camera + 1) + ".png";
        File folder = new File(new File(minecraft.gameDirectory, Screenshot.SCREENSHOT_DIR),
                "showcase/" + target.getNamespace());
        if (!folder.isDirectory() && !folder.mkdirs()) {
            return;
        }
        Screenshot.grab(minecraft.gameDirectory, name, minecraft.getMainRenderTarget(), message -> {
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(message, false);
            }
        });
    }

    /** Leaves the mode; on leaving a world, whose blocks need no putting back. */
    static void reset() {
        HiddenSigns.forget();
        on = false;
        batch = null;
        captureIn = -1;
        station = null;
    }
}
