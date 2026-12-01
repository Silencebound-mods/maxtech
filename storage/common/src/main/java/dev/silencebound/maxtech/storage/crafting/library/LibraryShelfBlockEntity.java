package dev.silencebound.maxtech.storage.crafting.library;

import dev.silencebound.maxtech.lib.api.info.BlockInfoProvider;
import dev.silencebound.maxtech.lib.api.info.BlockInfoRequest;
import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import dev.silencebound.maxtech.lib.save.VersionedBlockEntity;
import dev.silencebound.maxtech.lib.shim.misc.ComponentInputs;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A library shelf's block entity: {@link #SLOTS} slots of recipe memory, one each. A change tells the library, which
 * counts its capacity again at the next read. Taking memory out is refused when its library's book would then be over
 * its capacity ({@link #takeRefusal}); putting memory in is always allowed. The slots are not exposed to hoppers or
 * pipes: only a player takes memory, through a click or the {@link LibraryShelfMenu}. The memory drops with the shelf,
 * in its item. Never ticks.
 */
public final class LibraryShelfBlockEntity extends VersionedBlockEntity implements BlockInfoProvider {
    /** Memory slots per shelf. */
    public static final int SLOTS = 4;
    private static final String MEMORY = "memory";

    private final NonNullList<ItemStack> memory = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private final Slots slots = new Slots();

    public LibraryShelfBlockEntity(BlockPos pos, BlockState state) {
        super(LibraryContent.SHELF_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    protected SaveFormat saveFormat() {
        return StorageSaveFormats.BLOCK_ENTITIES;
    }

    /** The slots as a container, for the menu only. */
    public Container slots() {
        return slots;
    }

    /** The memory in {@code slot}; empty when none. */
    public ItemStack memory(int slot) {
        return memory.get(slot);
    }

    /** Whether no slot holds memory. */
    public boolean isEmpty() {
        for (ItemStack stack : memory) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** The memory per tier, packed ({@link LibraryState#pack}). */
    public int packedMemory() {
        int[] counts = new int[RecipeMemoryItem.TIERS];
        for (ItemStack stack : memory) {
            int tier = RecipeMemoryItem.tierOf(stack);
            if (tier > 0) {
                counts[tier - 1]++;
            }
        }
        return LibraryState.pack(counts);
    }

    /** Recipes the memory here adds with the config's recipes per tier. */
    public int recipes() {
        int sum = 0;
        for (ItemStack stack : memory) {
            sum += RecipeMemoryItem.recipes(RecipeMemoryItem.tierOf(stack));
        }
        return sum;
    }

    /**
     * Puts one of {@code held} into the first free slot, if it is recipe memory; false when it is not or all are full.
     */
    public boolean insert(ItemStack held) {
        if (RecipeMemoryItem.tierOf(held) == 0) {
            return false;
        }
        for (int i = 0; i < SLOTS; i++) {
            if (memory.get(i).isEmpty()) {
                memory.set(i, held.split(1));
                changed();
                return true;
            }
        }
        return false;
    }

    /** The highest filled slot, or -1. */
    public int lastFilled() {
        for (int i = SLOTS - 1; i >= 0; i--) {
            if (!memory.get(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Why the memory in {@code slot} may not be taken out, or null when it may: its library's book would hold more
     * recipes than the capacity left. Server side; a client never refuses (the server corrects it).
     */
    public @Nullable Component takeRefusal(int slot) {
        ItemStack stack = memory.get(slot);
        if (stack.isEmpty() || level == null || level.isClientSide()) {
            return null;
        }
        Multiblock<LibraryState> library = Multiblocks.find(RecipeLibraries.TYPE, level, worldPosition).orElse(null);
        if (library == null
                || !(level.getBlockEntity(BlockPos.of(library.core())) instanceof LibraryCoreBlockEntity core)) {
            return null;
        }
        int recipes = RecipeMemoryItem.recipes(RecipeMemoryItem.tierOf(stack));
        if (!core.refusesTaking(worldPosition.asLong(), recipes)) {
            return null;
        }
        return Component.translatable(LibraryContent.TAKE_REFUSED, InfoFormat.number(core.book().size()),
                InfoFormat.number(Math.max(0, core.capacity() - recipes)));
    }

    /**
     * Takes the memory out of {@code slot} for {@code player}, unless {@link #takeRefusal} refuses, which is then shown
     * to the player. {@return the memory, or empty}
     */
    public ItemStack take(int slot, Player player) {
        Component refusal = takeRefusal(slot);
        if (refusal != null) {
            player.displayClientMessage(refusal, true);
            return ItemStack.EMPTY;
        }
        ItemStack taken = memory.get(slot);
        if (taken.isEmpty()) {
            return ItemStack.EMPTY;
        }
        memory.set(slot, ItemStack.EMPTY);
        changed();
        return taken;
    }

    private void changed() {
        setChanged();
        if (level != null) {
            RecipeLibraries.shelfChanged(level, worldPosition);
        }
    }

    @Override
    public void addInfo(BlockInfoRequest request, BlockInfoSink sink) {
        int held = 0;
        for (ItemStack stack : memory) {
            if (!stack.isEmpty()) {
                held++;
            }
        }
        sink.line(Component.translatable(LibraryContent.INFO_SHELF, held, SLOTS, InfoFormat.number(recipes())));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        ValueOutput output = TagValueOutput.wrap(PortSaving.reporter(this), registries, tag);
        super.saveAdditional(tag, registries);
        if (!isEmpty()) {
            output.store(MEMORY, ItemContainerContents.CODEC, ItemContainerContents.fromItems(memory));
        }
    }

    @Override
    protected void loadSaved(ValueInput input) {
        super.loadSaved(input);
        for (int i = 0; i < SLOTS; i++) {
            memory.set(i, ItemStack.EMPTY);
        }
        input.read(MEMORY, ItemContainerContents.CODEC).ifPresent(contents -> contents.copyInto(memory));
    }

    /** The memory travels in the shelf's item as container contents. */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (!isEmpty()) {
            components.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(memory));
        }
    }

    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput portInput) {
        DataComponentHolder components = ComponentInputs.holder(portInput::get);
        super.applyImplicitComponents(portInput);
        ItemContainerContents contents = components.get(DataComponents.CONTAINER);
        if (contents != null) {
            NonNullList<ItemStack> read = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
            contents.copyInto(read);
            for (int i = 0; i < SLOTS; i++) {
                // Only recipe memory, one per slot: anything else in a hand-made component is ignored.
                ItemStack stack = read.get(i);
                memory.set(i, RecipeMemoryItem.tierOf(stack) > 0 ? stack.copyWithCount(1) : ItemStack.EMPTY);
            }
            changed();
        }
    }

    /** The slots as the menu sees them; taking out goes through the menu's slot, which checks the refusal first. */
    private final class Slots implements Container {
        @Override
        public int getContainerSize() {
            return SLOTS;
        }

        @Override
        public boolean isEmpty() {
            return LibraryShelfBlockEntity.this.isEmpty();
        }

        @Override
        public ItemStack getItem(int slot) {
            return memory.get(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack stack = memory.get(slot);
            if (stack.isEmpty() || amount <= 0) {
                return ItemStack.EMPTY;
            }
            memory.set(slot, ItemStack.EMPTY);
            changed();
            return stack;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack stack = memory.get(slot);
            memory.set(slot, ItemStack.EMPTY);
            return stack;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            memory.set(slot, stack);
            changed();
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return RecipeMemoryItem.tierOf(stack) > 0;
        }

        @Override
        public void setChanged() {
            LibraryShelfBlockEntity.this.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return !isRemoved() && player.canInteractWithBlock(worldPosition, 4.0);
        }

        @Override
        public void clearContent() {
            for (int i = 0; i < SLOTS; i++) {
                memory.set(i, ItemStack.EMPTY);
            }
            changed();
        }
    }
}
