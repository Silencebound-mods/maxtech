package dev.silencebound.maxtech.storage.guide.task;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.drive.DriveContent;
import dev.silencebound.maxtech.storage.guide.GuideContent;
import dev.silencebound.maxtech.storage.registry.ModContent;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/**
 * Storage's starter tasks, a first network from manual to terminal. Datagen writes them as task files
 * ({@link GuideTaskListener}), so a pack can replace or drop them like its own; their titles and texts are lang keys
 * declared here.
 */
public final class StarterTasks {
    private record Starter(String path, String title, String text, Supplier<Item> item) {
    }

    private static final Starter[] STARTERS = {
            new Starter("manual", "Read the manual", "Make a Storage Manual from a book and lumen quartz",
                    () -> GuideContent.STORAGE_MANUAL.get()),
            new Starter("controller", "A controller", "Make a controller, the heart of a network",
                    () -> ControllerContent.CONTROLLER.get().asItem()),
            new Starter("drive", "A drive", "Make a drive to hold storage cells",
                    () -> DriveContent.DRIVE.get().asItem()),
            new Starter("cell", "A storage cell", "Make a small storage cell and put it in the drive",
                    () -> CellContent.SMALL_STORAGE_CELL.get()),
            new Starter("terminal", "A terminal", "Make a terminal to reach everything stored",
                    () -> TerminalContent.TERMINAL.get().asItem())};

    static {
        for (Starter starter : STARTERS) {
            ModContent.CONTENT.translation(titleKey(starter), starter.title());
            ModContent.CONTENT.translation(textKey(starter), starter.text());
        }
    }

    private StarterTasks() {
    }

    /** Loads the class so its texts are declared; during mod construction. */
    public static void init() {
    }

    /** The starter tasks by file id, in their order; for datagen and tests. */
    public static Map<ResourceLocation, GuideTask> all() {
        Map<ResourceLocation, GuideTask> tasks = new LinkedHashMap<>();
        for (int i = 0; i < STARTERS.length; i++) {
            Starter starter = STARTERS[i];
            tasks.put(MaxtechStorage.id("starter/" + starter.path()),
                    new GuideTask(Component.translatable(titleKey(starter)), Component.translatable(textKey(starter)),
                            (i + 1) * 10, GuideTask.Goal.item(starter.item().get(), 1)));
        }
        return tasks;
    }

    private static String titleKey(Starter starter) {
        return "guide_task." + MaxtechStorage.MOD_ID + "." + starter.path();
    }

    private static String textKey(Starter starter) {
        return titleKey(starter) + ".text";
    }
}
