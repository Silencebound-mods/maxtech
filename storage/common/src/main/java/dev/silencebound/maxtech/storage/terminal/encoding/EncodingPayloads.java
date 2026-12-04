package dev.silencebound.maxtech.storage.terminal.encoding;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.DraftFill;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.book.TickLimit;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The encoding terminal's recipe over the network. The server owns the recipe and sends it whole on every change
 * ({@link Sync}); the client asks for changes the menu's slot clicks and buttons cannot carry: a recipe viewer's recipe
 * ({@link FillCrafting}, {@link FillTransfer}, turned into cells by the same {@link DraftFill} as the editor's), an
 * ingredient dropped on a cell ({@link Ghost}), a cell's amount ({@link Amount}) and the "More" popup's settings
 * ({@link Settings}). The server acts only for the sender's open encoding terminal menu while the player may use it,
 * and never moves an item: cells are ghosts. A fill is turned into cells at most once per player per tick.
 */
public final class EncodingPayloads {
    private static final int MAX_CANDIDATES = 16;
    private static final StreamCodec<RegistryFriendlyByteBuf, WorkerType> WORKER = ByteBufCodecs
            .fromCodecWithRegistries(RecipeCodecs.WORKER_TYPE);
    private static final TickLimit FILLS = new TickLimit();

    private EncodingPayloads() {
    }

    /** Server to client: the recipe of the encoding terminal menu {@code containerId}. */
    public record Sync(int containerId, EncodingRecipe recipe) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(MaxtechStorage.id("encoding_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Sync::containerId, EncodingRecipe.STREAM_CODEC, Sync::recipe, Sync::new);

        @Override
        public Type<Sync> type() {
            return TYPE;
        }
    }

    /** Client to server: a recipe viewer's crafting recipe, nine cells of acceptable stacks, the shown one first. */
    public record FillCrafting(int containerId, List<List<ItemStack>> cells) implements CustomPacketPayload {
        public static final Type<FillCrafting> TYPE = new Type<>(MaxtechStorage.id("encoding_fill_crafting"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FillCrafting> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, FillCrafting::containerId,
                ItemStack.validatedStreamCodec(ItemStack.OPTIONAL_STREAM_CODEC)
                        .apply(ByteBufCodecs.list(MAX_CANDIDATES)).apply(ByteBufCodecs.list(RecipeDraft.GRID)),
                FillCrafting::cells, FillCrafting::new);

        @Override
        public Type<FillCrafting> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: any other recipe of a recipe viewer, with its recipe type and id when the viewer knows them.
     */
    public record FillTransfer(int containerId, Optional<ResourceLocation> recipeType,
            Optional<ResourceLocation> recipe, List<PatternTransfer.Entry> inputs,
            List<PatternTransfer.Entry> outputs) implements CustomPacketPayload {
        public static final Type<FillTransfer> TYPE = new Type<>(MaxtechStorage.id("encoding_fill"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FillTransfer> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, FillTransfer::containerId, ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC),
                FillTransfer::recipeType, ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), FillTransfer::recipe,
                PatternTransfer.Entry.CODEC.apply(ByteBufCodecs.list(PatternTransfer.MAX_INPUTS)), FillTransfer::inputs,
                PatternTransfer.Entry.CODEC.apply(ByteBufCodecs.list(PatternTransfer.MAX_ENTRIES)),
                FillTransfer::outputs, FillTransfer::new);

        @Override
        public Type<FillTransfer> type() {
            return TYPE;
        }
    }

    /** Client to server: set {@code cell} (outputs from 9) to {@code amount} of {@code key}, or empty it. */
    public record Ghost(int containerId, int cell, Optional<StoredKey<?>> key,
            long amount) implements CustomPacketPayload {
        public static final Type<Ghost> TYPE = new Type<>(MaxtechStorage.id("encoding_ghost"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ghost> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ghost::containerId, ByteBufCodecs.VAR_INT, Ghost::cell,
                ByteBufCodecs.optional(StorageKeys.STACK_STREAM_FORMAT), Ghost::key, ByteBufCodecs.VAR_LONG,
                Ghost::amount, Ghost::new);

        @Override
        public Type<Ghost> type() {
            return TYPE;
        }
    }

    /** Client to server: the amount of the filled processing cell {@code cell} (outputs from 9). */
    public record Amount(int containerId, int cell, long amount) implements CustomPacketPayload {
        public static final Type<Amount> TYPE = new Type<>(MaxtechStorage.id("encoding_amount"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Amount> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Amount::containerId, ByteBufCodecs.VAR_INT, Amount::cell, ByteBufCodecs.VAR_LONG,
                Amount::amount, Amount::new);

        @Override
        public Type<Amount> type() {
            return TYPE;
        }
    }

    /** Client to server: the "More" popup's worker (empty: the default), priority and enabled state. */
    public record Settings(int containerId, Optional<WorkerType> worker, int priority,
            boolean enabled) implements CustomPacketPayload {
        public static final Type<Settings> TYPE = new Type<>(MaxtechStorage.id("encoding_settings"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Settings> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Settings::containerId, ByteBufCodecs.optional(WORKER), Settings::worker,
                ByteBufCodecs.VAR_INT, Settings::priority, ByteBufCodecs.BOOL, Settings::enabled, Settings::new);

        @Override
        public Type<Settings> type() {
            return TYPE;
        }
    }

    /** Registers the payloads; called once during mod construction. */
    static void init() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, FillCrafting.TYPE, FillCrafting.CODEC,
                EncodingPayloads::fillCrafting);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, FillTransfer.TYPE, FillTransfer.CODEC,
                EncodingPayloads::fillTransfer);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Ghost.TYPE, Ghost.CODEC,
                EncodingPayloads::ghost);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Amount.TYPE, Amount.CODEC,
                EncodingPayloads::amount);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Settings.TYPE, Settings.CODEC,
                EncodingPayloads::settings);
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Sync.TYPE, Sync.CODEC, (payload, player) -> {
            if (player.containerMenu instanceof TerminalMenu menu && menu.containerId == payload.containerId()) {
                EncodingPanel panel = menu.encodingPanel();
                if (panel != null) {
                    panel.state().set(payload.recipe());
                }
            }
        });
        Platform.get().lifecycle().onServerStopped(server -> FILLS.clear());
    }

    /**
     * The panel of {@code player}'s open encoding terminal menu {@code containerId} if they may change it; else null.
     */
    private static @Nullable EncodingPanel panel(Player player, int containerId) {
        return player.containerMenu instanceof TerminalMenu menu && menu.containerId == containerId
                ? menu.encodingPanelFor(player)
                : null;
    }

    /**
     * Handles a {@link FillCrafting}: the crafting recipe in cells, or null (nothing changed) for a menu that is not
     * the player's open encoding terminal or a second fill in one tick.
     */
    public static EncodingRecipe.@Nullable Fitted fillCrafting(FillCrafting payload, Player player) {
        EncodingPanel panel = panel(player, payload.containerId());
        if (panel == null || !FILLS.allowed(player)) {
            return null;
        }
        RecipeDraft draft = DraftFill.crafting(RecipeDraft.empty(), payload.cells(), player.level());
        return fill(panel, draft, player);
    }

    /**
     * Handles a {@link FillTransfer}: stonecutter and smithing recipes in their modes, anything else as processing on
     * the machines of its recipe type, as the editor fills its draft; null (nothing changed) as for
     * {@link #fillCrafting}.
     */
    public static EncodingRecipe.@Nullable Fitted fillTransfer(FillTransfer payload, Player player) {
        EncodingPanel panel = panel(player, payload.containerId());
        if (panel == null || !FILLS.allowed(player)) {
            return null;
        }
        RecipeDraft draft = DraftFill.transfer(RecipeDraft.empty(), payload.recipeType(), payload.recipe(),
                payload.inputs(), payload.outputs(), player.level());
        return fill(panel, draft, player);
    }

    private static EncodingRecipe.Fitted fill(EncodingPanel panel, RecipeDraft draft, Player player) {
        EncodingRecipe.Fitted fitted = panel.state().fill(draft, player.level());
        if (fitted.inputsCut()) {
            player.displayClientMessage(Component.translatable(EncodingTerminalContent.INPUTS_CUT_KEY), false);
        }
        if (fitted.outputsCut()) {
            player.displayClientMessage(Component.translatable(EncodingTerminalContent.OUTPUTS_CUT_KEY), false);
        }
        return fitted;
    }

    /** Handles a {@link Ghost}: whether the cell was set ({@link EncodingState#setKey}). */
    public static boolean ghost(Ghost payload, Player player) {
        EncodingPanel panel = panel(player, payload.containerId());
        return panel != null
                && panel.state().setKey(payload.cell(), payload.key().orElse(null), payload.amount(), player.level());
    }

    /** Handles an {@link Amount}: whether the amount was set ({@link EncodingState#setAmount}). */
    public static boolean amount(Amount payload, Player player) {
        EncodingPanel panel = panel(player, payload.containerId());
        return panel != null && panel.state().setAmount(payload.cell(), payload.amount());
    }

    /** Handles a {@link Settings}: whether the settings were taken. */
    public static boolean settings(Settings payload, Player player) {
        EncodingPanel panel = panel(player, payload.containerId());
        if (panel == null) {
            return false;
        }
        panel.state().setSettings(payload.worker(), payload.priority(), payload.enabled());
        return true;
    }
}
