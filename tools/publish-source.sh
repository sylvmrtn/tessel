#!/bin/bash
# Publishes the committed source to the public repo as one new commit on top of that repo's own history, so this
# repo's history (and the address it was committed with) stays here. There, README.md is tools/releases/README.md,
# assets/ its pictures, docs/ the site (tools/releases/site, with the same pictures), and tools/releases, res-mark (GrapheneOS's mark) and personal/ (the owner's phone only) are left out. Commits as the GitHub account's noreply address.
# Without --push it only builds the commit and lists it, for a look first.
set -euo pipefail
cd "$(dirname "$0")/.."
PUB=${TESSEL_RELEASES:-sylvmrtn/tessel}
[ -z "$(git status --porcelain)" ] || { echo "Commit everything first." >&2; exit 1; }
SRC=$PWD VERSION=$(git describe --tags --always)
W=${TESSEL_PUBLISH_DIR:-$(mktemp -d)}
[ -d "$W/.git" ] || gh repo clone "$PUB" "$W" -- -q
cd "$W"
git fetch -q origin main && git fetch -q "$SRC" HEAD
export GIT_INDEX_FILE="$W/.git/publish-index"
rm -f "$GIT_INDEX_FILE"
git read-tree FETCH_HEAD
git rm -r -q --cached tools/releases res-mark personal docs # docs: the dev README's pictures; there, docs/ is the site
git read-tree --prefix=assets/ FETCH_HEAD:tools/releases/assets
git read-tree --prefix=docs/ FETCH_HEAD:tools/releases/site # the one-page site, served by GitHub Pages from docs/
git read-tree --prefix=docs/assets/ FETCH_HEAD:tools/releases/assets
git update-index --add --cacheinfo "100644,$(git rev-parse FETCH_HEAD:tools/releases/README.md),README.md"
TREE=$(git write-tree)
unset GIT_INDEX_FILE
if [ "$TREE" = "$(git rev-parse origin/main^{tree})" ]; then echo "Nothing new to publish."; exit 0; fi
LOGIN=$(gh api user --jq .login) ID=$(gh api user --jq .id)
NAME=$(git -C "$SRC" log --format=%an -1) MAIL="$ID+$LOGIN@users.noreply.github.com"
COMMIT=$(GIT_AUTHOR_NAME="$NAME" GIT_AUTHOR_EMAIL="$MAIL" GIT_COMMITTER_NAME="$NAME" GIT_COMMITTER_EMAIL="$MAIL" \
    git commit-tree "$TREE" -p origin/main -m "Tessel source, $VERSION")
git diff --stat origin/main "$COMMIT" | tail -1
echo "Built $COMMIT in $W"
if [ "${1:-}" = "--push" ]; then git push -q origin "$COMMIT:refs/heads/main" && echo "Pushed to $PUB."; fi
