/**
 * Optional Thaumaturge compat: essentia cells, which hold Thaumaturge's essentia as Lib's
 * {@code maxtech_lib:thaumaturge_essentia} type. Storage only (cells, ports, buses, terminals); no infusion matrix
 * source yet. Names none of Thaumaturge's classes: the cell type finds the type by id, and the type and its controller
 * chip are registered with or without Thaumaturge, so a world keeps its essentia cells (their contents kept as unknown
 * entries) while Thaumaturge is removed; the recipes load only with Thaumaturge.
 */
@NullMarked
package dev.silencebound.maxtech.storage.neoforge.compat.thaumaturge;

import org.jspecify.annotations.NullMarked;
