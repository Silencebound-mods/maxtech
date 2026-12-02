package dev.silencebound.maxtech.storage.crafting.book.client;

import dev.silencebound.maxtech.storage.crafting.book.BookContent;
import dev.silencebound.maxtech.storage.crafting.book.DraftFill;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.client.TerminalScreen;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The recipe editor's open draft, kept while the terminal menu stays open, so switching to the terminal and back keeps
 * it and a recipe viewer's "+" on the terminal can fill it (batch C, commit 2). One draft at a time, for one menu;
 * closing the editor drops it. Client only.
 */
public final class RecipeDrafts {
    private static @Nullable Held held;
    /** The kept recording last opened, so the tab opens a new one by itself only once. */
    private static @Nullable UUID shownRecording;

    private record Held(int containerId, RecipeDraft draft) {
    }

    private RecipeDrafts() {
    }

    /** The open draft of menu {@code containerId}, or null when the editor is closed. */
    public static @Nullable RecipeDraft get(int containerId) {
        Held current = held;
        return current != null && current.containerId() == containerId ? current.draft() : null;
    }

    /** Whether menu {@code containerId} has an open draft. */
    public static boolean open(int containerId) {
        return get(containerId) != null;
    }

    static void set(int containerId, RecipeDraft draft) {
        held = new Held(containerId, draft);
    }

    /** The kept recording {@code id} was opened in the editor. */
    static void recordingShown(UUID id) {
        shownRecording = id;
    }

    /** Whether the kept recording {@code id} was not opened yet. */
    static boolean recordingNew(UUID id) {
        return !id.equals(shownRecording);
    }

    /** Drops the draft; the editor was closed. */
    static void close() {
        held = null;
    }

    /**
     * Fills {@code menu}'s open draft with a crafting recipe from a recipe viewer (nine cells, the shown stack first)
     * and shows the editor once the viewer has closed; false when no draft is open.
     */
    public static boolean fillCrafting(TerminalMenu menu, List<List<ItemStack>> cells) {
        RecipeDraft draft = get(menu.containerId);
        Minecraft minecraft = Minecraft.getInstance();
        if (draft == null || minecraft.level == null) {
            return false;
        }
        set(menu.containerId, DraftFill.crafting(draft, cells, minecraft.level));
        show(menu);
        return true;
    }

    /**
     * Fills {@code menu}'s open draft with any other recipe from a recipe viewer and shows the editor once the viewer
     * has closed; false when no draft is open.
     */
    public static boolean fill(TerminalMenu menu, Optional<ResourceLocation> recipeType,
            Optional<ResourceLocation> recipe, List<PatternTransfer.Entry> inputs,
            List<PatternTransfer.Entry> outputs) {
        RecipeDraft draft = get(menu.containerId);
        Minecraft minecraft = Minecraft.getInstance();
        if (draft == null || minecraft.level == null) {
            return false;
        }
        set(menu.containerId, DraftFill.transfer(draft, recipeType, recipe, inputs, outputs, minecraft.level));
        if (outputs.size() > RecipeDraft.MAX_OUTPUTS && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.translatable(BookContent.OUTPUTS_CUT), false);
        }
        show(menu);
        return true;
    }

    /** Switches to the editor of {@code menu} on the next client task, after the recipe viewer gave the screen back. */
    private static void show(TerminalMenu menu) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.tell(() -> {
            if (minecraft.player == null || minecraft.player.containerMenu != menu || !open(menu.containerId)) {
                return;
            }
            TerminalScreen parent = minecraft.screen instanceof TerminalScreen terminal ? terminal : null;
            minecraft.setScreen(
                    RecipeEditorScreen.forDraft(menu, parent, parent != null ? parent.getTitle() : Component.empty()));
        });
    }
}
