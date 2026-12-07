# Drink Up Forest — Claude 작업 규칙

물 마시기를 챙기는 맥 위젯이다. 화면은 `widget/`(HTML), 맥 앱은 `macos/`(Swift), 갤럭시 폰 · 워치 앱은 `android/`(Kotlin)에 있다.
이 저장소는 개발자가 아닌 사람도 Claude 와 이야기하며 고친다. **어느 Claude(맥의 Claude Code, 클라우드 claude.ai/code, 셸 없는 Claude 앱)에서 작업해도 이 문서대로 하면 같은 결과가 나온다.** 서명 · 공증 · 배포는 모두 GitHub Actions 한 곳에서 같은 인증서로 하기 때문이다.
사용자에게는 쉬운 말로 무엇을 했는지 · 다음에 무엇을 할지 알려 준다. 사용자 말투(한국어 등)를 따른다.

## 지금 상태 (2026-12-07 기준, 바뀌면 이 절을 고친다)
- 최신 릴리스: **v2.4.0** — https://github.com/pdynooo/drinkupforest/releases/latest (맥 위젯 · 갤럭시 폰 · 워치 앱, 출퇴근 · 퇴근 알림 · 구글 로그인 · 동기화). 안드로이드는 `docs/안드로이드.md`
- 서명 Secrets 5개 등록됨(인증서 주인 ESeungJun). 작업자는 인증서를 받거나 다룰 일이 없다.
- 사용자 앱 2.2.0 이상은 새 릴리스가 나오면 메뉴바 「새 버전 설치」로 스스로 업데이트한다(2.2.0 → 2.2.1 실제 확인함). 2.1.x 이하는 Releases 의 dmg 로 한 번만 직접 설치.
- 브랜치: `main`(나간 버전) · `develop`(다음 버전 모음). 지금 버전은 `macos/VERSION`.

## 세션을 시작하면 먼저
1. `git fetch origin --prune --tags && git checkout develop && git pull --ff-only`
2. 환경을 본다: `uname` (Darwin 이면 맥), `gh auth status` (되면 gh 사용 가능). 아래 표에서 방법을 고른다.
3. 사용자가 무엇을 바꾸고 싶은지 듣고 「평소 작업」, 내보내 달라고 하면 「릴리스」로 간다.

## 환경별 방법

| 환경 | 코드 고치기 | 앱 빌드 · 띄워 보기 | PR 만들기 · 머지 | 릴리스 |
|---|---|---|---|---|
| 맥의 Claude Code (터미널 · 데스크톱 앱) | 그대로 | `./macos/build.sh` → `macos/dist/Drink Up Forest.app` 열기 | `gh` | 방법 A |
| 클라우드 Claude Code (claude.ai/code, 리눅스) | 그대로 | 못 한다. PR 을 열면 `mac app` 점검 빌드가 맥에서 빌드 · 실행해 본다 | `gh` 가 되면 `gh`, 아니면 스크립트가 알려 주는 주소를 사용자에게 준다 | 방법 A, 태그 push 가 막히면 방법 B |
| 셸이 없는 Claude (채팅) | 사용자가 GitHub 웹 편집기로 고치게 단계별로 안내 | 못 한다(PR 점검 빌드가 대신) | GitHub 웹 | 방법 C |

## 브랜치 (git flow)

| 브랜치 | 쓰임 | 직접 push |
|---|---|---|
| `main` | 사용자에게 나간 버전만. release · hotfix PR 로만 바뀐다(예외: 아래) | 하지 않는다 |
| `develop` | 다음 릴리스를 모으는 곳 | PR 로 합친다 |
| `feature/<짧은-이름>` | 기능 · 수정 작업. `develop` 에서 만든다 | 한다 |
| `release/X.Y.Z` | 릴리스 준비. 버전 파일만 바꾼다 | 버전 외에 손대지 않는다 |
| `hotfix/X.Y.Z` | 나간 버전의 급한 수정. `main` 에서 만든다 | 한다 |

예외 — 문서 · CI 만 바뀐 `develop` 을 `main` 에 합치기: `git diff --name-only origin/main...origin/develop -- macos widget mac/package.json` 이 비어 있을 때만, `develop` → `main` PR 을 merge commit 으로 머지하고 `develop` 을 `main` 으로 맞춘다(`git push origin origin/main:develop`). 버전 · 태그는 그대로라 사용자에게 아무것도 나가지 않는다. 워크플로 수동 실행 버튼처럼 `main` 에 있어야 하는 것을 미리 넣을 때 쓴다.

