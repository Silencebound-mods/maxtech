/**
 * The logic rule engine (M7L area A), internal to Lib: graphs of typed nodes and wires, their codec, the compiler that
 * checks and orders them, and the incremental evaluator. Pure logic without level access; Storage's Logic Controller,
 * labels, sensors and actions implement {@link dev.silencebound.maxtech.lib.logic.LogicContext} on top of it. Addons
 * use {@code lib.api.logic}, never this package. Moved here from Storage. Storage's network reads, events and actions
 * run as behaviours registered through the api ({@link dev.silencebound.maxtech.lib.logic.Op#BEHAVIOUR}); what only the
 * host's behaviours read beyond the api goes through {@link dev.silencebound.maxtech.lib.logic.HostedNode} and
 * {@link dev.silencebound.maxtech.lib.logic.ActingNode}.
 */
@NullMarked
package dev.silencebound.maxtech.lib.logic;

import org.jspecify.annotations.NullMarked;
