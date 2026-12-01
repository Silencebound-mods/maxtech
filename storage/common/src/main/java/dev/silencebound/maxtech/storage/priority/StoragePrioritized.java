package dev.silencebound.maxtech.storage.priority;

/**
 * A storage device with an insert and an extract priority ({@link StoragePriority}): drives, bulk drives, storage
 * blocks, subnet controllers and ports in storage mode. The single {@link #priority()} of {@link Prioritized} is the
 * insert priority, and {@link #setPriority} sets both and keeps the link (logic nodes, older items). Server side.
 */
public interface StoragePrioritized extends Prioritized {
    /** The device's priorities; read only, change them through {@link #setPriorities}. */
    StoragePriority priorities();

    /**
     * Sets both priorities and the link as {@link StoragePriority#set} does; the device re-indexes its providers when
     * anything changed.
     */
    void setPriorities(int insert, int extract, boolean linked);

    @Override
    default int priority() {
        return priorities().insert();
    }

    @Override
    default void setPriority(int priority) {
        setPriorities(priority, priority, priorities().linked());
    }
}
