package dev.silencebound.maxtech.lib.api.machine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.DyeColor;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A machine's custom name, set in a menu's label tab ({@code MenuDefinition.Builder.labelTab}): free text plus an
 * optional dye colour, cleaned the way Storage cleans device labels (ISO control characters and the section sign
 * removed, trimmed, at most {@link #MAX_LENGTH} characters; other invisible characters, such as bidi marks, stay). A
 * label with no text is {@link #NONE}, whatever colour was picked. The host keeps it, saves it with {@link #CODEC} and
 * keeps it when the block is broken by writing it into the drop's components ({@link #writeTo}, from
 * {@code collectImplicitComponents}) and reading it back when placed ({@link #readFrom}, from
 * {@code applyImplicitComponents}), in Lib's {@code maxtech_lib:machine_label} data component. Immutable; any thread.
 *
 * @param text
 *            the cleaned text; empty for {@link #NONE}
 * @param colour
 *            the dye colour, or null for none
 */
@ApiStatus.Experimental
public record MachineLabel(String text, @Nullable DyeColor colour) {
    /** Longest label text in characters; a GUI and packet bound, not a balance value. */
    public static final int MAX_LENGTH = 32;
    /** No label. */
    public static final MachineLabel NONE = new MachineLabel("", null);

    /** Saves a label; reading cleans the text again. */
    public static final Codec<MachineLabel> CODEC = RecordCodecBuilder
            .create(instance -> instance
                    .group(Codec.STRING.fieldOf("text").forGetter(MachineLabel::text),
                            DyeColor.CODEC.optionalFieldOf("colour")
                                    .forGetter(label -> Optional.ofNullable(label.colour())))
                    .apply(instance, (text, colour) -> of(text, colour.orElse(null))));
    /** Sends a label; refuses text over {@link #MAX_LENGTH} characters and cleans what it reads. */
    public static final StreamCodec<ByteBuf, MachineLabel> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_LENGTH), MachineLabel::text, ByteBufCodecs.optional(DyeColor.STREAM_CODEC),
            label -> Optional.ofNullable(label.colour()), (text, colour) -> of(text, colour.orElse(null)));

    private static volatile @Nullable Supplier<DataComponentType<MachineLabel>> component;

    /** The label for {@code raw} text and {@code colour}, cleaned; {@link #NONE} when no text is left. */
    public static MachineLabel of(String raw, @Nullable DyeColor colour) {
        String text = clean(raw);
        return text.isEmpty() ? NONE : new MachineLabel(text, colour);
    }

    /**
     * {@code raw} as a label text: control characters and the section sign removed, trimmed, and cut to
     * {@link #MAX_LENGTH} characters without splitting a surrogate pair.
     */
    public static String clean(String raw) {
        StringBuilder out = new StringBuilder(Math.min(raw.length(), MAX_LENGTH + 8));
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (!Character.isISOControl(c) && c != '§') {
                out.append(c);
            }
        }
        String text = out.toString().strip();
        if (text.length() > MAX_LENGTH) {
            int end = Character.isHighSurrogate(text.charAt(MAX_LENGTH - 1)) ? MAX_LENGTH - 1 : MAX_LENGTH;
            text = text.substring(0, end).strip();
        }
        return text;
    }

    /** Whether this is {@link #NONE}. */
    public boolean isEmpty() {
        return text.isEmpty();
    }

    /** The text as a component in the dye's text colour; plain without a colour. */
    public MutableComponent component() {
        MutableComponent out = Component.literal(text);
        DyeColor dye = colour;
        return dye == null ? out : out.withColor(dye.getTextColor());
    }

    /**
     * Lib's {@code maxtech_lib:machine_label} data component, which carries a label on a block's item.
     *
     * @throws IllegalStateException
     *             before Lib registered it (during Lib's construction)
     */
    public static DataComponentType<MachineLabel> componentType() {
        Supplier<DataComponentType<MachineLabel>> type = component;
        if (type == null) {
            throw new IllegalStateException("MaxTech Lib has not registered the machine label component yet");
        }
        return type.get();
    }

    /** Writes this label into {@code components} unless it is {@link #NONE}; from {@code collectImplicitComponents}. */
    public void writeTo(DataComponentMap.Builder components) {
        if (!isEmpty()) {
            components.set(componentType(), this);
        }
    }

    /**
     * The label {@code components} carries (an item, or a block entity's component input through
     * {@code ComponentInputs.holder}); empty when it has none, so a missing component never clears a label.
     */
    public static Optional<MachineLabel> readFrom(DataComponentHolder components) {
        return Optional.ofNullable(components.get(componentType()));
    }

    /** Lib binds its registered component here once, during its construction. */
    @ApiStatus.Internal
    public static void bindComponent(Supplier<DataComponentType<MachineLabel>> type) {
        component = Objects.requireNonNull(type, "type");
    }
}
