/**
 * Record once (recipe book design, PR split row 10; batch D decisions): a player starts a recording on an interface,
 * runs one craft by hand in the machine it faces, and the interface notes what went in and came out until the machine
 * is still again. The result is kept for the player as a draft that opens in the Recipe Book of an encoding terminal;
 * nothing goes into the book until the player saves it. Recording only reads the machine's handlers; it moves nothing.
 */
@NullMarked
package dev.silencebound.maxtech.storage.crafting.record;

import org.jspecify.annotations.NullMarked;
