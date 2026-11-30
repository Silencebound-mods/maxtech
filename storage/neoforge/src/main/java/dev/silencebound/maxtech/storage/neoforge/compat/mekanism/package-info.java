/**
 * Optional Mekanism compat (MIT): chemical cells, which hold Mekanism's chemicals as Lib's
 * {@code maxtech_lib:mekanism_chemical} kind, never radioactive ones. Only {@code ChemicalRadiation} names Mekanism's
 * classes, and only keys of the chemical kind reach it; the cell type finds the kind by id, and the type and its
 * controller chip are registered with or without Mekanism, so a world keeps its chemical cells (their contents kept as
 * unknown entries) while Mekanism is removed; the recipes load only with Mekanism.
 */
@NullMarked
package dev.silencebound.maxtech.storage.neoforge.compat.mekanism;

import org.jspecify.annotations.NullMarked;
