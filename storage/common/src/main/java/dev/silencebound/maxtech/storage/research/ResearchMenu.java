package dev.silencebound.maxtech.storage.research;

import dev.silencebound.maxtech.lib.api.research.ResearchMenuSync;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.label.LabelMenu;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.registry.ModMenus;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The research screen's menu, slotless. On the server it belongs to one player and keeps Lib's {@link ResearchMenuSync}
 * for Storage's tree: once the screen asked for it, it sends a {@link ResearchView} and then a new one whenever the
 * team's progress, the player's team or the preset changed, while open and never after. Clicks arrive as container
 * button ids ({@link dev.silencebound.maxtech.lib.api.research.ResearchAction}); a puzzle option opens its puzzle. On
 * the client it only holds the last view.
 */
public final class ResearchMenu extends AbstractContainerMenu implements LabelMenu, ResearchView.Receiver {
    private final @Nullable ResearchStation terminal;
    private final @Nullable ServerPlayer player;
    private final @Nullable ResearchMenuSync sync;
    private @Nullable ResearchView view;

    private ResearchMenu(int containerId, @Nullable ResearchStation terminal, @Nullable ServerPlayer player,
            @Nullable ResearchMenuSync sync) {
        super(ModMenus.RESEARCH.get(), containerId);
        this.terminal = terminal;
        this.player = player;
        this.sync = sync;
    }

    /** The client's menu; the terminal's position travels for nothing but symmetry with other menus. */
    public static ResearchMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        return new ResearchMenu(containerId, null, null, null);
    }

    /** The server's menu for {@code player} at {@code terminal}, sending its views to {@code sender}. */
    public static ResearchMenu server(int containerId, ServerPlayer player, ResearchStation terminal,
            Consumer<ResearchView> sender) {
        return new ResearchMenu(containerId, terminal, player,
                new ResearchMenuSync(StorageResearch.TREE, player, containerId, sender));
    }

    /** Opens the research screen for {@code player}. */
    public static void open(ServerPlayer player, ResearchStation terminal, Component title) {
        Platform.get().menus().open(player,
                new SimpleMenuProvider((id, inventory, opener) -> new ResearchMenu(id, terminal, player,
                        new ResearchMenuSync(StorageResearch.TREE, player, id)), title),
                buffer -> buffer.writeBlockPos(terminal.stationPos()));
    }

    /** The last view the server sent; null until the first arrives. Client side. */
    public @Nullable ResearchView view() {
        return view;
    }

    /** Takes a view the server sent for this menu. Client side. */
    @Override
    public void accept(ResearchView received) {
        view = received;
    }

    @Override
    public boolean clickMenuButton(Player clicker, int id) {
        ServerPlayer owner = player;
        ResearchMenuSync server = sync;
        if (owner == null || server == null) {
            return false;
        }
        return server.click(id, (team, entry, option) -> StorageResearch.startPuzzle(owner, team, entry, option));
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        ResearchMenuSync server = sync;
        if (server != null) {
            server.broadcast();
        }
    }

    @Override
    public ItemStack quickMoveStack(Player clicker, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player viewer) {
        ResearchStation at = terminal;
        return at == null || at.usable(viewer);
    }

    @Override
    public @Nullable NetworkDevice labelDevice() {
        return LabelMenu.device(terminal);
    }
}
