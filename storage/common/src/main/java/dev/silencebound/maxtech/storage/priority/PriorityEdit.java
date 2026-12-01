package dev.silencebound.maxtech.storage.priority;

/**
 * What the priority page is editing for a storage device: the insert and extract priority and the link. While linked,
 * editing either priority edits both, and linking sets the extract priority to the insert one, as the server does
 * ({@link StoragePriority#set}). Client side, one per open page.
 */
public final class PriorityEdit {
    private int insert;
    private int extract;
    private boolean linked;

    public PriorityEdit(int insert, int extract, boolean linked) {
        this.insert = insert;
        this.extract = linked ? insert : extract;
        this.linked = linked;
    }

    public int insert() {
        return insert;
    }

    public int extract() {
        return extract;
    }

    public boolean linked() {
        return linked;
    }

    /** Sets the insert priority; linked, the extract priority too. */
    public void insert(int value) {
        insert = value;
        if (linked) {
            extract = value;
        }
    }

    /** Sets the extract priority; linked, the insert priority too. */
    public void extract(int value) {
        extract = value;
        if (linked) {
            insert = value;
        }
    }

    /** Links or splits the two; linking sets the extract priority to the insert one. */
    public void linked(boolean value) {
        linked = value;
        if (value) {
            extract = insert;
        }
    }
}
