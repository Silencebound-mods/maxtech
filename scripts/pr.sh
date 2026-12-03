#!/usr/bin/env bash
# PR helper for the main session and reviewers: status, waiting for CI, and merging (including stacked PRs).
#
#   scripts/pr.sh status <pr>   one line: state, head, CI, auto-merge, mergeable, base
#   scripts/pr.sh wait <pr>     block until CI on the current head finishes; exit 0 if green, 1 if not; a queued PR:
#                               until it merged (0) or left the queue (1)
#   scripts/pr.sh merge <pr>    merge its base in only on a conflict, put it in the merge queue (or turn on
#                               auto-merge), wait until it is merged, then fix up any PR stacked on it
#   scripts/pr.sh merge-all <pr>...  merge several PRs in order (one background job for a whole wave)
#   scripts/pr.sh auto <pr>     merge its base in only on a conflict and put it in the merge queue (or turn on
#                               auto-merge), then return; GitHub merges it once CI and the review-gate status are green
#   --dry-run (with merge, merge-all, auto)  only check whether the base would merge in, or whether the stack resolver
#                               would resolve its conflict; commits, pushes and merges nothing
#
# Merge gate (owner decision 2026-10-19): branch protection requires the build check and the review-gate status
# (.github/scripts/review-gate.sh): a risk label on every PR (trivial, normal, risky), a reviewer's "Verdict: Approve"
# on the head for risky PRs, and no needs-owner label. The PR is queued or set to auto-merge, so it merges even when
# this script stops waiting. Neither deletes the branch; `merge` does that after fixing stacked PRs.
#
# Merge queue (owner decision 2026-12-03): when the PR's base has a merge queue (main), `gh pr merge --auto` queues
# the PR once its own checks are green, and GitHub tests it on top of the latest main and the PRs queued ahead before
# it squashes it in; a direct merge is refused. `merge` waits until the PR is merged, or reports when it left the
# queue, with the reason and the failing queue run. A branch that is only behind its base is never updated: the queue
# tests against the latest main anyway.
#
# Conflicts: GitHub queues no PR that conflicts with its base. Then `merge` and `auto` merge the base into the branch
# in a temporary worktree (a normal merge commit; the checkout you run it from is not touched), push, and CI runs on
# that new head. When that merge conflicts too, they abort, name the files and stop. PRs from forks are refused (their
# branch is not origin's); temporary worktrees are removed on every exit.
#
# Without a merge queue (a stacked PR's base, or before the queue is on), auto-merge sometimes does not fire after CI
# goes green: `wait` and `merge` give it AUTO_MERGE_GRACE seconds after the last check finished; if the PR is still
# open then, they merge it themselves and say so.
#
# Stacked PRs: this repo deletes a branch on merge and GitHub then retargets PRs stacked on it to the merged PR's base;
# `merge` also retargets them itself in case that setting changes. It then brings the base into each child: when the
# child already contains the merged head and the base's tree equals that head's tree (the squash changed nothing else),
# the child's tree is already right and is kept with an "ours" merge; otherwise it tries a normal merge, then the stack
# resolver below, and stops on conflicts for a human. Never force-pushes.
#
# Stacked PR after its base was squash-merged (scripts/stack-resolve.sh): when merging the base in conflicts, the branch
# contains the final head of a PR merged into that base, and no other commit on the base that the branch lacks touches
# the conflicted files, the branch's version of each conflicted file is kept and the merge is committed and pushed.
# Otherwise it stops and names the files as before. `merge`, `merge-all`, `auto` and the stacked-child fix-up use it.
set -euo pipefail

usage() {
    sed -n '2,/^set -euo/p' "$0" | sed '$d'
}

# shellcheck source=SCRIPTDIR/stack-resolve.sh
. "$(cd "$(dirname "$0")" && pwd)/stack-resolve.sh"

dry_run=0
args=()
for a in "$@"; do
    if [ "$a" = --dry-run ]; then dry_run=1; else args+=("$a"); fi
done
set -- ${args[@]+"${args[@]}"}
cmd="${1:-}"
pr="${2:-}"
[ -n "$cmd" ] && [ -n "$pr" ] || { usage; exit 2; }

