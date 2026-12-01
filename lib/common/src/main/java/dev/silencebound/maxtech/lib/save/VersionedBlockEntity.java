package dev.silencebound.maxtech.lib.save;

import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import dev.silencebound.maxtech.lib.api.save.SaveInput;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A block entity whose saved data carries a {@link SaveFormat} version. Saving writes the version next to the
 * subclass's fields; loading migrates older data first and hands the result to {@link #loadSaved}, which subclasses
 * override instead of {@code loadAdditional} so every class in the hierarchy reads the migrated data. Data loaded from
 * a newer version is saved again with that version ({@link SaveFormat}).
 *
 * <p>
 * Server and client thread, as vanilla's load and save.
 */
public abstract class VersionedBlockEntity extends BlockEntity {
    protected VersionedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** The format this block entity's data is saved in; the same instance on every call. */
    protected abstract SaveFormat saveFormat();

    /**
     * Loads the subclass's fields from data already in the current version. Overrides call {@code super.loadSaved}
     * first, as they would {@code loadAdditional}.
     */
    protected void loadSaved(ValueInput input) {
    }

    @Override
    protected final void loadAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueInput input = TagValueInput.create(PortSaving.reporter(this), portRegistries, tag);
        super.loadAdditional(tag, portRegistries);
        SaveFormat format = saveFormat();
        SaveInput view = SaveViews.input(input);
        format.noteLoaded(this, view);
        loadSaved(format.isCurrent(view) ? input : SaveViews.unwrap(format.migrate(kind(), view)));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueOutput output = TagValueOutput.wrap(PortSaving.reporter(this), portRegistries, tag);
        super.saveAdditional(tag, portRegistries);
        saveFormat().write(SaveViews.output(output), this);
    }

    private ResourceLocation kind() {
        ResourceLocation id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(getType());
        return id != null ? id : ResourceLocation.fromNamespaceAndPath("maxtech_lib", "unregistered");
    }
}
