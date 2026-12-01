package dev.silencebound.maxtech.lib.api.research;

import java.util.List;
import java.util.function.ToLongFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;

/**
 * Research notes, an item a mod registers under its own id for its tree: reading one (use) gives the reader's team the
 * points its roll returns and uses the note up. While the tree's research is off a note is kept. Lib registers no such
 * item itself; the mod also decides where notes come from (loot, trades).
 * <p>
 * Threading: the game's item threads, as any item.
 */
@ApiStatus.Experimental
public class ResearchNotesItem extends Item {
    /** The tooltip line. */
    public static final String DESCRIPTION_KEY = "tooltip.maxtech_lib.research_notes";
    /** The message after reading, with the points given. */
    public static final String READ_KEY = "message.maxtech_lib.research.notes_read";
    /** The message when research is off. */
    public static final String OFF_KEY = "message.maxtech_lib.research.off";

    private final TreeSpec tree;
    private final ToLongFunction<RandomSource> points;

    /**
     * A notes item of {@code tree}; {@code points} rolls the points one note gives, already scaled the way the mod
     * wants, read when a note is used.
     */
    public ResearchNotesItem(Properties properties, TreeSpec tree, ToLongFunction<RandomSource> points) {
        super(properties);
        this.tree = tree;
        this.points = points;
    }

    /** The tree the notes give points in. */
    public TreeSpec tree() {
        return tree;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return new InteractionResultHolder<>(read(player, hand), player.getItemInHand(hand));
    }

    private InteractionResult read(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            if (!tree.active()) {
                tell(serverPlayer, Component.translatable(OFF_KEY));
                return InteractionResult.FAIL;
            }
            long given = Math.max(0, points.applyAsLong(serverPlayer.getRandom()));
            Research.addPoints(Research.team(serverPlayer.serverLevel().getServer(), tree, serverPlayer.getUUID()),
                    given);
            player.getItemInHand(hand).consume(1, player);
            tell(serverPlayer, Component.translatable(READ_KEY, given));
        }
        return InteractionResult.SUCCESS;
    }

    /** Shows {@code message} above the hotbar; a player a GameTest built has no connection to send it to. */
    static void tell(ServerPlayer player, Component message) {
        if (player.connection != null) {
            player.displayClientMessage(message, true);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(DESCRIPTION_KEY).withStyle(ChatFormatting.GRAY));
    }
}