checks() {
    gh pr view "$pr" --json statusCheckRollup --jq '[.statusCheckRollup[] | (.status // .state) + "/" + (.conclusion // .state // "")] | join(",")'
}

status() {
    gh pr view "$pr" --json state,headRefOid,baseRefName,mergeable,autoMergeRequest,statusCheckRollup --jq \
        '"\(.state) head=\(.headRefOid[0:7]) base=\(.baseRefName) mergeable=\(.mergeable) auto=\(.autoMergeRequest != null) ci=\([.statusCheckRollup[] | (.status // .state) + "/" + (.conclusion // .state // "")] | join(","))"' \
        | sed "s/^/#$pr /"
}

wait_ci() {
    # A fresh push can take a few seconds to register its checks.
    local head started=0
    local branch remote
    branch=$(gh pr view "$pr" --json headRefName --jq .headRefName)
    head=$(gh pr view "$pr" --json headRefOid --jq .headRefOid)
    for _ in $(seq 1 90); do
        local now c
        now=$(gh pr view "$pr" --json headRefOid --jq .headRefOid)
        if [ "$now" != "$head" ]; then
            head=$now
            started=0
        fi
        # Right after a push (e.g. fix_child merging the base in) the API can still report the old head and its
        # old green checks; only trust checks once the PR's head matches what the branch really points at.
        remote=$(git ls-remote origin "refs/heads/$branch" | cut -f1)
        if [ -n "$remote" ] && [ "$remote" != "$now" ]; then
            sleep 15
            continue
        fi
        c=$(checks)
        case "$c" in
            "")
                # GitHub starts no checks on a PR that conflicts with its base; waiting would only time out.
                if [ "$(gh pr view "$pr" --json mergeable --jq .mergeable)" = CONFLICTING ]; then
                    echo "PR conflicts with its base; no CI will run on ${head:0:7}. Merge the base in and push."
                    return 1
                fi
                ;;
            *IN_PROGRESS* | *QUEUED* | *PENDING* | *WAITING*) started=1 ;;
            *FAILURE* | *ERROR* | *CANCELLED* | *TIMED_OUT* | *ACTION_REQUIRED*)
                echo "CI failed on ${head:0:7}: $c"
                return 1
                ;;
            *)
                echo "CI green on ${head:0:7}"
                return 0
                ;;
        esac
        sleep 30
    done
    echo "CI still running after 45 minutes on ${head:0:7} (started=$started)"
    return 1
}

# Seconds after green CI that auto-merge gets before the script merges the PR itself.
AUTO_MERGE_GRACE=180

# With CI green: returns 0 once the PR is merged, 1 when it stalled for AUTO_MERGE_GRACE seconds after the
# last check finished (the caller merges), 2 when auto-merge is off or the PR is closed.
await_auto_merge() {
    local line state auto green_for empty=0
    while :; do
        line=$(gh pr view "$pr" --json state,autoMergeRequest,statusCheckRollup --jq \
            '"\(.state) \(.autoMergeRequest != null) \(now - ([.statusCheckRollup[].completedAt // empty | select(startswith("0001") | not) | fromdateiso8601] | max // now) | floor)"')
        read -r state auto green_for <<<"$line"
        if [ -z "$state" ] || [ -z "$green_for" ]; then
            # gh or jq hiccup (seen right after checks complete): retry instead of reading it as "auto-merge off",
            # but give up after about five minutes so the caller can fall back to merging.
            empty=$((empty + 1))
            if [ "$empty" -ge 20 ]; then
                echo "#$pr: no answer from gh for the auto-merge check; giving up on it"
                return 2
            fi
            sleep 15
            continue
        fi
        if [ "$state" = MERGED ]; then
            echo "#$pr is merged"
            return 0
        fi
        if [ "$state" != OPEN ] || [ "$auto" != true ]; then
            echo "#$pr: auto-merge is off or the PR is $state; not waiting for it"
            return 2
        fi
        if [ "$green_for" -ge "$AUTO_MERGE_GRACE" ]; then
            echo "#$pr: auto-merge stalled (CI green for ${green_for}s, PR still open); merging it here"
            return 1
        fi
        sleep 30
    done
}

