#!/usr/bin/env bash
# Soak test, local only (never CI): Storage's dev dedicated server builds a big base (SoakBase in the GameTest
# sources: many networks, thousands of item types, hundreds of queued crafting jobs, logic rules, hologram pages),
# runs it for N minutes, times every tick and samples the heap, then writes a report. Fails when a threshold below is
# broken, the server logs an error, or it does not finish in time. Run it alone on a quiet machine.
#
#   scripts/soak.sh [minutes]          # default 30
#
# Base size (environment): SOAK_NETWORKS (20), SOAK_KINDS item types per network (150), SOAK_JOBS queued jobs per
# network (10), SOAK_RULES logic rules per network (8), SOAK_HOLOGRAMS per network (2), SOAK_WARMUP seconds (60).
# SOAK_PROFILE=stress builds one huge network instead (SoakStress: 30,000 kinds, 60 jobs, 320 ports, 8 Crafters,
# 16 CPUs, 64 furnaces behind interfaces, 32 open terminal menus; SOAK_PORTS pairs, SOAK_CRAFTERS, SOAK_CPUS,
# SOAK_MACHINES, SOAK_VIEWERS, SOAK_DRIVES change them).
# Thresholds (environment), checked over the measured ticks:
#   SOAK_P50_MS    median tick time (default 10)
#   SOAK_P95_MS    95th percentile tick time (default 25)
#   SOAK_MAX_MS    slowest tick (default 500; a GC pause or chunk save may take one long tick)
#   SOAK_OVER_PCT  percent of ticks over 50 ms, the vanilla budget (default 0.5)
#   SOAK_HEAP_PCT  highest heap use as a percent of the JVM's limit (default 80)
# The server must also stop by itself within SOAK_STOP_GRACE seconds after the report (default 180).
# The report goes to build/soak/report-<time>.txt, the server log beside it.
set -euo pipefail
cd "$(dirname "$0")/.."

minutes="${1:-30}"
if ! [[ "$minutes" =~ ^[1-9][0-9]*$ ]]; then
    echo "usage: $0 [minutes]" >&2
    exit 2
fi
warmup="${SOAK_WARMUP:-60}"
p50_max="${SOAK_P50_MS:-10}"
p95_max="${SOAK_P95_MS:-25}"
max_max="${SOAK_MAX_MS:-500}"
over_max="${SOAK_OVER_PCT:-0.5}"
heap_max="${SOAK_HEAP_PCT:-80}"

case "$(uname -s)" in
    MINGW* | MSYS* | CYGWIN*) windows=true ;;
    *) windows=false ;;
esac
if ! $windows; then
    set -m # the Gradle JVM and the server JVM get their own process group, so they stop together
fi

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
out="$PWD/build/soak"
mkdir -p "$out"
report="$out/report-$stamp.txt"
log="$out/server-$stamp.log"
dir="runs/storage-neoforge/server"
mkdir -p "$dir"
rm -rf "$dir/world"
echo "eula=true" > "$dir/eula.txt"
if [ -f "$dir/server.properties" ]; then
    sed -i.bak '/^server-port=/d' "$dir/server.properties"
fi
echo "server-port=0" >> "$dir/server.properties"

args=("-Psoak=$minutes" "-Psoak.report=$report" "-Psoak.warmup=$warmup")
for name in profile networks kinds jobs rules holograms ports crafters cpus machines viewers drives; do
    var="SOAK_$(echo "$name" | tr '[:lower:]' '[:upper:]')"
    if [ -n "${!var:-}" ]; then
        args+=("-Psoak.$name=${!var}")
    fi
done

