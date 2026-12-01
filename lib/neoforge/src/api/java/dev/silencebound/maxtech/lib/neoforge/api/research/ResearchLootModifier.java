package dev.silencebound.maxtech.lib.neoforge.api.research;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.LootModifier;
import org.jetbrains.annotations.ApiStatus;

/**
 * A global loot modifier that puts one research item (notes, a skip token) into a generated structure chest with a
 * chance the mod's config sets. It applies to vanilla's chest loot tables ({@code minecraft:chests/...}: dungeons,
 * mineshafts, strongholds, temples and the rest), read from the table being rolled, so no list of tables needs keeping.
 * <p>
 * A mod makes one {@link Kind} per item and registers its {@link Kind#codec} in
 * {@code NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS} under its own id; its datagen writes
 * {@link Kind#create}. The JSON holds only the type and conditions, as any {@link LootModifier}. Lib registers no kind
 * itself.
 * <p>
 * Threading: the server's loot threads, as any loot modifier; the item and chance suppliers must be safe there.
 */
@ApiStatus.Experimental
public final class ResearchLootModifier extends LootModifier {
    private final Kind kind;

    private ResearchLootModifier(LootItemCondition[] conditions, Kind kind) {
        super(conditions);
        this.kind = kind;
    }

    /** Starts a kind that adds {@code item} with the chance {@code chance} (0 to 1, read on every roll). */
    public static Kind kind(Supplier<? extends Item> item, DoubleSupplier chance) {
        return new Kind(item, chance);
    }

    /** The kind this modifier is of. */
    public Kind kind() {
        return kind;
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        ResourceLocation table = context.getQueriedLootTableId();
        if (table.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) && table.getPath().startsWith("chests/")
                && context.getRandom().nextDouble() < kind.chance.getAsDouble()) {
            generatedLoot.add(new ItemStack(kind.item.get()));
        }
        return generatedLoot;
    }

    @Override
    public MapCodec<? extends LootModifier> codec() {
        return kind.codec;
    }

    /** One research item's modifier type: its item, its chance and the codec registered for it. Immutable. */
    public static final class Kind {
        private final Supplier<? extends Item> item;
        private final DoubleSupplier chance;
        private final MapCodec<ResearchLootModifier> codec;

        private Kind(Supplier<? extends Item> item, DoubleSupplier chance) {
            this.item = item;
            this.chance = chance;
            this.codec = RecordCodecBuilder.mapCodec(instance -> codecStart(instance).apply(instance,
                    conditions -> new ResearchLootModifier(conditions, this)));
        }

        /** The codec to register under the mod's id; it reads and writes the conditions only. */
        public MapCodec<ResearchLootModifier> codec() {
            return codec;
        }

        /** The modifier as datagen writes it: no conditions of its own, default priority. */
        public ResearchLootModifier create() {
            return new ResearchLootModifier(new LootItemCondition[0], this);
        }

        /** The chance now, from the supplier. */
        public double chance() {
            return chance.getAsDouble();
        }
    }
}