# Exit 0 when branch $1 has a merge queue (then GitHub refuses a direct merge).
# shellcheck disable=SC2016 # $o, $n, $b and $p are GraphQL variables
queue_on() {
    local repo
    repo=$(gh repo view --json nameWithOwner --jq .nameWithOwner)
    [ -n "$(gh api graphql -F o="${repo%%/*}" -F n="${repo#*/}" -F b="$1" \
        -f query='query($o:String!,$n:String!,$b:String!){repository(owner:$o,name:$n){mergeQueue(branch:$b){id}}}' \
        --jq '.data.repository.mergeQueue.id // ""')" ]
}

# Prints "<state> <in queue> <auto-merge on> <queue entry state>" of the PR.
# shellcheck disable=SC2016 # $o, $n, $b and $p are GraphQL variables
queue_line() {
    local repo
    repo=$(gh repo view --json nameWithOwner --jq .nameWithOwner)
    gh api graphql -F o="${repo%%/*}" -F n="${repo#*/}" -F p="$pr" \
        -f query='query($o:String!,$n:String!,$p:Int!){repository(owner:$o,name:$n){pullRequest(number:$p){
            state isInMergeQueue autoMergeRequest{enabledAt} mergeQueueEntry{state}}}}' \
        --jq '.data.repository.pullRequest
            | "\(.state) \(.isInMergeQueue) \(.autoMergeRequest != null) \(.mergeQueueEntry.state // "-")"'
}

# Says why the PR left the merge queue: the reason GitHub gives and the latest queue run of this PR that failed.
# shellcheck disable=SC2016 # $o, $n, $b and $p are GraphQL variables
queue_removal() {
    local repo reason run
    repo=$(gh repo view --json nameWithOwner --jq .nameWithOwner)
    reason=$(gh api graphql -F o="${repo%%/*}" -F n="${repo#*/}" -F p="$pr" \
        -f query='query($o:String!,$n:String!,$p:Int!){repository(owner:$o,name:$n){pullRequest(number:$p){
            timelineItems(last:1,itemTypes:[REMOVED_FROM_MERGE_QUEUE_EVENT]){nodes{... on RemovedFromMergeQueueEvent{reason}}}}}}' \
        --jq '.data.repository.pullRequest.timelineItems.nodes[0].reason // ""' 2>/dev/null || true)
    # Queue branches are named gh-readonly-queue/<base>/pr-<number>-<sha>.
    run=$(gh run list --event merge_group --limit 50 --json headBranch,workflowName,conclusion,url \
        --jq "[.[] | select(.headBranch | contains(\"/pr-$pr-\"))
            | select(.conclusion != \"success\" and .conclusion != \"\")][0] // empty
            | \"\\(.workflowName) \\(.conclusion): \\(.url)\"" 2>/dev/null || true)
    echo "#$pr left the merge queue without merging: ${reason:-no reason given}${run:+; failing queue run: $run}"
}

# Waits until the queued PR is merged: 0 when merged, 1 when it is closed or left the queue (with the reason), or after
# QUEUE_TIMEOUT seconds. A PR whose own checks still run has auto-merge on and is not in the queue yet.
QUEUE_TIMEOUT=10800
await_queue() {
    local line state in_queue auto entry gone=0 waited=0
    while [ "$waited" -lt "$QUEUE_TIMEOUT" ]; do
        line=$(queue_line 2>/dev/null || true)
        read -r state in_queue auto entry <<<"$line"
        case "$state" in
            MERGED)
                echo "#$pr is merged"
                return 0
                ;;
            CLOSED)
                echo "#$pr was closed"
                return 1
                ;;
            OPEN)
                if [ "$in_queue" = true ] || [ "$auto" = true ]; then
                    gone=0
                else
                    # Auto-merge turns off a moment before the queue entry shows up: trust "neither" only after
                    # four consecutive polls (30s apart).
                    gone=$((gone + 1))
                    if [ "$gone" -ge 4 ]; then
                        queue_removal
                        return 1
                    fi
                fi
                ;;
        esac
        sleep 30
        waited=$((waited + 30))
    done
    echo "#$pr still not merged after $((QUEUE_TIMEOUT / 60)) minutes (queue entry: ${entry:-unknown})"
    return 1
}

children() {
    local branch=$1
    gh pr list --state open --base "$branch" --json number --jq '.[].number'
}

