package dev.silencebound.maxtech.farms.breeding;

import net.minecraft.util.StringRepresentable;

/**
 * Which part of a Gene Bridge a block is (the block state property {@code half}, FM7 item 4): the one-block bridge
 * between two parent blocks, or the lower or upper half of a bridge cell in a soil rack or stall row (owner 2026-12-11,
 * M2). A cell is two blocks tall, like a shelf unit or a stall; the lower half holds the block entity.
 */
public enum BridgeHalf implements StringRepresentable {
    /** The one-block bridge between two vats. */
    SINGLE("single"),
    /** A cell's lower half, at the plots' floor: the block entity, the slots and the tank. */
    LOWER("lower"),
    /** A cell's upper half: no block entity; using it uses the lower half. */
    UPPER("upper");

    private final String name;

    BridgeHalf(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
