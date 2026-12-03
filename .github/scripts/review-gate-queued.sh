#!/usr/bin/env bash
# Merge queue: sets the `review-gate` status on the queued commit from the PR it came from. The PR's head must have a
# successful review-gate status; anything else (or an unreadable queue ref) fails the queued commit.
#   review-gate-queued.sh <repo> <head_ref> <queued sha>   head_ref is gh-readonly-queue/<base>/pr-<N>-<sha>
set -euo pipefail

repo=$1
head_ref=$2
sha=$3

pr=$(sed -nE 's#^.*/pr-([0-9]+)-[0-9a-f]+$#\1#p' <<<"$head_ref")
state=failure
desc="Cannot read the PR number from the queue ref"
if [ -n "$pr" ]; then
    pr_head=$(gh api "repos/$repo/pulls/$pr" --jq .head.sha)
    pr_state=$(gh api "repos/$repo/commits/$pr_head/status" \
        --jq '[.statuses[] | select(.context == "review-gate")][0].state // "none"')
    if [ "$pr_state" = success ]; then
        state=success
        desc="Passed on PR #$pr before it entered the merge queue"
    else
        desc="PR #$pr has review-gate $pr_state on its head"
    fi
fi
echo "review-gate (queued): $state - $desc"
gh api -X POST "repos/$repo/statuses/$sha" -f state="$state" -f context=review-gate -f description="$desc" >/dev/null
