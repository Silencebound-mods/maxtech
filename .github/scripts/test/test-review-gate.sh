#!/usr/bin/env bash
# Checks the reviewer-login rule of review-gate.sh with a fake gh: bash .github/scripts/test/test-review-gate.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
script="$here/../review-gate.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
fail() {
    echo "FAIL: $1" >&2
    exit 1
}

mkdir "$tmp/bin"
cat >"$tmp/bin/gh" <<'FAKE'
#!/usr/bin/env bash
args="$*"
case "$args" in
    *"-X POST"*) echo "$args" >>"$FAKE_POSTS" ;;
    *"/reviews"*) cat "$FAKE_REVIEWS" ;;
    *"--jq .head.sha"*) echo headsha ;;
    *"--jq"*"labels"*) echo risky ;;
esac
FAKE
chmod +x "$tmp/bin/gh"
export PATH="$tmp/bin:$PATH" FAKE_POSTS="$tmp/posts" FAKE_REVIEWS="$tmp/reviews"

# run <login> [REVIEW_GATE_REVIEWERS value]: a risky PR with an approving verdict by <login> on the head.
run() {
    : >"$FAKE_POSTS"
    printf '[{"user":{"login":"%s"},"state":"COMMENTED","submitted_at":"2026-01-01T00:00:00Z","commit_id":"headsha","body":"Verdict: Approve\\nfine"}]' "$1" >"$FAKE_REVIEWS"
    if [ $# -ge 2 ]; then
        REVIEW_GATE_REVIEWERS=$2 bash "$script" Org/repo 1 >/dev/null
    else
        env -u REVIEW_GATE_REVIEWERS bash "$script" Org/repo 1 >/dev/null
    fi
    grep -o 'state=[a-z]*' "$FAKE_POSTS"
}

[ "$(run Silencebound)" = "state=success" ] || fail "default reviewer should pass"
[ "$(run Org)" = "state=pending" ] || fail "the org login must not count by default"
[ "$(run Someone 'Other, Someone')" = "state=success" ] || fail "listed reviewer should pass"
[ "$(run Silencebound Other)" = "state=pending" ] || fail "unlisted reviewer must not count"
echo ok
