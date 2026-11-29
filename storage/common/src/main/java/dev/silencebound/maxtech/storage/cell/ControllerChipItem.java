package dev.silencebound.maxtech.storage.cell;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/** A controller chip, the cell part that sets its {@link CellType} (PRD 7.2, the cell builder). */
public final class ControllerChipItem extends Item {
    private final ResourceLocation type;

    public ControllerChipItem(Properties properties, ResourceLocation type) {
        super(properties);
        this.type = type;
    }

    /** The registry id of the type a cell with this chip has. */
    public ResourceLocation type() {
        return type;
    }
}
