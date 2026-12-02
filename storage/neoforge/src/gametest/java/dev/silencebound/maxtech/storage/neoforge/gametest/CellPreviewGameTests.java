package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.bulk.BulkContent;
import dev.silencebound.maxtech.storage.bulk.BulkContents;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellContents;
import dev.silencebound.maxtech.storage.cell.CellInventory;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.save.KeptValue;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Content previews in item tooltips: a cell leaving its drive carries a summary of its biggest kinds (without their
 * components), kept current by changes that leave its bytes alone and dropped when it is empty; a summary that no
 * longer reads is none; the tooltip lists the shown kinds and "+N more"; a bulk drive item previews its one kind.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CellPreviewGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final Item[] ITEMS = {Items.STONE, Items.COBBLESTONE, Items.DIRT, Items.SAND, Items.GRAVEL,
            Items.OAK_LOG, Items.OAK_PLANKS, Items.GLASS, Items.IRON_INGOT, Items.GOLD_INGOT, Items.COAL,
            Items.REDSTONE, Items.LAPIS_LAZULI};

    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        test("cell_preview_summary", CellPreviewGameTests::summary);
        test("cell_preview_follows_changes", CellPreviewGameTests::followsChanges);
        test("cell_preview_unreadable_is_none", CellPreviewGameTests::unreadable);
        test("cell_preview_bulk_drive", CellPreviewGameTests::bulkDrive);
    }

    private CellPreviewGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("cell_preview"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 200, 0, true)));
        }
    }

    /**
     * Fourteen kinds: the summary keeps the twelve biggest, biggest first, the named diamond without its name, and
     * counts all fourteen; the tooltip has a line for each shown kind and "+2 more".
     */
    private static void summary(GameTestHelper helper) {
        DriveBlockEntity drive = CellGameTests.drive(helper, new BlockPos(1, 1, 1));
        drive.insertCell(CellGameTests.cell(CellContent.ITEM_TYPE.id(), 4));
        helper.startSequence().thenWaitUntil(() -> CellGameTests.mounted(helper, drive, 0)).thenExecute(() -> {
            CellInventory cell = CellGameTests.mounted(helper, drive, 0);
            for (int i = 0; i < ITEMS.length; i++) {
                CellGameTests.insert(cell, StorageKeys.of(ItemKey.of(ITEMS[i])), 10L * (i + 1));
            }
            CellGameTests.insert(cell, StorageKeys.of(CellGameTests.named("big")), 500);
            ItemStack out = drive.removeCell();
            CellContents contents = contents(out);
            helper.assertValueEqual(contents.kinds(), 14, "kinds counted");
            helper.assertValueEqual(contents.top().size(), TooltipBuilder.PREVIEW_MAX, "kinds kept");
            StoredKey<?> first = contents.top().getFirst().key();
            helper.assertValueEqual(first, StorageKeys.of(ItemKey.of(Items.DIAMOND)),
                    "the biggest, without its components");
            helper.assertValueEqual(contents.top().getFirst().amount(), 500L, "its amount");
            helper.assertValueEqual(contents.top().get(1).key(), StorageKeys.of(ItemKey.of(Items.LAPIS_LAZULI)),
                    "next biggest");
            helper.assertValueEqual(contents.top().getLast().amount(), 30L, "the smallest kept");
            for (int i = 1; i < contents.top().size(); i++) {
                helper.assertTrue(contents.top().get(i - 1).amount() >= contents.top().get(i).amount(),
                        "not biggest first at " + i);
            }
            List<Component> lines = tooltip(out);
            int shown = 0;
            List<Object> more = List.of();
            for (Component line : lines) {
                if (line.getContents() instanceof TranslatableContents key) {
                    if (key.getKey().equals(TooltipBuilder.STAT_KEY)) {
                        shown++;
                    } else if (key.getKey().equals(TooltipBuilder.PREVIEW_MORE_KEY)) {
                        more = List.of(key.getArgs());
                    }
                }
            }
            helper.assertValueEqual(shown, TooltipBuilder.PREVIEW_MAX, "preview lines in " + lines);
            helper.assertValueEqual(more, List.<Object>of(2), "more line");
        }).thenSucceed();
    }

    /**
     * A change that leaves the bytes as they were, after the summary was written once in the same drive, still updates
     * it on the next write; emptied, the cell drops it.
     */
    private static void followsChanges(GameTestHelper helper) {
        DriveBlockEntity drive = CellGameTests.drive(helper, new BlockPos(1, 1, 1));
        drive.insertCell(CellGameTests.cell(CellContent.ITEM_TYPE.id(), 1));
        StoredKey<ItemKey> cobble = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
        helper.startSequence().thenWaitUntil(() -> CellGameTests.mounted(helper, drive, 0)).thenExecute(() -> {
            CellInventory cell = CellGameTests.mounted(helper, drive, 0);
            CellGameTests.insert(cell, cobble, 9);
            ItemStack out = drive.removeCell();
            helper.assertValueEqual(contents(out).top().getFirst().amount(), 9L, "first summary");
            drive.insertCell(out);
        }).thenWaitUntil(() -> CellGameTests.mounted(helper, drive, 0)).thenExecute(() -> {
            CellInventory cell = CellGameTests.mounted(helper, drive, 0);
            long bytes = cell.usedBytes();
            // A save writes the summary once; the change after it must still reach the item.
            drive.saveWithoutMetadata(helper.getLevel().registryAccess());
            CellGameTests.insert(cell, cobble, 1);
            helper.assertValueEqual(cell.usedBytes(), bytes, "the test needs a change within a byte");
            ItemStack out = drive.removeCell();
            helper.assertValueEqual(contents(out).top().getFirst().amount(), 10L, "summary after the change");
            drive.insertCell(out);
        }).thenWaitUntil(() -> CellGameTests.mounted(helper, drive, 0)).thenExecute(() -> {
            CellGameTests.extract(CellGameTests.mounted(helper, drive, 0), cobble, 10);
            ItemStack out = drive.removeCell();
            helper.assertTrue(out.get(ModDataComponents.CELL_CONTENTS.get()) == null, "an empty cell kept a summary");
        }).thenSucceed();
    }

    /** A saved summary naming an item that no longer exists reads as none instead of failing the stack. */
    private static void unreadable(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CompoundTag entry = new CompoundTag();
        CompoundTag key = new CompoundTag();
        key.putString("kind", "item");
        key.putString("id", "gone_mod:gone_item");
        entry.put("key", key);
        entry.putLong("amount", 5);
        ListTag top = new ListTag();
        top.add(entry);
        CompoundTag tag = new CompoundTag();
        tag.put("top", top);
        tag.putInt("kinds", 1);
        CellContents read = CellContents.CODEC.parse(ops, tag).getOrThrow();
        helper.assertValueEqual(read, CellContents.EMPTY, "unreadable summary");
        CellContents kept = new CellContents(
                List.of(new CellContents.Entry(StorageKeys.of(ItemKey.of(Items.STONE)), 3)), 4);
        Tag saved = CellContents.CODEC.encodeStart(ops, kept).getOrThrow();
        helper.assertValueEqual(CellContents.CODEC.parse(ops, saved).getOrThrow(), kept, "round trip");
        helper.succeed();
    }

    /** A bulk drive item lists its one kind under its contents line. */
    private static void bulkDrive(GameTestHelper helper) {
        ItemStack bulk = new ItemStack(BulkContent.BULK_DRIVE.get());
        bulk.set(BulkContent.CONTENTS.get(), KeptValue.of(new BulkContents(ItemKey.of(Items.COBBLESTONE), 5_000)));
        List<Component> lines = tooltip(bulk);
        boolean found = false;
        for (Component line : lines) {
            found |= line.getContents() instanceof TranslatableContents key
                    && key.getKey().equals(TooltipBuilder.STAT_KEY) && key.getArgs().length == 2
                    && key.getArgs()[1] instanceof Component amount && amount.getString().equals("5,000");
        }
        helper.assertTrue(found, "no preview line in " + lines);
        helper.succeed();
    }

    private static CellContents contents(ItemStack stack) {
        CellContents contents = stack.get(ModDataComponents.CELL_CONTENTS.get());
        if (contents == null) {
            throw new GameTestAssertException(("No content summary on " + stack));
        }
        return contents;
    }

    @SuppressWarnings("deprecation") // the override hook is deprecated for callers; tests call it like the tooltip
    private static List<Component> tooltip(ItemStack stack) {
        List<Component> lines = new ArrayList<>();
        stack.getItem().appendHoverText(stack, Item.TooltipContext.EMPTY, lines, TooltipFlag.NORMAL);
        return lines;
    }
}
