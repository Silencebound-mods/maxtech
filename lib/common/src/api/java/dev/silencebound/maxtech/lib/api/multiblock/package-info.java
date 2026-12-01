/**
 * Multiblocks: blocks that touch form one structure with a core that holds its state. A
 * {@link dev.silencebound.maxtech.lib.api.multiblock.MultiblockType} says which blocks are members
 * ({@link dev.silencebound.maxtech.lib.api.multiblock.MemberRule}), how the core is found
 * ({@link dev.silencebound.maxtech.lib.api.multiblock.CoreMode}), which neighbours join
 * ({@link dev.silencebound.maxtech.lib.api.multiblock.JoinRule}), the shape
 * ({@link dev.silencebound.maxtech.lib.api.multiblock.FreeForm}) and the size limit; its
 * {@link dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic} hears when a structure forms, grows, merges,
 * splits or breaks. {@link dev.silencebound.maxtech.lib.api.multiblock.ConnectedFaces} holds the connected-texture
 * maths, {@link dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections} the members' connections for Lib's
 * connected-texture model, and {@link dev.silencebound.maxtech.lib.api.multiblock.MultiblockPreviews} the in-world
 * preview with its {@link dev.silencebound.maxtech.lib.api.multiblock.Need} lines. Positions are
 * {@code BlockPos.asLong()} values. {@link dev.silencebound.maxtech.lib.api.multiblock.Multiblocks} keeps them in
 * levels through the member blocks' hooks, and a core's block entity saves its multiblock through a
 * {@link dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore}. Nothing here ticks. Experimental (Lib 0.30.0,
 * level integration 0.31.0, client 0.33.0) until a fixed pattern machine ships.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.multiblock;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
