#!/usr/bin/env bash
# The public site's two steps, run by .github/workflows/pages.yml from the repository root.
#
#   pages-publish.sh deploy <version>        mike deploy of build/wiki/docs into the gh-pages branch, pushed to origin
#   pages-publish.sh assemble <out folder>   gh-pages as a folder for the Pages artifact, with a root 404.html
#
# deploy: <version> is dev (follows main) or a release (the tag without its v). A release gets the alias latest when it
# is the highest release so far and not a pre-release (a - in the name). The site root opens latest once it exists,
# dev before that. Docs, Javadoc (scripts/wiki/build.py) and the guide (MAXTECH_GUIDE_SITE) must be built first.
# A push that loses a race with another version's deploy fetches gh-pages again and redoes the commit.
# Environment: PAGES_REMOTE (default origin), PAGES_SOURCE (commit named in the gh-pages commit message).
set -euo pipefail

REMOTE="${PAGES_REMOTE:-origin}"
BRANCH=gh-pages
CONFIG=wiki/mkdocs.yml

# Prints the default version for the versions.json on stdin: latest when some version has that alias, else dev.
default_version() {
    python3 -c 'import json, sys
versions = json.load(sys.stdin)
print("latest" if any("latest" in v.get("aliases", []) for v in versions) else "dev")'
}

# Prints the release versions (no dev, no pre-releases) in the versions.json on stdin, one per line.
releases() {
    python3 -c 'import json, sys
for v in json.load(sys.stdin):
    if v["version"] != "dev" and "-" not in v["version"]:
        print(v["version"])'
}

fetch_branch() {
    if git fetch -q "$REMOTE" "+refs/heads/$BRANCH:refs/remotes/$REMOTE/$BRANCH" 2> /dev/null; then
        git branch -f "$BRANCH" "refs/remotes/$REMOTE/$BRANCH"
    else
        echo "No $BRANCH on $REMOTE yet; mike starts it."
        git update-ref -d "refs/remotes/$REMOTE/$BRANCH" 2> /dev/null || true
        git branch -D "$BRANCH" 2> /dev/null || true
    fi
}

versions_json() {
    git show "$BRANCH:versions.json" 2> /dev/null || echo '[]'
}

deploy() {
    local version="$1" source="${PAGES_SOURCE:-$(git rev-parse HEAD)}"
    if [ "$version" != dev ] && ! [[ "$version" =~ ^[0-9][0-9A-Za-z.+-]*$ ]]; then
        echo "::error::Not a release version: $version" >&2
        exit 1
    fi
    for attempt in 1 2 3 4 5; do
        fetch_branch
        local aliases=()
        if [ "$version" != dev ] && [[ "$version" != *-* ]]; then
            local highest
            highest=$( { versions_json | releases; echo "$version"; } | sort -V | tail -n 1)
            if [ "$highest" = "$version" ]; then aliases=(latest); fi
        fi
        mike deploy -F "$CONFIG" -b "$BRANCH" -r "$REMOTE" --update-aliases \
            -m "Deploy $version from $source" "$version" ${aliases[@]+"${aliases[@]}"}
        local default
        default=$(versions_json | default_version)
        mike set-default -F "$CONFIG" -b "$BRANCH" -r "$REMOTE" --allow-empty \
            -m "Default $default" "$default"
        if git push -q "$REMOTE" "$BRANCH"; then
            echo "Deployed $version${aliases[*]:+ (alias ${aliases[*]})}; the site root opens $default."
            return 0
        fi
        echo "Push of $BRANCH failed (attempt $attempt); fetching it again."
        sleep $((attempt * 5))
    done
    echo "::error::Could not push $BRANCH after 5 attempts." >&2
    exit 1
}

assemble() {
    local out="$1"
    fetch_branch
    rm -rf "$out"
    mkdir -p "$out"
    # mike's aliases are symlinks; actions/upload-pages-artifact packs what they point to (tar --dereference).
    git archive "$BRANCH" | tar -x -C "$out"
    local default
    default=$(versions_json | default_version)
    # GitHub Pages serves only the root 404.html; the default version's has absolute links to its own assets.
    cp -L "$out/$default/404.html" "$out/404.html"
    echo "Site root opens $default; $(find "$out" -name '*.html' | wc -l | tr -d ' ') HTML files."
}

case "${1:-}" in
    deploy) deploy "${2:?version}" ;;
    assemble) assemble "${2:?out folder}" ;;
    *)
        echo "usage: $0 deploy <version> | assemble <out folder>" >&2
        exit 2
        ;;
esac
