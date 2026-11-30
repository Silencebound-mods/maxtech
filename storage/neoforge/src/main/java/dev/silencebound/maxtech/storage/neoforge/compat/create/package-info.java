/**
 * Optional Create compat (Create Mod License; compiled against only, never bundled): the stock link, a storage device a
 * Create packager reads as one inventory, so Stock Keepers and Stock Tickers see the network's items and orders leave
 * it as packages. The block and its view use no Create types and are registered with or without Create
 * ({@link dev.silencebound.maxtech.storage.neoforge.compat.create.StockLinkContent}); only
 * {@link dev.silencebound.maxtech.storage.neoforge.compat.create.CreateCompat} names Create's classes, and
 * {@code MaxtechStorageNeoForge} installs it only behind {@code ModList.isLoaded("create")}.
 */
@NullMarked
package dev.silencebound.maxtech.storage.neoforge.compat.create;

import org.jspecify.annotations.NullMarked;
