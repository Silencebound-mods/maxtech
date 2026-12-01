package dev.silencebound.maxtech.lib.neoforge.client;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.multiblock.ConnectedFaces;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.lib.neoforge.api.multiblock.MultiblockModelData;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Lib's connected-texture model for multiblock members ({@code "loader": "maxtech_lib:connected"}): a full cube whose
 * every face is one quad with the sprite for the face's frame edges ({@link ConnectedFaces#edges}), so the frame shows
 * only on the multiblock's outer edges. Only members of the same formed multiblock connect: the neighbours come from
 * the members' {@link MultiblockConnections}, read from the block state or, for a member with a block entity, from its
 * model data ({@link MultiblockModelData#CONNECTIONS}), never from the block types around it. An edge neighbour (two
 * steps away, along an edge) counts when a connected direct neighbour is connected towards it.
 *
 * <p>
 * Textures: {@code "frames"} names the lone block's sprite ({@code <frames>}, every edge drawn) and the 15 others are
 * {@code <frames>_<mask>} by edge mask (1 top, 2 right, 4 bottom, 8 left), as Storage's CPU sprites. An optional
 * {@code "unformed"} texture covers every face while the block's {@link MultiblockConnections#formed()} property is
 * false. Cutout layer. Edges are worked out once per block at meshing ({@link #getModelData}); all quads are baked when
 * models bake, and nothing animates or ticks. An item or a block drawn without level data shows the lone sprite.
 */
final class ConnectedModel implements IDynamicBakedModel {
    static final ResourceLocation LOADER_ID = MaxtechLib.id("connected");
    /** Per face (by {@link Direction#get3DDataValue()}) four edge bits; {@link #UNFORMED} on top. */
    private static final ModelProperty<Integer> EDGES = new ModelProperty<>();
    private static final int UNFORMED = 1 << 24;
    private static final Direction[] FACES = Direction.values();
    private static final ChunkRenderTypeSet LAYERS = ChunkRenderTypeSet.of(RenderType.cutout());
    private static final FaceBakery BAKERY = new FaceBakery();

    /** By face * 16 + edge mask: one quad each. */
    private final List<BakedQuad>[] faces;
    /** By face, while unformed; null without an unformed texture. */
    private final List<BakedQuad> @Nullable [] unformed;
    private final TextureAtlasSprite particle;
    private final ItemTransforms transforms;

    @SuppressWarnings("unchecked") // Arrays of a generic type.
    private ConnectedModel(List<TextureAtlasSprite> frames, @Nullable TextureAtlasSprite unformedSprite,
            TextureAtlasSprite particle, ItemTransforms transforms) {
        this.particle = particle;
        this.transforms = transforms;
        this.faces = new List[FACES.length * 16];
        for (Direction face : FACES) {
            for (int mask = 0; mask < 16; mask++) {
                faces[face.get3DDataValue() * 16 + mask] = List.of(quad(face, frames.get(mask)));
            }
        }
        if (unformedSprite == null) {
            this.unformed = null;
        } else {
            List<BakedQuad>[] lists = new List[FACES.length];
            for (Direction face : FACES) {
                lists[face.get3DDataValue()] = List.of(quad(face, unformedSprite));
            }
            this.unformed = lists;
        }
    }

    private static BakedQuad quad(Direction face, TextureAtlasSprite sprite) {
        // Full-face UVs with no turn, as vanilla gives a cube: ConnectedFaces numbers the edges for these.
        BlockElementFace element = new BlockElementFace(face, -1, "", new BlockFaceUV(new float[]{0, 0, 16, 16}, 0));
        return BAKERY.bakeQuad(new Vector3f(0, 0, 0), new Vector3f(16, 16, 16), element, sprite, face,
                BlockModelRotation.X0_Y0, null, true);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        int packed;
        if (unformed != null && !MultiblockConnections.isFormed(state)) {
            packed = UNFORMED;
        } else {
            int occupancy = occupancy(level, pos, connections(state, data));
            packed = 0;
            for (Direction face : FACES) {
                packed |= ConnectedFaces.edges(face, occupancy) << (face.get3DDataValue() * 4);
            }
        }
        return data.derive().with(EDGES, packed).build();
    }

    /** A member's connections: from its block state, else from its block entity's model data. */
    private static int connections(BlockState state, ModelData data) {
        if (MultiblockConnections.hasProperties(state)) {
            return MultiblockConnections.mask(state);
        }
        Integer mask = data.get(MultiblockModelData.CONNECTIONS);
        return mask == null ? 0 : mask;
    }

    /**
     * The same-multiblock members among the 18 neighbours the face edges read, as {@link ConnectedFaces}' occupancy
     * cube: the six beside the block from its own connections, and the twelve along its edges from the connections of
     * the connected blocks beside it. Meshing reads a region one section around, so all lie inside it.
     */
    static int occupancy(BlockAndTintGetter level, BlockPos pos, int connections) {
        int bits = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Direction side : FACES) {
            if ((connections & ConnectedFaces.connection(side)) == 0) {
                continue;
            }
            bits |= ConnectedFaces.bit(side.getStepX(), side.getStepY(), side.getStepZ());
            at.setWithOffset(pos, side);
            int beyond = connections(level.getBlockState(at), level.getModelData(at));
            for (Direction along : FACES) {
                if (along.getAxis() != side.getAxis() && (beyond & ConnectedFaces.connection(along)) != 0) {
                    bits |= ConnectedFaces.bit(side.getStepX() + along.getStepX(), side.getStepY() + along.getStepY(),
                            side.getStepZ() + along.getStepZ());
                }
            }
        }
        return bits;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType renderType) {
        if (side == null) {
            return List.of();
        }
        Integer packed = data.get(EDGES);
        List<BakedQuad> @Nullable [] unformedFaces = unformed;
        if (packed != null && (packed & UNFORMED) != 0 && unformedFaces != null) {
            return unformedFaces[side.get3DDataValue()];
        }
        int mask = packed == null ? ConnectedFaces.ALL : (packed >> (side.get3DDataValue() * 4)) & 15;
        return faces[side.get3DDataValue() * 16 + mask];
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return LAYERS;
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
    public TextureAtlasSprite getParticleIcon() {
        return particle;
    }

    @Override
    public ItemTransforms getTransforms() {
        return transforms;
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }

    /** The JSON side: the textures are read when the model bakes. */
    record Unbaked() implements IUnbakedGeometry<Unbaked> {
        static final IGeometryLoader<Unbaked> LOADER = Unbaked::read;

        private static Unbaked read(JsonObject json, JsonDeserializationContext context) {
            return new Unbaked();
        }

        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker,
                Function<Material, TextureAtlasSprite> spriteGetter, ModelState modelState, ItemOverrides overrides) {
            ResourceLocation frames = context.getMaterial("frames").texture();
            List<TextureAtlasSprite> sprites = new ArrayList<>(16);
            for (int mask = 0; mask < 16; mask++) {
                ResourceLocation name = mask == ConnectedFaces.ALL ? frames : frames.withSuffix("_" + mask);
                sprites.add(spriteGetter.apply(new Material(InventoryMenu.BLOCK_ATLAS, name)));
            }
            TextureAtlasSprite unformed = context.hasMaterial("unformed")
                    ? spriteGetter.apply(context.getMaterial("unformed"))
                    : null;
            TextureAtlasSprite particle = context.hasMaterial("particle")
                    ? spriteGetter.apply(context.getMaterial("particle"))
                    : sprites.get(ConnectedFaces.ALL);
            return new ConnectedModel(List.copyOf(sprites), unformed, particle, context.getTransforms());
        }
    }
}
