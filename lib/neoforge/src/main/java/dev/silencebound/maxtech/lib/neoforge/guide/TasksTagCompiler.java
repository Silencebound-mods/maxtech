package dev.silencebound.maxtech.lib.neoforge.guide;

import dev.silencebound.maxtech.lib.guide.GuideTaskBoard;
import guideme.compiler.PageCompiler;
import guideme.compiler.tags.BlockTagCompiler;
import guideme.document.block.LytBlockContainer;
import guideme.document.block.LytParagraph;
import guideme.libs.mdast.mdx.model.MdxJsxElementFields;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * GuideME's {@code <GuideTasks />}: the page's mod's guide tasks for the player ({@link GuideTaskBoard}), one paragraph
 * each with a tick or an open box, the title in bold and what to do after it; done tasks are green. Read when the page
 * is opened, so it shows the progress of that moment. Outside a world, or before the server sent any, it says so.
 */
public final class TasksTagCompiler extends BlockTagCompiler {
    /** The tag's name. */
    public static final String TAG_NAME = "GuideTasks";
    /** Shown when there are no tasks. */
    public static final String NONE_KEY = "guide.maxtech_lib.tasks.none";

    @Override
    public Set<String> getTagNames() {
        return Set.of(TAG_NAME);
    }

    @Override
    protected void compile(PageCompiler compiler, LytBlockContainer parent, MdxJsxElementFields el) {
        List<GuideTaskBoard.Line> lines = GuideTaskBoard.get(compiler.getPageId().getNamespace());
        if (lines.isEmpty()) {
            LytParagraph none = new LytParagraph();
            none.appendComponent(Component.translatable(NONE_KEY).withStyle(ChatFormatting.GRAY));
            parent.append(none);
            return;
        }
        for (GuideTaskBoard.Line line : lines) {
            LytParagraph paragraph = new LytParagraph();
            ChatFormatting colour = line.done() ? ChatFormatting.DARK_GREEN : ChatFormatting.RESET;
            paragraph.appendComponent(Component.literal(line.done() ? "✔ " : "☐ ").withStyle(colour));
            paragraph.appendComponent(line.title().copy().withStyle(ChatFormatting.BOLD, colour));
            paragraph.appendComponent(Component.literal(": ").append(line.text()));
            parent.append(paragraph);
        }
    }
}
