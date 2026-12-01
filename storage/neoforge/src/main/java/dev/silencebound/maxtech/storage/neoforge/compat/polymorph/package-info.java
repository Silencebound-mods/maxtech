/**
 * Polymorph compat (optional, LGPL-3.0; compiled against only, never bundled): when a crafting grid of the crafting
 * terminal or the crafting tablet matches several recipes, Polymorph's selector picks one and the server uses it.
 * {@link dev.silencebound.maxtech.storage.neoforge.compat.polymorph.PolymorphCompat} holds no Polymorph classes and
 * installs the rest only behind {@code ModList.isLoaded("polymorph")}.
 */
@NullMarked
package dev.silencebound.maxtech.storage.neoforge.compat.polymorph;

import org.jspecify.annotations.NullMarked;