## 평소 작업
1. `git checkout -b feature/<이름> origin/develop`
2. 고치고 커밋한다. 맥이면 `./macos/build.sh` 로 빌드해 띄워 본다. 시험:
   - 위젯(`widget/`)을 고쳤으면(맥 · 리눅스 모두): `TZ=Asia/Seoul node --test tests/widget/*.test.mjs`. 위젯의 `// @worktime-start` ~ `// @worktime-end` 블록은 시험이 꺼내 돌리므로 순수 함수만 둔다
   - 앱 코드(`macos/`)를 고쳤으면(맥): `cd macos && mkdir -p build && swiftc -parse-as-library -o build/updater-tests Updater.swift AuthCheck.swift test/UpdaterTests.swift && build/updater-tests`
   - 폰 · 워치(`android/`)를 고쳤으면(JDK 17): `cd android && ./gradlew :core:test :phone:assembleDebug :wear:assembleDebug`. 출퇴근 · 숲 · 동기화 규칙은 위젯과 같아야 한다 — 위젯 계산을 바꾸면 `android/core` 도 같이 고치고 같은 시험값을 넣는다
   - PR 점검은 `mac app` · `android` 두 개다(안드로이드는 `android/` 를 바꿨을 때만 돈다)
3. push 하고 `develop` 으로 PR 을 연다(`gh pr create --base develop`). 점검 빌드(`mac app`)가 통과하면 머지한다.
4. `develop` 에 합쳐도 사용자에게는 아직 안 나간다. 내보내려면 「릴리스」.

## 릴리스 (사용자에게 내보내기)
버전 정하기: 화면 · 버그만 고쳤으면 끝자리(2.2.1 → 2.2.2), 기능을 더했으면 가운데(2.2.1 → 2.3.0). 이미 나간 버전 번호는 다시 쓰지 않는다.

**release PR 은 마지막 단계 바로 앞에 머지한다.** `main` 에 먼저 들어가면 옛 2.1.x 앱이 받을 릴리스가 없는 알림을 띄운다. 머지했으면 곧바로 다음 단계까지 간다.

### 방법 A — 스크립트 (맥 · 클라우드 공통)
1. `scripts/release.sh start X.Y.Z` → `release/X.Y.Z` 브랜치와 `main` 으로 가는 PR(gh 가 없으면 PR 주소를 출력)
2. PR 점검 빌드가 통과하면 **merge commit** 으로 머지: `gh pr merge <번호> --merge` (squash · rebase 금지)
3. `scripts/release.sh finish X.Y.Z` → `vX.Y.Z` 태그 push(이게 배포 시작), `main` 을 `develop` 에 합침
4. `release` 워크플로가 끝날 때까지 본다(10분 안팎): `gh run watch $(gh run list -w release -L 1 --json databaseId -q '.[0].databaseId')`

급한 수정은 1번 대신 `scripts/release.sh hotfix X.Y.Z` → 그 브랜치에 수정을 커밋 · push → 2~4번.

### 방법 B — Actions 수동 실행 (태그 push 가 막힌 환경)
1. 방법 A 의 1~2번(또는 방법 C 의 1~3번)으로 버전을 올린 release PR 을 `main` 에 머지한다.
2. 워크플로를 실행한다. 태그 · Release · `develop` 되돌려 합치기까지 워크플로가 한다.
   - gh: `gh workflow run release.yml -R pdynooo/drinkupforest --ref main -f version=X.Y.Z`
   - 웹: Actions → release → Run workflow → version 에 `X.Y.Z` → Run
   - 웹 버튼은 이 기능이 `main` 에 들어간 릴리스(2.2.1 다음 버전)부터 보인다. 그 전에는 gh 로 `--ref develop` 을 준다(워크플로는 어느 쪽에서 실행해도 `main` 을 꺼내 빌드한다).
3. 시험만 하려면 `-f dry_run=true`(웹은 「시험만」 체크): 서명 · 공증까지만 하고 배포하지 않는다.

### 방법 C — 셸 없는 Claude (사용자가 GitHub 웹에서 한다)
사용자에게 아래를 하나씩 안내한다.
1. 저장소 → 브랜치 메뉴에서 `develop` 을 고르고, 새 브랜치 `release/X.Y.Z` 를 만든다.
2. 그 브랜치에서 `macos/VERSION` 을 `X.Y.Z` 로, `mac/package.json` 의 `"version"` 을 `"X.Y.Z"` 로 고쳐 커밋한다(두 파일 다).
3. `main` 으로 PR 을 만들고, 점검 빌드가 초록색이 되면 「Create a merge commit」 으로 머지한다.
4. 방법 B 의 웹 실행을 한다.