# The temporary worktree in use, if any. The traps remove it on every exit, Ctrl-C included, unless fix_child kept it
# on purpose for a human to resolve a conflict.
tmp_wt=""
tmp_root=""

drop_worktree() {
    if [ -n "$tmp_wt" ]; then
        git -C "$tmp_root" worktree remove --force "$tmp_wt" 2>/dev/null || rm -rf "$tmp_wt"
        git -C "$tmp_root" worktree prune 2>/dev/null || true
    fi
    tmp_wt=""
}
trap drop_worktree EXIT
trap 'drop_worktree; exit 130' INT TERM

# Adds a detached temporary worktree of repository $1 at ref $2 (path in $tmp_wt; mktemp prefix $3).
add_worktree() {
    tmp_root=$1
    tmp_wt=$(mktemp -d "${TMPDIR:-/tmp}/$3.XXXXXX")
    git -C "$1" worktree add -q --detach "$tmp_wt" "$2"
}

# Refuses PRs from forks: their branch lives in another repository, and pushing a merge to origin/<same name> would
# create or overwrite an unrelated branch here.
not_fork() {
    local number=$1 cross owner
    cross=$(gh pr view "$number" --json isCrossRepository --jq .isCrossRepository)
    if [ "$cross" != false ]; then
        owner=$(gh pr view "$number" --json headRepositoryOwner --jq .headRepositoryOwner.login)
        echo "#$number comes from a fork (${owner:-unknown}); pr.sh does not update or merge fork PRs. Handle it by hand."
        return 1
    fi
}

# Prints "<number> <head> <squash>" of the most recent PR merged into $2 that HEAD in worktree $1 has some of the own
# commits of (the PR this branch was stacked on), or nothing.
merged_parent() {
    local dir=$1 base=$2 number head squash seen
    while read -r number head squash; do
        [ -n "$squash" ] || continue
        # A deleted branch's head may be missing locally; GitHub keeps it as the PR's ref.
        git -C "$dir" cat-file -e "$head^{commit}" 2>/dev/null \
            || git -C "$dir" fetch -q origin "refs/pull/$number/head" 2>/dev/null || continue
        seen=$(git -C "$dir" merge-base "$head" HEAD 2>/dev/null) || continue
        if ! git -C "$dir" merge-base --is-ancestor "$seen" "origin/$base"; then
            echo "$number $head $squash"
            return 0
        fi
    done < <(gh pr list --state merged --base "$base" --limit 20 --json number,headRefOid,mergeCommit \
        --jq '.[] | "\(.number) \(.headRefOid) \(.mergeCommit.oid // "")"')
}

fix_child() {
    local child=$1 merged_head=$2 base=$3 squash=${4:-} root branch rc=0
    not_fork "$child" || return 1
    root=$(git rev-parse --show-toplevel)
    branch=$(gh pr view "$child" --json headRefName --jq .headRefName)
    gh pr edit "$child" --base "$base" >/dev/null
    echo "#$child retargeted to $base"
    git -C "$root" fetch -q origin
    add_worktree "$root" "origin/$branch" pr-stack || { echo "#$child: no temporary worktree"; drop_worktree; return 1; }
    (
        cd "$tmp_wt"
        if git merge-base --is-ancestor "$merged_head" HEAD 2>/dev/null \
            && git diff --quiet "$merged_head" "origin/$base" 2>/dev/null; then
            git merge -q -s ours --no-edit -m "Merge origin/$base into $branch" "origin/$base" || exit 1
        elif ! git merge -q --no-edit -m "Merge origin/$base into $branch" "origin/$base"; then
            if ! stack_resolve "$tmp_wt" "origin/$base" "$branch" "$merged_head" "$squash"; then
                echo "#$child: merging origin/$base conflicts; resolve in $tmp_wt and push without force"
                exit 2
            fi
        fi
        git push -q origin "HEAD:$branch" || exit 1
        echo "#$child: origin/$base merged in and pushed"
    ) || rc=$?
    if [ "$rc" = 2 ]; then
        tmp_wt="" # kept for the human resolving the conflict
    fi
    drop_worktree
    [ "$rc" = 0 ]
}

