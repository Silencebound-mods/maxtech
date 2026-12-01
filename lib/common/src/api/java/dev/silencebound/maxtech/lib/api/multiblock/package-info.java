/**
 * Multiblocks: blocks that touch form one structure with a core that holds its state. A
 * {@link dev.silencebound.maxtech.lib.api.multiblock.MultiblockType} says which blocks are members
 * ({@link dev.silencebound.maxtech.lib.api.multiblock.MemberRule}), how the core is found
 * ({@link dev.silencebound.maxtech.lib.api.multiblock.CoreMode}), which neighbours join
 * ({@link dev.silencebound.maxtech.lib.api.multiblock.JoinRule}), the shape
 * ({@link dev.silencebound.maxtech.lib.api.multiblock.FreeForm}) and the size limit; its
 * {@link dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic} hears when a structure forms, grows, merges,
 * splits or breaks. {@link dev.silencebound.maxtech.lib.api.multiblock.ConnectedFaces} holds the connected-texture
 * maths. Positions are {@code BlockPos.asLong()} values. Nothing here ticks. Experimental (Lib 0.30.0) until a fixed
 * pattern machine ships; the level integration follows in a later Lib version.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.multiblock;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
