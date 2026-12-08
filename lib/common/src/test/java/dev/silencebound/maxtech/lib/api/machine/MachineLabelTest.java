package dev.silencebound.maxtech.lib.api.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;

/** {@link MachineLabel}'s cleaning and its codecs, which clean again what they read. */
class MachineLabelTest {
    @Test
    void cleanRemovesControlCharactersAndSectionSigns() {
        assertEquals("Smelter 2", MachineLabel.clean("  Smel\u0007ter§ 2\n\t "));
        assertEquals("ab", MachineLabel.clean("a\u0000\u001f\u007f\u009fb"));
        assertEquals("", MachineLabel.clean("§§ \n"));
    }

    @Test
    void cleanKeepsOtherInvisibleCharacters() {
        // Only ISO control characters and the section sign go, as the Javadoc says.
        assertEquals("a‏b​c", MachineLabel.clean("a‏b​c"));
    }

    @Test
    void cleanCutsAtMaxLength() {
        String longText = "x".repeat(MachineLabel.MAX_LENGTH + 10);
        assertEquals("x".repeat(MachineLabel.MAX_LENGTH), MachineLabel.clean(longText));
        assertEquals("ab", MachineLabel.clean("ab" + " ".repeat(MachineLabel.MAX_LENGTH) + "cd"),
                "the cut is trimmed again");
    }

    @Test
    void cleanNeverSplitsASurrogatePair() {
        String smile = "😀";
        String text = "x".repeat(MachineLabel.MAX_LENGTH - 1) + smile;
        String cleaned = MachineLabel.clean(text);
        assertEquals("x".repeat(MachineLabel.MAX_LENGTH - 1), cleaned, "the pair across the limit is left out");
        String fits = "x".repeat(MachineLabel.MAX_LENGTH - 2) + smile;
        assertEquals(fits, MachineLabel.clean(fits + "y"), "a pair inside the limit stays");
    }

    @Test
    void ofGivesNoneWithoutText() {
        assertSame(MachineLabel.NONE, MachineLabel.of(" §\n", DyeColor.RED));
        assertEquals(new MachineLabel("Tank", DyeColor.BLUE), MachineLabel.of(" Tank ", DyeColor.BLUE));
    }

    @Test
    void streamCodecCleansAndRefusesLongText() {
        ByteBuf buf = Unpooled.buffer();
        ByteBufCodecs.STRING_UTF8.encode(buf, "  Mill§\u0001 ");
        buf.writeBoolean(true);
        DyeColor.STREAM_CODEC.encode(buf, DyeColor.GREEN);
        assertEquals(new MachineLabel("Mill", DyeColor.GREEN), MachineLabel.STREAM_CODEC.decode(buf));

        ByteBuf tooLong = Unpooled.buffer();
        ByteBufCodecs.STRING_UTF8.encode(tooLong, "x".repeat(MachineLabel.MAX_LENGTH + 1));
        tooLong.writeBoolean(false);
        assertThrows(RuntimeException.class, () -> MachineLabel.STREAM_CODEC.decode(tooLong));

        ByteBuf round = Unpooled.buffer();
        MachineLabel label = new MachineLabel("Press", null);
        MachineLabel.STREAM_CODEC.encode(round, label);
        assertEquals(label, MachineLabel.STREAM_CODEC.decode(round));
    }

    @Test
    void codecCleansWhatItReads() {
        JsonObject json = new JsonObject();
        json.addProperty("text", " Fur§nace\n" + "y".repeat(40));
        json.addProperty("colour", "red");
        MachineLabel read = MachineLabel.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(MachineLabel.clean(" Fur§nace\n" + "y".repeat(40)), read.text());
        assertEquals(MachineLabel.MAX_LENGTH, read.text().length());
        assertEquals(DyeColor.RED, read.colour());

        JsonObject blank = new JsonObject();
        blank.addProperty("text", "  ");
        assertSame(MachineLabel.NONE, MachineLabel.CODEC.parse(JsonOps.INSTANCE, blank).getOrThrow());
    }
}
