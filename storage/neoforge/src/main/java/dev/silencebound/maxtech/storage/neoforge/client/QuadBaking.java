package dev.silencebound.maxtech.storage.neoforge.client;

import dev.silencebound.maxtech.lib.shim.client.render.Transparency;
import dev.silencebound.maxtech.lib.shim.client.render.Quadrant;
import java.util.List;
import net.minecraft.client.resources.model.BlockModelRotation;
import dev.silencebound.maxtech.storage.shim.model.BlockStateModelPart;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import dev.silencebound.maxtech.storage.shim.model.SimpleModelWrapper;
import dev.silencebound.maxtech.lib.shim.client.render.CuboidFace;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.BakedQuad;
import dev.silencebound.maxtech.storage.shim.model.QuadCollection;
import dev.silencebound.maxtech.storage.shim.render.Material;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.ExtraFaceData;
import org.joml.Vector3f;
import org.apache.commons.lang3.mutable.MutableObject;

/**
 * Bakes the faces of Storage's code-built model parts (cable bodies, drive cells) into quads, the way Lib's conduit
 * model does: baked lazily on meshing threads with no interning, a colour baked into the quad instead of a tint source,
 * and the chunk layer taken from the sprite's own pixels (an overlay with transparent pixels lands in the cutout
 * layer).
 */
final class QuadBaking {
    // Holds no state; each bake gets its own BlockFaceUV, which bakeQuad changes in place.
    private static final FaceBakery FACE_BAKERY = new FaceBakery();

    private QuadBaking() {
    }

    /**
     * One face to bake: the {@code facing} side of {@code box} (pixels) showing {@code uvs} of {@code sprite}, lit at
     * least at {@code emission} (0 to 15; 15 is full-bright, as a screen).
     */
    record Face(AABB box, Direction facing, Material.Baked sprite, CuboidFace.UVs uvs, Quadrant rotation, int argb,
            boolean culled, int emission) {
        Face(AABB box, Direction facing, Material.Baked sprite, CuboidFace.UVs uvs, Quadrant rotation, int argb,
                boolean culled) {
            this(box, facing, sprite, uvs, rotation, argb, culled, 0);
        }
    }

    /** A model part of {@code faces}, its particle sprite {@code particle}. */
    static BlockStateModelPart part(List<Face> faces, Material.Baked particle) {
        QuadCollection.Builder quads = new QuadCollection.Builder();
        for (Face face : faces) {
            BakedQuad quad = quad(face);
            if (face.culled()) {
                quads.addCulledFace(face.facing(), quad);
            } else {
                quads.addUnculledFace(quad);
            }
        }
        return new SimpleModelWrapper(quads.build(), true, particle);
    }

    private static BakedQuad quad(Face face) {
        AABB box = face.box();
        Vector3f from = new Vector3f((float) box.minX, (float) box.minY, (float) box.minZ);
        Vector3f to = new Vector3f((float) box.maxX, (float) box.maxY, (float) box.maxZ);
        // 1.21.1: colour and light as NeoForge face data, block and sky light alike (as Lib's conduit model).
        BlockElementFace element = new BlockElementFace(null, -1, "", face.uvs().toBlockFaceUV(face.rotation()),
                new ExtraFaceData(face.argb(), face.emission(), face.emission(), true), new MutableObject<>());
        return FACE_BAKERY.bakeQuad(from, to, element, face.sprite().sprite(), face.facing(), BlockModelRotation.X0_Y0,
                null, true);
    }
}
