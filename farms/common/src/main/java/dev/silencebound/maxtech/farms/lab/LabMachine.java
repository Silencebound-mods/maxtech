package dev.silencebound.maxtech.farms.lab;

/**
 * A block beside a lab's tubes that runs on the hub's MU (and medium) without being one of its specimens: the
 * experiment bench and the Gene Bridge. The lab tells it when it joins or leaves and when the hub, its tank or the
 * config changes, so a run that waits for them needs no timer. Server thread only.
 */
public interface LabMachine {
    /** {@code network} found the block beside its tubes ({@code joined}) or no longer does. Called by the lab only. */
    void setLab(LabNetwork network, boolean joined);

    /** The lab's hub, its tank or the config changed: a run that waits for them looks again. Called by the lab. */
    void labChanged();

    /** Whether the block was removed; a removed one is not taken. */
    boolean isRemoved();
}
