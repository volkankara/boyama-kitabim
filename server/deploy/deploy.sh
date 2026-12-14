#!/bin/sh
# Puts one commit of this repository on the public server and makes it the running release.
#   server/deploy/deploy.sh [-c commit] boyama@203.0.113.7 [ssh options]
# Without -c the current HEAD is deployed; an older commit given with -c is the way back.
# The server user needs no sudo rights. docs/DAGITIM.md describes the one-time preparation.
set -eu
commit=HEAD
if [ "$1" = -c ]; then
    commit=$2
    shift 2
fi
target=$1
shift
here=$(cd "$(dirname "$0")" && pwd)
root=$(git -C "$here" rev-parse --show-toplevel)
commit=$(git -C "$root" rev-parse --verify "$commit^{commit}")

# Only committed files travel, so the server always matches a commit exactly.
ssh "$@" "$target" "mkdir -p boyama/releases && [ -d boyama/releases/$commit ]" ||
    git -C "$root" archive --prefix="$commit/" "$commit" server |
    ssh "$@" "$target" "rm -rf boyama/upload && mkdir boyama/upload && tar -x -C boyama/upload &&
        mv boyama/upload/$commit boyama/releases/ && rmdir boyama/upload"
ssh "$@" "$target" sh -s -- "$commit" "${target#*@}" < "$here/activate.sh"
scp -q "$@" "$target:boyama/production.properties" "$here/../production.properties"
