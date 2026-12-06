#!/bin/bash
# git flow 릴리스 도우미. 순서와 이유는 docs/배포.md
#   scripts/release.sh start  2.2.0   develop → release/2.2.0 브랜치, 버전 올림, main 으로 PR
#   scripts/release.sh hotfix 2.2.1   main → hotfix/2.2.1 브랜치, 버전 올림, main 으로 PR (급한 수정은 이 브랜치에 커밋)
#   scripts/release.sh finish 2.2.0   그 PR이 main 에 머지된 뒤: v2.2.0 태그 push(→ 자동 서명 · 공증 · 배포),
#                                     main 을 develop 에 합침
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

die() { echo "멈춤: $*" >&2; exit 1; }
cmd=${1:-}; ver=${2:-}
[[ "$cmd" =~ ^(start|hotfix|finish)$ && "$ver" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] \
  || die "쓰는 법: scripts/release.sh start|hotfix|finish X.Y.Z"
git diff --quiet && git diff --cached --quiet || die "커밋하지 않은 변경이 있어요. 먼저 커밋하거나 치워 주세요"
command -v gh >/dev/null || die "gh(GitHub CLI)가 필요해요"
git fetch origin --prune --tags

newer() { [ "$1" != "$2" ] && [ "$(printf '%s\n%s\n' "$1" "$2" | sort -t. -k1,1n -k2,2n -k3,3n | tail -1)" = "$1" ]; }
bump() {
  echo "$ver" > macos/VERSION
  sed -i '' -E "s/(\"version\": *\")[^\"]*\"/\1$ver\"/" mac/package.json
  grep -q "\"version\": \"$ver\"" mac/package.json || die "mac/package.json 버전을 바꾸지 못했어요"
}

case "$cmd" in
  start|hotfix)
    if [ "$cmd" = start ]; then base=develop; branch=release/$ver; else base=main; branch=hotfix/$ver; fi
    cur=$(git show "origin/$base:macos/VERSION")
    newer "$ver" "$cur" || die "$ver 는 지금 버전 $cur 보다 높아야 해요"
    git rev-parse -q --verify "refs/tags/v$ver" >/dev/null && die "v$ver 태그가 이미 있어요"
    git checkout -b "$branch" "origin/$base"
    bump
    git add macos/VERSION mac/package.json
    git commit -m "chore(release): $ver"
    git push -u origin "$branch"
    gh pr create --base main --head "$branch" --title "chore(release): $ver" --body "릴리스 $ver. 점검 빌드(mac app)가 통과하면 **merge commit** 으로 머지하고 \`scripts/release.sh finish $ver\` 를 돌린다 (docs/배포.md)."
    echo "다음: PR 점검 빌드가 통과하면 merge commit 으로 머지 → scripts/release.sh finish $ver"
    ;;
  finish)
    git rev-parse -q --verify "refs/tags/v$ver" >/dev/null && die "v$ver 태그가 이미 있어요"
    git checkout main
    git pull --ff-only origin main
    [ "$(cat macos/VERSION)" = "$ver" ] || die "main 의 macos/VERSION 이 $ver 가 아니에요. release/hotfix PR이 머지됐는지 봐 주세요"
    git tag -a "v$ver" -m "Drink Up Forest $ver"
    git push origin "v$ver"
    git checkout develop
    git pull --ff-only origin develop
    git merge --no-ff main -m "chore: $ver 릴리스를 develop 에 합침" || die "main → develop 병합에서 충돌이 났어요. 충돌을 풀고 커밋한 뒤 push 해 주세요"
    git push origin develop
    echo "태그 v$ver 를 올렸어요. 서명 · 공증 · 배포 진행: gh run watch \$(gh run list -w release -L 1 --json databaseId -q '.[0].databaseId')"
    ;;
esac
