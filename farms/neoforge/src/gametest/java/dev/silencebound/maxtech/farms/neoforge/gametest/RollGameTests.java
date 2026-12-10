package dev.silencebound.maxtech.farms.neoforge.gametest;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.silencebound.maxtech.farms.vat.VatSizes;
import dev.silencebound.maxtech.farms.vat.VatSize;
import dev.silencebound.maxtech.farms.vat.VatControllerBlock;
import dev.silencebound.maxtech.farms.vat.VatControllerBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatCage;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/**
 * A lab's rolls: a gel vat's mob loot lands in the hub's output once per cycle, costing exactly the configured nutrient
 * and MU per specimen; a lab short of either rolls what it can pay; an idle or mid-cycle lab runs nothing; a full
 * output pauses the lab until an extraction wakes it; the next roll's time survives a save; and the vat takes a
 * specimen by hand and drops with it.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class RollGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    static final BlockPos HUB = new BlockPos(1, 1, 1);
    static final BlockPos TUBE = new BlockPos(2, 1, 1);
    static final BlockPos VAT = new BlockPos(3, 1, 1);
    static final BlockPos VAT_2 = new BlockPos(2, 1, 2);
    /** Ticks a sleeping lab is watched for runs. */
    private static final int QUIET = 60;
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("rolls_loot_into_hub", RollGameTests::lootIntoHub),
            Map.entry("rolls_cost_exact", RollGameTests::costExact),
            Map.entry("rolls_short_rolls_what_it_can_pay", RollGameTests::shortRollsWhatItCanPay),
            Map.entry("rolls_idle_sleeps", RollGameTests::idleSleeps),
            Map.entry("rolls_pause_when_full", RollGameTests::pauseWhenFull),
            Map.entry("rolls_full_hub_loses_nothing", RollGameTests::fullHubLosesNothing),
            Map.entry("rolls_save_mid_cycle", RollGameTests::saveMidCycle),
            Map.entry("rolls_vat_hand_use", RollGameTests::vatHandUse),
            Map.entry("rolls_vat_drops_specimen", RollGameTests::vatDropsSpecimen));

    private RollGameTests() {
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
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("rolls"),
                FarmsConfigEnvironment.alwaysSucceeds("rolls"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name), new FunctionGameTestInstance(
                    ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)),
                    new TestData<>(environment, STRUCTURE, 3 * cycle() + 200, 0, true)));
        }
    }

    /** A cow specimen's roll puts raw beef (1 to 3, always) into the hub's output after one cycle, not before. */
    private static void lootIntoHub(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, 1000, 5000);
        GelVat vat = vatAt(helper, VAT, "cow");
        long[] first = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> first[0] = hub.nextRoll()).thenExecuteAfter(cycle() / 2, () -> {
                    helper.assertValueEqual(rolls(helper).rolled(), 0L, "rolls before the cycle ends");
                    helper.assertValueEqual(count(hub, Items.BEEF), 0, "beef before the cycle ends");
                }).thenWaitUntil(() -> helper.assertValueEqual(rolls(helper).rolled(), 1L, "rolls after a cycle"))
                .thenExecute(() -> {
                    int beef = count(hub, Items.BEEF);
                    helper.assertTrue(beef >= 1 && beef <= 3, "a cow drops 1 to 3 beef, got " + beef);
                    helper.assertTrue(helper.getLevel().getGameTime() >= first[0], "rolled at the cycle's end");
                    helper.assertValueEqual(hub.nextRoll(), first[0] + cycle(), "the next cycle");
                    helper.assertTrue(vat.lab().isPresent(), "the vat is in the lab");
                }).thenSucceed();
    }

    /** Two specimens take exactly twice the per-roll nutrient and MU in one pass. */
    private static void costExact(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, 1000, 5000);
        vatAt(helper, VAT, "cow");
        vatAt(helper, VAT_2, "chicken");
        long nutrient = FarmsServerConfig.rollsNutrientPerRoll();
        long mu = FarmsServerConfig.rollsMuPerRoll();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(rolls(helper).rolled(), 2L, "both specimens rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000 - 2 * nutrient, "nutrient left");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - 2 * mu, "MU left");
                    helper.assertTrue(count(hub, Items.BEEF) >= 1, "cow loot");
                    helper.assertTrue(count(hub, Items.CHICKEN) >= 1, "chicken loot");
                }).thenSucceed();
    }

    /** Nutrient for one roll of two: one specimen rolls, the other waits, and the cost is one roll's. */
    private static void shortRollsWhatItCanPay(GameTestHelper helper) {
        long nutrient = FarmsServerConfig.rollsNutrientPerRoll();
        LabHubBlockEntity hub = lab(helper, nutrient + nutrient / 2, 5000);
        vatAt(helper, VAT, "cow");
        vatAt(helper, VAT_2, "cow");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(rolls(helper).rolled(), 1L, "one specimen rolled"))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(rolls(helper).rolled(), 1L, "only one");
                    helper.assertValueEqual(hub.storage().tank().amount(), nutrient / 2, "nutrient left");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.rollsMuPerRoll(),
                            "MU left");
                }).thenSucceed();
    }

    /** A lab without specimens and a lab mid-cycle run nothing; putting a specimen in wakes it. */
    private static void idleSleeps(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, 1000, 5000);
        GelVat vat = vatAt(helper, VAT, null);
        long[] runs = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.lab().isPresent(), "the vat joined"))
                .thenIdle(5).thenExecute(() -> runs[0] = rolls(helper).runs()).thenIdle(QUIET).thenExecute(() -> {
                    helper.assertValueEqual(rolls(helper).runs(), runs[0], "runs without a specimen");
                    helper.assertValueEqual(hub.nextRoll(), -1L, "no cycle without a specimen");
                    vat.setSpecimen(specimen("cow"));
                }).thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a specimen starts a cycle"))
                .thenExecute(() -> runs[0] = rolls(helper).runs()).thenIdle(QUIET).thenExecute(() -> {
                    helper.assertValueEqual(rolls(helper).runs(), runs[0], "runs mid-cycle");
                    helper.assertValueEqual(rolls(helper).rolled(), 0L, "rolls mid-cycle");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "nutrient while idle");
                    helper.assertValueEqual(hub.energy().stored(), 5000L, "MU while idle");
                }).thenSucceed();
    }

    /**
     * A full output pauses the lab: no roll, nothing taken and no runs; taking a stack out through the item capability
     * wakes it and it rolls at once.
     */
    private static void pauseWhenFull(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, 1000, 5000);
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, new ItemStack(Items.STONE, 64));
        }
        vatAt(helper, VAT, "cow");
        long[] runs = new long[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rolls(helper).isPaused(), "a full output pauses the lab"))
                .thenExecute(() -> runs[0] = rolls(helper).runs()).thenIdle(QUIET).thenExecute(() -> {
                    helper.assertValueEqual(rolls(helper).runs(), runs[0], "runs while paused");
                    helper.assertValueEqual(rolls(helper).rolled(), 0L, "rolls while paused");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "nutrient while paused");
                    helper.assertValueEqual(hub.energy().stored(), 5000L, "MU while paused");
                    try (Transaction transaction = Transaction.openRoot()) {
                        // A cow drops beef and leather: two stacks need two free slots.
                        int taken = 0;
                        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.OUTPUT_FIRST + 2; slot++) {
                            taken += hub.storage().itemHandler().extract(slot, ItemResource.of(Items.STONE), 64,
                                    transaction);
                        }
                        helper.assertValueEqual(taken, 128, "stone taken out");
                        transaction.commit();
                    }
                }).thenExecuteAfter(2, () -> {
                    helper.assertValueEqual(rolls(helper).rolled(), 1L, "rolled once room opened");
                    helper.assertFalse(rolls(helper).isPaused(), "no longer paused");
                    helper.assertTrue(count(hub, Items.BEEF) >= 1, "beef in the freed slot");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.rollsNutrientPerRoll(), "nutrient for the roll");
                }).thenSucceed();
    }

    /**
     * Drops that do not fit wait in the hub's saved roll overflow instead of being lost: with no room for any drop, a
     * cow's roll keeps them all, the lab pauses and runs nothing, the overflow survives a save, and taking stone out
     * moves every waiting drop into the output and lets the lab go on.
     */
    private static void fullHubLosesNothing(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, 1000, 5000);
        // Room for one stone only: the output is not full, but no drop fits.
        hub.storage().slots().set(HubStorage.OUTPUT_FIRST, new ItemStack(Items.STONE, 63));
        for (int slot = HubStorage.OUTPUT_FIRST + 1; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, new ItemStack(Items.STONE, 64));
        }
        vatAt(helper, VAT, "cow");
        long[] runs = new long[1];
        int[] beef = new int[1];
        int[] leather = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(rolls(helper).rolled(), 1L, "the cow rolled"))
                .thenExecute(() -> {
                    beef[0] = count(hub, Items.BEEF) + overflow(hub, Items.BEEF);
                    leather[0] = count(hub, Items.LEATHER) + overflow(hub, Items.LEATHER);
                    helper.assertTrue(beef[0] >= 1 && beef[0] <= 3, "1 to 3 beef rolled: " + beef[0]);
                    helper.assertValueEqual(count(hub, Items.BEEF), 0, "no beef fits the output");
                    helper.assertTrue(hub.storage().hasRollOverflow(), "the rest waits in the overflow");
                    helper.assertTrue(rolls(helper).isPaused(), "the lab pauses");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.rollsNutrientPerRoll(), "nutrient for the one roll");
                    // The overflow is saved with the hub.
                    BlockPos spare = new BlockPos(5, 1, 1);
                    helper.setBlock(spare, FarmsContent.LAB_HUB.get());
                    LabHubBlockEntity copy = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                            .getBlockEntity(helper, spare, LabHubBlockEntity.class);
                    copy.loadWithComponents(hub.saveCustomOnly(helper.getLevel().registryAccess()),
                            helper.getLevel().registryAccess());
                    helper.assertValueEqual(overflow(copy, Items.BEEF) + overflow(copy, Items.LEATHER),
                            overflow(hub, Items.BEEF) + overflow(hub, Items.LEATHER), "overflow after a load");
                    helper.setBlock(spare, Blocks.AIR);
                    runs[0] = rolls(helper).runs();
                }).thenIdle(QUIET).thenExecute(() -> {
                    helper.assertValueEqual(rolls(helper).runs(), runs[0], "runs while drops wait");
                    helper.assertValueEqual(rolls(helper).rolled(), 1L, "no second roll while drops wait");
                    try (Transaction transaction = Transaction.openRoot()) {
                        for (int slot = HubStorage.OUTPUT_FIRST + 1; slot < HubStorage.OUTPUT_FIRST + 3; slot++) {
                            hub.storage().itemHandler().extract(slot, ItemResource.of(Items.STONE), 64, transaction);
                        }
                        transaction.commit();
                    }
                }).thenExecuteAfter(2, () -> {
                    helper.assertFalse(hub.storage().hasRollOverflow(), "the overflow went into the output");
                    helper.assertFalse(rolls(helper).isPaused(), "the lab goes on");
                    helper.assertValueEqual(count(hub, Items.BEEF), beef[0], "no beef lost");
                    helper.assertValueEqual(count(hub, Items.LEATHER), leather[0], "no leather lost");
                    helper.assertTrue(hub.nextRoll() > helper.getLevel().getGameTime(), "the next cycle is pending");
                }).thenSucceed();
    }

    private static int overflow(LabHubBlockEntity hub, Item item) {
        int total = 0;
        for (ItemStack stack : hub.storage().rollOverflow()) {
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** A hub saved mid-cycle and loaded again rolls at the saved time, not a full cycle after the load. */
    private static void saveMidCycle(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, 1000, 5000);
        vatAt(helper, VAT, "cow");
        long[] due = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(cycle() / 2, () -> {
                    due[0] = hub.nextRoll();
                    CompoundTag saved = hub.saveCustomOnly(helper.getLevel().registryAccess());
                    helper.setBlock(HUB, Blocks.AIR);
                    helper.setBlock(HUB, FarmsContent.LAB_HUB.get());
                    LabHubBlockEntity loaded = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                            .getBlockEntity(helper, HUB, LabHubBlockEntity.class);
                    loaded.loadWithComponents(saved, helper.getLevel().registryAccess());
                    helper.assertValueEqual(loaded.nextRoll(), due[0], "next roll after the load");
                    // The vat keeps its own cycle across a save too.
                    GelVat vat = vat(helper, VAT);
                    helper.assertValueEqual(vat.nextRoll(), due[0], "the vat's next roll");
                    GelVat loadedVat = reload(helper, vat);
                    helper.assertValueEqual(loadedVat.nextRoll(), due[0], "the vat's next roll after the load");
                }).thenWaitUntil(() -> helper.assertValueEqual(rolls(helper).rolled(), 1L, "rolled after the load"))
                .thenExecute(() -> {
                    long now = helper.getLevel().getGameTime();
                    helper.assertTrue(now >= due[0] && now <= due[0] + 5,
                            "rolled at the saved time " + due[0] + ", now " + now);
                    LabHubBlockEntity loaded = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                            .getBlockEntity(helper, HUB, LabHubBlockEntity.class);
                    helper.assertValueEqual(loaded.storage().tank().amount(),
                            1000 - FarmsServerConfig.rollsNutrientPerRoll(), "nutrient of the loaded hub");
                }).thenSucceed();
    }

    /**
     * A mob specimen goes in by hand (one of the stack), a second does not, sneaking with an empty hand takes it out.
     */
    private static void vatHandUse(GameTestHelper helper) {
        GelVat vat = vatAt(helper, VAT, null);
        ServerPlayer player = player(helper);
        ItemStack held = specimen("silverfish").copyWithCount(3);
        use(helper, player, held, VAT);
        helper.assertValueEqual(vat.specimen().getCount(), 1, "one specimen in the vat");
        helper.assertValueEqual(player.getMainHandItem().getCount(), 2, "two left in the hand");
        use(helper, player, player.getMainHandItem(), VAT);
        helper.assertValueEqual(player.getMainHandItem().getCount(), 2, "a full vat takes no second one");
        ItemStack crop = SpecimenItem
                .of(Specimen.fresh(SpecimenKind.CROP, ResourceLocation.withDefaultNamespace("wheat")));
        helper.assertFalse(GelVat.accepts(crop), "a crop specimen is not a mob");
        helper.assertFalse(GelVat.accepts(specimen("wither")), "bosses are refused");
        helper.assertFalse(GelVat.accepts(specimen("cow")), "animals go in stalls");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        use(helper, player, ItemStack.EMPTY, VAT);
        helper.assertTrue(vat.specimen().isEmpty(), "taken out");
        helper.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), specimen("silverfish")),
                "the specimen in the hand");
        helper.succeed();
    }

    /** A vat whose only block, its controller, breaks drops the controller and its specimen; nothing is lost. */
    private static void vatDropsSpecimen(GameTestHelper helper) {
        GelVat vat = vatAt(helper, VAT, "cow");
        vat.setNextRoll(helper.getLevel().getGameTime() + 100);
        helper.getLevel().destroyBlock(helper.absolutePos(VAT), true);
        AABB around = new AABB(helper.absolutePos(VAT)).inflate(3);
        helper.assertValueEqual(
                helper.getLevel()
                        .getEntitiesOfClass(ItemEntity.class, around,
                                entity -> entity.getItem().is(FarmsContent.VAT_CONTROLLER_ITEM.get()))
                        .size(),
                1, "dropped controllers");
        List<ItemEntity> specimens = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around,
                entity -> ItemStack.isSameItemSameComponents(entity.getItem(), specimen("cow")));
        helper.assertValueEqual(specimens.size(), 1, "dropped specimens");
        helper.assertFalse(vat.isAlive(), "the vat is gone");
        helper.succeed();
    }

    static int cycle() {
        return FarmsServerConfig.rollsCycleTicks(DangerClass.I);
    }

    /** A hub at {@link #HUB} with {@code nutrient} mB of basic medium and {@code mu} MU, and a tube beside it. */
    static LabHubBlockEntity lab(GameTestHelper helper, long nutrient, long mu) {
        helper.setBlock(HUB, FarmsContent.LAB_HUB.get());
        LabHubBlockEntity hub = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, HUB,
                LabHubBlockEntity.class);
        hub.storage().tank().set(FluidKey.of(NutrientFluids.BASIC_SOURCE.get()), nutrient);
        hub.energy().setStored(mu);
        helper.setBlock(TUBE, LabTubes.TUBE.block().get());
        return hub;
    }

    /**
     * A gel vat whose cage starts at {@code pos}, the size {@code mob} (a vanilla id) needs, holding a fresh specimen
     * of it, or a single empty cage block for null. The cage grows up and away from the lab tube at {@link #TUBE}: east
     * and north from {@link #VAT}, west and south from {@link #VAT_2}. The test pack sizes cows 1x1x1
     * ({@code vat_size/1x1x1}, and takes them out of Farms' {@code vat_size/3x3x2}), so a cow vat is one block.
     */
    static GelVat vatAt(GameTestHelper helper, BlockPos pos, @Nullable String mob) {
        VatSize size = mob == null ? new VatSize(1, 1) : sizeOf(mob);
        GelVat vat = cage(helper, pos, size.width(), size.height(), pos.getX() >= 3 ? 1 : -1, pos.getZ() >= 2 ? 1 : -1);
        if (mob != null) {
            vat.setSpecimen(specimen(mob));
        }
        return vat;
    }

    /** The cage size a fresh specimen of the vanilla mob {@code mob} needs, tags included. */
    static VatSize sizeOf(String mob) {
        ResourceLocation id = ResourceLocation.withDefaultNamespace(mob);
        float[] hitbox = VatSizes.hitbox(Specimen.fresh(SpecimenKind.MOB, id), BuiltInRegistries.ENTITY_TYPE.get(id));
        return VatSize.of(hitbox[0], hitbox[1]);
    }

    /**
     * Fills a box {@code width} by {@code width} across and {@code height} high from {@code pos}, along x by {@code dx}
     * and along z by {@code dz} (1 or -1), with a controller at the lower centre of the side through {@code pos}
     * (facing out of it, away from the box) and cage blocks; returns its vat.
     */
    static GelVat cage(GameTestHelper helper, BlockPos pos, int width, int height, int dx, int dz) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    if (y == 0 && z == 0 && x == width / 2) {
                        controller(helper, pos.offset(x * dx, 0, 0), dz > 0 ? Direction.NORTH : Direction.SOUTH);
                    } else {
                        helper.setBlock(pos.offset(x * dx, y, z * dz), FarmsContent.VAT_CAGE.get());
                    }
                }
            }
        }
        return vat(helper, pos);
    }

    /** Places a vat controller at {@code pos}, its screen facing {@code facing}. */
    static void controller(GameTestHelper helper, BlockPos pos, Direction facing) {
        helper.setBlock(pos,
                FarmsContent.VAT_CONTROLLER.get().defaultBlockState().setValue(VatControllerBlock.FACING, facing));
    }

    /** The vat's own tag in a core block's saved tag (Lib's {@code multiblock} record, its {@code state}). */
    static CompoundTag savedState(CompoundTag saved) {
        if (!saved.getCompound("multiblock").contains("state")) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no saved vat in " + saved);
        }
        return saved.getCompound("multiblock").getCompound("state");
    }

    /** The vat of the cage block at {@code pos}; fails the test when there is none. */
    static GelVat vat(GameTestHelper helper, BlockPos pos) {
        GelVat vat = VatCage.vatAt(helper.getLevel(), helper.absolutePos(pos)).orElse(null);
        if (vat == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no gel vat at " + pos);
        }
        return vat;
    }

    /**
     * Saves the vat's core block and loads it again as its chunk would: the core leaves Lib's index, a new block entity
     * reads the saved tag and restores the vat. Returns the loaded vat, a new object.
     */
    static GelVat reload(GameTestHelper helper, GelVat vat) {
        return reload(helper, vat, state -> {
        });
    }

    /** {@link #reload}, with {@code edit} changing the vat's saved tag first. */
    static GelVat reload(GameTestHelper helper, GelVat vat, Consumer<CompoundTag> edit) {
        ServerLevel level = helper.getLevel();
        BlockPos core = vat.corePos();
        if (!(level.getBlockEntity(core) instanceof VatControllerBlockEntity old)) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no core block entity at " + core);
        }
        // A block placed this tick has not had its first tick, which gives Lib's core its level; the level skips the
        // old block entity once it is replaced.
        old.onLoad();
        CompoundTag saved = old.saveWithFullMetadata(level.registryAccess());
        edit.accept(savedState(saved));
        old.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(core, old.getBlockState(), saved, level.registryAccess());
        if (loaded == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("the core did not load");
        }
        level.setBlockEntity(loaded);
        // The level calls it on its next tick too; a second call changes nothing.
        loaded.onLoad();
        GelVat again = VatCage.vatAt(level, core).orElse(null);
        if (again == null || again == vat) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no reloaded vat at " + core);
        }
        return again;
    }

    static ItemStack specimen(String mob) {
        return SpecimenItem.of(Specimen.fresh(SpecimenKind.MOB, ResourceLocation.withDefaultNamespace(mob)));
    }

    static LabRolls rolls(GameTestHelper helper) {
        LabNetwork lab = LabNetwork.at(helper.getLevel(), helper.absolutePos(TUBE)).orElse(null);
        if (lab == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no lab network at the tube");
        }
        return lab.rolls();
    }

    static int count(LabHubBlockEntity hub, Item item) {
        int total = 0;
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            ItemStack stack = hub.storage().slots().stack(slot);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    static void use(GameTestHelper helper, ServerPlayer player, ItemStack stack, BlockPos pos) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos absolute = helper.absolutePos(pos);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
    }
}
