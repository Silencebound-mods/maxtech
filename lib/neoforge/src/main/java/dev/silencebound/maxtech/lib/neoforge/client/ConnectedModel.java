package dev.silencebound.maxtech.lib.neoforge.client;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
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
 * faces show the sprite for the face's frame edges ({@link ConnectedFaces#edges}), so the frame shows only on the
 * multiblock's outer edges. Only members of the same formed multiblock connect: the neighbours come from the members'
 * {@link MultiblockConnections}, read from the block state or, for a member with a block entity, from its model data
 * ({@link MultiblockModelData#CONNECTIONS}), never from the block types around it; a block of the 26 around counts when
 * it is reached over connections inside that cube ({@link ConnectedFaces#occupancy}).
 *
 * <p>
 * Inner corners ({@link ConnectedFaces#corners}: the inside of an L, where two connected edges meet beside a missing
 * diagonal) draw the frame's corner. Such a face is cut into nine slices on the frame width, the corner slices from the
 * lone block's sprite and the rest from the edge mask's sprite, so nothing overlaps and 16 sprites stay enough; a face
 * without inner corners is one quad.
 *
 * <p>
 * Textures: {@code "frames"} names the lone block's sprite ({@code <frames>}, every edge drawn) and the 15 others are
 * {@code <frames>_<mask>} by edge mask (1 top, 2 right, 4 bottom, 8 left), as Storage's CPU sprites; the frame is
 * {@code "frame_width"} pixels wide (1 by default). An optional {@code "unformed"} texture covers every face while the
 * block's {@link MultiblockConnections#formed()} property is false. Cutout layer. Edges and corners are worked out once
 * per block at meshing ({@link #getModelData}); all quads are baked when models bake, and nothing animates or ticks. An
 * item or a block drawn without level data shows the lone sprite.
 */
final class ConnectedModel implements IDynamicBakedModel {
    static final ResourceLocation LOADER_ID = MaxtechLib.id("connected");
    /** Per face (by {@link Direction#get3DDataValue()}) eight bits, edges low and corners high; then UNFORMED. */
    private static final ModelProperty<Long> FACE_BITS = new ModelProperty<>();
    private static final long UNFORMED = 1L << 48;
    private static final Direction[] FACES = Direction.values();
    private static final ChunkRenderTypeSet LAYERS = ChunkRenderTypeSet.of(RenderType.cutout());
    private static final FaceBakery BAKERY = new FaceBakery();

    /** By face * 256 + corner mask * 16 + edge mask; null for corners that edge mask cannot have. */
    private final @Nullable List<BakedQuad>[] faces;
    /** By face, while unformed; null without an unformed texture. */
    private final List<BakedQuad> @Nullable [] unformed;
    private final TextureAtlasSprite particle;
    private final ItemTransforms transforms;

    @SuppressWarnings("unchecked") // Arrays of a generic type.
    private ConnectedModel(List<TextureAtlasSprite> frames, float frameWidth,
            @Nullable TextureAtlasSprite unformedSprite, TextureAtlasSprite particle, ItemTransforms transforms) {
        this.particle = particle;
        this.transforms = transforms;
        this.faces = new List[FACES.length * 256];
        for (Direction face : FACES) {
            for (int edges = 0; edges < 16; edges++) {
                int possible = possibleCorners(edges);
                for (int corners = 0; corners < 16; corners++) {
                    if ((corners & ~possible) != 0) {
                        continue;
                    }
                    faces[face.get3DDataValue() * 256 + corners * 16 + edges] = corners == 0
                            ? List.of(quad(face, frames.get(edges), 0, 0, 16, 16))
                            : sliced(face, frames.get(edges), frames.get(ConnectedFaces.ALL), corners, frameWidth);
                }
            }
        }
        if (unformedSprite == null) {
            this.unformed = null;
        } else {
            List<BakedQuad>[] lists = new List[FACES.length];
            for (Direction face : FACES) {
                lists[face.get3DDataValue()] = List.of(quad(face, unformedSprite, 0, 0, 16, 16));
            }
            this.unformed = lists;
        }
    }

    /** The corners that may draw with {@code edges}: those with neither edge beside them drawn. */
    private static int possibleCorners(int edges) {
        int mask = 0;
        for (int i = 0; i < 4; i++) {
            if ((edges & ((1 << i) | (1 << ((i + 1) & 3)))) == 0) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    /**
     * The face cut into nine slices on the frame width: the corner slices in {@code corners} from {@code lone}, the
     * others from {@code sprite}.
     */
    private static List<BakedQuad> sliced(Direction face, TextureAtlasSprite sprite, TextureAtlasSprite lone,
            int corners, float width) {
        float[] cuts = {0, width, 16 - width, 16};
        List<BakedQuad> quads = new ArrayList<>(9);
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                int corner = corner(row, column);
                boolean drawn = corner >= 0 && (corners & (1 << corner)) != 0;
                quads.add(quad(face, drawn ? lone : sprite, cuts[column], cuts[row], cuts[column + 1], cuts[row + 1]));
            }
        }
        return List.copyOf(quads);
    }

    /** The corner index of the slice in {@code row} (0 top) and {@code column} (0 left), or -1 for another slice. */
    private static int corner(int row, int column) {
        if (row == 1 || column == 1) {
            return -1;
        }
        if (row == 0) {
            return column == 2 ? 0 : 3;
        }
        return column == 2 ? 1 : 2;
    }

    /**
     * A quad covering the texture rectangle ({@code u0}, {@code v0}) to ({@code u1}, {@code v1}) of {@code face},
     * placed where vanilla's full-face UVs of a cube put that rectangle (the inverse of
     * {@code BlockElement.uvsByFace}), so {@link ConnectedFaces}' edge and corner numbering holds for every slice.
     */
    private static BakedQuad quad(Direction face, TextureAtlasSprite sprite, float u0, float v0, float u1, float v1) {
        float[] from = {0, 0, 0};
        float[] to = {16, 16, 16};
        switch (face) {
            case DOWN -> set(from, to, 0, u0, u1, 2, 16 - v1, 16 - v0);
            case UP -> set(from, to, 0, u0, u1, 2, v0, v1);
            case NORTH -> set(from, to, 0, 16 - u1, 16 - u0, 1, 16 - v1, 16 - v0);
            case SOUTH -> set(from, to, 0, u0, u1, 1, 16 - v1, 16 - v0);
            case WEST -> set(from, to, 2, u0, u1, 1, 16 - v1, 16 - v0);
            case EAST -> set(from, to, 2, 16 - u1, 16 - u0, 1, 16 - v1, 16 - v0);
        }
        // A new BlockFaceUV per quad: bakeQuad changes its array in place.
        BlockElementFace element = new BlockElementFace(face, -1, "", new BlockFaceUV(new float[]{u0, v0, u1, v1}, 0));
        return BAKERY.bakeQuad(new Vector3f(from[0], from[1], from[2]), new Vector3f(to[0], to[1], to[2]), element,
                sprite, face, BlockModelRotation.X0_Y0, null, true);
    }

    private static void set(float[] from, float[] to, int axisA, float a0, float a1, int axisB, float b0, float b1) {
        from[axisA] = a0;
        to[axisA] = a1;
        from[axisB] = b0;
        to[axisB] = b1;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        long packed;
        if (unformed != null && !MultiblockConnections.isFormed(state)) {
            packed = UNFORMED;
        } else {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            // Meshing reads a region one section around, so the whole cube lies inside it.
            int occupancy = ConnectedFaces.occupancy(connections(state, data), (dx, dy, dz) -> {
                at.setWithOffset(pos, dx, dy, dz);
                return connections(level.getBlockState(at), level.getModelData(at));
            });
            packed = 0;
            for (Direction face : FACES) {
                long bits = ConnectedFaces.edges(face, occupancy) | (ConnectedFaces.corners(face, occupancy) << 4);
                packed |= bits << (face.get3DDataValue() * 8);
            }
        }
        return data.derive().with(FACE_BITS, packed).build();
    }

    /** A member's connections: from its block state, else from its block entity's model data. */
    private static int connections(BlockState state, ModelData data) {
        if (MultiblockConnections.hasProperties(state)) {
            return MultiblockConnections.mask(state);
        }
        Integer mask = data.get(MultiblockModelData.CONNECTIONS);
        return mask == null ? 0 : mask;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType renderType) {
        if (side == null) {
            return List.of();
        }
        Long packed = data.get(FACE_BITS);
        List<BakedQuad> @Nullable [] unformedFaces = unformed;
        if (packed != null && (packed & UNFORMED) != 0 && unformedFaces != null) {
            return unformedFaces[side.get3DDataValue()];
        }
        int bits = packed == null ? ConnectedFaces.ALL : (int) (packed >> (side.get3DDataValue() * 8)) & 255;
        List<BakedQuad> quads = faces[side.get3DDataValue() * 256 + bits];
        if (quads == null) {
            quads = faces[side.get3DDataValue() * 256 + (bits & 15)];
        }
        return quads == null ? List.of() : quads;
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

    /** The JSON side: the frame width; the textures are read when the model bakes. */
    record Unbaked(float frameWidth) implements IUnbakedGeometry<Unbaked> {
        static final IGeometryLoader<Unbaked> LOADER = Unbaked::read;

        private static Unbaked read(JsonObject json, JsonDeserializationContext context) {
            float width = json.has("frame_width") ? json.get("frame_width").getAsFloat() : 1;
            if (!(width > 0 && width < 8)) {
                throw new JsonParseException("frame_width must be above 0 and below 8: " + width);
            }
            return new Unbaked(width);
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
            return new ConnectedModel(List.copyOf(sprites), frameWidth, unformed, particle, context.getTransforms());
        }
    }
}
