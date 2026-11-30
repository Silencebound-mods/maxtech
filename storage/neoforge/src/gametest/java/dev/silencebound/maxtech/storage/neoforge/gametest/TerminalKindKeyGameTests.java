package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import dev.silencebound.maxtech.lib.sync.ClientSyncedList;
import dev.silencebound.maxtech.lib.sync.SyncedListUpdate;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.request.PlanView;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.TerminalPins;
import dev.silencebound.maxtech.storage.terminal.TerminalSource;
import dev.silencebound.maxtech.storage.terminal.export.ExportOutputs;
import dev.silencebound.maxtech.storage.terminal.filter.ViewFilterContent;
import dev.silencebound.maxtech.storage.terminal.filter.ViewFilterMenu;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.jspecify.annotations.Nullable;

/**
 * Terminals, their payloads and the crafting views on Lib's kind keys (ADR-0017, KindKey part d): pins saved with stack
 * keys load; the list sends the same items and fluids with the same counts and never energy or an unknown kind; a
 * serverbound key of an unknown resource is refused; a job with a step of an unknown kind still has a view.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class TerminalKindKeyGameTests {
    private static final List<String> NAMES = new ArrayList<>();
    private static final String MISSING_KIND = "maxtech_missing:essence";
    private static final StackKey COBBLE = ItemKey.of(Items.COBBLESTONE);
    private static final StackKey WATER = FluidKey.of(Fluids.WATER);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("kindkey_terminal_old_pins_load", TerminalKindKeyGameTests::oldPinsLoad);
        register("kindkey_terminal_lists_items_and_fluids", TerminalKindKeyGameTests::listsItemsAndFluids);
        register("kindkey_terminal_serverbound_unknown_refused", TerminalKindKeyGameTests::serverboundUnknownRefused);
        register("kindkey_crafting_unknown_job_view", TerminalKindKeyGameTests::unknownJobView);
    }

    private TerminalKindKeyGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("terminal_kindkey"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 100);
        }
    }

    // ---- helpers

    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerPlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.setPos(helper.absoluteVec(new BlockPos(2, 2, 2).getCenter()));
        return player;
    }

    private static KindKey<?> unknown(GameTestHelper helper) {
        CompoundTag tag = new CompoundTag();
        tag.putString(KindKey.KIND_FIELD, MISSING_KIND);
        tag.putString("id", "maxtech_missing:essence_of_gold");
        KindKey<?> key = KindKey.CODEC
                .parse(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), tag)
                .getOrThrow();
        if (!key.isUnknown()) {
            throw new GameTestAssertException("not an unknown resource: " + key);
        }
        return key;
    }

    private static RegistryFriendlyByteBuf buffer(GameTestHelper helper) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
    }

    /** Whether {@code run} throws; the stream codecs throw encoder and decoder exceptions. */
    private static boolean throwsOn(Runnable run) {
        try {
            run.run();
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** A terminal source over fixed keys by id; it moves nothing. */
    private static final class FixedSource implements TerminalSource {
        private final List<KindKey<?>> keys;
        private final long[] amounts;

        FixedSource(List<KindKey<?>> keys, long... amounts) {
            this.keys = keys;
            this.amounts = amounts;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public boolean canAccess(Player player) {
            return true;
        }

        @Override
        public Int2LongMap contents() {
            Int2LongOpenHashMap contents = new Int2LongOpenHashMap();
            for (int id = 0; id < keys.size(); id++) {
                contents.put(id, amounts[id]);
            }
            return contents;
        }

        @Override
        public @Nullable KindKey<?> key(int id) {
            return id >= 0 && id < keys.size() ? keys.get(id) : null;
        }

        @Override
        public long amount(int id) {
            return id >= 0 && id < keys.size() ? amounts[id] : 0;
        }

        @Override
        public long insert(KindKey<?> key, long amount, TransactionContext transaction) {
            return 0;
        }

        @Override
        public long extract(KindKey<?> key, long amount, TransactionContext transaction) {
            return 0;
        }

        @Override
        public void watch(TerminalMenu menu) {
        }

        @Override
        public void unwatch(TerminalMenu menu) {
        }

        @Override
        public int status(int field) {
            return 0;
        }
    }

    // ---- tests

    /**
     * A prefs file written before kind keys: its cobblestone and water pins, saved as stack keys, load as their kind
     * keys; a pin of a kind no mod registers loads as an unknown resource and is written back unchanged, the others in
     * the stack key format, so an older build keeps them.
     */
    private static void oldPinsLoad(GameTestHelper helper) {
        DynamicOps<JsonElement> ops = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        JsonArray old = new JsonArray();
        old.add(StackKey.CODEC.encodeStart(ops, COBBLE).getOrThrow());
        old.add(StackKey.CODEC.encodeStart(ops, WATER).getOrThrow());
        JsonElement missing = KindKey.CODEC.encodeStart(ops, unknown(helper)).getOrThrow();
        old.add(missing);
        List<KindKey<?>> pins = TerminalPins.read(old, ops);
        helper.assertValueEqual(pins.size(), 3, "every pin loaded");
        helper.assertValueEqual(pins.get(0), StorageKeys.of(COBBLE), "the cobblestone pin");
        helper.assertValueEqual(pins.get(1), StorageKeys.of(WATER), "the water pin");
        helper.assertTrue(pins.get(2).isUnknown(), "the pin of a missing kind is kept");
        JsonArray written = TerminalPins.write(pins, ops);
        helper.assertValueEqual(written.get(2), missing, "the missing kind's pin is written back unchanged");
        helper.assertValueEqual(written.get(0), old.get(0), "the item pin is written as a stack key");
        helper.assertValueEqual(written.get(1), old.get(1), "the fluid pin is written as a stack key");
        helper.assertValueEqual(TerminalPins.read(written, ops), pins, "and read back the same");
        helper.succeed();
    }

    /**
     * A source holding cobblestone, water, energy and a resource of a kind no mod registers: the client's list, decoded
     * through the payload codec, holds exactly the cobblestone and the water under their ids with their counts.
     */
    private static void listsItemsAndFluids(GameTestHelper helper) {
        ServerPlayer player = player(helper, "kindkey_terminal");
        FixedSource source = new FixedSource(List.of(StorageKeys.of(COBBLE), StorageKeys.of(WATER),
                new KindKey<>(ResourceKinds.ENERGY, EnergyKey.INSTANCE), unknown(helper)), 640, 1500, 100, 7);
        List<SyncedListUpdate<KindKey<?>>> sent = new ArrayList<>();
        TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), source, sent::add);
        player.containerMenu = menu;
        menu.clickMenuButton(player, new TerminalAction(TerminalAction.Kind.REFRESH, -1).buttonId());
        menu.broadcastChanges();
        ClientSyncedList<KindKey<?>> client = TerminalGameTests.replay(helper, sent);
        helper.assertValueEqual(client.size(), 2, "only the item and the fluid are listed");
        helper.assertValueEqual(client.entry(0), StorageKeys.of(COBBLE), "the cobblestone");
        helper.assertValueEqual(client.count(0), 640L, "its count");
        helper.assertValueEqual(client.entry(1), StorageKeys.of(WATER), "the water");
        helper.assertValueEqual(client.count(1), 1500L, "its amount");
        helper.succeed();
    }

    /**
     * The serverbound key codecs refuse an unknown resource both ways (a view filter ghost, a craft request, an export
     * list); a key of a kind only the client has arrives as an unknown resource, which the view filter refuses.
     */
    private static void serverboundUnknownRefused(GameTestHelper helper) {
        KindKey<?> unknown = unknown(helper);
        helper.assertTrue(throwsOn(
                () -> ViewFilterMenu.Ghost.CODEC.encode(buffer(helper), new ViewFilterMenu.Ghost(1, 0, unknown))),
                "a client cannot send an unknown ghost");
        helper.assertTrue(
                throwsOn(() -> RequestPayloads.Request.CODEC.encode(buffer(helper), new RequestPayloads.Request(1,
                        RequestPayloads.Action.PLAN, 1, Optional.of(unknown), 1, Optional.empty()))),
                "nor an unknown request");
        helper.assertTrue(throwsOn(() -> ExportOutputs.Book.CODEC.encode(buffer(helper),
                new ExportOutputs.Book(1, false, List.of(unknown)))), "nor an unknown export key");

        // A hand-made packet: an unknown resource (length -1) is refused on decoding.
        RegistryFriendlyByteBuf forged = buffer(helper);
        forged.writeVarInt(1);
        forged.writeVarInt(0);
        forged.writeResourceLocation(ResourceLocation.withDefaultNamespace("item"));
        forged.writeInt(-1);
        helper.assertTrue(throwsOn(() -> ViewFilterMenu.Ghost.CODEC.decode(forged)), "a forged unknown resource");

        // A kind only the client has: its payload is skipped and the key is an unknown resource.
        RegistryFriendlyByteBuf clientOnly = buffer(helper);
        clientOnly.writeVarInt(1);
        clientOnly.writeVarInt(0);
        clientOnly.writeResourceLocation(ResourceLocation.parse(MISSING_KIND));
        clientOnly.writeInt(3);
        clientOnly.writeBytes(new byte[]{1, 2, 3});
        ViewFilterMenu.Ghost ghost = ViewFilterMenu.Ghost.CODEC.decode(clientOnly);
        helper.assertTrue(ghost.key().isUnknown(), "arrives as an unknown resource");

        ServerPlayer player = player(helper, "kindkey_filter");
        player.getInventory().selected = 0;
        player.getInventory().setItem(0, new ItemStack(ViewFilterContent.VIEW_FILTER.get()));
        ViewFilterMenu menu = ViewFilterMenu.server(1, player.getInventory());
        player.containerMenu = menu;
        helper.assertTrue(!menu.setEntry(0, ghost.key()), "the view filter refuses it");
        helper.assertTrue(!menu.setEntry(1, new KindKey<>(ResourceKinds.ENERGY, EnergyKey.INSTANCE)), "and energy");
        helper.assertTrue(menu.filter().isBlank(), "the filter is unchanged");
        helper.assertTrue(menu.setEntry(0, StorageKeys.of(COBBLE)), "an item is taken");
        helper.succeed();
    }

    /**
     * A job whose second step is of a kind no mod registers (a hand-edited save, a removed addon): its view keeps one
     * node per step, so progress indexes stay right, and leaves the unknown step out of the tiles and missing list.
     */
    private static void unknownJobView(GameTestHelper helper) {
        KindKey<?> unknown = unknown(helper);
        KindKey<?> cobble = StorageKeys.of(COBBLE);
        List<CraftingJob.Step> steps = List.of(new CraftingJob.Step(-1, 2, cobble, 8, 0, 8, 0, 8, -1),
                new CraftingJob.Step(0, 1, unknown, 8, 0, 0, 8, 0, -1));
        CraftingJob job = new CraftingJob(UUID.randomUUID(), Optional.empty(), cobble, 8, steps, List.of(),
                JobState.RUNNING, 0);
        PlanView view = PlanView.of(job, helper.getLevel(), true);
        helper.assertValueEqual(view.nodes().size(), 2, "one node per step");
        helper.assertValueEqual(view.nodeKey(1), unknown, "the unknown step keeps its node");
        for (PlanView.Tile tile : view.tiles()) {
            helper.assertTrue(!tile.key().isUnknown(), "no tile of the unknown kind");
        }
        helper.assertTrue(view.missing().isEmpty(), "the unknown step is not listed as missing");
        RegistryFriendlyByteBuf buf = buffer(helper);
        PlanView.STREAM_CODEC.encode(buf, view);
        PlanView decoded = PlanView.STREAM_CODEC.decode(buf);
        helper.assertTrue(decoded.nodeKey(1).isUnknown(), "the client gets it as an unknown resource");
        helper.assertValueEqual(decoded.nodeKey(0), cobble, "and the cobblestone as it is");
        helper.succeed();
    }
}
