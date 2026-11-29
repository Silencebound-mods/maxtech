package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.DisplayCopy;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.tool.copier.CopierContent;
import dev.silencebound.maxtech.storage.tool.copier.DisplayCopierItem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The display copier: sneak-use copies a display's settings into the tool, use pastes them on the whole wall of the
 * display clicked, and panels the player has no full access to keep theirs.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DisplayCopierGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final List<String> NAMES = new ArrayList<>();
    private static final DisplaySettings SOURCE = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_IN)
            .withMode(DisplayMode.BIG).withAccent(2);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("display_copier_copy_and_paste_wall", DisplayCopierGameTests::copyAndPasteWall);
        register("display_copier_denied_panels_keep_settings", DisplayCopierGameTests::deniedPanels);
    }

    private DisplayCopierGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("display_copier"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 200);
        }
    }

    private static InteractionResult use(GameTestHelper helper, Player player, ItemStack tool, BlockPos pos,
            boolean sneak) {
        player.setShiftKeyDown(sneak);
        BlockPos absolute = helper.absolutePos(pos);
        return ((DisplayCopierItem) tool.getItem()).onItemUseFirst(tool,
                new UseOnContext(helper.getLevel(), player, InteractionHand.MAIN_HAND, tool,
                        new BlockHitResult(absolute.getCenter(), Direction.NORTH, absolute, false)));
    }

    private static DisplayPanelBlockEntity panel(GameTestHelper helper, int x, Player owner) {
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, new BlockPos(x, 1, 1), Direction.NORTH);
        panel.setOwner(OwnerRecord.of(owner));
        return panel;
    }

    /** Copy from one display, paste on any panel of a three-panel wall: all three take it; a lone display does not. */
    private static void copyAndPasteWall(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        DisplayPanelBlockEntity source = panel(helper, 1, player);
        source.applyToWall(SOURCE);
        // A gap at x 2 keeps the source apart from the wall at 3 to 5 and the lone display at 8.
        DisplayPanelBlockEntity[] wall = {panel(helper, 3, player), panel(helper, 4, player), panel(helper, 5, player)};
        DisplayPanelBlockEntity lone = panel(helper, 8, player);
        ItemStack tool = new ItemStack(CopierContent.COPIER.get());
        helper.assertValueEqual(use(helper, player, tool, new BlockPos(3, 1, 1), false), InteractionResult.SUCCESS,
                "paste with nothing copied");
        helper.assertTrue(wall[0].settings().equals(DisplaySettings.DEFAULT), "paste with nothing copied changed");
        helper.assertValueEqual(use(helper, player, tool, new BlockPos(1, 1, 1), true), InteractionResult.SUCCESS,
                "copy");
        helper.assertTrue(SOURCE.equals(DisplayCopy.stored(tool)), "copied settings");
        use(helper, player, tool, new BlockPos(4, 1, 1), false);
        for (DisplayPanelBlockEntity panel : wall) {
            helper.assertValueEqual(panel.settings(), SOURCE, "wall panel settings");
        }
        helper.assertValueEqual(lone.settings(), DisplaySettings.DEFAULT, "a display outside the wall");
        helper.succeed();
    }

    /** A wall with a panel of someone else's: the player's own panels take the paste, the stranger's does not. */
    private static void deniedPanels(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        Player stranger = helper.makeMockPlayer(GameType.SURVIVAL);
        DisplayPanelBlockEntity mine = panel(helper, 3, player);
        DisplayPanelBlockEntity theirs = panel(helper, 4, stranger);
        ItemStack tool = new ItemStack(CopierContent.COPIER.get());
        tool.set(ModDataComponents.DISPLAY_SETTINGS.get(), SOURCE);
        DisplayCopy.Result result = DisplayCopy.paste(player, helper.getLevel(), mine, tool);
        helper.assertValueEqual(result.changed(), 1, "changed");
        helper.assertValueEqual(result.denied(), 1, "denied");
        helper.assertValueEqual(mine.settings(), SOURCE, "own panel");
        helper.assertValueEqual(theirs.settings(), DisplaySettings.DEFAULT, "the stranger's panel");
        // The stranger's display cannot be copied either.
        ItemStack empty = new ItemStack(CopierContent.COPIER.get());
        helper.assertFalse(DisplayCopy.copy(player, theirs, empty), "copy of a stranger's display");
        helper.assertTrue(DisplayCopy.stored(empty) == null, "something was stored");
        helper.succeed();
    }
}
