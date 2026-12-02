package dev.silencebound.maxtech.storage.crafting.recipe;

import dev.silencebound.maxtech.storage.network.NetworkDevice;

/**
 * A network device that makes one output without inputs: the generator provider, and a condition switch in request
 * mode. Its network registers {@link #generatorSource()} in its {@link NetworkRecipes} when the device joins and drops
 * it when it leaves; a device whose output changes calls {@code deviceLink().generatorChanged()}. Server thread only.
 */
public interface GeneratorHost extends NetworkDevice {
    /** The source the network orders from; the same object for the device's whole life. */
    GeneratorSource generatorSource();
}
