/**
 * The logic node editor's client parts, for the mod whose screens host it (Storage's logic controller): the canvas with
 * its palette and why line ({@link NodeCanvas}), the read-only diagram ({@link NodeDiagram}), how nodes look
 * ({@link NodeArt}, from the logic api through {@link NodeLook}), the top bar and screen layout ({@link EditorTopBar},
 * {@link EditorLayout}), the player's palette choice ({@link LogicEditorPrefs}) and the host's data
 * ({@link EditorHost}). Lib registers no screen or menu of its own for them. Internal; never load these classes on a
 * dedicated server.
 */
@NullMarked
package dev.silencebound.maxtech.lib.client.logic;

import org.jspecify.annotations.NullMarked;
