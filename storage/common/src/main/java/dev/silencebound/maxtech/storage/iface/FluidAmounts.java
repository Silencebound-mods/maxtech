package dev.silencebound.maxtech.storage.iface;

import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import net.minecraft.network.chat.Component;

/** How the interface's screen writes a fluid amount: buckets from one bucket up ("16 B", "1.5 B"), else mB. */
public final class FluidAmounts {
    private static final int BUCKET = 1000;

    private FluidAmounts() {
    }

    /** The number part of {@code millibuckets} in its unit: whole or one-decimal buckets from 1000 mB, else mB. */
    public static String number(long millibuckets) {
        if (millibuckets < BUCKET) {
            return Long.toString(Math.max(0, millibuckets));
        }
        long tenths = millibuckets % BUCKET / 100;
        long whole = millibuckets / BUCKET;
        return whole >= 100 || tenths == 0 ? InfoFormat.compact(whole) : whole + "." + tenths;
    }

    /** The whole amount as text: "16 B", "1.5 B", "500 mB". */
    public static Component text(long millibuckets) {
        return Component.translatable(
                millibuckets < BUCKET ? InterfaceContent.MILLIBUCKETS_KEY : InterfaceContent.BUCKETS_KEY,
                number(millibuckets));
    }
}
