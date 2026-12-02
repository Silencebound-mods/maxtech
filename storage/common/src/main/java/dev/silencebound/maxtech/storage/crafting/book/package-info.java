/**
 * The Recipe Book's terminal tab (recipe book design, PR split row 7; batch C decisions): one list of the book's
 * recipes and the detected ones ({@code BookList}), filtered, sorted and paged on the server, with toggles and
 * priorities, and the state of the library behind it. The tab asks for pages and sends edits; the server answers on
 * request and after a change, never per tick.
 */
@NullMarked
package dev.silencebound.maxtech.storage.crafting.book;

import org.jspecify.annotations.NullMarked;
