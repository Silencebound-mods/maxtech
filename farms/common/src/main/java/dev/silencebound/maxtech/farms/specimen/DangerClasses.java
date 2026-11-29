package dev.silencebound.maxtech.farms.specimen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import org.jspecify.annotations.Nullable;

/**
 * The danger class of each mob type (Farms PRD 5.4). The score comes from the type's default attributes (vanilla's and
 * those mods register through NeoForge), never from a spawned mob; an attribute the type lacks counts as 0. A pack puts
 * a mob in a class with the entity type tags {@code maxtech_farms:danger_class/i} to {@code /v}; in more than one, the
 * highest wins. Bosses ({@code c:bosses}) have no class.
 * <p>
 * Score and tag override are looked up once per type and cached until the next tag reload ({@link #clear()}); the class
 * itself is cut from the cached score on each call, so a changed score cut applies at once. Any thread.
 */
public final class DangerClasses {
    private static final TagKey<EntityType<?>>[] TAGS = tags();
    private static final ConcurrentHashMap<EntityType<?>, Entry> CACHE = new ConcurrentHashMap<>();

    private DangerClasses() {
    }

    /** The tag that puts a mob in {@code danger}, whatever its score. */
    public static TagKey<EntityType<?>> tag(DangerClass danger) {
        return TAGS[danger.level() - 1];
    }

    /** The class of {@code type}; empty for a boss. */
    public static Optional<DangerClass> of(EntityType<?> type) {
        return Optional.ofNullable(classOf(type));
    }

    /** The class of {@code type}, or null for a boss; for hot paths, which do not want an {@link Optional}. */
    public static @Nullable DangerClass classOf(EntityType<?> type) {
        Entry entry = CACHE.get(type);
        if (entry == null) {
            entry = lookUp(type);
            CACHE.put(type, entry);
        }
        if (entry.boss()) {
            return null;
        }
        DangerClass override = entry.override();
        if (override != null) {
            return override;
        }
        return DangerClass.ofScore(entry.score(), FarmsServerConfig.dangerClassIIScore(),
                FarmsServerConfig.dangerClassIIIScore(), FarmsServerConfig.dangerClassIVScore(),
                FarmsServerConfig.dangerClassVScore());
    }

    /** The class of the mob {@code id} names; empty for an unknown id or a boss. */
    public static Optional<DangerClass> of(ResourceLocation id) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id).flatMap(DangerClasses::of);
    }

    /** The danger score of {@code type} from its default attributes; 0 for a type without any. */
    public static double score(EntityType<?> type) {
        if (!DefaultAttributes.hasSupplier(type)) {
            return 0;
        }
        @SuppressWarnings("unchecked") // hasSupplier holds only for living entity types
        AttributeSupplier attributes = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
        return DangerClass.score(base(attributes, Attributes.MAX_HEALTH), base(attributes, Attributes.ATTACK_DAMAGE),
                base(attributes, Attributes.ARMOR));
    }

    /** Forgets every cached type; called when tags are reloaded (on the server and on a client receiving them). */
    public static void clear() {
        CACHE.clear();
    }

    private static double base(AttributeSupplier attributes, Holder<Attribute> attribute) {
        return attributes.hasAttribute(attribute) ? attributes.getBaseValue(attribute) : 0;
    }

    private static Entry lookUp(EntityType<?> type) {
        Holder<EntityType<?>> holder = type.builtInRegistryHolder();
        if (holder.is(SamplerItem.BOSSES)) {
            return new Entry(0, null, true);
        }
        DangerClass override = null;
        for (DangerClass danger : DangerClass.values()) {
            if (holder.is(tag(danger))) {
                override = danger;
            }
        }
        return new Entry(score(type), override, false);
    }

    @SuppressWarnings("unchecked") // a generic array of one tag key type
    private static TagKey<EntityType<?>>[] tags() {
        DangerClass[] classes = DangerClass.values();
        TagKey<EntityType<?>>[] tags = new TagKey[classes.length];
        for (DangerClass danger : classes) {
            tags[danger.level() - 1] = TagKey.create(Registries.ENTITY_TYPE,
                    MaxtechFarms.id("danger_class/" + danger.serializedName()));
        }
        return tags;
    }

    private record Entry(double score, @Nullable DangerClass override, boolean boss) {
    }
}