update_branch() {
    # Merges origin/<base> into the PR branch when the branch does not contain it yet (see the header). Returns 0 when
    # the branch is up to date or the merge was pushed, 1 on a fork PR, a conflict or a failed push.
    local state base branch root conflicts
    state=$(gh pr view "$pr" --json state --jq .state)
    # A PR merged meanwhile (auto-merge) goes on to merge_now, which only reports it and fixes stacked PRs.
    [ "$state" = OPEN ] || return 0
    not_fork "$pr" || return 1
    base=$(gh pr view "$pr" --json baseRefName --jq .baseRefName)
    branch=$(gh pr view "$pr" --json headRefName --jq .headRefName)
    root=$(git rev-parse --show-toplevel)
    git -C "$root" fetch -q origin "$base" "$branch" || { echo "#$pr: fetching $base and $branch failed"; return 1; }
    if git -C "$root" merge-base --is-ancestor "origin/$base" "origin/$branch"; then
        echo "#$pr: $branch contains origin/$base"
        return 0
    fi
    # A branch that is only behind merges as it is (owner 2026-11-28): main is not required to be up to date, and the
    # build on main after the squash catches a clash. Only a conflict needs the base merged in here.
    if [ "$(gh pr view "$pr" --json mergeable --jq .mergeable)" != CONFLICTING ]; then
        echo "#$pr: $branch is behind origin/$base but merges cleanly; not updating it"
        return 0
    fi
    echo "#$pr: $branch is behind origin/$base; merging it in"
    add_worktree "$root" "origin/$branch" pr-update || { echo "#$pr: no temporary worktree"; drop_worktree; return 1; }
    if ! git -C "$tmp_wt" merge -q --no-edit -m "Merge origin/$base into $branch" "origin/$base"; then
        local parent resolved=0
        parent=$(merged_parent "$tmp_wt" "$base")
        if [ -n "$parent" ]; then
            echo "#$pr: $branch has commits of merged #${parent%% *}; trying the stack resolver"
            # shellcheck disable=SC2086 # parent is "<number> <head> <squash>"
            set -- $parent
            stack_resolve "$tmp_wt" "origin/$base" "$branch" "$2" "$3" "$dry_run" && resolved=1
        fi
        if [ "$resolved" = 0 ]; then
            conflicts=$(git -C "$tmp_wt" diff --name-only --diff-filter=U | tr '\n' ' ')
            git -C "$tmp_wt" merge --abort 2>/dev/null || true
            drop_worktree
            echo "#$pr: merging origin/$base into $branch conflicts in: ${conflicts:-unknown files}"
            echo "#$pr: not merged. Merge origin/$base into $branch by hand, push without force, then run merge again."
            return 1
        fi
    fi
    if [ "$dry_run" = 1 ]; then
        git -C "$tmp_wt" merge --abort 2>/dev/null || true
        drop_worktree
        echo "#$pr (dry run): origin/$base would merge into $branch; nothing pushed"
        return 0
    fi
    if ! git -C "$tmp_wt" push -q origin "HEAD:$branch"; then
        drop_worktree
        echo "#$pr: push of the merge to $branch failed (did the branch move?); not merged"
        return 1
    fi
    echo "#$pr: origin/$base merged into $branch and pushed ($(git -C "$tmp_wt" rev-parse --short HEAD)); CI runs again"
    drop_worktree
}

# 1 when the PR's base has a merge queue; set by enable_auto.
queued=0

enable_auto() {
    # Without --delete-branch: a PR stacked on this branch must keep its base until merge_now retargets it.
    local base
    base=$(gh pr view "$pr" --json baseRefName --jq .baseRefName)
    if queue_on "$base"; then
        queued=1
        # The queue sets the merge method (squash). gh queues the PR at once when its checks are green, otherwise it
        # turns on auto-merge, which queues it once they are.
        if gh pr merge "$pr" --auto >/dev/null; then
            echo "#$pr: queued for $base, or auto-merge on until its checks are green"
            return 0
        fi
        echo "#$pr: could not put it in the merge queue"
        return 1
    fi
    queued=0
    if gh pr merge "$pr" --auto --squash >/dev/null 2>&1; then
        echo "#$pr: auto-merge on"
    else
        echo "#$pr: could not turn on auto-merge; merging here once green"
    fi
}

