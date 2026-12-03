package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.showcase.CameraSpot;
import dev.silencebound.maxtech.lib.api.showcase.ChecklistStep;
import dev.silencebound.maxtech.lib.api.showcase.FloorColor;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseArea;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import dev.silencebound.maxtech.lib.api.showcase.StepResult;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import dev.silencebound.maxtech.lib.api.showcase.StepCheck;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * A tiny showcase station for the GameTests ({@link ShowcaseGameTests}) and dev runs: a chest of inputs with an item
 * frame on the left, a furnace on the machinery platform, a chest for outputs on the right, a target block as the
 * controls and a strip of blackstone "cable" in the floor and up through the platform under the furnace, with two
 * numbered floor markers. Its texts are test data, not player-facing, so they are literals. Registered during Lib's
 * construction, when the GameTest source set loads.
 */
final class ShowcaseExample {
    static final ResourceLocation AREA = MaxtechLib.id("examples");
    static final ResourceLocation ID = MaxtechLib.id("example");
    /** Inputs chest, zone-relative in {@link PadZone#INPUTS}. */
    static final BlockPos CHEST = new BlockPos(1, 0, 1);
    /** Furnace, zone-relative in {@link PadZone#MACHINERY}. */
    static final BlockPos FURNACE = new BlockPos(5, 0, 2);
    /** Makes the first step's check fail, for the smoke test's failing case; tests set it back. */
    static volatile boolean broken;

    static {
        Showcases.registerArea(new ShowcaseArea(AREA, Component.literal("Examples"), FloorColor.GREY));
        Showcases.register(ShowcaseStation.builder(ID, AREA).version(1).title(Component.literal("Example"))
                .line(Component.literal("A chest and a furnace"))
                .step(ChecklistStep.checked(Component.literal("open the chest"), Component.literal("it is empty"),
                        (pad, ticks) -> StepResult.expect(!broken && isChest(pad),
                                Component.literal("Expected a chest, found none"))))
                .step(ChecklistStep.checked(Component.literal("look at the furnace"),
                        Component.literal("it stands on the platform and burns"), ShowcaseExample::furnaceLit))
                .step(ChecklistStep.of(Component.literal("walk round the pad"), Component.literal("it looks tidy")))
                .items(() -> List.of(new ItemStack(Items.COBBLESTONE, 16))).camera(CameraSpot.front(6, 6))
                .camera(new CameraSpot(-4, 5, 7.5, -90, 25)).build(ShowcaseExample::build));
    }

    private ShowcaseExample() {
    }

    /** Loads the class, which registers the station. */
    static void touch() {
    }

    private static void build(StationPad pad) {
        pad.place(PadZone.INPUTS, CHEST.getX(), CHEST.getY(), CHEST.getZ(), Blocks.CHEST.defaultBlockState());
        pad.place(PadZone.INPUTS, 2, 0, 2, Blocks.STONE.defaultBlockState());
        pad.itemFrame(PadZone.INPUTS, 2, 0, 1, Direction.NORTH, new ItemStack(Items.COBBLESTONE));
        pad.place(PadZone.MACHINERY, FURNACE.getX(), FURNACE.getY(), FURNACE.getZ(),
                Blocks.FURNACE.defaultBlockState());
        if (pad.level().getBlockEntity(furnace(pad)) instanceof Container furnace) {
            furnace.setItem(0, new ItemStack(Items.RAW_IRON, 8));
            furnace.setItem(1, new ItemStack(Items.COAL, 8));
        }
        pad.place(PadZone.OUTPUTS, 1, 0, 1, Blocks.CHEST.defaultBlockState());
        pad.place(PadZone.CONTROLS, 2, 0, 1, Blocks.TARGET.defaultBlockState());
        for (int z = 1; z < 11; z++) {
            pad.place(PadZone.FLOOR, 6, 0, z, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
        }
        // Up through the platform to the furnace, as a station's cable would.
        pad.place(PadZone.PLATFORM, FURNACE.getX(), 0, FURNACE.getZ(), Blocks.POLISHED_BLACKSTONE.defaultBlockState());
        pad.marker(1, PadZone.INPUTS, CHEST.getX(), 0);
        pad.marker(2, PadZone.MACHINERY, FURNACE.getX(), 1);
    }

    /**
     * The furnace is lit: its block entity ticks, which a level with no player stops after 300 ticks unless the smoke
     * test keeps it ticking.
     */
    private static StepResult furnaceLit(StationPad pad, int ticks) {
        BlockState state = pad.level().getBlockState(furnace(pad));
        if (state.is(Blocks.FURNACE) && state.getValue(AbstractFurnaceBlock.LIT)) {
            return StepResult.pass();
        }
        return ticks < StepCheck.TIMEOUT_TICKS - 10
                ? StepResult.waiting()
                : StepResult.fail(Component.literal("Expected a burning furnace"));
    }

    static boolean isChest(StationPad pad) {
        return pad.level().getBlockState(chest(pad)).is(Blocks.CHEST);
    }

    static BlockPos chest(StationPad pad) {
        return pad.pos(PadZone.INPUTS, CHEST.getX(), CHEST.getY(), CHEST.getZ());
    }

    static BlockPos furnace(StationPad pad) {
        return pad.pos(PadZone.MACHINERY, FURNACE.getX(), FURNACE.getY(), FURNACE.getZ());
    }

    /** The inputs chest's level position on a pad whose origin is {@code origin}. */
    static BlockPos chest(BlockPos origin) {
        return origin.offset(PadZone.INPUTS.x() + CHEST.getX(), PadZone.INPUTS.y() + CHEST.getY(),
                PadZone.INPUTS.z() + CHEST.getZ());
    }
}
