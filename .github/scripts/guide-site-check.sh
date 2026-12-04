#!/usr/bin/env bash
# Checks one mod's guide website build (.github/workflows/guide-site.yml): the export finished, its game log has no
# error the allow-list does not name, the site has a page for every guide page, and no page shows an error.
# Usage: guide-site-check.sh <mod folder> <mod id> <site folder>   (storage maxtech_storage storage)
set -euo pipefail
mod=${1:?mod folder}
modid=${2:?mod id}
folder=${3:?site folder}
log=runs/$mod-neoforge/exportGuide/logs/latest.log
export_dir=$mod/neoforge/build/exportedGuide
site=$mod/neoforge/build/guideWebsite/guide/$folder
guide=$mod/common/src/main/resources/assets/$modid/guides/$modid/guide
allow=.github/scripts/guide-site-log-allow.txt
status=0

if [ ! -f "$export_dir/index.json" ]; then
    echo "::error::The guide export wrote no $export_dir/index.json"
    status=1
fi

if [ ! -f "$log" ]; then
    echo "::error::No export log at $log"
    status=1
else
    # Log4j's dev format: [time] [thread/LEVEL] [logger/]: message. Allow-list lines are extended regexes.
    patterns=$(mktemp)
    grep -vE '^[[:space:]]*(#|$)' "$allow" > "$patterns" || true
    if [ -s "$patterns" ]; then
        errors=$(grep -E '/(ERROR|FATAL)\]' "$log" | grep -vEf "$patterns" || true)
    else
        errors=$(grep -E '/(ERROR|FATAL)\]' "$log" || true)
    fi
    rm -f "$patterns"
    if [ -n "$errors" ]; then
        echo "::error::The export log has errors the allow-list ($allow) does not name:"
        echo "$errors"
        status=1
    fi
fi

# The generator writes one <page>.html per guide page; language folders (_<lang>) hold translations, not pages.
expected=$(find "$guide" -name '*.md' -not -path '*/_*' | wc -l)
pages=0
if [ -d "$site" ]; then
    pages=$(find "$site" -name '*.html' | wc -l)
fi
echo "Guide pages: $expected, site pages: $pages"
if [ "$pages" -lt "$expected" ]; then
    echo "::error::The site has $pages pages, fewer than the guide's $expected"
    status=1
fi

# The generator draws what it cannot compile (an unknown tag, a missing page or item) as a red "Error: ..." span.
if [ -d "$site" ]; then
    shown=$(grep -rhoE 'Error: [^<]*' --include='*.html' "$site" | sort | uniq -c || true)
    if [ -n "$shown" ]; then
        echo "::error::Site pages show errors:"
        echo "$shown"
        status=1
    fi
fi
exit "$status"
