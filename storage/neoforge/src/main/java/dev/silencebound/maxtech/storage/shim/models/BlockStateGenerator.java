package dev.silencebound.maxtech.storage.shim.models;

import com.google.gson.JsonObject;
import net.minecraft.world.level.block.Block;

/** 26.1's {@code BlockModelDefinitionGenerator}: one block's block state file. */
public interface BlockStateGenerator {
    Block block();

    JsonObject toJson();
}
