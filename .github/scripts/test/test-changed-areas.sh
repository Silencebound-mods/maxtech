#!/usr/bin/env bash
# Checks changed-areas.sh on a throwaway repository: bash .github/scripts/test/test-changed-areas.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
script="$here/../changed-areas.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
fail() {
    echo "FAIL: $1" >&2
    exit 1
}

cd "$tmp"
git init -q
git config user.email t@example.com
git config user.name t
echo base >README.md
git add -A
git commit -q -m base

# flags <file>...: commits the files, then prints the flags of that commit.
flags() {
    local file
    for file in "$@"; do
        mkdir -p "$(dirname "$file")"
        echo "$RANDOM" >"$file"
    done
    git add -A
    git commit -q -m change
    GITHUB_EVENT_NAME=pull_request bash "$script" HEAD^1 HEAD
}
expect() { # <case> <flags> <key=value>...
    local name="$1" out="$2"
    shift 2
    for pair in "$@"; do
        grep -qx -- "$pair" <<<"$out" || fail "$name: expected $pair in: $(tr '\n' ' ' <<<"$out")"
    done
}

out=$(flags docs/y.md)
expect "docs only" "$out" docs_only=true all=false lib=false storage=false farms=false
out=$(flags storage/common/src/main/Foo.java)
expect "storage" "$out" docs_only=false storage=true lib=false
out=$(flags gradlew)
expect "unknown path" "$out" all=true docs_only=false lib=true
out=$(flags .github/workflows/x.yml)
expect "workflow" "$out" all=true docs_only=false
out=$(flags storage/neoforge/src/main/java/dev/silencebound/maxtech/storage/neoforge/compat/ae2/A.java)
expect "ae2 compat" "$out" ae2=true rs=false storage=true
out=$(flags storage/neoforge/src/gametest/java/dev/silencebound/maxtech/storage/neoforge/gametest/RsGameTests.java)
expect "rs tests" "$out" ae2=false rs=true storage=true
out=$(flags storage/neoforge/src/gametest/java/dev/silencebound/maxtech/storage/neoforge/gametest/BridgeStacks.java)
expect "bridge fixtures" "$out" ae2=true rs=true
out=$(flags storage/common/src/main/java/dev/silencebound/maxtech/storage/bridge/B.java)
expect "shared bridge" "$out" ae2=true rs=true
out=$(flags lib/common/src/main/java/Foo.java)
expect "lib alone runs no bridge tests" "$out" ae2=false rs=false all=true
out=$(flags lib/port/x)
expect "lib/port is lib" "$out" lib=true docs_only=false
# A file moved from lib/ into docs/ must still count as a lib change (git diff detects renames by default).
mkdir -p lib/common/src/main/java
seq 1 50 >lib/common/src/main/java/Moved.java
git add -A
git commit -q -m add
mkdir -p docs/moved
git mv lib/common/src/main/java/Moved.java docs/moved/Moved.java
git commit -q -m move
out=$(GITHUB_EVENT_NAME=pull_request bash "$script" HEAD^1 HEAD)
expect "rename from lib into docs" "$out" lib=true docs_only=false
# A merge-queue entry diffs against merge_group.base_sha, which can be several commits back (entries queued ahead).
flags storage/common/src/main/Queued.java >/dev/null
flags docs/queued.md >/dev/null
out=$(GITHUB_EVENT_NAME=merge_group bash "$script" HEAD~2 HEAD)
expect "merge queue base two commits back" "$out" storage=true docs_only=false
echo "changed-areas tests passed"
