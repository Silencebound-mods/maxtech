/**
 * Compatibility layer for Minecraft 1.21.1: 26.1's two-pass block entity rendering (extract, then submit) drawn in
 * 1.21.1's one render call, with Minecraft 26.1's names and shapes, so code written against 26.1 runs on 1.21.1
 * unchanged; a later move to 26.1 swaps these for the real types. Internal, not api.
 */
package dev.silencebound.maxtech.storage.shim.render;
