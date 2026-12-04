package net.minecraft;

/**
 * Minecraft 26.1's name for 1.21.1's {@code ResourceLocationException}. The guide website generator (GuideME
 * 26.1.17-beta) catches it, so the JVM needs the class to load the generator; on the generator's classpath only, never
 * in the mod or a game run.
 */
public class IdentifierException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public IdentifierException(String message) {
        super(message);
    }
}
