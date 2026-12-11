package dev.silencebound.maxtech.farms.booster;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The climate card (owner 2026-12-11, L1 and open choices 11a and 12a): a blank card used in the world records one
 * biome tag ({@code c:is_*}) of the biome where the player stands, for free, kept in {@link BoosterContent#CLIMATE}. In
 * a specimen block's climate slot, the loot's biome conditions see that tag ({@code LootTiers#withClimate}). A recorded
 * card does nothing when used. The band takes a colour per tag ({@link #bandColour}), a neutral one for tags it does
 * not know.
 */
public class ClimateCardItem extends Item {
    /** Lang key of a recorded card's name; args: the tag's name. */
    public static final String RECORDED_NAME_KEY = "item.maxtech_farms.climate_card.recorded";
    /** Lang key of the tooltip line with the tag's id; args: the id. */
    public static final String TAG_KEY = "tooltip.maxtech_farms.climate_card.tag";
    /** Lang key of a recorded card's line saying what it opens. */
    public static final String OPENS_KEY = "tooltip.maxtech_farms.climate_card.opens";
    /** Lang key of a blank card's line saying how to record it. */
    public static final String BLANK_KEY = "tooltip.maxtech_farms.climate_card.blank";
    /** Lang key of the usage line. */
    public static final String USAGE_KEY = "tooltip.maxtech_farms.climate_card.usage";
    /** Lang key of the message after recording; args: the tag's name. */
    public static final String RECORDED_KEY = "message.maxtech_farms.climate_card.recorded";
    /** Lang key of the message where the biome has no {@code c:is_*} tag. */
    public static final String NO_TAG_KEY = "message.maxtech_farms.climate_card.no_tag";
    /** Prefix of a tag's name key: {@code climate.maxtech_farms.<namespace>.<path>}, {@code /} as {@code .}. */
    public static final String NAME_PREFIX = "climate.maxtech_farms.";

    /** The band of a blank card: the card's body, so it looks empty. */
    public static final int BLANK_BAND = 0x4A525C;
    /** The band of a tag without a colour of its own (a mod's). */
    public static final int FALLBACK_BAND = 0x8A939C;

    /**
     * Band colours of the common tags (RGB). Plains, desert, nether and ocean as on the mockup; the others are
     * placeholders until the textures pass.
     */
    public static final Map<String, Integer> BANDS = Map.ofEntries(Map.entry("c:is_plains", 0x6CBF4A),
            Map.entry("c:is_desert", 0xE3CF8A), Map.entry("c:is_nether", 0xB0402A), Map.entry("c:is_ocean", 0x3F76E4),
            Map.entry("c:is_deep_ocean", 0x2B4FA8), Map.entry("c:is_river", 0x5A8CEB),
            Map.entry("c:is_beach", 0xF0E2A8), Map.entry("c:is_forest", 0x3E8A3A),
            Map.entry("c:is_birch_forest", 0x8DBF6A), Map.entry("c:is_flower_forest", 0xD77FC0),
            Map.entry("c:is_taiga", 0x3F6E55), Map.entry("c:is_jungle", 0x2FA82A), Map.entry("c:is_savanna", 0xBFB25A),
            Map.entry("c:is_badlands", 0xC2663A), Map.entry("c:is_swamp", 0x4C6B3A),
            Map.entry("c:is_mushroom", 0xA77FA8), Map.entry("c:is_snowy", 0xE8F2F8),
            Map.entry("c:is_snowy_plains", 0xDDE9F0), Map.entry("c:is_icy", 0xA8D8F0),
            Map.entry("c:is_mountain", 0x8A8F96), Map.entry("c:is_cave", 0x5C5C66), Map.entry("c:is_lush", 0x6FC25A),
            Map.entry("c:is_nether_forest", 0x7A2A4A), Map.entry("c:is_end", 0xD8D49A),
            Map.entry("c:is_outer_end_island", 0xB8B07A), Map.entry("c:is_hot", 0xE0803A),
            Map.entry("c:is_cold", 0x9AC8E8), Map.entry("c:is_wet", 0x4A8AC8), Map.entry("c:is_dry", 0xD8B878));

    public ClimateCardItem(Item.Properties properties) {
        super(properties);
    }

    /** The biome tag {@code stack} has recorded, or null for a blank card or another item. */
    public static @Nullable TagKey<Biome> climate(ItemStack stack) {
        return stack.get(BoosterContent.CLIMATE.get());
    }

    /** A recorded card for {@code tag}. */
    public static ItemStack recorded(TagKey<Biome> tag) {
        ItemStack stack = new ItemStack(BoosterContent.CLIMATE_CARD.get());
        stack.set(BoosterContent.CLIMATE.get(), tag);
        return stack;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (climate(held) != null) {
            return InteractionResultHolder.pass(held);
        }
        if (!(level instanceof ServerLevel server)) {
            return InteractionResultHolder.success(held);
        }
        TagKey<Biome> tag = recordAt(server, player.blockPosition());
        if (tag == null) {
            player.displayClientMessage(Component.translatable(NO_TAG_KEY), true);
            return InteractionResultHolder.fail(held);
        }
        ItemStack card = held.copyWithCount(1);
        card.set(BoosterContent.CLIMATE.get(), tag);
        player.displayClientMessage(Component.translatable(RECORDED_KEY, name(tag)), true);
        return InteractionResultHolder.success(ItemUtils.createFilledResult(held, player, card));
    }

    /**
     * The tag a card records at {@code pos}: of the biome's {@code c:is_*} tags without a {@code /}, the one with the
     * fewest biomes (the most specific; {@code c:is_desert} before {@code c:is_hot}), the lowest id on a tie. Null when
     * the biome has none.
     */
    public static @Nullable TagKey<Biome> recordAt(ServerLevel level, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        Registry<Biome> registry = level.registryAccess().registryOrThrow(Registries.BIOME);
        @Nullable
        TagKey<Biome> best = null;
        int bestSize = Integer.MAX_VALUE;
        for (Iterator<TagKey<Biome>> tags = biome.tags().iterator(); tags.hasNext();) {
            TagKey<Biome> tag = tags.next();
            if (!isClimateTag(tag.location())) {
                continue;
            }
            int size = registry.getTag(tag).map(HolderSet::size).orElse(Integer.MAX_VALUE);
            if (best == null || better(tag.location(), size, best.location(), bestSize)) {
                best = tag;
                bestSize = size;
            }
        }
        return best;
    }

    /** Whether a card can record {@code id}: {@code c:is_*} without a {@code /}. */
    @VisibleForTesting
    static boolean isClimateTag(ResourceLocation id) {
        return "c".equals(id.getNamespace()) && id.getPath().startsWith("is_") && id.getPath().indexOf('/') < 0;
    }

    /** Whether the tag {@code id} of {@code size} biomes is a better record than {@code than} of {@code thanSize}. */
    @VisibleForTesting
    static boolean better(ResourceLocation id, int size, ResourceLocation than, int thanSize) {
        if (size != thanSize) {
            return size < thanSize;
        }
        return id.compareTo(than) < 0;
    }

    /** The band colour (RGB) of a card recording {@code tag}, {@link #BLANK_BAND} for null. */
    public static int bandColour(@Nullable TagKey<Biome> tag) {
        if (tag == null) {
            return BLANK_BAND;
        }
        Integer colour = BANDS.get(tag.location().toString());
        return colour == null ? FALLBACK_BAND : colour;
    }

    /** The name of {@code tag}: its lang key, or for a mod's tag its path without {@code is_}, in words. */
    public static Component name(TagKey<Biome> tag) {
        ResourceLocation id = tag.location();
        return Component.translatableWithFallback(nameKey(id), fallbackName(id.getPath()));
    }

    /** The lang key of the tag {@code id}'s name. */
    public static String nameKey(ResourceLocation id) {
        return NAME_PREFIX + id.getNamespace() + "." + id.getPath().replace('/', '.');
    }

    /** {@code is_snowy_plains} as {@code Snowy Plains}. */
    public static String fallbackName(String path) {
        String words = path.startsWith("is_") ? path.substring(3) : path;
        StringBuilder out = new StringBuilder(words.length());
        boolean start = true;
        for (int i = 0; i < words.length(); i++) {
            char c = words.charAt(i);
            if (c == '_' || c == '/') {
                out.append(' ');
                start = true;
            } else {
                out.append(start ? Character.toUpperCase(c) : c);
                start = false;
            }
        }
        return out.toString();
    }

    @Override
    public Component getName(ItemStack stack) {
        TagKey<Biome> tag = climate(stack);
        return tag == null ? super.getName(stack) : Component.translatable(RECORDED_NAME_KEY, name(tag));
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        TagKey<Biome> tag = climate(stack);
        if (tag == null) {
            lines.add(Component.translatable(BLANK_KEY).withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.translatable(TAG_KEY, tag.location().toString()).withStyle(ChatFormatting.DARK_GRAY));
            lines.add(Component.translatable(OPENS_KEY).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable(USAGE_KEY).withStyle(ChatFormatting.DARK_GRAY));
    }
}
