package dev.silencebound.maxtech.lib.neoforge.compat.kubejs;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import dev.latvian.mods.kubejs.plugin.builtin.wrapper.ItemWrapper;
import dev.latvian.mods.kubejs.plugin.builtin.wrapper.SizedIngredientWrapper;
import dev.latvian.mods.kubejs.recipe.RecipeScriptContext;
import dev.latvian.mods.kubejs.recipe.component.RecipeComponent;
import dev.latvian.mods.kubejs.recipe.component.RecipeComponentType;
import dev.latvian.mods.kubejs.recipe.component.UniqueIdBuilder;
import dev.latvian.mods.kubejs.recipe.filter.RecipeMatchContext;
import dev.latvian.mods.kubejs.recipe.match.ItemMatch;
import dev.latvian.mods.kubejs.recipe.match.ReplacementMatchInfo;
import dev.latvian.mods.kubejs.util.JsonUtils;
import dev.latvian.mods.rhino.type.TypeInfo;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.recipe.ItemOutput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceInput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceOutput;
import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import org.jspecify.annotations.Nullable;

/**
 * KubeJS recipe components for Lib's recipe parts. Each one reads and writes the part's own codec, so a script recipe
 * becomes the same JSON as a datapack recipe and the mod's serializer validates it. Scripts can write a part as its
 * JSON object or, for items, in KubeJS's usual short forms: {@code '2x #c:ingots/copper'} for a consumed input,
 * {@code '4x minecraft:stone'} for an output that always drops. A catalyst or a chance output needs the object form,
 * {@code {ingredient: '#c:lenses', consumed: false}} or {@code {item: 'minecraft:stone', chance: 2500}}.
 */
public final class MachineRecipeComponents {
    /** An item input: the JSON object of {@link ItemInput#CODEC} or a (sized) ingredient. */
    public static final RecipeComponent<ItemInput> ITEM_INPUT = RecipeComponentType
            .unit(MaxtechLib.id("item_input"), ItemInputComponent::new).instance();
    /** An item output: the JSON object of {@link ItemOutput#CODEC} or an item stack. */
    public static final RecipeComponent<ItemOutput> ITEM_OUTPUT = RecipeComponentType
            .unit(MaxtechLib.id("item_output"), ItemOutputComponent::new).instance();
    /**
     * A tank input: the JSON object of {@link ResourceInput#CODEC}, {@code {kind: 'maxtech_lib:fluid', tag: 'c:water',
     * amount: 1000}} for a tag or {@code {resource: {...}, amount: 1000}} for one resource.
     */
    public static final RecipeComponent<ResourceInput> RESOURCE_INPUT = RecipeComponentType
            .<ResourceInput>unit(MaxtechLib.id("kind_input"),
                    type -> new CodecComponent<>(type, ResourceInput.CODEC, ResourceInput.class))
            .instance();
    /** A tank output: the JSON object of {@link ResourceOutput#CODEC}. */
    public static final RecipeComponent<ResourceOutput> RESOURCE_OUTPUT = RecipeComponentType
            .<ResourceOutput>unit(MaxtechLib.id("kind_output"),
                    type -> new CodecComponent<>(type, ResourceOutput.CODEC, ResourceOutput.class))
            .instance();

    private MachineRecipeComponents() {
    }

    /** {@code from} parsed with {@code codec} when it is a script object holding {@code field}; null otherwise. */
    private static <T> @Nullable T fromObject(RecipeScriptContext cx, @Nullable Object from, Codec<T> codec,
            String field) {
        Map<String, Object> map = cx.cx().optionalMapOf(from);
        if (map == null || !map.containsKey(field)) {
            return null;
        }
        JsonElement json = JsonUtils.of(cx.cx(), from);
        return codec.parse(cx.ops().json(), json).getOrThrow();
    }

    private record ItemInputComponent(RecipeComponentType<?> type) implements RecipeComponent<ItemInput> {
        @Override
        public Codec<ItemInput> codec() {
            return ItemInput.CODEC;
        }

        @Override
        public TypeInfo typeInfo() {
            return SizedIngredientWrapper.TYPE_INFO;
        }

        @Override
        public ItemInput wrap(RecipeScriptContext cx, @Nullable Object from) {
            if (from instanceof ItemInput input) {
                return input;
            }
            ItemInput parsed = fromObject(cx, from, ItemInput.CODEC, "ingredient");
            if (parsed != null) {
                return parsed;
            }
            SizedIngredient sized = (SizedIngredient) cx.cx().jsToJava(from, SizedIngredientWrapper.TYPE_INFO);
            return new ItemInput(sized.ingredient(), sized.count());
        }

        @Override
        public boolean matches(RecipeMatchContext cx, ItemInput value, ReplacementMatchInfo match) {
            return match.match() instanceof ItemMatch m && m.matches(cx, value.ingredient(), match.exact());
        }

        @Override
        public String toString() {
            return type.id().toString();
        }
    }

    private record ItemOutputComponent(RecipeComponentType<?> type) implements RecipeComponent<ItemOutput> {
        @Override
        public Codec<ItemOutput> codec() {
            return ItemOutput.CODEC;
        }

        @Override
        public TypeInfo typeInfo() {
            return ItemWrapper.TYPE_INFO;
        }

        @Override
        public ItemOutput wrap(RecipeScriptContext cx, @Nullable Object from) {
            if (from instanceof ItemOutput output) {
                return output;
            }
            ItemOutput parsed = fromObject(cx, from, ItemOutput.CODEC, "item");
            if (parsed != null) {
                return parsed;
            }
            ItemStack stack = (ItemStack) cx.cx().jsToJava(from, ItemWrapper.TYPE_INFO);
            if (stack.isEmpty()) {
                throw new IllegalArgumentException("A recipe output can't be empty: " + from);
            }
            return new ItemOutput(ItemStackTemplate.fromNonEmptyStack(stack), ItemOutput.ALWAYS);
        }

        @Override
        public boolean matches(RecipeMatchContext cx, ItemOutput value, ReplacementMatchInfo match) {
            return match.match() instanceof ItemMatch m && m.matches(cx, value.item().create(), match.exact());
        }

        @Override
        public void buildUniqueId(UniqueIdBuilder builder, ItemOutput value) {
            builder.append(BuiltInRegistries.ITEM.getKey(value.item().create().getItem()));
        }

        @Override
        public String toString() {
            return type.id().toString();
        }
    }

    /** A part a script writes as its JSON object only, read and written by the part's codec. */
    private record CodecComponent<T>(RecipeComponentType<?> type, Codec<T> codec,
            Class<T> valueClass) implements RecipeComponent<T> {
        @Override
        public TypeInfo typeInfo() {
            return TypeInfo.OBJECT;
        }

        @Override
        public T wrap(RecipeScriptContext cx, @Nullable Object from) {
            if (valueClass.isInstance(from)) {
                return valueClass.cast(from);
            }
            JsonElement json = JsonUtils.of(cx.cx(), from);
            return codec.parse(cx.ops().json(), json).getOrThrow();
        }

        @Override
        public String toString() {
            return type.id().toString();
        }
    }
}
