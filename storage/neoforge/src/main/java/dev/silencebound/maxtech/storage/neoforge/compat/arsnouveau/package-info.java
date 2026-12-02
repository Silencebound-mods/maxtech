/**
 * Optional Ars Nouveau compat: Source cells, which hold Ars' Source as Lib's {@code maxtech_lib:ars_source} type. Names
 * none of Ars' classes: the cell type finds the type by id, and the type and its controller chip are registered with or
 * without Ars, so a world keeps its Source cells (their contents kept as unknown entries) while Ars is removed; the
 * recipes load only with Ars.
 */
@NullMarked
package dev.silencebound.maxtech.storage.neoforge.compat.arsnouveau;

import org.jspecify.annotations.NullMarked;
