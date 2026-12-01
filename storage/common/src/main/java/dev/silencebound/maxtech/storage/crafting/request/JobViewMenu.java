package dev.silencebound.maxtech.storage.crafting.request;

/**
 * A menu other than a terminal's that shows one crafting job through a {@link CraftingSession} (a crafting CPU's
 * progress view): the job payloads for its container id go to its client data. Its server side never takes
 * {@link RequestPayloads.Request}s; the menu picks the job and handles its own buttons.
 */
public interface JobViewMenu {
    /** The client's copy of the watched job; empty on the server. */
    CraftingClientData craftingData();
}
