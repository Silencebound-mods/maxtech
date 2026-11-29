package dev.silencebound.maxtech.storage.shim.models;

import dev.silencebound.maxtech.lib.shim.client.render.Quadrant;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;

/**
 * NeoForge 26.1's template {@code FaceBuilder} over NeoForge 21.1's face builder: a texture slot becomes its
 * {@code #slot} reference, a {@link Quadrant} the face rotation of the same degrees, a colour and light the face's
 * NeoForge data.
 */
public final class FaceBuilder {
    private final ModelBuilder<?>.ElementBuilder.FaceBuilder face;

    FaceBuilder(ModelBuilder<?>.ElementBuilder.FaceBuilder face) {
        this.face = face;
    }

    public FaceBuilder texture(TextureSlot slot) {
        face.texture("#" + slot.getId());
        return this;
    }

    public FaceBuilder uvs(float u0, float v0, float u1, float v1) {
        face.uvs(u0, v0, u1, v1);
        return this;
    }

    public FaceBuilder cullface(Direction direction) {
        face.cullface(direction);
        return this;
    }

    public FaceBuilder rotation(Quadrant rotation) {
        face.rotation(switch (rotation) {
            case R0 -> ModelBuilder.FaceRotation.ZERO;
            case R90 -> ModelBuilder.FaceRotation.CLOCKWISE_90;
            case R180 -> ModelBuilder.FaceRotation.UPSIDE_DOWN;
            case R270 -> ModelBuilder.FaceRotation.COUNTERCLOCKWISE_90;
        });
        return this;
    }

    public FaceBuilder tintindex(int index) {
        face.tintindex(index);
        return this;
    }

    public FaceBuilder color(int argb) {
        face.color(argb);
        return this;
    }

    public FaceBuilder lightEmission(int emission) {
        face.emissivity(emission, emission);
        return this;
    }
}