### 나간 것 확인
- Actions 의 `release` 실행이 초록색이고, Releases 에 `DrinkUpForest-mac.zip` · `DrinkUpForest.dmg` 가 있으면 된 것이다.
- 맥이면 더 확인할 수 있다: dmg 를 받아 `spctl -a -t open --context context:primary-signature -vv DrinkUpForest.dmg` → `accepted` · `Notarized Developer ID`.
- 사용자 앱은 30분 안에(또는 메뉴바 「업데이트 확인」) 「새 버전 설치」를 띄운다.

## 꼭 지킬 것
- **서명 인증서 · Secrets 는 다루지 않는다.** 값을 읽거나 출력하거나, 로그에 찍히게 워크플로를 고치지 않는다. 사용자가 인증서 파일 · 비밀번호를 주려고 하면 받지 말고, Secrets 를 바꿔야 하면 인증서 주인(ESeungJun)이 `docs/배포.md` 「처음 한 번」으로 한다.
- `.github/workflows/release.yml` 의 서명 · 공증 부분과 릴리스 파일 이름(`DrinkUpForest-mac.zip`, `DrinkUpForest.dmg`)은 바꾸지 않는다. 앱 안 업데이트와 README 받기 주소가 이 이름을 쓴다.
- 태그 · Release 를 지우거나 옮기지 않는다. 잘못 나갔으면 다음 버전으로 고쳐서 다시 낸다.
- `main` 에 직접 push 하지 않는다. 로컬에서 서명하거나 dmg 를 손으로 만들어 Release 에 올리지 않는다(앱이 같은 서명이 아니면 설치를 거부한다).
- 화면(`widget/`)이 새 앱 기능을 써야 하면 `widget/app.json` 의 `minApp` 을 그 기능이 들어간 앱 버전으로 올린다.
- 릴리스를 내고 나면 이 문서의 「지금 상태」 최신 릴리스를 고친다(다음 `develop` 작업에 같이 넣는다).

## 막혔을 때

| 보이는 것 | 원인 | 할 일 |
|---|---|---|
| `Secrets … 가 없어요` | 서명 Secrets 가 빠짐 | 인증서 주인(ESeungJun)에게 `docs/배포.md` 「처음 한 번」을 부탁 |
| 공증 `403` · `agreement` | Apple 개발자 약관 갱신 | 인증서 주인이 developer.apple.com 에서 약관 동의 → `gh run rerun <id> --failed` (웹: Re-run failed jobs) |
| `태그 … 와 macos/VERSION … 이 달라요` | 버전 파일과 태그가 다름 | 태그를 지우지 말고 다음 버전으로 다시 |
| `main 에 없는 커밋이에요` | release PR 머지 전에 태그 · 실행 | PR 을 머지하고 다시(방법 B 는 그대로 다시 실행) |
| `이미 나간 버전이에요` | 같은 번호로 다시 실행 | 다음 버전으로 `start` 부터 |
| `태그를 올리지 못했어요` (finish) | 이 환경에서 태그 push 가 막힘 | 방법 B 로 같은 버전을 실행 |
| `main → develop 병합 충돌` | 릴리스는 나갔고 되돌려 합치기만 실패 | 충돌을 풀어 `develop` 에 PR 로 합친다 |
| gh 명령이 안 됨 | gh 없음 · 로그인 안 됨 | 스크립트가 주는 주소로 사용자가 웹에서 PR · 머지, 릴리스는 방법 B 웹 |

## 어디에 무엇이 있나
- `README.md` — 소개 · 설치 · 구조
- `docs/배포.md` — 배포 흐름 그림, Secrets 등록(인증서 주인), 저장소 권장 설정, 시험 방법
- `scripts/release.sh` — 방법 A
- `.github/workflows/release.yml` — 서명 · 공증 · Release(태그 push · 수동 실행), `mac.yml` — PR · develop 점검 빌드
- `macos/Updater.swift` — 앱 업데이트(버전 비교 · 서명 확인 · zip 검사 · 바꿔 끼우기), 시험 `macos/test/UpdaterTests.swift`
- `docs/동기화.md` — 로그인 · 서버 표 · 맞추는 방법, `docs/안드로이드.md` — 폰 · 워치 설계 · 설치 · APK 서명 키
- 릴리스 파일 이름 `DrinkUpForest-android.apk` · `DrinkUpForest-wear.apk` 도 바꾸지 않는다(README 받기 안내가 쓴다). 안드로이드 서명 키 Secrets(`ANDROID_*` 4개)도 위 인증서와 똑같이 다루지 않는다
