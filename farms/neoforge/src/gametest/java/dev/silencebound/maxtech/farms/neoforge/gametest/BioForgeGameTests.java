package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeBlock;
import dev.silencebound.maxtech.farms.forge.BioForgeBlockEntity;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.forge.BioForgeMenu;
import dev.silencebound.maxtech.farms.forge.BioForgeStatus;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskSchedulers;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/**
 * The bio-forge: each alloy and raw cinderite's nitrate come out of their recipes on burning biomass, fuel that runs
 * out mid-smelt holds the smelt with its progress, a smelt saved halfway goes on after a load, hoppers fill it from
 * above and the side and empty it below, it drops with its contents, an idle forge does no work and a running one steps
 * only when a smelt or a biomass ends; biomass crafts from organic items of different tags.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class BioForgeGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos FORGE = new BlockPos(2, 2, 1);
    /** Ticks one smelt takes in these tests. */
    private static final int SMELT = 20;
    /** Ticks one biomass burns in these tests: four smelts. */
    private static final int BURN = 4 * SMELT;
    /** Ticks a sleeping forge is watched for runs. */
    private static final int QUIET = 40;
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("bio_forge_bio_bronze",
                    helper -> smelts(helper, new ItemStack(Items.COPPER_INGOT), new ItemStack(Items.BONE_MEAL),
                            BioForgeContent.BIO_BRONZE_INGOT.get(), null)),
            Map.entry("bio_forge_verdant_steel", helper -> smelts(helper, new ItemStack(Items.IRON_INGOT),
                    new ItemStack(BioForgeContent.BIOMASS.get()), BioForgeContent.VERDANT_STEEL_INGOT.get(), null)),
            Map.entry("bio_forge_ember_alloy",
                    helper -> smelts(helper, new ItemStack(MaterialContent.CINDERITE_INGOT.get()),
                            new ItemStack(BioForgeContent.BIOMASS.get()), BioForgeContent.EMBER_ALLOY_INGOT.get(),
                            null)),
            Map.entry("bio_forge_void_alloy",
                    helper -> smelts(helper, new ItemStack(MaterialContent.VITRIUM_INGOT.get()),
                            new ItemStack(MaterialContent.VOID_SALT.get()), BioForgeContent.VOID_ALLOY_INGOT.get(),
                            null)),
            Map.entry("bio_forge_cinderite_nitrate",
                    helper -> smelts(helper, new ItemStack(MaterialContent.RAW_CINDERITE.get()), ItemStack.EMPTY,
                            MaterialContent.CINDERITE_INGOT.get(), BioForgeContent.NITRATE_DUST.get())),
            Map.entry("bio_forge_bioplastic", BioForgeGameTests::bioplastic),
            Map.entry("bio_forge_fuel_runs_out", BioForgeGameTests::fuelRunsOut),
            Map.entry("bio_forge_save_mid_smelt", BioForgeGameTests::saveMidSmelt),
            Map.entry("bio_forge_hoppers", BioForgeGameTests::hoppers),
            Map.entry("bio_forge_sides", BioForgeGameTests::sides),
            Map.entry("bio_forge_drops_with_contents", BioForgeGameTests::dropsWithContents),
            Map.entry("bio_forge_idle_sleeps", BioForgeGameTests::idleSleeps),
            Map.entry("bio_forge_output_full_byproduct", BioForgeGameTests::byproductFull),
            Map.entry("bio_forge_output_full_result", BioForgeGameTests::resultFull),
            Map.entry("bio_forge_menu", BioForgeGameTests::menu),
            Map.entry("bio_forge_biomass_recipe", BioForgeGameTests::biomassRecipe));

    private BioForgeGameTests() {
    }

    /** The test functions, registered on the mod bus; the GameTest source set only exists in dev runs. */
    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                    MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("bio_forge"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(
                            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)), new TestData<>(environment, STRUCTURE, 400, 0, true)));
        }
    }

    /**
     * One smelt of {@code metal} and {@code flux} on one biomass makes one {@code result} (and one {@code byproduct}
     * when given) in its own slot, taking one of each input only when the smelt ends; the forge is lit while it runs
     * and goes dark when nothing is left to smelt.
     */
    private static void smelts(GameTestHelper helper, ItemStack metal, ItemStack flux, Item result,
            @Nullable Item byproduct) {
        BioForgeBlockEntity forge = forge(helper);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, metal.copyWithCount(2));
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1,
                flux.isEmpty() ? ItemStack.EMPTY : flux.copyWithCount(1));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
        helper.startSequence().thenExecuteAfter(SMELT / 2, () -> {
            helper.assertValueEqual(forge.status(), BioForgeStatus.RUNNING, "status mid-smelt");
            helper.assertTrue(helper.getBlockState(FORGE).getValue(BioForgeBlock.LIT), "lit while smelting");
            helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.RESULT).isEmpty(), "no result before the end");
            helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(), 2,
                    "inputs are taken when the smelt ends");
            helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.FUEL).isEmpty(), "the biomass burns");
        }).thenWaitUntil(() -> helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                "result after one smelt")).thenExecute(() -> {
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.RESULT).is(result),
                            "result " + forge.slots().stack(BioForgeBlockEntity.RESULT));
                    ItemStack second = forge.slots().stack(BioForgeBlockEntity.BYPRODUCT);
                    if (byproduct == null) {
                        helper.assertTrue(second.isEmpty(), "no byproduct: " + second);
                    } else {
                        helper.assertTrue(second.is(byproduct) && second.getCount() == 1, "byproduct " + second);
                    }
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(), 1,
                            "one metal used");
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST + 1).isEmpty(),
                            "the flux used");
                }).thenIdle(SMELT + 5).thenExecute(() -> {
                    if (flux.isEmpty()) {
                        // Raw cinderite smelts alone, so the second one smelts too.
                        helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 2,
                                "second smelt of raw cinderite");
                        helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).isEmpty(),
                                "all raw cinderite used");
                    } else {
                        helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                                "no second smelt without flux");
                        helper.assertValueEqual(forge.status(), BioForgeStatus.NO_RECIPE, "metal alone");
                    }
                    helper.assertFalse(helper.getBlockState(FORGE).getValue(BioForgeBlock.LIT), "dark when done");
                }).thenSucceed();
    }

    /** Two biomass in one input slot smelt to one bioplastic; a single biomass makes none. */
    private static void bioplastic(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(BioForgeContent.BIOMASS.get(), 3));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(),
                        1, "bioplastic after one smelt"))
                .thenExecute(() -> {
                    helper.assertTrue(
                            forge.slots().stack(BioForgeBlockEntity.RESULT).is(BioForgeContent.BIOPLASTIC.get()),
                            "result " + forge.slots().stack(BioForgeBlockEntity.RESULT));
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(), 1,
                            "two biomass used");
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.BYPRODUCT).isEmpty(), "no byproduct");
                }).thenIdle(SMELT + 5).thenExecute(() -> {
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                            "one biomass left makes no second sheet");
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(), 1,
                            "the last biomass stays");
                }).thenSucceed();
    }

    /**
     * A biomass that burns out halfway through the second smelt holds it: the progress stays, the inputs stay and the
     * forge goes dark; a new biomass finishes it.
     */
    private static void fuelRunsOut(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        forge.useNumbers(() -> SMELT, () -> SMELT * 3 / 2);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(Items.COPPER_INGOT, 2));
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1, new ItemStack(Items.BONE_MEAL, 2));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(forge.status(), BioForgeStatus.NO_FUEL, "out of fuel"))
                .thenExecute(() -> {
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                            "the first smelt finished");
                    helper.assertValueEqual(forge.progress(), SMELT / 2, "half the second smelt done");
                }).thenIdle(QUIET).thenExecute(() -> {
                    helper.assertValueEqual(forge.progress(), SMELT / 2, "progress kept without fuel");
                    helper.assertValueEqual(forge.burnLeft(), 0, "nothing burns");
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(), 1,
                            "copper kept");
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST + 1).getCount(), 1,
                            "bone meal kept");
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                            "no result without fuel");
                    helper.assertFalse(helper.getBlockState(FORGE).getValue(BioForgeBlock.LIT), "dark without fuel");
                    forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
                })
                .thenExecuteAfter(SMELT / 2 - 2,
                        () -> helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                                "only the rest of the smelt"))
                .thenWaitUntil(() -> helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(),
                        2, "second smelt with new fuel"))
                .thenExecute(() -> {
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).isEmpty(), "copper used");
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST + 1).isEmpty(),
                            "bone meal used");
                }).thenSucceed();
    }

    /** A smelt saved halfway goes on after a load with its progress and burning biomass; nothing is made twice. */
    private static void saveMidSmelt(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        forge.useNumbers(() -> 2 * SMELT, () -> BURN);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(Items.IRON_INGOT));
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1, new ItemStack(BioForgeContent.BIOMASS.get()));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
        int[] saved = new int[2];
        helper.startSequence().thenExecuteAfter(SMELT, () -> {
            saved[0] = forge.progress();
            saved[1] = forge.burnLeft();
            helper.assertTrue(saved[0] > 0 && saved[0] < 2 * SMELT, "the smelt progressed: " + saved[0]);
            CompoundTag tag = forge.saveCustomOnly(helper.getLevel().registryAccess());
            // The test loads the save into a second forge: remove the first so only one runs.
            helper.setBlock(FORGE, Blocks.AIR);
            BioForgeBlockEntity loaded = forge(helper);
            loaded.useNumbers(() -> 2 * SMELT, () -> BURN);
            loaded.loadWithComponents(tag, helper.getLevel().registryAccess());
            helper.assertValueEqual(loaded.progress(), saved[0], "progress after the load");
            helper.assertValueEqual(loaded.burnLeft(), saved[1], "burn after the load");
            helper.assertTrue(loaded.slots().stack(BioForgeBlockEntity.FUEL).isEmpty(), "no biomass came back");
        }).thenExecuteAfter(SMELT - 4,
                () -> helper.assertTrue(loaded(helper).slots().stack(BioForgeBlockEntity.RESULT).isEmpty(),
                        "the rest of the smelt still runs"))
                .thenWaitUntil(() -> helper.assertValueEqual(
                        loaded(helper).slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                        "result after the load"))
                .thenIdle(2 * SMELT).thenExecute(() -> {
                    BioForgeBlockEntity loaded = loaded(helper);
                    helper.assertValueEqual(loaded.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                            "made once");
                    helper.assertTrue(loaded.slots().stack(BioForgeBlockEntity.INPUT_FIRST).isEmpty(), "iron used");
                    helper.assertTrue(loaded.slots().stack(BioForgeBlockEntity.INPUT_FIRST + 1).isEmpty(), "flux used");
                    helper.assertValueEqual(loaded.burnLeft(), saved[1] - (2 * SMELT - saved[0]),
                            "the saved burn went on");
                }).thenSucceed();
    }

    /**
     * A hopper above puts copper and bone meal into the inputs, one on the west side puts biomass into the fuel slot,
     * and one below takes the bio-bronze out.
     */
    private static void hoppers(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        BlockPos above = FORGE.above();
        BlockPos side = FORGE.west();
        BlockPos below = FORGE.below();
        helper.setBlock(below.below(), Blocks.STONE);
        helper.setBlock(above, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        helper.setBlock(side, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
        helper.setBlock(below, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        HopperBlockEntity top = GameTestHelpers.getBlockEntity(helper, above, HopperBlockEntity.class);
        top.setItem(0, new ItemStack(Items.COPPER_INGOT, 2));
        top.setItem(1, new ItemStack(Items.BONE_MEAL, 2));
        GameTestHelpers.getBlockEntity(helper, side, HopperBlockEntity.class).setItem(0,
                new ItemStack(BioForgeContent.BIOMASS.get(), 2));
        HopperBlockEntity bottom = GameTestHelpers.getBlockEntity(helper, below, HopperBlockEntity.class);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(count(bottom, BioForgeContent.BIO_BRONZE_INGOT.get()), 2,
                        "bio-bronze in the lower hopper"))
                .thenExecute(() -> {
                    helper.assertValueEqual(count(top, Items.COPPER_INGOT) + count(top, Items.BONE_MEAL), 0,
                            "the upper hopper emptied");
                    helper.assertValueEqual(count(hopperAt(helper, side), BioForgeContent.BIOMASS.get()), 0,
                            "the side hopper emptied into the forge");
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.FUEL).getCount(), 1,
                            "one biomass burned, one waits in the fuel slot");
                    helper.assertValueEqual(count(bottom, BioForgeContent.BIOMASS.get()), 0,
                            "the lower hopper takes no fuel");
                }).thenSucceed();
    }

    /**
     * The capability by side with the default faces (owner 2026-12-08): the top and the sides are In and take inputs
     * and biomass, each into the slot that takes it; the bottom is Out and gives results only; an aborted transaction
     * moves nothing.
     */
    private static void sides(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        ResourceHandler<ItemResource> up = handler(helper, Direction.UP);
        ResourceHandler<ItemResource> east = handler(helper, Direction.EAST);
        ResourceHandler<ItemResource> down = handler(helper, Direction.DOWN);
        ItemResource copper = ItemResource.of(Items.COPPER_INGOT);
        ItemResource biomass = ItemResource.of(BioForgeContent.BIOMASS.get());
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(down.insert(copper, 4, transaction), 0, "copper from below");
            helper.assertValueEqual(east.insert(copper, 4, transaction), 4, "copper from the side");
            helper.assertValueEqual(up.insert(biomass, 3, transaction), 3, "biomass from above");
            helper.assertValueEqual(up.insert(ItemResource.of(Items.STICK), 1, transaction), 0, "a stick from above");
        }
        helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).isEmpty(), "aborted insert");
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(Items.IRON_INGOT, 3));
        forge.slots().set(BioForgeBlockEntity.RESULT, new ItemStack(BioForgeContent.VERDANT_STEEL_INGOT.get(), 2));
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(down.extract(ItemResource.of(Items.IRON_INGOT), 3, transaction), 0,
                    "inputs out below");
            helper.assertValueEqual(up.extract(ItemResource.of(Items.IRON_INGOT), 3, transaction), 0,
                    "inputs out above");
            helper.assertValueEqual(
                    down.extract(ItemResource.of(BioForgeContent.VERDANT_STEEL_INGOT.get()), 5, transaction), 2,
                    "result out below");
            transaction.commit();
        }
        helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.RESULT).isEmpty(), "committed extract");
        helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(), 3, "iron kept");
        helper.succeed();
    }

    /**
     * A forge broken mid-smelt drops itself with its slots, progress and burning biomass; the placed drop holds them
     * again, and a creative break drops it too.
     */
    private static void dropsWithContents(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        forge.useNumbers(() -> 10 * SMELT, () -> BURN * 10);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(Items.COPPER_INGOT, 5));
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1, new ItemStack(Items.BONE_MEAL, 7));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get(), 3));
        forge.slots().set(BioForgeBlockEntity.BYPRODUCT, new ItemStack(BioForgeContent.NITRATE_DUST.get(), 4));
        helper.startSequence().thenExecuteAfter(SMELT, () -> {
            int progress = forge.progress();
            helper.assertTrue(progress > 0, "the smelt progressed");
            helper.getLevel().destroyBlock(helper.absolutePos(FORGE), true);
            BioForgeBlockEntity placed = placeDrop(helper);
            helper.assertValueEqual(placed.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(), 5, "copper");
            helper.assertValueEqual(placed.slots().stack(BioForgeBlockEntity.INPUT_FIRST + 1).getCount(), 7,
                    "bone meal");
            helper.assertValueEqual(placed.slots().stack(BioForgeBlockEntity.FUEL).getCount(), 2, "biomass");
            helper.assertValueEqual(placed.slots().stack(BioForgeBlockEntity.BYPRODUCT).getCount(), 4, "nitrate");
            helper.assertValueEqual(placed.progress(), progress, "progress");
            helper.assertTrue(placed.burnLeft() > 0, "the burning biomass");
            ServerPlayer creative = player(helper, GameType.CREATIVE);
            creative.gameMode.destroyBlock(helper.absolutePos(new BlockPos(5, 2, 1)));
            helper.getLevel().getServer().getPlayerList().remove(creative);
            BioForgeBlockEntity again = placeDrop(helper);
            helper.assertValueEqual(again.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(), 5,
                    "copper after a creative break");
        }).thenSucceed();
    }

    /**
     * An idle forge has no ticker and runs nothing; inputs without a recipe run it once; a running forge steps only
     * when a smelt or a biomass ends, not every tick, and sleeps again when the smelts are done.
     */
    private static void idleSleeps(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        helper.assertTrue(
                ((EntityBlock) BioForgeContent.BIO_FORGE.get()).getTicker(helper.getLevel(),
                        helper.getBlockState(FORGE), BioForgeContent.BIO_FORGE_ENTITY.get()) == null,
                "the forge registers no ticker");
        TaskGroup group = TaskSchedulers.newGroup(helper.getLevel());
        forge.useTasks(level -> group);
        long[] runs = new long[1];
        helper.startSequence().thenWaitUntil(() -> {
            // The move from Farms' group reaches this one with that group's next pass.
            helper.assertTrue(group.runs() > 0, "the forge ran once in its group");
            helper.assertValueEqual(group.queued(), 0, "queued runs");
        }).thenExecute(() -> runs[0] = group.runs()).thenIdle(QUIET).thenExecute(() -> {
            helper.assertValueEqual(group.runs(), runs[0], "runs while idle");
            forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(Items.COPPER_INGOT));
        }).thenIdle(5).thenExecute(() -> {
            helper.assertValueEqual(forge.status(), BioForgeStatus.NO_RECIPE, "copper alone");
            runs[0] = group.runs();
        }).thenIdle(QUIET).thenExecute(() -> {
            helper.assertValueEqual(group.runs(), runs[0], "runs without a recipe");
            forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1, new ItemStack(Items.BONE_MEAL));
            forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
            runs[0] = group.runs();
        }).thenWaitUntil(() -> helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                "the smelt finished")).thenExecute(() -> {
                    helper.assertTrue(group.runs() - runs[0] <= 4,
                            "steps for one smelt of " + SMELT + " ticks: " + (group.runs() - runs[0]));
                    runs[0] = group.runs();
                }).thenIdle(QUIET).thenExecute(() -> {
                    helper.assertValueEqual(group.runs(), runs[0], "runs after the smelts");
                    helper.assertTrue(forge.burnLeft() > 0, "the rest of the biomass waits for the next smelt");
                }).thenSucceed();
    }

    /**
     * A full byproduct slot (nitrate at 64) keeps raw cinderite from smelting: nothing is consumed, nothing is made;
     * clearing the slot wakes the forge and the smelt finishes.
     */
    private static void byproductFull(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(MaterialContent.RAW_CINDERITE.get(), 2));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
        forge.slots().set(BioForgeBlockEntity.BYPRODUCT, new ItemStack(BioForgeContent.NITRATE_DUST.get(), 64));
        blockedThenCleared(helper, forge, BioForgeBlockEntity.BYPRODUCT);
    }

    /** The same with another alloy in the result slot: the smelt waits until the slot is empty. */
    private static void resultFull(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(MaterialContent.RAW_CINDERITE.get(), 2));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
        forge.slots().set(BioForgeBlockEntity.RESULT, new ItemStack(BioForgeContent.VERDANT_STEEL_INGOT.get()));
        blockedThenCleared(helper, forge, BioForgeBlockEntity.RESULT);
    }

    /**
     * With slot {@code blocked} full, the forge settles in OUTPUT_FULL with inputs, fuel and the blocking stack intact;
     * when the slot is emptied a smelt finishes (raw cinderite smelts alone).
     */
    private static void blockedThenCleared(GameTestHelper helper, BioForgeBlockEntity forge, int blocked) {
        ItemStack held = forge.slots().stack(blocked).copy();
        helper.startSequence().thenIdle(SMELT + QUIET).thenExecute(() -> {
            helper.assertValueEqual(forge.status(), BioForgeStatus.OUTPUT_FULL, "status with a full slot");
            helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(), 2,
                    "no input consumed");
            helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.FUEL).getCount(), 1, "no biomass burned");
            helper.assertValueEqual(forge.burnLeft(), 0, "nothing burns");
            helper.assertTrue(ItemStack.matches(forge.slots().stack(blocked), held), "the blocking stack is kept");
            helper.assertValueEqual(forge.progress(), 0, "no progress");
            forge.slots().set(blocked, ItemStack.EMPTY);
        }).thenWaitUntil(() -> helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).getCount(),
                1, "one raw cinderite smelted")).thenExecute(() -> {
                    helper.assertTrue(
                            forge.slots().stack(BioForgeBlockEntity.RESULT).is(MaterialContent.CINDERITE_INGOT.get()),
                            "cinderite ingot made");
                    helper.assertTrue(
                            forge.slots().stack(BioForgeBlockEntity.BYPRODUCT).is(BioForgeContent.NITRATE_DUST.get()),
                            "nitrate made");
                }).thenSucceed();
    }

    /**
     * Shift-click routing: biomass lands in the fuel slot, copper in an input, a stick nowhere; the result and
     * byproduct slots take nothing from a player and give their stacks back on a shift-click.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void menu(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        try (MenuTesting.Session<BioForgeBlockEntity> session = MenuTesting.open(BioForgeMenu.MENU, player, forge)) {
            player.getInventory().setItem(9, new ItemStack(BioForgeContent.BIOMASS.get(), 3));
            player.getInventory().setItem(10, new ItemStack(Items.COPPER_INGOT, 2));
            player.getInventory().setItem(11, new ItemStack(Items.STICK, 4));
            for (int slot = 0; slot < 3; slot++) {
                session.shiftClickPlayerSlot(slot);
            }
            helper.assertTrue(ItemStack.matches(forge.slots().stack(BioForgeBlockEntity.FUEL),
                    new ItemStack(BioForgeContent.BIOMASS.get(), 3)), "biomass in the fuel slot");
            helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).is(Items.COPPER_INGOT),
                    "copper in an input");
            helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.RESULT).isEmpty(), "nothing in the result");
            helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.BYPRODUCT).isEmpty(), "nothing in byproduct");
            helper.assertValueEqual(inventoryCount(player, Items.STICK), 4, "the sticks stay with the player");
            AbstractContainerMenu container = session.menu();
            int machine = 0;
            for (Slot slot : container.slots) {
                if (!(slot.container instanceof Inventory)) {
                    machine++;
                    int index = slot.getContainerSlot();
                    if (index == BioForgeBlockEntity.RESULT || index == BioForgeBlockEntity.BYPRODUCT) {
                        helper.assertFalse(slot.mayPlace(new ItemStack(Items.COPPER_INGOT)),
                                "output slot " + index + " takes items");
                        helper.assertFalse(slot.mayPlace(new ItemStack(BioForgeContent.BIOMASS.get())),
                                "output slot " + index + " takes biomass");
                    }
                }
            }
            helper.assertValueEqual(machine, BioForgeBlockEntity.SIZE, "machine slots in the menu");
            forge.slots().set(BioForgeBlockEntity.RESULT, new ItemStack(BioForgeContent.BIO_BRONZE_INGOT.get(), 3));
            forge.slots().set(BioForgeBlockEntity.BYPRODUCT, new ItemStack(BioForgeContent.NITRATE_DUST.get(), 5));
            for (Slot slot : container.slots) {
                if (!(slot.container instanceof Inventory) && (slot.getContainerSlot() == BioForgeBlockEntity.RESULT
                        || slot.getContainerSlot() == BioForgeBlockEntity.BYPRODUCT)) {
                    container.quickMoveStack(player, slot.index);
                }
            }
            helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.RESULT).isEmpty(), "result taken");
            helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.BYPRODUCT).isEmpty(), "byproduct taken");
            helper.assertValueEqual(inventoryCount(player, BioForgeContent.BIO_BRONZE_INGOT.get()), 3,
                    "bio-bronze in the inventory");
            helper.assertValueEqual(inventoryCount(player, BioForgeContent.NITRATE_DUST.get()), 5,
                    "nitrate in the inventory");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static int inventoryCount(ServerPlayer player, Item item) {
        int total = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** Four organic items of different tags (seeds, crop, fruit, berry) craft biomass; a stick among them does not. */
    private static void biomassRecipe(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        CraftingInput organic = CraftingInput.of(2, 2, List.of(new ItemStack(Items.WHEAT_SEEDS),
                new ItemStack(Items.WHEAT), new ItemStack(Items.APPLE), new ItemStack(Items.SWEET_BERRIES)));
        var found = recipes.getRecipeFor(RecipeType.CRAFTING, organic, helper.getLevel());
        helper.assertTrue(found.isPresent(), "no recipe for four organic items");
        ItemStack made = found.get().value().assemble(organic, helper.getLevel().registryAccess());
        helper.assertTrue(made.is(BioForgeContent.BIOMASS.get()) && made.getCount() == 1, "biomass: " + made);
        CraftingInput stick = CraftingInput.of(2, 2, List.of(new ItemStack(Items.WHEAT_SEEDS),
                new ItemStack(Items.WHEAT), new ItemStack(Items.APPLE), new ItemStack(Items.STICK)));
        Optional<?> none = recipes.getRecipeFor(RecipeType.CRAFTING, stick, helper.getLevel());
        helper.assertTrue(none.isEmpty(), "a stick crafts biomass");
        helper.succeed();
    }

    private static HopperBlockEntity hopperAt(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, HopperBlockEntity.class);
    }

    private static int count(HopperBlockEntity hopper, Item item) {
        int total = 0;
        for (int slot = 0; slot < hopper.getContainerSize(); slot++) {
            if (hopper.getItem(slot).is(item)) {
                total += hopper.getItem(slot).getCount();
            }
        }
        return total;
    }

    private static ResourceHandler<ItemResource> handler(GameTestHelper helper, Direction side) {
        ResourceHandler<ItemResource> handler = helper.getLevel().getCapability(Capabilities.Item.BLOCK,
                helper.absolutePos(FORGE), side);
        if (handler == null) {
            throw new GameTestAssertException("no item capability on " + side);
        }
        return handler;
    }

    /** Places a forge at {@link #FORGE} with 20-tick smelts and biomass for four. */
    private static BioForgeBlockEntity forge(GameTestHelper helper) {
        helper.setBlock(FORGE, BioForgeContent.BIO_FORGE.get());
        BioForgeBlockEntity forge = loaded(helper);
        forge.useNumbers(() -> SMELT, () -> BURN);
        return forge;
    }

    private static BioForgeBlockEntity loaded(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, FORGE, BioForgeBlockEntity.class);
    }

    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static ServerPlayer player(GameTestHelper helper, GameType mode) {
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        player.setGameMode(mode);
        return player;
    }

    /** Takes the one dropped forge near {@link #FORGE} and places it at (5, 2, 1); returns the placed forge. */
    private static BioForgeBlockEntity placeDrop(GameTestHelper helper) {
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(FORGE)).inflate(6),
                entity -> entity.getItem().is(BioForgeContent.BIO_FORGE_ITEM.get()));
        helper.assertValueEqual(drops.size(), 1, "dropped forges");
        ItemStack item = drops.get(0).getItem().copy();
        drops.get(0).discard();
        BlockPos place = new BlockPos(5, 2, 1);
        helper.setBlock(place, Blocks.AIR);
        helper.setBlock(place.below(), Blocks.STONE);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        BlockPos below = helper.absolutePos(place.below());
        item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(below), Direction.UP, below, false)));
        return GameTestHelpers.getBlockEntity(helper, place, BioForgeBlockEntity.class);
    }
}
