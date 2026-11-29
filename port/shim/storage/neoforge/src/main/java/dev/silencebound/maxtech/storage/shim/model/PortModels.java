package dev.silencebound.maxtech.storage.shim.model;

import java.util.AbstractMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.jspecify.annotations.Nullable;

/** 26.1's model baking result as {@code ModelEvent.ModifyBakingResult} gives it on 1.21.1. Client thread, at bake. */
public final class PortModels {
    private PortModels() {
    }

    /**
     * 26.1's {@code getBakingResult().blockStateModels()}: the block state models, keyed by state, over 1.21.1's baked
     * models keyed by model location. Supports {@code get}, {@code put} and {@code computeIfPresent}.
     */
    public static Map<BlockState, BlockStateModel> blockStateModels(ModelEvent.ModifyBakingResult event) {
        return new StateModels(event.getModels());
    }

    /** 26.1's {@code getTextureGetter()}: a block atlas sprite by texture id. */
    public static Function<ResourceLocation, TextureAtlasSprite> atlas(ModelEvent.ModifyBakingResult event) {
        Function<net.minecraft.client.resources.model.Material, TextureAtlasSprite> getter = event.getTextureGetter();
        return id -> getter.apply(new net.minecraft.client.resources.model.Material(InventoryMenu.BLOCK_ATLAS, id));
    }

    private static final class StateModels extends AbstractMap<BlockState, BlockStateModel> {
        private final Map<ModelResourceLocation, BakedModel> models;

        StateModels(Map<ModelResourceLocation, BakedModel> models) {
            this.models = models;
        }

        @Override
        public @Nullable BlockStateModel get(Object key) {
            if (!(key instanceof BlockState state)) {
                return null;
            }
            BakedModel baked = models.get(BlockModelShaper.stateToModelLocation(state));
            return baked == null ? null : PortBakedModel.of(baked);
        }

        @Override
        public @Nullable BlockStateModel put(BlockState state, BlockStateModel model) {
            BakedModel old = models.put(BlockModelShaper.stateToModelLocation(state), PortBakedModel.of(model));
            return old == null ? null : PortBakedModel.of(old);
        }

        @Override
        public @Nullable BlockStateModel computeIfPresent(BlockState state,
                BiFunction<? super BlockState, ? super BlockStateModel, ? extends BlockStateModel> remap) {
            ModelResourceLocation location = BlockModelShaper.stateToModelLocation(state);
            BakedModel baked = models.get(location);
            if (baked == null) {
                return null;
            }
            BlockStateModel next = remap.apply(state, PortBakedModel.of(baked));
            if (next == null) {
                models.remove(location);
            } else {
                models.put(location, PortBakedModel.of(next));
            }
            return next;
        }

        @Override
        public Set<Entry<BlockState, BlockStateModel>> entrySet() {
            throw new UnsupportedOperationException("1.21.1 keys its models by location, not by block state");
        }
    }
}
