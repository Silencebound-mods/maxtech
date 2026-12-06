package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.vat.VatCageBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatPanel;
import dev.silencebound.maxtech.farms.vat.VatSizes;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPanel;
import java.util.Objects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * One gel vat's client state, kept in its core block entity's render data until the block is removed or unloaded: the
 * specimen's mob, made once per specimen and never added to the level, and the hologram panel with its laid-out lines,
 * made again only when the vat sends new values. Client render thread only.
 */
final class VatView {
    /** Farms' mint, the running collar's colour, RGB. */
    static final int MINT = 0x6EF0C0;
    /** A recorded hitbox this much lower than the type's marks a baby (babies are half as tall). */
    private static final float BABY_SHARE = 0.75F;

    final HologramPanel hologram = new HologramPanel().colour(MINT).scanlines(true);
    private @Nullable VatPanel source;
    private VatHologram.Layout layout = VatHologram.Layout.NONE;
    private @Nullable Entity mob;
    private @Nullable ResourceLocation mobId;
    private float mobWidth = -1;
    private float mobHeight = -1;
    private float facing = Float.NaN;
    /** Whether the mob may stand turned by 45 degrees, and whether {@link #diagonal} was chosen yet. */
    private boolean diagonalCandidate;
    private boolean diagonalChosen;
    private boolean diagonal;
    /** The middle of the mob's drawn model across and its lowest point, measured at {@link #measuredYaw}. */
    private float centreX;
    private float centreZ;
    private float floorY;
    private float measuredYaw = Float.NaN;

    private VatView() {
    }

    /** {@code cage}'s view, made the first time. */
    static VatView of(VatCageBlockEntity cage) {
        if (cage.renderData() instanceof VatView existing) {
            return existing;
        }
        VatView made = new VatView();
        cage.setRenderData(made);
        return made;
    }

    /** Takes {@code panel}'s values if they are new: lays the lines out again, and makes the mob for a new specimen. */
    // Identity says whether the block entity received new values since the last frame.
    @SuppressWarnings("ReferenceEquality")
    void sync(VatPanel panel, Level level, VatHologram hologram) {
        if (panel == source) {
            return;
        }
        source = panel;
        ResourceLocation id = panel.mob();
        EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        Component name = type == null ? Component.empty() : type.getDescription();
        layout = hologram.layout(panel, name);
        if (!Objects.equals(id, mobId) || panel.width() != mobWidth || panel.height() != mobHeight) {
            mobId = id;
            mobWidth = panel.width();
            mobHeight = panel.height();
            mob = type == null ? null : specimen(type, level, panel.width(), panel.height());
            facing = Float.NaN;
            measuredYaw = Float.NaN;
            // A mob no tag sizes (a modded one) has only its hitbox's box; turned by 45 degrees its model has the
            // box's diagonal to stand in, if it is narrower that way. Vanilla mobs fit facing a side: what does not
            // is tagged.
            diagonal = false;
            diagonalChosen = false;
            diagonalCandidate = type != null && id != null
                    && !id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)
                    && VatSizes.override(type).isEmpty();
        }
    }

    /**
     * A mob of {@code type} as the sampler saw it: a baby when the recorded hitbox is well below the type's, a slime or
     * magma cube of the recorded size.
     */
    private static @Nullable Entity specimen(EntityType<?> type, Level level, float width, float height) {
        Entity made = type.create(level);
        if (made == null) {
            return null;
        }
        if (made instanceof Slime slime) {
            if (width > 0) {
                slime.setSize(Math.max(1, Math.round(width / type.getDimensions().width())), false);
            }
        } else if (made instanceof Mob baby && height > 0 && height < type.getDimensions().height() * BABY_SHARE) {
            baby.setBaby(true);
        }
        return made;
    }

    /** Turns the mob to {@code yaw} (a mob's yaw: 0 faces south, 90 west); nothing when it already faces there. */
    void face(float yaw) {
        Entity current = mob;
        if (current == null || yaw == facing) {
            return;
        }
        facing = yaw;
        current.setYRot(yaw);
        current.yRotO = yaw;
        if (current instanceof LivingEntity living) {
            living.yBodyRot = yaw;
            living.yBodyRotO = yaw;
            living.yHeadRot = yaw;
            living.yHeadRotO = yaw;
        }
    }

    /** Whether the mob stands turned by 45 degrees: an untagged mob from another mod narrower that way. */
    boolean diagonal() {
        return diagonal;
    }

    /** Whether the mob may stand turned and {@link #chooseDiagonal} was not called yet for it. */
    boolean choosesDiagonal() {
        return diagonalCandidate && !diagonalChosen;
    }

    /**
     * Turns the mob by 45 degrees only when its model's footprint, the longer of its two sides, is smaller turned
     * ({@code turned}) than facing a side ({@code straight}): a mob that fills its box would stick out at the corners.
     */
    void chooseDiagonal(float straight, float turned) {
        diagonalChosen = true;
        diagonal = turnsDiagonal(straight, turned);
    }

    /** Whether a model with footprint {@code straight} facing a side and {@code turned} at 45 degrees is turned. */
    static boolean turnsDiagonal(float straight, float turned) {
        return turned > 0F && turned < straight;
    }

    /** Whether the model's bounds were measured with the mob turned to {@code yaw}. */
    boolean measuredAt(float yaw) {
        return yaw == measuredYaw;
    }

    /** Keeps where the model drawn at {@code yaw} has its middle and its lowest point ({@code bounds}). */
    void measured(float yaw, ModelBounds bounds) {
        measuredYaw = yaw;
        centreX = (bounds.minX() + bounds.maxX()) / 2;
        centreZ = (bounds.minZ() + bounds.maxZ()) / 2;
        floorY = bounds.minY();
    }

    float centreX() {
        return centreX;
    }

    float centreZ() {
        return centreZ;
    }

    float floorY() {
        return floorY;
    }

    /** The specimen's mob; null for an empty vat or a mob this client cannot make. */
    @Nullable
    Entity mob() {
        return mob;
    }

    /** The panel's current values; null before the first. */
    @Nullable
    VatPanel source() {
        return source;
    }

    VatHologram.Layout layout() {
        return layout;
    }

    float panelWidth() {
        return VatHologram.WIDTH;
    }

    float panelHeight() {
        return layout.height();
    }
}
