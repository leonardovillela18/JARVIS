#!/usr/bin/env bash
set -euo pipefail

export GH_TOKEN="$SOURCE_TOKEN"
[[ "$(gh repo view "$GITHUB_REPOSITORY" --json visibility --jq .visibility)" == PRIVATE ]]
head_sha="$(gh api "repos/$GITHUB_REPOSITORY/git/ref/heads/main" --jq .object.sha)"
if [[ "$head_sha" != "$GITHUB_SHA" ]]; then
  echo "A main avançou. Este build não será publicado."
  exit 0
fi

tag="jarvis-$VERSION_CODE"
assert_version() {
  local repo="$1" highest
  highest="$(gh api --paginate "repos/$repo/releases?per_page=100" \
    --jq '.[] | select(.draft == false) | .tag_name' | sed -nE 's/^jarvis-([1-9][0-9]{0,9})$/\1/p' | sort -nr | sed -n '1p')" || return 1
  if [[ -n "$highest" ]] && (( VERSION_CODE <= highest )); then
    echo "versionCode deve superar $highest em $repo." >&2
    return 1
  fi
}

publish() {
  local repo="$1" target="$2" flags
  flags=(--repo "$repo" --title "JARVIS $VERSION_NAME" --notes-file RELEASE_NOTES.md)
  if ! gh release view "$tag" --repo "$repo" >/dev/null 2>&1; then
    gh release create "$tag" "${flags[@]}" --draft --target "$target"
  fi
  [[ "$(gh release view "$tag" --repo "$repo" --json isDraft --jq .isDraft)" == true ]]
  gh release upload "$tag" dist/jarvis.apk dist/jarvis.apk.sha256 dist/jarvis-update.json --repo "$repo" --clobber
  gh release edit "$tag" --repo "$repo" --draft=false --latest
}

if [[ -n "$DISTRIBUTION_REPO" ]]; then
  : "${DISTRIBUTION_TOKEN:?}"
  export GH_TOKEN="$DISTRIBUTION_TOKEN"
  [[ "$(gh repo view "$DISTRIBUTION_REPO" --json visibility --jq .visibility)" == PUBLIC ]]
  distribution_branch="$(gh repo view "$DISTRIBUTION_REPO" --json defaultBranchRef --jq .defaultBranchRef.name)"
  [[ -n "$distribution_branch" ]]
  assert_version "$DISTRIBUTION_REPO" || exit 1
fi

export GH_TOKEN="$SOURCE_TOKEN"
assert_version "$GITHUB_REPOSITORY" || exit 1
publish "$GITHUB_REPOSITORY" "$GITHUB_SHA"
if [[ -n "$DISTRIBUTION_REPO" ]]; then
  export GH_TOKEN="$DISTRIBUTION_TOKEN"
  publish "$DISTRIBUTION_REPO" "$distribution_branch"
fi
