package dev.silencebound.maxtech.farms.vat;

/**
 * The cut of a quad at a scan line (the gel vat's mob built row by row, FM3 item 12). A vertex is {@link #STRIDE}
 * floats: position (x, y, z), uv, normal and colour (r, g, b, a); the line is a height in the quad's own space and a
 * quad keeps what lies at or below it. Pure arithmetic over caller-owned arrays, so a renderer can reuse them and
 * allocate nothing. Not thread-safe; client render thread only.
 */
public final class QuadCut {
    public static final int X = 0;
    public static final int Y = 1;
    public static final int Z = 2;
    public static final int U = 3;
    public static final int V = 4;
    public static final int NX = 5;
    public static final int NY = 6;
    public static final int NZ = 7;
    public static final int R = 8;
    public static final int G = 9;
    public static final int B = 10;
    public static final int A = 11;
    public static final int STRIDE = 12;
    /** The most vertices a cut quad has: four corners plus one for the line. */
    public static final int MAX_VERTICES = 5;

    private QuadCut() {
    }

    /**
     * The line {@code limit} lowered to a whole number of {@code step}s above {@code origin} (a model pixel above the
     * mob's feet), so the scan moves row by row. Never below {@code origin}.
     */
    public static float snap(float limit, float origin, float step) {
        if (limit <= origin) {
            return origin;
        }
        return origin + (float) Math.floor((limit - origin) / step + 1.0E-4F) * step;
    }

    /**
     * Cuts the four vertices in {@code in} (STRIDE floats each) at {@code limit} into {@code out} and {@code source}:
     * the polygon at or below the line, in the quad's winding, and for each of its vertices the index (0 to 3) of the
     * input vertex it came from or, for a vertex on the line, of the lower end of its edge.
     *
     * @return the polygon's vertex count: 0 when the whole quad is above the line, 4 with the quad unchanged when it is
     *         wholly below, otherwise 3 to 5
     */
    public static int cut(float[] in, float limit, float[] out, int[] source) {
        int n = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            float yi = in[i * STRIDE + Y];
            float yj = in[j * STRIDE + Y];
            boolean insideI = yi <= limit;
            boolean insideJ = yj <= limit;
            if (insideI) {
                System.arraycopy(in, i * STRIDE, out, n * STRIDE, STRIDE);
                source[n++] = i;
            }
            if (insideI != insideJ) {
                float t = (limit - yi) / (yj - yi);
                int o = n * STRIDE;
                for (int k = 0; k < STRIDE; k++) {
                    float a = in[i * STRIDE + k];
                    out[o + k] = a + (in[j * STRIDE + k] - a) * t;
                }
                out[o + Y] = limit;
                source[n++] = insideI ? i : j;
            }
        }
        return n;
    }
}
