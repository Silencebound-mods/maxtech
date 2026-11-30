/**
 * Optional Mekanism compat: the chemical resource kind ({@code maxtech_lib:mekanism_chemical}, ADR-0017), its tags, its
 * transfer bridge over Mekanism's chemical capability and its client look. Only {@code MaxtechLibNeoForge} and
 * {@code MaxtechLibClient} reference these classes, behind {@code ModList.isLoaded("mekanism")}. Mekanism is MIT; Lib
 * compiles against its api jar and never ships any of it.
 */
@NullMarked
package dev.silencebound.maxtech.lib.neoforge.compat.mekanism;

import org.jspecify.annotations.NullMarked;
