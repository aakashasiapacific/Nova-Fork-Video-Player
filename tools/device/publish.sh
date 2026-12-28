#!/usr/bin/env bash
# publish.sh <branch> <folder> <message>: replaces what a nova-test-* branch holds with the folder.
set -euo pipefail
case "$1" in nova-test-*) ;; *) echo "only nova-test-* branches"; exit 1 ;; esac
cd "$2"
git init -q && git checkout -q -b "$1"
git config user.name "ci" && git config user.email "ci@users.noreply.github.com"
git add . && git commit -q --allow-empty -m "$3"
git push -qf "https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}.git" "$1"