merge() {
    # Explicit returns: merge-all calls this inside `||`, where `set -e` does not apply.
    update_branch || return 1
    [ "$dry_run" = 0 ] || return 0
    enable_auto || return 1
    wait_ci || return 1
    if [ "$queued" = 1 ]; then
        await_queue || return 1
    else
        # Returns at once without auto-merge; the PR is then merged below as before.
        await_auto_merge || true
    fi
    merge_now || return 1
    sync_main_checkout
}

sync_main_checkout() {
    # Fast-forwards the owner's main checkout (the repository's first worktree) after a merge, so it never has to be
    # pulled by hand (owner decision 2026-10-07). Only when that checkout is on main, has no uncommitted changes to
    # tracked files and is only behind; otherwise it says why and leaves it alone. Never merges, rebases or resets.
    local main_wt dirty ahead
    main_wt=$(git worktree list --porcelain 2>/dev/null | sed -n '1s/^worktree //p')
    [ -n "$main_wt" ] || return 0
    if [ "$(git -C "$main_wt" symbolic-ref --quiet --short HEAD 2>/dev/null)" != "main" ]; then
        echo "main checkout not on main; not pulled"
        return 0
    fi
    dirty=$(git -C "$main_wt" status --porcelain --untracked-files=no | wc -l | tr -d ' ')
    if [ "$dirty" != "0" ]; then
        echo "main checkout has uncommitted changes; not pulled"
        return 0
    fi
    git -C "$main_wt" fetch --quiet origin main 2>/dev/null || { echo "main checkout: fetch failed; not pulled"; return 0; }
    ahead=$(git -C "$main_wt" rev-list --count origin/main..HEAD)
    if [ "$ahead" != "0" ]; then
        echo "main checkout has local commits; not pulled"
        return 0
    fi
    git -C "$main_wt" merge --ff-only --quiet origin/main && echo "main checkout fast-forwarded to $(git -C "$main_wt" rev-parse --short HEAD)"
    return 0
}

wait_and_watch() {
    wait_ci || return 1
    local rc=0 line
    if queue_on "$(gh pr view "$pr" --json baseRefName --jq .baseRefName)"; then
        line=$(queue_line)
        case "$line" in
            "OPEN false false"*) echo "#$pr: CI green, not queued (scripts/pr.sh merge or auto queues it)" ;;
            OPEN*) await_queue ;;
            *) echo "#$pr is ${line%% *}" ;;
        esac
        return
    fi
    await_auto_merge || rc=$?
    if [ "$rc" = 1 ]; then
        merge_now
    fi
}

merge_now() {
    local head base branch kids squash
    head=$(gh pr view "$pr" --json headRefOid --jq .headRefOid)
    base=$(gh pr view "$pr" --json baseRefName --jq .baseRefName)
    branch=$(gh pr view "$pr" --json headRefName --jq .headRefName)
    kids=$(children "$branch")
    if [ "$(gh pr view "$pr" --json state --jq .state)" != "MERGED" ]; then
        # With a merge queue only the queue merges.
        if [ "$queued" = 1 ]; then
            echo "#$pr is not merged yet"
            return 1
        fi
        gh pr merge "$pr" --squash --match-head-commit "$head" || { echo "#$pr: gh pr merge failed"; return 1; }
    fi
    echo "#$pr merged"
    squash=$(gh pr view "$pr" --json mergeCommit --jq '.mergeCommit.oid // ""')
    for kid in $kids; do
        fix_child "$kid" "$head" "$base" "$squash" || { echo "stopped at #$kid; branch $branch kept"; return 1; }
    done
    git push -q origin --delete "$branch" 2>/dev/null && echo "branch $branch deleted" || true
}

merge_all() {
    # Merges several PRs one after another, in the order given; stops at the first that fails.
    local p
    for p in "$@"; do
        pr=$p
        echo "== #$pr"
        merge || { echo "stopped at #$pr"; return 1; }
    done
}

case "$cmd" in
    status) status ;;
    wait) wait_and_watch ;;
    merge) merge ;;
    auto) update_branch && { [ "$dry_run" = 1 ] || enable_auto; } ;;
    merge-all) shift; merge_all "$@" ;;
    *) usage; exit 2 ;;
esac
