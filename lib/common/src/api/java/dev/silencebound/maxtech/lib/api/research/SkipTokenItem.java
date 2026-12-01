package dev.silencebound.maxtech.lib.api.research;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;

/**
 * A research skip token, an item a mod registers under its own id for its tree: using it adds one skip token to the
 * user's team, which can then complete any entry whose requirements are done ({@link Research#useToken}). Lib registers
 * no such item itself. While research is off in the tree the token is kept and the player is told.
 * <p>
 * Threading: the game's item threads, as any item.
 */
@ApiStatus.Experimental
public class SkipTokenItem extends Item {
    /** The message after use, with the team's tokens. */
    public static final String USED_KEY = "message.maxtech_lib.research.token_used";

    private final TreeSpec tree;

    /** A skip token item of {@code tree}. */
    public SkipTokenItem(Properties properties, TreeSpec tree) {
        super(properties);
        this.tree = tree;
    }

    /** The tree the token counts in. */
    public TreeSpec tree() {
        return tree;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            if (!tree.active()) {
                ResearchNotesItem.tell(serverPlayer, Component.translatable(ResearchNotesItem.OFF_KEY));
                return InteractionResultHolder.fail(player.getItemInHand(hand));
            }
            ResearchState team = Research.team(serverPlayer.serverLevel().getServer(), tree, serverPlayer.getUUID());
            Research.addToken(team);
            player.getItemInHand(hand).consume(1, player);
            ResearchNotesItem.tell(serverPlayer, Component.translatable(USED_KEY, team.tokens()));
        }
        return InteractionResultHolder.success(player.getItemInHand(hand));
    }
}
