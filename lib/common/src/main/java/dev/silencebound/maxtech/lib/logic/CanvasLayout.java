package dev.silencebound.maxtech.lib.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What a rule's canvas holds for the people reading it besides nodes, wires and groups (canvas batch 3): sticky notes
 * and the reroute points that bend wires. Pure layout: the compiler never sees it and it changes nothing a rule does.
 * Saved inside the graph as {@code "notes"} and {@code "reroutes"}, each left out when empty, so a rule without them
 * saves byte for byte as before. The codec refuses more than {@link #MAX_NOTES} notes, a note text over
 * {@link #MAX_TEXT} characters or with control or format codes, and more than {@link #MAX_POINTS} points on a wire;
 * positions are clamped to {@link #MAX_COORD}. Immutable.
 *
 * @param notes
 *            the sticky notes
 * @param reroutes
 *            the bent wires, each at most once
 */
public record CanvasLayout(List<Note> notes, List<Reroute> reroutes) {
    /** Nothing on the canvas besides the rule. */
    public static final CanvasLayout EMPTY = new CanvasLayout(List.of(), List.of());
    /** Most notes one canvas holds. */
    public static final int MAX_NOTES = 32;
    /** Most characters of one note. */
    public static final int MAX_TEXT = 256;
    /** Most reroute points on one wire. */
    public static final int MAX_POINTS = 4;
    /**
     * Farthest a note or point lies from the origin on either axis; positions past it are clamped, so a crafted save
     * cannot put one where the canvas maths overflows.
     */
    public static final int MAX_COORD = 1_000_000;
    /** The graph's two optional fields. */
    public static final MapCodec<CanvasLayout> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(Note.CODEC.listOf(0, MAX_NOTES).optionalFieldOf("notes", List.of()).forGetter(CanvasLayout::notes),
                    Reroute.CODEC.listOf(0, LogicGraph.HARD_MAX_WIRES).optionalFieldOf("reroutes", List.of())
                            .forGetter(CanvasLayout::reroutes))
            .apply(instance, CanvasLayout::new));

    public CanvasLayout {
        notes = List.copyOf(notes);
        reroutes = List.copyOf(reroutes);
    }

    /** Whether there are neither notes nor reroutes. */
    public boolean isEmpty() {
        return notes.isEmpty() && reroutes.isEmpty();
    }

    /** A copy with {@code value} as its notes. */
    public CanvasLayout withNotes(List<Note> value) {
        return new CanvasLayout(value, reroutes);
    }

    /** A copy with {@code value} as its reroutes. */
    public CanvasLayout withReroutes(List<Reroute> value) {
        return new CanvasLayout(notes, value);
    }

    /**
     * This layout without reroutes of wires that are not among {@code wires}, without a second reroute of one wire and
     * without notes whose id an earlier note has; itself when nothing needs to change.
     */
    public CanvasLayout pruned(List<Wire> wires) {
        if (isEmpty()) {
            return this;
        }
        Set<Wire> present = new HashSet<>(wires);
        Set<Wire> seen = new HashSet<>();
        List<Reroute> keptReroutes = new ArrayList<>(reroutes.size());
        for (Reroute reroute : reroutes) {
            if (present.contains(reroute.wire()) && seen.add(reroute.wire())) {
                keptReroutes.add(reroute);
            }
        }
        Set<Integer> ids = new HashSet<>();
        List<Note> keptNotes = new ArrayList<>(notes.size());
        for (Note note : notes) {
            if (ids.add(note.id())) {
                keptNotes.add(note);
            }
        }
        CanvasLayout result = new CanvasLayout(keptNotes, keptReroutes);
        return result.equals(this) ? this : result;
    }

    /** The reroute points of {@code wire}, as {@code x, y} pairs; empty when it runs straight. */
    public List<Integer> points(Wire wire) {
        for (Reroute reroute : reroutes) {
            if (reroute.wire().equals(wire)) {
                return reroute.points();
            }
        }
        return List.of();
    }

    /** {@code value} clamped to {@link #MAX_COORD} either way. */
    public static int coord(int value) {
        return Math.clamp(value, -MAX_COORD, MAX_COORD);
    }

    /**
     * Whether {@code text} may be a note's text: at most {@link #MAX_TEXT} characters, without control characters or
     * the section sign of formatting codes.
     */
    public static boolean cleanText(String text) {
        if (text.length() > MAX_TEXT) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < ' ' || c == '\u007f' || c == '§') {
                return false;
            }
        }
        return true;
    }

    /**
     * A sticky note on the canvas.
     *
     * @param id
     *            unique among the canvas's notes
     * @param x
     *            the left edge in canvas units
     * @param y
     *            the top edge in canvas units
     * @param text
     *            what it says: one paragraph the editor wraps, up to {@link #MAX_TEXT} characters
     */
    public record Note(int id, int x, int y, String text) {
        public Note {
            x = coord(x);
            y = coord(y);
        }

        public static final Codec<Note> CODEC = RecordCodecBuilder
                .create(instance -> instance.group(Codec.INT.fieldOf("id").forGetter(Note::id),
                        Codec.INT.optionalFieldOf("x", 0).forGetter(Note::x),
                        Codec.INT.optionalFieldOf("y", 0).forGetter(Note::y),
                        Codec.STRING
                                .validate(text -> cleanText(text)
                                        ? DataResult.success(text)
                                        : DataResult.error(() -> "Note text too long or not plain"))
                                .optionalFieldOf("text", "").forGetter(Note::text))
                        .apply(instance, Note::new));

        public Note withText(String value) {
            return new Note(id, x, y, value);
        }

        public Note at(int newX, int newY) {
            return new Note(id, newX, newY, text);
        }
    }

    /**
     * The points one wire bends through between its output and its input.
     *
     * @param wire
     *            the wire
     * @param points
     *            canvas positions as {@code x, y} pairs, in order from the output; 1 to {@link #MAX_POINTS} pairs
     */
    public record Reroute(Wire wire, List<Integer> points) {
        public static final Codec<Reroute> CODEC = RecordCodecBuilder
                .create(instance -> instance.group(Wire.MAP_CODEC.forGetter(Reroute::wire),
                        Codec.INT.listOf(2, MAX_POINTS * 2)
                                .validate(points -> points.size() % 2 == 0
                                        ? DataResult.success(points)
                                        : DataResult.error(() -> "Reroute points come in pairs"))
                                .fieldOf("points").forGetter(Reroute::points))
                        .apply(instance, Reroute::new));

        public Reroute {
            List<Integer> clamped = new ArrayList<>(points.size());
            for (int point : points) {
                clamped.add(coord(point));
            }
            points = List.copyOf(clamped);
        }

        /** How many points the wire bends through. */
        public int size() {
            return points.size() / 2;
        }
    }
}
