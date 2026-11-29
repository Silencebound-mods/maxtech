package dev.silencebound.maxtech.storage.shim.models;

import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;

/**
 * NeoForge 26.1's template {@code ElementBuilder} over NeoForge 21.1's model element builder. 26.1's per-element
 * {@code light_emission} becomes NeoForge 21.1's element emissivity (block and sky light), as Lib's conduit model bakes
 * its glowing quads.
 */
public final class ElementBuilder {
    private final ModelBuilder<?>.ElementBuilder element;

    ElementBuilder(ModelBuilder<?>.ElementBuilder element) {
        this.element = element;
    }

    public ElementBuilder from(float x, float y, float z) {
        element.from(x, y, z);
        return this;
    }

    public ElementBuilder to(float x, float y, float z) {
        element.to(x, y, z);
        return this;
    }

    public ElementBuilder face(Direction direction, Consumer<FaceBuilder> face) {
        face.accept(new FaceBuilder(element.face(direction)));
        return this;
    }

    public ElementBuilder allFaces(BiConsumer<Direction, FaceBuilder> faces) {
        for (Direction direction : Direction.values()) {
            faces.accept(direction, new FaceBuilder(element.face(direction)));
        }
        return this;
    }

    public ElementBuilder allFacesExcept(BiConsumer<Direction, FaceBuilder> faces, Set<Direction> except) {
        for (Direction direction : Direction.values()) {
            if (!except.contains(direction)) {
                faces.accept(direction, new FaceBuilder(element.face(direction)));
            }
        }
        return this;
    }

    public ElementBuilder lightEmission(int emission) {
        element.emissivity(emission, emission);
        return this;
    }

    public ElementBuilder shade(boolean shade) {
        element.shade(shade);
        return this;
    }
}
