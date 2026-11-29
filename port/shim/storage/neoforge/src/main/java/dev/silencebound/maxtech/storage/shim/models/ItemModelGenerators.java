package dev.silencebound.maxtech.storage.shim.models;

/** The part of 26.1's {@code ItemModelGenerators} that Storage's model files use: its two outputs. */
public final class ItemModelGenerators {
    public final ModelOutput modelOutput;
    public final ItemModelUtils.Output itemModelOutput;

    public ItemModelGenerators(ModelOutput modelOutput, ItemModelUtils.Output itemModelOutput) {
        this.modelOutput = modelOutput;
        this.itemModelOutput = itemModelOutput;
    }
}