echo "soak: $minutes min after a ${warmup} s warm-up; log $log"
./gradlew :storage:neoforge:runServer --no-daemon "${args[@]}" > "$log" 2>&1 &
pid=$!
stop_server() {
    if kill -0 "$pid" 2>/dev/null; then
        if $windows; then
            winpid=$(cat "/proc/$pid/winpid" 2>/dev/null || echo "$pid")
            taskkill //F //T //PID "$winpid" > /dev/null 2>&1 || true
        else
            # A server hung on shutdown ignores TERM (its shutdown hook waits for it), so KILL follows.
            kill -TERM -"$pid" 2>/dev/null || true
            for _ in 1 2 3 4 5 6 7 8 9 10; do
                kill -0 "$pid" 2>/dev/null || break
                sleep 1
            done
            kill -KILL -"$pid" 2>/dev/null || true
        fi
    fi
}
trap stop_server EXIT

# Building and forming the base, the warm-up, the run, and 15 minutes for Gradle and the server to start and stop.
limit=$((minutes * 60 + warmup + 900))
waited=0
while kill -0 "$pid" 2>/dev/null && [ ! -f "$report" ]; do
    if [ "$waited" -ge "$limit" ]; then
        echo "soak: no report after $limit s; stopping the server" >&2
        break
    fi
    sleep 5
    waited=$((waited + 5))
done
# After the report the server lets the base's chunks unload and stops by itself; one still running after
# SOAK_STOP_GRACE seconds hangs on shutdown.
grace="${SOAK_STOP_GRACE:-180}"
stopped=true
waited=0
while kill -0 "$pid" 2>/dev/null; do
    if [ "$waited" -ge "$grace" ]; then
        stopped=false
        break
    fi
    sleep 5
    waited=$((waited + 5))
done
stop_server
trap - EXIT

errors=$(grep -E '\[(Server thread|Worker-Main-[0-9]+|main)/ERROR\]|^java\.lang\.[A-Za-z]+(Exception|Error)' "$log" \
    | grep -v -E 'Failed to load properties from file: server.properties|maxtech_storage:test/' || true)
if [ ! -f "$report" ]; then
    tail -n 60 "$log" >&2
    echo "soak: FAILED, no report written" >&2
    exit 1
fi

cat "$report"
value() { grep "^$1=" "$report" | cut -d= -f2; }
failed=()
check() { # <what> <value> <limit>: fails when value > limit
    if awk -v v="$2" -v l="$3" 'BEGIN { exit !(v > l) }'; then
        failed+=("$1 $2 > $3")
    fi
}
if [ "$(value result)" != measured ]; then
    failed+=("$(value result)")
else
    check mspt_p50 "$(value mspt_p50)" "$p50_max"
    check mspt_p95 "$(value mspt_p95)" "$p95_max"
    check mspt_max "$(value mspt_max)" "$max_max"
    ticks="$(value ticks_measured)"
    over="$(value ticks_over_50ms)"
    check over_50ms_pct "$(awk -v o="$over" -v t="$ticks" 'BEGIN { printf "%.3f", (t > 0 ? 100 * o / t : 0) }')" "$over_max"
    check heap_pct "$(awk -v h="$(value heap_max_mb)" -v l="$(value heap_limit_mb)" \
        'BEGIN { printf "%.1f", (l > 0 ? 100 * h / l : 0) }')" "$heap_max"
fi
if ! $stopped; then
    failed+=("the server did not stop within $grace s after the report")
fi
if [ -n "$errors" ]; then
    echo "--- errors in the server log:"
    echo "$errors" | head -n 40
    failed+=("$(echo "$errors" | wc -l | tr -d ' ') error lines in the log")
fi
{
    echo "thresholds=p50<=$p50_max p95<=$p95_max max<=$max_max over50<=$over_max% heap<=$heap_max%"
    echo "verdict=$([ ${#failed[@]} -eq 0 ] && echo pass || echo "fail: ${failed[*]}")"
} >> "$report"
if [ ${#failed[@]} -gt 0 ]; then
    printf 'soak: FAILED: %s\n' "${failed[@]}" >&2
    exit 1
fi
echo "soak: passed ($report)"
