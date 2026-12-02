#!/usr/bin/env bash
# Publishes shields.io endpoint JSON files to the orphan `badges` branch, which
# the README reads through img.shields.io/endpoint. Usage:
#   publish-badge.sh path/to/tests.json [path/to/mutation.json ...]
# Needs GITHUB_TOKEN with contents: write. Creates the branch on first use and
# retries if another workflow pushed a badge at the same time.
set -euo pipefail

files=()
for f in "$@"; do files+=("$(realpath "$f")"); done

work="$(mktemp -d)"
cd "$work"
git init -q
git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
# BADGE_REMOTE lets you try the script against a local bare repository.
git remote add origin "${BADGE_REMOTE:-https://x-access-token:${GITHUB_TOKEN}@github.com/${GITHUB_REPOSITORY}.git}"

for attempt in 1 2 3 4 5; do
  if git fetch -q --depth 1 origin badges 2>/dev/null; then
    git checkout -q -f -B badges FETCH_HEAD
  else
    git checkout -q --orphan badges
  fi
  for f in "${files[@]}"; do
    cp "$f" .
    git add -- "$(basename "$f")"
  done
  if git diff --cached --quiet; then
    echo "Badges unchanged."
    exit 0
  fi
  git commit -q -m "Update badges from ${GITHUB_WORKFLOW} run ${GITHUB_RUN_ID}"
  if git push -q origin badges; then
    echo "Published to the badges branch."
    exit 0
  fi
  echo "Push rejected (attempt $attempt), retrying."
  sleep $((attempt * 3))
done
echo "Could not publish badges." >&2
exit 1
