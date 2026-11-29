package dev.silencebound.maxtech.storage.shim.model;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jspecify.annotations.Nullable;

/**
 * A 26.1-shaped {@link BlockStateModel} drawn as a NeoForge 21.1 baked model. Meshing asks for the model data first,
 * with the level and position, then for the quads of each side in each layer with only that data; so
 * {@link #getModelData} collects the parts there (as 26.1 collects them per block) and the quad calls read them back.
 * Asked without collected parts (the block breaking overlay, which passes the block entity's raw data), it collects
 * them at the origin of an empty level that holds that data.
 */
public final class PortBakedModel implements IDynamicBakedModel {
    private static final ModelProperty<Collected> COLLECTED = new ModelProperty<>();

    private final BlockStateModel model;

    private record Collected(List<BlockStateModelPart> parts, int layers, TextureAtlasSprite particle) {
    }

    private PortBakedModel(BlockStateModel model) {
        this.model = model;
    }

    /** {@code model} as a baked model; a wrapped baked model comes back as itself. */
    public static BakedModel of(BlockStateModel model) {
        return model instanceof BakedBlockStateModel wrapped ? wrapped.baked() : new PortBakedModel(model);
    }

    /** {@code baked} as a 26.1-shaped model; a model made by {@link #of(BlockStateModel)} comes back as itself. */
    public static BlockStateModel of(BakedModel baked) {
        return baked instanceof PortBakedModel port ? port.model : new BakedBlockStateModel(baked);
    }

    private Collected collect(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(level, pos, state, RandomSource.create(state.getSeed(pos)), parts);
        int layers = 0;
        for (int i = 0; i < parts.size(); i++) {
            layers |= parts.get(i).layers();
        }
        return new Collected(parts, layers, model.particleMaterial(level, pos, state).sprite());
    }

    private @Nullable Collected collected(@Nullable BlockState state, ModelData data) {
        Collected collected = data.get(COLLECTED);
        if (collected == null && state != null) {
            collected = collect(PortLevels.holding(data), BlockPos.ZERO, state);
        }
        return collected;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        return data.derive().with(COLLECTED, collect(level, pos, state)).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType renderType) {
        Collected collected = collected(state, data);
        if (collected == null) {
            return List.of();
        }
        int layer = Layers.index(renderType);
        List<BlockStateModelPart> parts = collected.parts();
        List<BakedQuad> out = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            BlockStateModelPart part = parts.get(i);
            out.addAll(layer < 0 ? part.getQuads(side) : part.getQuads(side, layer));
        }
        return out;
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        Collected collected = collected(state, data);
        return collected == null ? ChunkRenderTypeSet.none() : Layers.set(collected.layers());
    }

    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        Collected collected = data.get(COLLECTED);
        return collected != null ? collected.particle() : getParticleIcon();
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return model.particleMaterial().sprite();
    }

    @Override
    public boolean useAmbientOcclusion() {
        return true;
    }

    @Override
    public boolean isGui3d() {
        return true;
    }

    @Override
    public boolean usesBlockLight() {
        return true;
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }
}
