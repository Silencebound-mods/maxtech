#!/usr/bin/env bash
# Modpack smoke, local only (never CI): a dev dedicated server with Lib, Storage and Farms and every supported optional
# mod loaded together (runSuiteServer plus all with<Mod> flags). Once it is up it runs a scripted smoke, SoakBase at a
# small size (two networks with cells, a Crafter running jobs, logic rules and hologram pages, one minute measured),
# then halts. Reports a crash, a server that never starts, Storage's or Lib's error lines and every other mod's error
# lines, and fails on the first three.
#
#   scripts/modpack-smoke.sh [--rei] [--gametests]
#     --rei        REI (with Architectury and Cloth Config) instead of JEI.
#     --gametests  afterwards also Storage's GameTests with the mods a GameTest run can load (REI, EMI and FTB Quests
#                  never join GameTest runs) and report the failed tests; some fail for known reasons, see
#                  storage/neoforge/build.gradle.kts (mods that send payloads to mock players).
# Environment: SMOKE_LIMIT seconds for the server run (default 1500).
# Output: build/modpack-smoke/summary-<time>.txt with the logs beside it.
set -euo pipefail
cd "$(dirname "$0")/.."

viewer="-PwithRei=false"
gametests=false
for arg in "$@"; do
    case "$arg" in
        --rei) viewer="-PwithRei=true" ;;
        --gametests) gametests=true ;;
        *) echo "usage: $0 [--rei] [--gametests]" >&2; exit 2 ;;
    esac
done

# Every supported optional mod; each flag is documented in storage/neoforge/build.gradle.kts.
mods=(-PwithAe2=true -PwithRs=true -PwithMekanism=true -PwithCreate=true -PwithCc=true -PwithKubeJs=true
    -PwithArs=true -PwithThaumaturge=true -PwithCurios=true -PwithPolymorph=true -PwithFtbQuests=true
    -PwithFarmersDelight=true -PwithIndustrialForegoing=true -PwithPneumaticCraft=true -PwithEnderIo=true
    -PwithOritech=true -PwithActuallyAdditions=true -PwithImmersiveEngineering=true -PwithMysticalAgriculture=true
    -PwithModernIndustrialization=true "$viewer")

case "$(uname -s)" in
    MINGW* | MSYS* | CYGWIN*) windows=true ;;
    *) windows=false ;;
esac
if ! $windows; then
    set -m
fi

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
out="$PWD/build/modpack-smoke"
mkdir -p "$out"
log="$out/server-$stamp.log"
report="$out/soak-$stamp.txt"
summary="$out/summary-$stamp.txt"
dir="runs/storage-neoforge/suiteServer"
mkdir -p "$dir"
rm -rf "$dir/world"
echo "eula=true" > "$dir/eula.txt"
if [ -f "$dir/server.properties" ]; then
    sed -i.bak '/^server-port=/d' "$dir/server.properties"
fi
echo "server-port=0" >> "$dir/server.properties"

echo "modpack smoke: starting the suite server with ${#mods[@]} mod flags; log $log"
./gradlew :storage:neoforge:runSuiteServer --no-daemon "${mods[@]}" -Psoak=1 -Psoak.networks=2 -Psoak.kinds=50 \
    -Psoak.jobs=4 -Psoak.rules=4 -Psoak.holograms=1 -Psoak.warmup=20 "-Psoak.report=$report" > "$log" 2>&1 &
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
limit="${SMOKE_LIMIT:-1500}"
waited=0
while kill -0 "$pid" 2>/dev/null && [ ! -f "$report" ] && [ "$waited" -lt "$limit" ]; do
    sleep 5
    waited=$((waited + 5))
done
# After the report the server stops by itself; one still running 180 s later hangs on shutdown.
stopped=true
waited=0
while kill -0 "$pid" 2>/dev/null; do
    if [ "$waited" -ge 180 ]; then
        stopped=false
        break
    fi
    sleep 5
    waited=$((waited + 5))
done
stop_server
trap - EXIT

failures=()
$stopped || failures+=("the server did not stop within 180 s after the smoke")
grep -q 'Done (' "$log" || failures+=("the server never finished starting")
if grep -qE 'Crash report saved|---- Minecraft Crash Report ----|Failed to start the minecraft server|Encountered an unexpected exception' "$log"; then
    failures+=("crash")
fi
[ -f "$report" ] || failures+=("the scripted smoke wrote no report")
if [ -f "$report" ] && ! grep -q '^result=measured' "$report"; then
    failures+=("the scripted smoke: $(grep '^result=' "$report")")
fi
# The GameTest sources' data (test/broken.json and the like) is in every dev run and logs on purpose.
ours=$(grep -E '/ERROR\]' "$log" | grep -iE 'maxtech' | grep -v 'maxtech_storage:test/' || true)
[ -z "$ours" ] || failures+=("$(echo "$ours" | wc -l | tr -d ' ') Storage or Lib error lines")
others=$(grep -E '/ERROR\]' "$log" | grep -viE 'maxtech' | grep -v 'Failed to load properties from file: server.properties' \
    | sed -E 's/^\[[0-9:]+\] //' | sort | uniq -c | sort -rn || true)

{
    echo "modpack smoke $stamp ($(git rev-parse --short HEAD)), flags: ${mods[*]}"
    # FML lists the loaded mods as "<name> <version> (<modid>)" lines.
    echo "mods loaded: $(grep -E '^[[:space:]]+[^[:space:]].*\([a-z0-9_]+\)$' "$log" | sed -E 's/.*\(([a-z0-9_]+)\)$/\1/' \
        | sort -u | tr '\n' ' ')"
    grep -m1 -E 'Done \(' "$log" | sed -E 's/^.*Done/Done/' || true
    echo "--- scripted smoke report"
    cat "$report" 2>/dev/null || echo "(none)"
    echo "--- Storage and Lib error lines"
    echo "${ours:-none}"
    echo "--- other mods' error lines (count, line)"
    echo "${others:-none}"
} > "$summary"

if $gametests; then
    # REI, EMI and FTB Quests are left out of GameTest runs by the build; the rest load.
    glog="$out/gametests-$stamp.log"
    echo "modpack smoke: Storage's GameTests with the mods; log $glog"
    ./gradlew :storage:neoforge:runGameTestServer --no-daemon "${mods[@]}" > "$glog" 2>&1 || true
    {
        echo "--- GameTests with the mods"
        grep -E 'required tests (passed|failed)|tests? passed|Failed to start' "$glog" | tail -n 3 || true
        grep -oE 'maxtech_storage:[a-z0-9_]+ failed at .*' "$glog" | sed -E 's/ failed at [-0-9, ]+!/:/' | head -n 80 \
            || true
    } >> "$summary"
fi

cat "$summary"
if [ ${#failures[@]} -gt 0 ]; then
    printf 'modpack smoke: FAILED: %s\n' "${failures[@]}" >&2
    exit 1
fi
echo "modpack smoke: passed ($summary)"
