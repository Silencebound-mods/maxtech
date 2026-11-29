package dev.silencebound.maxtech.storage.shim.models;

import dev.silencebound.maxtech.storage.shim.render.Material;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import org.jspecify.annotations.Nullable;

/**
 * NeoForge 26.1's {@code ExtendedModelTemplateBuilder}, the part Storage uses: a template of a parent, required
 * texture slots, elements and display transforms. The elements and transforms are kept as the callbacks they were
 * given and run against a NeoForge 21.1 {@link ModelBuilder} each time the template writes a model.
 */
public final class ExtendedModelTemplateBuilder {
    private @Nullable ResourceLocation parent;
    private final List<TextureSlot> slots = new ArrayList<>();
    private final List<Consumer<ElementBuilder>> elements = new ArrayList<>();
    private final Map<ItemDisplayContext, Consumer<TransformVecBuilder>> transforms = new EnumMap<>(
            ItemDisplayContext.class);

    private ExtendedModelTemplateBuilder() {
    }

    public static ExtendedModelTemplateBuilder builder() {
        return new ExtendedModelTemplateBuilder();
    }

    public ExtendedModelTemplateBuilder parent(ResourceLocation parent) {
        this.parent = parent;
        return this;
    }

    public ExtendedModelTemplateBuilder requiredTextureSlot(TextureSlot slot) {
        if (!slots.contains(slot)) {
            slots.add(slot);
        }
        return this;
    }

    public ExtendedModelTemplateBuilder element(Consumer<ElementBuilder> element) {
        elements.add(element);
        return this;
    }

    public ExtendedModelTemplateBuilder transform(ItemDisplayContext context, Consumer<TransformVecBuilder> transform) {
        transforms.put(context, transform);
        return this;
    }

    public ModelTemplate build() {
        ResourceLocation parent = this.parent;
        List<TextureSlot> slots = List.copyOf(this.slots);
        List<Consumer<ElementBuilder>> elements = List.copyOf(this.elements);
        Map<ItemDisplayContext, Consumer<TransformVecBuilder>> transforms = Map.copyOf(this.transforms);
        return (id, textures, output) -> {
            ModelBuilder<?> model = output.model(id);
            if (parent != null) {
                model.parent(new ModelFile.UncheckedModelFile(parent));
            }
            List<ResourceLocation> used = new ArrayList<>();
            for (TextureSlot slot : slots) {
                Material material = textures.get(slot);
                if (material == null) {
                    throw new IllegalStateException("Model " + id + " has no texture for slot " + slot);
                }
                model.texture(slot.getId(), material.texture());
                used.add(material.texture());
            }
            for (Consumer<ElementBuilder> element : elements) {
                element.accept(new ElementBuilder(model.element()));
            }
            for (Map.Entry<ItemDisplayContext, Consumer<TransformVecBuilder>> entry : transforms.entrySet()) {
                TransformVecBuilder transform = new TransformVecBuilder();
                entry.getValue().accept(transform);
                transform.apply(model.transforms().transform(entry.getKey()));
            }
            output.renderType(model, used);
            return id;
        };
    }

    /** NeoForge 26.1's {@code TransformVecBuilder}, kept until the model is written. */
    public static final class TransformVecBuilder {
        private float @Nullable [] rotation;
        private float @Nullable [] translation;
        private float @Nullable [] scale;

        public TransformVecBuilder rotation(float x, float y, float z) {
            rotation = new float[]{x, y, z};
            return this;
        }

        public TransformVecBuilder translation(float x, float y, float z) {
            translation = new float[]{x, y, z};
            return this;
        }

        public TransformVecBuilder scale(float scale) {
            return scale(scale, scale, scale);
        }

        public TransformVecBuilder scale(float x, float y, float z) {
            scale = new float[]{x, y, z};
            return this;
        }

        void apply(ModelBuilder<?>.TransformsBuilder.TransformVecBuilder target) {
            float[] r = rotation;
            if (r != null) {
                target.rotation(r[0], r[1], r[2]);
            }
            float[] t = translation;
            if (t != null) {
                target.translation(t[0], t[1], t[2]);
            }
            float[] s = scale;
            if (s != null) {
                target.scale(s[0], s[1], s[2]);
            }
        }
    }
}
