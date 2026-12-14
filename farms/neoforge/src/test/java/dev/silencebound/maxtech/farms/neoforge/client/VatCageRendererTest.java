package dev.silencebound.maxtech.farms.neoforge.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.vat.VatLook;
import dev.silencebound.maxtech.lib.neoforge.testing.RecordingBuffers;
import dev.silencebound.maxtech.lib.testing.Faces;
import java.util.Arrays;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.junit.jupiter.api.Test;

/**
 * A formed gel vat's cage as {@link VatCageRenderer} draws it (floor plate, bars, gel, collar), for boxes of several
 * sizes and places, each collar tone, with and without gel: no two faces z-fight. The screen and the mob need the
 * client's models and are not drawn here.
 */
class VatCageRendererTest {
    private static final int[][] BOXES = {{0, 0, 0, 1, 1, 1}, {-1, 0, 1, 3, 3, 3}, {0, 0, -2, 2, 3, 4},
            {-2, -1, 0, 5, 4, 5}};

    @Test
    void cageDoesNotZFight() {
        TestAtlas atlas = new TestAtlas();
        TextureAtlasSprite floor = atlas.sprite(MaxtechFarms.id("block/vat_floor"));
        TextureAtlasSprite white = atlas.sprite(MaxtechFarms.id("block/vat_collar"));
        TextureAtlasSprite gel = atlas.sprite(MaxtechFarms.id("block/vat_gel"));
        int light = LightTexture.pack(8, 15);
        for (int[] box : BOXES) {
            for (int tone : new int[]{VatLook.IDLE, VatLook.RUNNING, VatLook.WARN}) {
                for (boolean filled : new boolean[]{false, true}) {
                    int bits = VatLook.BOX | tone | (filled ? VatLook.GEL : 0);
                    int[] look = {bits, box[0], box[1], box[2], box[3], box[4], box[5]};
                    float x0 = look[1];
                    float y0 = look[2];
                    float z0 = look[3];
                    float x1 = x0 + look[4];
                    float y1 = y0 + look[5];
                    float z1 = z0 + look[6];
                    RecordingBuffers buffers = atlas.buffers();
                    PoseStack pose = new PoseStack();
                    VatCageRenderer.drawFloor(pose.last(), buffers, light, look, floor);
                    VatCageRenderer.drawBars(pose.last(), buffers, light, white, x0, y0, z0, x1, y1, z1);
                    if (filled) {
                        VatCageRenderer.drawGel(pose.last(), buffers, light, gel, x0, y0, z0, x1, y1, z1);
                    }
                    VatCageRenderer.drawCollar(pose.last(), buffers, light, white, bits, x0, y0, z0, x1, z1);
                    assertEquals(0, buffers.ignored());
                    Faces.assertNoOverlaps("vat cage " + Arrays.toString(look), buffers.faces(), 1.0E-4);
                }
            }
        }
    }
}
