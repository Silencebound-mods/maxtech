package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.showcase.CameraSpot;
import dev.silencebound.maxtech.lib.api.showcase.ChecklistStep;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.api.showcase.StationBuild;
import dev.silencebound.maxtech.lib.api.showcase.StepCheck;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Defines one Storage station: its texts are written here in English and keyed under
 * {@code showcase.maxtech_storage.<station>.}, so the language provider and the station share them
 * ({@link StorageShowcase#translations}). Every station also gets a front camera and one from its north-west corner.
 * Runs during Storage's construction; not thread-safe.
 */
final class Def {
    /** The second camera: above the pad's north-west corner, looking in. */
    static final CameraSpot CORNER = new CameraSpot(-2.5, 8, -2.5, -45, 32);

    private final String key;
    private final ShowcaseStation.Builder builder;
    private int steps;

    private Def(String id, ResourceLocation area, String title, String line) {
        this.key = "showcase." + MaxtechStorage.MOD_ID + "." + id + ".";
        this.builder = ShowcaseStation.builder(MaxtechStorage.id(id), area).version(1).title(text("title", title))
                .line(text("line", line)).camera(CameraSpot.front(6, 6)).camera(CORNER);
    }

    /**
     * Starts station {@code id} in {@code area} with its sign: the title and one line under it, short enough for a sign
     * (about 15 characters).
     */
    static Def of(String id, ResourceLocation area, String title, String line) {
        return new Def(id, area, title, line);
    }

    /** A text of this station: {@code english} keyed {@code showcase.maxtech_storage.<station>.<path>}. */
    Component text(String path, String english) {
        String full = key + path;
        StorageShowcase.english(full, english);
        return Component.translatable(full);
    }

    /** A failure reason with arguments, keyed under this station. */
    Reason reason(String path, String english) {
        String full = key + "fail." + path;
        StorageShowcase.english(full, english);
        return new Reason(full);
    }

    /** A step a person judges. */
    Def step(String tryText, String expect) {
        steps++;
        builder.step(ChecklistStep.of(text(steps + ".try", tryText), text(steps + ".expect", expect)));
        return this;
    }

    /** A step the smoke test checks with {@code check}. */
    Def step(String tryText, String expect, StepCheck check) {
        steps++;
        builder.step(ChecklistStep.checked(text(steps + ".try", tryText), text(steps + ".expect", expect), check));
        return this;
    }

    Def items(Supplier<List<ItemStack>> items) {
        builder.items(items);
        return this;
    }

    Def requires(String... mods) {
        builder.requires(mods);
        return this;
    }

    /** Registers the station with {@code build} as its build script. */
    void build(StationBuild build) {
        Showcases.register(builder.build(build));
    }

    /** A translatable failure reason; {@link #of} fills in its arguments. */
    record Reason(String key) {
        Component of(Object... args) {
            return Component.translatable(key, args);
        }
    }
}
