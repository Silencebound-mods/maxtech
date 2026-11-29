package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Port only (1.21.1): a display's picked {@code target} (#146) survives the block entity's save and load, which on
 * 1.21.1 go through the saving shims ({@code CompoundTag} instead of 26.1's value input and output); a display without
 * a target loads without one. Main's {@code display_pick_target_round_trip} checks the codecs alone.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class PortDisplayTargetGameTests {
    private static final String NAME = "port_display_target_saved";
    private static final BlockPos PANEL = new BlockPos(2, 1, 1);

    static {
        StorageTests.function(NAME, PortDisplayTargetGameTests::saved);
    }

    private PortDisplayTargetGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(MaxtechStorage.id("port_display_target"),
                StorageTestEnvironment.plain());
        StorageTests.test(event, environment, NAME, StorageTests.SMALL, 40);
    }

    private static void saved(GameTestHelper helper) {
        BlockPos target = helper.absolutePos(new BlockPos(5, 1, 2));
        DisplaySettings picked = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED_ITEMS)
                .withMode(DisplayMode.GRID).withAccent(2).withTarget(target);
        for (DisplaySettings settings : new DisplaySettings[]{picked, picked.withTarget(null)}) {
            DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, PANEL, Direction.NORTH);
            panel.applySettings(settings);
            HolderLookup.Provider registries = helper.getLevel().registryAccess();
            CompoundTag tag = panel.saveWithoutMetadata(registries);
            helper.setBlock(PANEL, Blocks.AIR);
            DisplayPanelBlockEntity again = DisplayGameTests.panel(helper, PANEL, Direction.NORTH);
            helper.assertTrue(again != panel, "a new block entity");
            again.loadWithComponents(tag, registries);
            helper.assertValueEqual(again.settings(), settings, "settings after a reload: " + tag);
            helper.assertValueEqual(again.settings().target(), settings.target(), "target after a reload");
            helper.setBlock(PANEL, Blocks.AIR);
        }
        helper.assertValueEqual(picked.target(), Optional.of(target), "the picked target");
        helper.succeed();
    }
}
