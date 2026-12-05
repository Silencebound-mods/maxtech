package dev.silencebound.maxtech.lib.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.research.CounterOption;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchAction;
import dev.silencebound.maxtech.lib.api.research.ResearchMenuSync;
import dev.silencebound.maxtech.lib.api.research.ResearchMode;
import dev.silencebound.maxtech.lib.api.research.ResearchNotesItem;
import dev.silencebound.maxtech.lib.api.research.ResearchOptionType;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import dev.silencebound.maxtech.lib.api.research.SkipTokenItem;
import dev.silencebound.maxtech.lib.api.research.TreeSpec;
import dev.silencebound.maxtech.lib.api.research.Waiters;
import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.research.UnlockSnapshot;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.lib.neoforge.MaxtechLibNeoForge;
import dev.silencebound.maxtech.lib.neoforge.api.research.ResearchLootModifier;
import dev.silencebound.maxtech.lib.research.ResearchCommand;
import dev.silencebound.maxtech.lib.research.ResearchPayloads;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryEntry;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.research.ResearchEvents;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The research engine in a running server, on a three-entry test tree registered here at mod construction ({@code
 * data/maxtech_lib/maxtech_lib/test_research}: start, alpha (task "stored" 10 or 5 points; unlocks test_alpha), beta
 * (after alpha; "stored" 20; unlocks test_beta)): gates for owners and players, the menu sync, the commands,
 * advancement points, the items, the loot modifier, and waiters woken when research is turned off.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class ResearchGameTests {
    public static final ResourceLocation ALPHA_ENTRY = MaxtechLib.id("alpha");
    public static final ResourceLocation BETA_ENTRY = MaxtechLib.id("beta");
    public static final ResourceLocation ALPHA = MaxtechLib.id("test_alpha");
    public static final ResourceLocation BETA = MaxtechLib.id("test_beta");
    /** The mode the test tree reads; only the mode test, alone in its batch, changes it. */
    static volatile ResearchMode mode = ResearchMode.STANDARD;
    /** The chance of the test loot modifier. */
    static volatile double lootChance;

    /** A counter option for the test tree. */
    record Task(String counter, long count) implements CounterOption {
        static final MapCodec<Task> CODEC = RecordCodecBuilder
                .mapCodec(instance -> instance.group(Codec.STRING.fieldOf("counter").forGetter(Task::counter),
                        Codec.LONG.fieldOf("count").forGetter(Task::count)).apply(instance, Task::new));
        static final ResearchOptionType<Task> TYPE = new ResearchOptionType<>("task", CODEC);

        @Override
        public long target(double scale) {
            return Math.max(1L, (long) Math.ceil(count * scale));
        }

        @Override
        public ResearchOptionType<?> type() {
            return TYPE;
        }
    }

    public static final TreeSpec TREE = ResearchTrees.register(TreeSpec.builder(MaxtechLib.id("test_research"))
            .option(Task.TYPE).mode(() -> mode).pointsPerToken(() -> 10L).advancementPoints(() -> 5L).build());
    private static final Gate ALPHA_GATE = ResearchTrees.gate(TREE, ALPHA);
    private static final Gate BETA_GATE = ResearchTrees.gate(TREE, BETA);

    private static final RegistryHelper.Registrar<Item> ITEMS = Platform.get().registry().registrar(MaxtechLib.MOD_ID,
            Registries.ITEM);
    private static final RegistryEntry<Item, ResearchNotesItem> NOTES = ITEMS.register("test_research_notes",
            id -> new ResearchNotesItem(new Item.Properties(), TREE, random -> 7L));
    private static final RegistryEntry<Item, SkipTokenItem> TOKEN = ITEMS.register("test_skip_token",
            id -> new SkipTokenItem(new Item.Properties(), TREE));
    private static final ResearchLootModifier.Kind NOTES_LOOT = ResearchLootModifier.kind(NOTES, () -> lootChance);
    private static final RegistryHelper.Registrar<MapCodec<? extends IGlobalLootModifier>> LOOT = Platform.get()
            .registry().registrar(MaxtechLib.MOD_ID, NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS);

    private static final String[] NAMES = {"research_gate_owner_and_player", "research_register_after_close_throws",
            "research_menu_sync_sends_on_change", "research_commands_grant_revoke_reset",
            "research_advancement_points_once", "research_items_notes_and_token", "research_loot_modifier_chests",
            "research_snapshots_sent_on_events", "research_view_reaches_open_menu", "research_menu_refresh_limited",
            "research_events_forward_completion"};
    private static final String MODE = "research_off_wakes_waiters";
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);

    static {
        LOOT.register("test_research_notes", NOTES_LOOT::codec);
        FUNCTIONS.register(NAMES[0], () -> ResearchGameTests::gateOwnerAndPlayer);
        FUNCTIONS.register(NAMES[1], () -> ResearchGameTests::registerAfterClose);
        FUNCTIONS.register(NAMES[2], () -> ResearchGameTests::menuSync);
        FUNCTIONS.register(NAMES[3], () -> ResearchGameTests::commands);
        FUNCTIONS.register(NAMES[4], () -> ResearchGameTests::advancementPoints);
        FUNCTIONS.register(NAMES[5], () -> ResearchGameTests::items);
        FUNCTIONS.register(NAMES[6], () -> ResearchGameTests::loot);
        FUNCTIONS.register(NAMES[7], () -> ResearchGameTests::snapshotsSent);
        FUNCTIONS.register(NAMES[8], () -> ResearchGameTests::viewReachesMenu);
        FUNCTIONS.register(NAMES[9], () -> ResearchGameTests::refreshLimited);
        FUNCTIONS.register(NAMES[10], () -> ResearchGameTests::eventsForwardCompletion);
        FUNCTIONS.register(MODE, () -> ResearchGameTests::offWakesWaiters);
    }

    private ResearchGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("research"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, LibGameTests.EMPTY_STRUCTURE, 40, 0, true)));
        }
        ResourceLocation id = MaxtechLib.id(MODE);
        event.registerTest(id,
                new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                        new TestData<>(event.registerEnvironment(MaxtechLib.id("research_mode")),
                                LibGameTests.EMPTY_STRUCTURE, 40, 0, true)));
    }

    /** A server player that never joins: no connection, a solo team of its own. */
    static ServerPlayer player(ServerLevel level, String name) {
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), name),
                ClientInformation.createDefault());
        player.getAbilities().instabuild = false;
        return player;
    }

    static ResearchState team(ServerLevel level, ServerPlayer player) {
        return Research.team(level.getServer(), TREE, player.getUUID());
    }

    private static void gateOwnerAndPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(level, "research_gate");
        OwnerRecord owner = OwnerRecord.of(player);
        helper.assertValueEqual(Research.data(level.getServer(), TREE).index().entries().size(), 3,
                "the test tree loaded from its datapack registry");
        helper.assertFalse(ALPHA_GATE.test(player), "closed for the player");
        helper.assertFalse(ALPHA_GATE.test(level, owner), "closed for the player's machine");
        helper.assertFalse(ALPHA_GATE.test(level, OwnerRecord.UNOWNED), "an unowned machine never passes");
        Research.addPoints(team(level, player), 5);
        helper.assertValueEqual(Research.spendPoints(team(level, player), ALPHA_ENTRY), Research.Result.DONE,
                "alpha for 5 points");
        helper.assertTrue(ALPHA_GATE.test(player), "open for the player");
        helper.assertTrue(ALPHA_GATE.test(level, owner), "open for the player's machine");
        helper.assertFalse(BETA_GATE.test(level, owner), "beta stays closed");
        helper.assertFalse(ALPHA_GATE.test(player(level, "research_gate_other")), "only that team");
        helper.assertTrue(ResearchTrees.gate(TREE, MaxtechLib.id("nothing_grants_this")).test(level, owner),
                "an unlock no entry grants is open");
        helper.succeed();
    }

    private static void registerAfterClose(GameTestHelper helper) {
        try {
            ResearchTrees.register(TreeSpec.builder(MaxtechLib.id("too_late")).build());
        } catch (IllegalStateException expected) {
            helper.assertTrue(ResearchTrees.get(MaxtechLib.id("too_late")).isEmpty(), "not registered");
            helper.succeed();
            return;
        }
        throw new GameTestAssertException("A tree registered after registries were set up");
    }

    private static void menuSync(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(level, "research_menu");
        List<ResearchView> sent = new ArrayList<>();
        ResearchMenuSync sync = new ResearchMenuSync(TREE, player, 3, sent::add);
        sync.broadcast();
        helper.assertTrue(sent.isEmpty(), "nothing before the screen asks");
        helper.assertTrue(sync.click(new ResearchAction(ResearchAction.Kind.REFRESH, 0, 0).encode()), "refresh");
        sync.broadcast();
        helper.assertValueEqual(sent.size(), 1, "the first view");
        ResearchView first = sent.get(0);
        helper.assertValueEqual(first.containerId(), 3, "for the menu");
        helper.assertValueEqual(first.entries().size(), 3, "every entry");
        sync.broadcast();
        helper.assertValueEqual(sent.size(), 1, "nothing changed, nothing sent");

        int alpha = Research.data(level.getServer(), TREE).index().entry(ALPHA_ENTRY).orElseThrow().index();
        int spend = new ResearchAction(ResearchAction.Kind.SPEND_POINTS, alpha, 0).encode();
        helper.assertFalse(sync.click(spend), "no points yet");
        helper.assertFalse(sync.click(new ResearchAction(ResearchAction.Kind.USE_TOKEN, 99, 0).encode()),
                "an entry out of range");
        helper.assertFalse(sync.click(new ResearchAction(ResearchAction.Kind.OPTION, alpha, 0).encode()),
                "no option starter");
        Research.addPoints(team(level, player), 5);
        helper.assertTrue(sync.click(spend), "spent");
        sync.broadcast();
        helper.assertValueEqual(sent.size(), 2, "the change is sent at once");
        ResearchView.Entry entry = sent.get(1).entries().get(alpha);
        helper.assertValueEqual(entry.id(), ALPHA_ENTRY, "in tree order");
        helper.assertValueEqual(entry.state(), ResearchView.State.COMPLETE, "alpha complete");
        helper.assertValueEqual(sent.get(1).points(), 0L, "points spent");
        helper.succeed();
    }

    private static void commands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper, "rs_cmd_target");
        try {
            String target = player.getScoreboardName();
            String tree = TREE.id().toString();
            ResearchState team = team(level, player);
            helper.assertValueEqual(run(server, "maxtech research grant " + target + " " + tree + " " + BETA_ENTRY), 1,
                    "granted to one team");
            helper.assertTrue(BETA_GATE.test(team), "beta granted although alpha is not complete");
            helper.assertValueEqual(run(server, "maxtech research grant " + target + " " + tree + " " + BETA_ENTRY), 0,
                    "a second grant changes nothing");
            helper.assertValueEqual(run(server, "maxtech research grant " + target + " " + tree + " maxtech_lib:nope"),
                    0, "unknown entry");
            helper.assertValueEqual(run(server, "maxtech research revoke " + target + " " + tree + " " + BETA_ENTRY), 1,
                    "taken back");
            helper.assertFalse(BETA_GATE.test(team), "beta closed again");
            List<Component> messages = new ArrayList<>();
            helper.assertValueEqual(
                    run(server, "maxtech research revoke " + target + " " + tree + " maxtech_lib:nope", messages), 0,
                    "revoking an unknown entry fails");
            helper.assertTrue(
                    messages.size() == 1 && messages.get(0).getSiblings().size() == 1
                            && messages.get(0).getSiblings().get(0)
                                    .getContents() instanceof TranslatableContents translatable
                            && translatable.getKey().equals(ResearchCommand.UNKNOWN_ENTRY_KEY),
                    "with the unknown entry message");
            String grant = "maxtech research grant " + target + " " + tree + " " + BETA_ENTRY;
            helper.assertTrue(refused(server, grant), "a player without permission level 2 is refused");
            helper.assertFalse(BETA_GATE.test(team), "and nothing was granted");
            Research.addPoints(team, 3);
            helper.assertValueEqual(run(server, "maxtech research reset " + target + " " + tree), 1, "reset");
            helper.assertValueEqual(team.points(), 0L, "points cleared");
            helper.assertValueEqual(run(server, "maxtech research reset " + target + " maxtech_lib:no_tree"), 0,
                    "unknown tree");
        } finally {
            server.getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** Whether {@code command} fails to parse for a source with no permission, as a command it may not use does. */
    private static boolean refused(MinecraftServer server, String command) {
        CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput().withPermission(0);
        try {
            server.getCommands().getDispatcher().execute(command, source);
            return false;
        } catch (CommandSyntaxException e) {
            return true;
        }
    }

    private static int run(MinecraftServer server, String command) {
        return run(server, command, new ArrayList<>());
    }

    /** Runs {@code command} as the server and puts what it tells the source into {@code messages}. */
    private static int run(MinecraftServer server, String command, List<Component> messages) {
        CommandSource listener = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                messages.add(message);
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        CommandSourceStack source = server.createCommandSourceStack().withSource(listener);
        try {
            return server.getCommands().getDispatcher().execute(command, source);
        } catch (CommandSyntaxException e) {
            throw new GameTestAssertException(command + ": " + e.getMessage());
        }
    }

    /** The snapshots of {@link #TREE} sent while {@code action} runs, to {@code player} only. */
    private static List<UnlockSnapshot> snapshotsDuring(ServerPlayer player, Runnable action) {
        List<UnlockSnapshot> sent = new ArrayList<>();
        ResearchTrees.setSender((to, payload) -> {
            if (to.getUUID().equals(player.getUUID()) && payload instanceof UnlockSnapshot snapshot
                    && snapshot.tree().equals(TREE.id())) {
                sent.add(snapshot);
            }
        });
        try {
            action.run();
        } finally {
            ResearchTrees.setSender(MaxtechLibNeoForge::sendResearch);
        }
        return sent;
    }

    private static void snapshotsSent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper, "rs_snapshots");
        try {
            ResearchState team = team(level, player);
            int beta = Research.data(level.getServer(), TREE).index().entry(BETA_ENTRY).orElseThrow().index();
            List<UnlockSnapshot> sent = snapshotsDuring(player, () -> Research.grant(team, BETA_ENTRY));
            helper.assertValueEqual(sent.size(), 1, "a completion sends one snapshot");
            helper.assertTrue(sent.get(0).completed(beta), "with the entry completed");
            sent = snapshotsDuring(player, () -> ResearchTrees.playerLoggedIn(player));
            helper.assertValueEqual(sent.size(), 1, "the login sends one snapshot per tree");
            helper.assertTrue(sent.get(0).completed(beta), "of the team's progress");
            sent = snapshotsDuring(player, () -> Teams.changed(player.getUUID()));
            helper.assertValueEqual(sent.size(), 1, "a team change sends one snapshot");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /**
     * {@link ResearchEvents} (KubeJS's {@code researchCompleted}, FTB Quests tasks) hears a completion once, with the
     * tree, the entry and the team, and nothing for an entry already complete.
     */
    private static void eventsForwardCompletion(GameTestHelper helper) {
        ResearchState team = Research.team(helper.getLevel().getServer(), TREE, UUID.randomUUID());
        List<String> heard = new ArrayList<>();
        // Other tests of the batch complete entries too; only this test's team counts.
        ResearchEvents.Listener listener = (tree, entry, id) -> {
            if (id.equals(team.team())) {
                heard.add(tree + " " + entry + " " + id);
            }
        };
        ResearchEvents.addListener(listener);
        try {
            Research.grant(team, BETA_ENTRY);
            Research.grant(team, BETA_ENTRY);
        } finally {
            ResearchEvents.removeListener(listener);
        }
        helper.assertValueEqual(heard, List.of(TREE.id() + " " + BETA_ENTRY + " " + team.team()), "heard once");
        helper.succeed();
    }

    /** A client menu that keeps the views it is given. */
    private static final class ViewMenu extends AbstractContainerMenu implements ResearchView.Receiver {
        final List<ResearchView> got = new ArrayList<>();

        ViewMenu(int containerId) {
            super(null, containerId);
        }

        @Override
        public void accept(ResearchView view) {
            got.add(view);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }

    private static void viewReachesMenu(GameTestHelper helper) {
        ServerPlayer player = player(helper.getLevel(), "research_view");
        ResearchView view = ResearchView.of(team(helper.getLevel(), player), 6);
        ViewMenu menu = new ViewMenu(6);
        ResearchPayloads.view(view, menu);
        helper.assertValueEqual(menu.got.size(), 1, "the menu it was sent for gets it");
        ResearchPayloads.view(ResearchView.of(team(helper.getLevel(), player), 7), menu);
        helper.assertValueEqual(menu.got.size(), 1, "a view for another menu is dropped");
        helper.succeed();
    }

    private static void refreshLimited(GameTestHelper helper) {
        ServerPlayer player = player(helper.getLevel(), "research_refresh");
        List<ResearchView> sent = new ArrayList<>();
        ResearchMenuSync sync = new ResearchMenuSync(TREE, player, 3, sent::add);
        int refresh = new ResearchAction(ResearchAction.Kind.REFRESH, 0, 0).encode();
        sync.click(refresh);
        sync.broadcast();
        helper.assertValueEqual(sent.size(), 1, "the first request is answered");
        sync.click(refresh);
        sync.broadcast();
        helper.assertValueEqual(sent.size(), 1, "asking again at once is not");
        helper.startSequence().thenExecuteAfter(ResearchMenuSync.CHECK_TICKS + 1, () -> {
            sync.broadcast();
            helper.assertValueEqual(sent.size(), 2, "the repeated request is answered after the interval");
        }).thenSucceed();
    }

    private static void advancementPoints(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        try {
            AdvancementHolder root = server.getAdvancements().get(ResourceLocation.withDefaultNamespace("story/root"));
            AdvancementHolder recipe = server.getAdvancements()
                    .get(ResourceLocation.withDefaultNamespace("recipes/misc/charcoal"));
            if (root == null || recipe == null) {
                throw new GameTestAssertException("Vanilla advancements missing");
            }
            ResearchState team = team(level, player);
            // Other mods' advancements (Ars Nouveau grants one at login) may already have given points.
            long base = team.points();
            for (String criterion : recipe.value().criteria().keySet()) {
                player.getAdvancements().award(recipe, criterion);
            }
            helper.assertTrue(player.getAdvancements().getOrStartProgress(recipe).isDone(), "recipe unlocked");
            helper.assertValueEqual(team.points(), base, "a recipe unlock has no display and gives nothing");
            player.getAdvancements().award(root, "crafting_table");
            helper.assertValueEqual(team.points(), base + 5L, "the first displayed advancement gives the points");
            helper.assertTrue(team.seen(Research.SEEN_ADVANCEMENTS).contains(root.id()), "credited");
            player.getAdvancements().revoke(root, "crafting_table");
            player.getAdvancements().award(root, "crafting_table");
            helper.assertValueEqual(team.points(), base + 5L, "once per team");
        } finally {
            server.getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void items(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(level, "research_items");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(NOTES.get(), 2));
        NOTES.get().use(level, player, InteractionHand.MAIN_HAND);
        ResearchState team = team(level, player);
        helper.assertValueEqual(team.points(), 7L, "the roll's points");
        helper.assertValueEqual(player.getMainHandItem().getCount(), 1, "one note read");

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(TOKEN.get()));
        TOKEN.get().use(level, player, InteractionHand.MAIN_HAND);
        helper.assertValueEqual(team.tokens(), 1, "a skip token");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "the token item is used up");
        helper.succeed();
    }

    private static void loot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LootTable table = level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
        LootTable notChest = level.getServer().reloadableRegistries().getLootTable(
                ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.withDefaultNamespace("gameplay/fishing")));
        try {
            lootChance = 1.0;
            helper.assertTrue(rolls(level, table).contains(NOTES.get()), "a vanilla chest gets the notes");
            lootChance = 0.0;
            helper.assertFalse(rolls(level, table).contains(NOTES.get()), "never at chance 0");
            lootChance = 1.0;
            helper.assertFalse(fishing(level, notChest).contains(NOTES.get()), "only chest tables");
        } finally {
            lootChance = 0.0;
        }
        helper.succeed();
    }

    private static List<Item> rolls(ServerLevel level, LootTable table) {
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                .create(LootContextParamSets.CHEST);
        List<Item> items = new ArrayList<>();
        for (ItemStack stack : table.getRandomItems(params)) {
            items.add(stack.getItem());
        }
        return items;
    }

    private static List<Item> fishing(ServerLevel level, LootTable table) {
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                .withParameter(LootContextParams.TOOL, ItemStack.EMPTY).create(LootContextParamSets.FISHING);
        List<Item> items = new ArrayList<>();
        for (ItemStack stack : table.getRandomItems(params)) {
            items.add(stack.getItem());
        }
        return items;
    }

    private static void offWakesWaiters(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(level, "research_mode");
        OwnerRecord owner = OwnerRecord.of(player);
        int[] woken = new int[1];
        Owned machine = () -> owner;
        Waiters.add(BETA_GATE, machine, () -> woken[0]++);
        // A waiting machine's owner was checked once, which loads the tree's data; mode changes are a no-op before.
        helper.assertFalse(BETA_GATE.test(level, owner), "an owned machine waits while on");
        helper.assertFalse(BETA_GATE.test(level, OwnerRecord.UNOWNED), "an unowned machine waits while on");
        ResearchTrees.modeChanged(TREE);
        mode = ResearchMode.OFF;
        ResearchTrees.modeChanged(TREE);
        // The change runs as a server task before the next tick; the mode goes back even when a check fails, since
        // every other research test needs it on.
        helper.startSequence().thenExecuteAfter(1, () -> {
            try {
                helper.assertValueEqual(woken[0], 1, "the waiter woke once");
                helper.assertTrue(BETA_GATE.test(level, owner), "every gate is open while off");
                helper.assertTrue(BETA_GATE.test(level, OwnerRecord.UNOWNED), "an unowned machine passes while off");
                helper.assertFalse(Waiters.isWaiting(BETA_GATE, machine), "a woken waiter leaves");
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(TOKEN.get()));
                TOKEN.get().use(level, player, InteractionHand.MAIN_HAND);
                helper.assertFalse(player.getMainHandItem().isEmpty(), "a skip token is kept while research is off");
                helper.assertValueEqual(team(level, player).tokens(), 0, "and gives nothing");
            } finally {
                mode = ResearchMode.STANDARD;
                Waiters.removeAll(machine);
            }
        }).thenSucceed();
    }
}
