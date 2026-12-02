package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.recipe.ItemOutput;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.machine.MachineContent;
import dev.silencebound.maxtech.storage.machine.MachineExport;
import dev.silencebound.maxtech.storage.machine.MachineKind;
import dev.silencebound.maxtech.storage.machine.ProcessingMachineBlockEntity;
import dev.silencebound.maxtech.storage.machine.StorageMachineMenu;
import dev.silencebound.maxtech.storage.machine.StorageMachineRecipe;
import dev.silencebound.maxtech.storage.material.MaterialContent;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The export button of Storage's machines (M7c): it adds the machine's recipe to the Recipe Book of the networks it
 * touches as the recipe auto-detect lists for that machine (same book id), it exports the recipe of the last run, and
 * it follows the access rules for a machine on a network (block or part) and one on none.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class MachineExportGameTests {
    private static final String[] NAMES = {"machine_export_matches_detect", "machine_export_button",
            "machine_export_last_run", "machine_export_owner_access", "machine_export_network_access"};
    private static final BlockPos MACHINE = new BlockPos(2, 1, 1);

    static {
        TestStorage.init();
        register(NAMES[0], MachineExportGameTests::matchesDetect);
        register(NAMES[1], MachineExportGameTests::button);
        register(NAMES[2], MachineExportGameTests::lastRun);
        register(NAMES[3], MachineExportGameTests::ownerAccess);
        register(NAMES[4], MachineExportGameTests::networkAccess);
    }

    private MachineExportGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("machine_export"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    private static ProcessingMachineBlockEntity machine(GameTestHelper helper, MachineKind kind, BlockPos pos) {
        helper.setBlock(pos, MachineContent.block(kind));
        return GameTestHelpers.getBlockEntity(helper, pos, ProcessingMachineBlockEntity.class);
    }

    private static ResourceLocation blockId(MachineKind kind) {
        return BuiltInRegistries.BLOCK.getKey(MachineContent.block(kind));
    }

    private static Recipe exported(ServerLevel level, RecipeHolder<StorageMachineRecipe> holder, MachineKind kind) {
        Recipe recipe = MachineExport.recipe(holder, level, blockId(kind));
        if (recipe == null) {
            throw new GameTestAssertException(holder.id() + " does not export");
        }
        return recipe;
    }

    private static void fill(ProcessingMachineBlockEntity machine) {
        MachineGameTests.insert(machine, MachineGameTests.stack(MaterialContent.LOGIC_DIE.get(), 1));
        MachineGameTests.insert(machine, MachineGameTests.stack(MaterialContent.INSULATED_COPPER_WIRE.get(), 2));
        MachineGameTests.insert(machine, MachineGameTests.stack(MaterialContent.OSCILLATOR.get(), 1));
        MachineGameTests.insert(machine, MachineGameTests.stack(MaterialContent.CIRCUIT_BOARD.get(), 1));
    }

    /** Whether an export went through the access check: added, or already in every book. */
    private static boolean allowed(MachineExport.Result result) {
        return result == MachineExport.Result.EXPORTED || result == MachineExport.Result.ALREADY;
    }

    /**
     * Every recipe of every processing machine exports to the recipe auto-detect lists for the machine: the same book
     * id, so exporting a detected recipe is a duplicate, a processing recipe for that machine block, with its recipe
     * id. A catalyst comes back and a chance output keeps its chance (a hand-made recipe with both shows them); an
     * input matching no item exports nothing.
     */
    private static void matchesDetect(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int compared = 0;
        int catalysts = 0;
        for (MachineKind kind : MachineKind.values()) {
            if (!kind.processes()) {
                continue;
            }
            int ofKind = 0;
            WorkerType worker = new WorkerType.Machine(new WorkerType.Target.Block(blockId(kind)));
            for (RecipeHolder<StorageMachineRecipe> holder : level.getRecipeManager()
                    .getAllRecipesFor(MachineContent.recipeType(kind))) {
                Recipe exported = exported(level, holder, kind);
                helper.assertValueEqual(exported.id(), DetectedRecipe.bookId(holder.id(), worker),
                        holder.id() + " has auto-detect's book id");
                helper.assertValueEqual(exported.worker(), worker, "for the machine block");
                helper.assertTrue(exported.mode() == Recipe.Mode.PROCESSING, "processing");
                helper.assertValueEqual(exported.recipe(), Optional.of(holder.id()), "recipe id");
                for (int i = 0; i < holder.value().inputs().size(); i++) {
                    boolean catalyst = !holder.value().inputs().get(i).consumed();
                    helper.assertValueEqual(exported.inputs().get(i).returned(), catalyst, holder.id() + " input " + i);
                    catalysts += catalyst ? 1 : 0;
                }
                ofKind++;
            }
            helper.assertTrue(ofKind > 0, kind.id() + " has recipes");
            compared += ofKind;
        }
        helper.assertTrue(compared > 10, "recipes compared: " + compared);
        helper.assertTrue(catalysts > 0, "a recipe with a mask catalyst");

        StorageMachineRecipe made = new StorageMachineRecipe(MachineKind.LITHOGRAPH, Optional.of("print"),
                List.of(new ItemInput(Ingredient.of(Items.IRON_INGOT), 3),
                        new ItemInput(Ingredient.of(Items.SHEARS), 1, false)),
                List.of(new ItemOutput(new ItemStackTemplate(Items.GOLD_INGOT, 2), ItemOutput.ALWAYS),
                        new ItemOutput(new ItemStackTemplate(Items.COAL), 2500)),
                1, 10, Optional.empty());
        RecipeHolder<StorageMachineRecipe> holder = new RecipeHolder<>(MaxtechStorage.id("export_test"), made);
        Recipe recipe = exported(level, holder, MachineKind.LITHOGRAPH);
        helper.assertValueEqual(recipe.inputs().get(0).amount(), 3L, "iron amount");
        helper.assertTrue(!recipe.inputs().get(0).returned() && recipe.inputs().get(1).returned(), "shears returned");
        helper.assertValueEqual(recipe.mainOutput(),
                new PatternOutput(StorageKeys.of(ItemKey.of(Items.GOLD_INGOT)), 2, 1f), "main output first");
        helper.assertValueEqual(recipe.outputs().get(1).chance(), 0.25f, "byproduct chance");

        HolderSet.Named<Item> emptyTag = null;
        for (HolderSet.Named<Item> tag : (Iterable<HolderSet.Named<Item>>) BuiltInRegistries.ITEM.getTags()
                .map(pair -> pair.getSecond())::iterator) {
            if (tag.size() == 0) {
                emptyTag = tag;
                break;
            }
        }
        if (emptyTag == null) {
            throw new GameTestAssertException("no empty item tag is bound");
        }
        StorageMachineRecipe empty = new StorageMachineRecipe(MachineKind.ASSEMBLER, Optional.empty(),
                List.of(new ItemInput(Ingredient.of(emptyTag.key()), 1)),
                List.of(new ItemOutput(new ItemStackTemplate(Items.COAL), ItemOutput.ALWAYS)), 1, 10, Optional.empty());
        helper.assertTrue(MachineExport.recipe(new RecipeHolder<>(MaxtechStorage.id("export_test_empty"), empty), level,
                blockId(MachineKind.ASSEMBLER)) == null, "an empty tag gives no recipe");
        helper.succeed();
    }

    /**
     * The button on a machine whose slots select a recipe: nothing to export while empty; on no network there is no
     * book to export into; beside a controller of a network with a library it adds the recipe to the book once, and a
     * second press finds it there.
     */
    private static void button(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "export_button");
        // The menu is valid only within reach of the machine.
        player.setPos(helper.absolutePos(MACHINE).getCenter());
        ProcessingMachineBlockEntity assembler = machine(helper, MachineKind.ASSEMBLER, MACHINE);
        StorageMachineMenu menu = StorageMachineMenu.forMachine(1, player.getInventory(), assembler);
        helper.assertTrue(!menu.exportable(), "an empty machine has nothing to export");
        helper.assertTrue(!menu.clickMenuButton(player, StorageMachineMenu.EXPORT_PATTERN), "no recipe, no export");
        helper.assertValueEqual(MachineExport.export(player, assembler), MachineExport.Result.NO_RECIPE, "no recipe");
        fill(assembler);
        BlockPos core = NetworkGameTests.at(1);
        BlockPos library = core.below();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(assembler.exportRecipe() != null, "recipe matched"))
                .thenExecute(() -> {
                    helper.assertTrue(menu.exportable(), "exportable once matched");
                    helper.assertValueEqual(MachineExport.export(player, assembler), MachineExport.Result.NO_LIBRARY,
                            "no book on no network");
                    // The controller beside the machine puts it on a network; the player owns it.
                    NetworkGameTests.controller(helper, 1);
                    NetworkGameTests.controllerEntity(helper, core).setOwner(OwnerRecord.of(player));
                    BookCrafting.library(helper, library);
                }).thenWaitUntil(() -> BookCrafting.book(helper, library, List.of())).thenExecute(() -> {
                    helper.assertTrue(menu.clickMenuButton(player, StorageMachineMenu.EXPORT_PATTERN), "the button");
                    LibraryCoreBlockEntity core1 = GameTestHelpers.getBlockEntity(helper, library,
                            LibraryCoreBlockEntity.class);
                    Recipe expected = exported(helper.getLevel(), Objects.requireNonNull(assembler.exportRecipe()),
                            MachineKind.ASSEMBLER);
                    helper.assertValueEqual(core1.book().get(expected.id()), Optional.of(expected), "in the book");
                    helper.assertValueEqual(expected.mainOutput().key(),
                            StorageKeys.of(ItemKey.of(MaterialContent.BASIC_LOGIC_PROCESSOR.get())), "main output");
                    helper.assertValueEqual(MachineExport.export(player, assembler), MachineExport.Result.ALREADY,
                            "a second press finds it there");
                    helper.assertTrue(!menu.clickMenuButton(player, 7), "an unknown button");
                }).thenSucceed();
    }

    /** After a run used up its inputs the machine still exports the recipe it ran. */
    private static void lastRun(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "export_last_run");
        ProcessingMachineBlockEntity assembler = machine(helper, MachineKind.ASSEMBLER, MACHINE);
        fill(assembler);
        MachineGameTests.charge(assembler, 20_000);
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertValueEqual(assembler.outputs().stack(0).getCount(), 1, "one processor"))
                .thenWaitUntil(() -> helper.assertTrue(assembler.currentRecipe() == null, "nothing selected now"))
                .thenExecute(() -> {
                    RecipeHolder<StorageMachineRecipe> holder = assembler.exportRecipe();
                    helper.assertTrue(holder != null, "the last run's recipe");
                    helper.assertValueEqual(
                            exported(helper.getLevel(), Objects.requireNonNull(holder), MachineKind.ASSEMBLER)
                                    .mainOutput().key(),
                            StorageKeys.of(ItemKey.of(MaterialContent.BASIC_LOGIC_PROCESSOR.get())),
                            "the last run's output");
                    helper.assertValueEqual(MachineExport.export(player, assembler), MachineExport.Result.NO_LIBRARY,
                            "exportable, though no book is in reach");
                }).thenSucceed();
    }

    /** A machine on no network follows its owner: a stranger is refused, the owner is not. */
    private static void ownerAccess(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = NetworkGameTests.player(level, "export_owner");
        ServerPlayer stranger = NetworkGameTests.player(level, "export_stranger");
        ProcessingMachineBlockEntity assembler = machine(helper, MachineKind.ASSEMBLER, MACHINE);
        assembler.setOwner(OwnerRecord.of(owner));
        fill(assembler);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(assembler.exportRecipe() != null, "matched"))
                .thenExecute(() -> {
                    helper.assertValueEqual(MachineExport.export(stranger, assembler), MachineExport.Result.DENIED,
                            "a stranger");
                    helper.assertValueEqual(MachineExport.export(owner, assembler), MachineExport.Result.NO_LIBRARY,
                            "the owner passes the check");
                }).thenSucceed();
    }

    /**
     * A machine touching a network (an interface block, or an interface part on a cable) takes the network's rules:
     * craft access exports, deposit access does not, and a network's rules override the machine's owner. Without a
     * security module the network's owner rule applies.
     */
    private static void networkAccess(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = NetworkGameTests.player(level, "export_net_owner");
        ServerPlayer depositor = NetworkGameTests.player(level, "export_depositor");
        ServerPlayer crafter = NetworkGameTests.player(level, "export_crafter");
        BlockPos core = NetworkGameTests.controller(helper, 1);
        BlockPos library = core.below();
        BookCrafting.library(helper, library);
        NetworkGameTests.controllerEntity(helper, core).setOwner(OwnerRecord.of(owner));
        // A cable with an interface part facing up at x = 2, an interface block at x = 3; a machine above each.
        NetworkGameTests.cables(helper, 2, 2, CableContent.STORAGE_CABLE_TIER_1.type().get());
        var parts = PartGameTests.parts(helper, 2);
        helper.assertTrue(parts.place(Direction.UP, InterfaceContent.INTERFACE_PART, null,
                new ItemStack(InterfaceContent.INTERFACE_PART_ITEM.get())), "part placed");
        helper.setBlock(NetworkGameTests.at(3), InterfaceContent.INTERFACE.get());
        ProcessingMachineBlockEntity partMachine = machine(helper, MachineKind.ASSEMBLER,
                NetworkGameTests.at(2).above());
        ProcessingMachineBlockEntity assembler = machine(helper, MachineKind.ASSEMBLER, NetworkGameTests.at(3).above());
        for (ProcessingMachineBlockEntity machine : List.of(assembler, partMachine)) {
            machine.setOwner(OwnerRecord.of(depositor));
            fill(machine);
        }
        BlockPos module = core.above();
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(assembler.exportRecipe() != null && partMachine.exportRecipe() != null, "matched");
            helper.assertTrue(NetworkGameTests.network(helper, NetworkGameTests.at(3)) != null, "interface joined");
            BookCrafting.book(helper, library, List.of());
        }).thenExecute(() -> {
            helper.assertValueEqual(MachineExport.export(depositor, assembler), MachineExport.Result.DENIED,
                    "the machine's owner is not the network's owner");
            helper.assertValueEqual(MachineExport.export(owner, assembler), MachineExport.Result.EXPORTED,
                    "the network's owner");
            ControllerClusterGameTests.expansion(helper, module, ExpansionContent.SECURITY_MODULE);
            ControllerBlockEntity controller = NetworkGameTests.controllerEntity(helper, core);
            controller.setSecurity(SecuritySettings.DEFAULT
                    .withPlayer(depositor.getUUID(), depositor.getGameProfile().getName(), AccessLevel.DEPOSIT)
                    .withPlayer(crafter.getUUID(), crafter.getGameProfile().getName(), AccessLevel.CRAFT));
        }).thenWaitUntil(
                () -> helper.assertTrue(NetworkGameTests.controllerEntity(helper, core).secured(), "module active"))
                .thenExecute(() -> {
                    helper.assertValueEqual(MachineExport.export(depositor, assembler), MachineExport.Result.DENIED,
                            "deposit access is not enough");
                    helper.assertTrue(allowed(MachineExport.export(crafter, assembler)), "craft access");
                    helper.assertValueEqual(MachineExport.export(depositor, partMachine), MachineExport.Result.DENIED,
                            "deposit access at a part");
                    helper.assertTrue(allowed(MachineExport.export(crafter, partMachine)), "craft access at a part");
                }).thenSucceed();
    }
}
