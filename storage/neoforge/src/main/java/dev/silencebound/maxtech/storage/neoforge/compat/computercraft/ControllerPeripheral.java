package dev.silencebound.maxtech.storage.neoforge.compat.computercraft;

import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;

/**
 * The peripheral a ComputerCraft computer sees on a Storage controller block ({@code maxtech_storage:controller}): list
 * and count what the network holds, list what it can craft, request a craft and read job states. Every method runs on
 * the server thread ({@code mainThread}) and does its work in {@link CcStorage}, which checks the controller owner's
 * access first and reports a refusal as a Lua error. Optional arguments are trailing; {@code kind} is "item", "fluid"
 * or another stored kind's id ({@code maxtech_lib:mekanism_chemical}). Counts of fluids and chemicals are in mB. A
 * craft request answers once the plan is queued, which takes a few ticks.
 */
public final class ControllerPeripheral implements IPeripheral {
    /** The peripheral type, for {@code peripheral.find}. */
    public static final String TYPE = "maxtech_storage:controller";
    private static final String EVENT = "maxtech_storage_craft";
    private static final AtomicLong TICKETS = new AtomicLong();

    private final ControllerBlockEntity host;

    public ControllerPeripheral(ControllerBlockEntity host) {
        this.host = host;
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public Object getTarget() {
        return host;
    }

    @Override
    @SuppressWarnings("NonOverridingEquals") // IPeripheral's own method, which CC calls to see if a peripheral changed
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof ControllerPeripheral peripheral && peripheral.host == host;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof IPeripheral peripheral && equals(peripheral);
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(host);
    }

    /** {@code {name, powered, generation, distinct, cpus, freeCpus}}. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getInfo() throws LuaException {
        try {
            return CcStorage.info(host);
        } catch (CcStorage.CcError e) {
            throw new LuaException(e.getMessage());
        }
    }

    /**
     * {@code list([offset [, limit [, kind]]])}: {@code {generation, offset, more, items = {{name, displayName, kind,
     * data, count}, ...}}}.
     */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> list(Optional<Integer> offset, Optional<Integer> limit, Optional<String> kind)
            throws LuaException {
        try {
            return CcStorage.list(host, offset.orElse(0), limit.orElse(0), kind.orElse(null));
        } catch (CcStorage.CcError e) {
            throw new LuaException(e.getMessage());
        }
    }

    /** {@code listCraftable([offset [, limit [, kind]]])}: as {@code list}, without {@code count}. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> listCraftable(Optional<Integer> offset, Optional<Integer> limit,
            Optional<String> kind) throws LuaException {
        try {
            return CcStorage.listCraftable(host, offset.orElse(0), limit.orElse(0), kind.orElse(null));
        } catch (CcStorage.CcError e) {
            throw new LuaException(e.getMessage());
        }
    }

    /** {@code getCount(name [, kind])}: how many of the item or fluid are stored, all variants together. */
    @LuaFunction(mainThread = true)
    public final long getCount(String name, Optional<String> kind) throws LuaException {
        try {
            return CcStorage.count(host, name, kind.orElse(null));
        } catch (CcStorage.CcError e) {
            throw new LuaException(e.getMessage());
        }
    }

    /** {@code getCountByTag(tag [, kind])}: how many items or fluids in the tag are stored. */
    @LuaFunction(mainThread = true)
    public final long getCountByTag(String tag, Optional<String> kind) throws LuaException {
        try {
            return CcStorage.countByTag(host, tag, kind.orElse(null));
        } catch (CcStorage.CcError e) {
            throw new LuaException(e.getMessage());
        }
    }

    /** {@code isCraftable(name [, kind])}. */
    @LuaFunction(mainThread = true)
    public final boolean isCraftable(String name, Optional<String> kind) throws LuaException {
        try {
            return CcStorage.isCraftable(host, name, kind.orElse(null));
        } catch (CcStorage.CcError e) {
            throw new LuaException(e.getMessage());
        }
    }

    /**
     * {@code requestCraft(name, amount [, kind])}: waits until the plan is queued, then returns {@code {job, amount,
     * requested}}; or {@code nil, message} when the craft is refused or cannot be planned.
     */
    @LuaFunction(mainThread = true)
    public final MethodResult requestCraft(IComputerAccess computer, String name, long amount, Optional<String> kind)
            throws LuaException {
        double ticket = TICKETS.incrementAndGet();
        String refused;
        try {
            refused = CcStorage.requestCraft(host, name, kind.orElse(null), amount, (job, error) -> {
                try {
                    computer.queueEvent(EVENT, ticket, job, error);
                } catch (RuntimeException e) {
                    // The computer shut down or the peripheral was detached meanwhile: nobody is waiting.
                }
            });
        } catch (CcStorage.CcError e) {
            throw new LuaException(e.getMessage());
        }
        if (refused != null) {
            return MethodResult.of(null, refused);
        }
        return wait(ticket);
    }

    private static MethodResult wait(double ticket) {
        return MethodResult.pullEvent(EVENT, args -> {
            if (args.length >= 4 && args[1] instanceof Number number && number.doubleValue() == ticket) {
                return MethodResult.of(args[2], args[3]);
            }
            return wait(ticket);
        });
    }

    /** {@code getJob(id)}: {@code {job, state, finished, ...}} of a job {@code requestCraft} returned, else nil. */
    @LuaFunction(mainThread = true)
    public final @Nullable Map<String, Object> getJob(IArguments arguments) throws LuaException {
        try {
            return CcStorage.job(host, arguments.getString(0));
        } catch (CcStorage.CcError e) {
            throw new LuaException(e.getMessage());
        }
    }

    /** {@code getJobs()}: the network's unfinished crafting jobs, newest first. */
    @LuaFunction(mainThread = true)
    public final Object getJobs() throws LuaException {
        try {
            return CcStorage.jobs(host);
        } catch (CcStorage.CcError e) {
            throw new LuaException(e.getMessage());
        }
    }
}
