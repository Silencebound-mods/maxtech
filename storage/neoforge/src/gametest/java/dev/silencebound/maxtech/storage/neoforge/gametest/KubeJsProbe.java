package dev.silencebound.maxtech.storage.neoforge.gametest;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What the KubeJS scripts of the {@code kubejs_*} GameTests ({@code src/gametest/kubejs}) heard: their listeners load
 * this class with {@code Java.loadClass} and call {@link #heard}. Public for Rhino. Server thread.
 */
public final class KubeJsProbe {
    private static final List<String> HEARD = new CopyOnWriteArrayList<>();

    private KubeJsProbe() {
    }

    /** Called by the scripts with one line per event. */
    public static void heard(String line) {
        HEARD.add(line);
    }

    /** Every line heard so far, oldest first. */
    static List<String> lines() {
        return List.copyOf(HEARD);
    }
}
