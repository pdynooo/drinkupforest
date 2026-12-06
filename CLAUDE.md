# Drink Up Forest — Claude 작업 규칙

물 마시기를 챙기는 맥 위젯이다. 화면은 `widget/`(HTML), 맥 앱은 `macos/`(Swift)에 있다. 자세한 구조는 `README.md`, 배포는 `docs/배포.md`.

이 저장소는 개발자가 아닌 사람도 Claude 와 이야기하며 고친다. 사용자에게는 쉬운 말로 무엇을 했는지 · 다음에 무엇을 할지 알려 준다.

## 브랜치 (git flow)

| 브랜치 | 쓰임 | 직접 push |
|---|---|---|
| `main` | 사용자에게 나간 버전만. 릴리스 · 핫픽스 PR로만 바뀐다 | 하지 않는다 |
| `develop` | 다음 릴리스를 모으는 곳 | PR로 합친다 |
| `feature/<짧은-이름>` | 기능 · 수정 작업. `develop` 에서 만든다 | 한다 |
| `release/X.Y.Z` | 릴리스 준비. `scripts/release.sh start` 가 만든다 | 버전 외에 손대지 않는다 |
| `hotfix/X.Y.Z` | 나간 버전의 급한 수정. `scripts/release.sh hotfix` 가 `main` 에서 만든다 | 한다 |

## 평소 작업
1. `git fetch origin && git checkout -b feature/<이름> origin/develop`
2. 고치고 커밋한다. 맥 앱(`macos/`)을 고쳤으면 `./macos/build.sh` 로 빌드해 `macos/dist/Drink Up Forest.app` 을 띄워 본다.
3. push 하고 `gh pr create --base develop` 로 PR을 연다. 점검 빌드(`mac app`)가 통과하면 머지한다.
4. `develop` 에 합쳐도 사용자에게는 아직 안 나간다. 내보내려면 아래 릴리스를 한다.

## 릴리스 (사용자에게 내보내기)
1. 버전을 정한다. 화면 · 버그만 고쳤으면 끝자리(2.2.0 → 2.2.1), 기능을 더했으면 가운데(2.2.0 → 2.3.0).
2. `scripts/release.sh start X.Y.Z` → `release/X.Y.Z` 브랜치와 `main` 으로 가는 PR이 생긴다.
3. PR 점검 빌드가 통과하면 **merge commit** 으로 머지한다: `gh pr merge <번호> --merge` (squash · rebase 금지. develop 으로 되돌려 합칠 때 꼬인다)
4. `scripts/release.sh finish X.Y.Z` → `vX.Y.Z` 태그가 올라가고, `main` 이 `develop` 에 합쳐진다.
5. `release` 워크플로가 서명 · 공증 · GitHub Release 를 만든다(10분 안팎). `gh run watch` 로 끝까지 보고, 실패하면 아래 「막혔을 때」.
6. 끝나면 사용자 앱이 30분 안에 「새 버전 설치」 알림을 띄운다. 메뉴바 「업데이트 확인」으로 바로 확인할 수 있다.

급한 수정은 `scripts/release.sh hotfix X.Y.Z` → 그 브랜치에 고친 것을 커밋 · push → 3~5번과 같다.

## 꼭 지킬 것
- **서명 인증서 · Secrets 는 다루지 않는다.** 저장소 Secrets(`MAC_CERT_P12` 등)는 인증서 주인(ESeungJun)만 넣고 바꾼다. 값을 읽거나 출력하거나, 로그에 찍히게 워크플로를 고치지 않는다. 사용자가 인증서 파일을 주려고 하면 받지 말고 docs/배포.md 를 안내한다.
- `.github/workflows/release.yml` 의 서명 · 공증 부분과 릴리스 파일 이름(`DrinkUpForest-mac.zip`)은 바꾸지 않는다. 앱 안 업데이트가 이 이름을 찾는다.
- 태그를 지우거나 옮기지 않는다. 잘못 나갔으면 다음 버전으로 고쳐서 다시 낸다.
- `main` 에 직접 push 하지 않는다.
- 화면(`widget/`)이 새 앱 기능을 써야 하면 `widget/app.json` 의 `minApp` 을 그 기능이 들어간 앱 버전으로 올린다. 낮은 앱은 새 화면을 받지 않고 옛 화면을 계속 쓴다.

## 막혔을 때 (release 워크플로)
| 로그 | 원인 | 할 일 |
|---|---|---|
| `Secrets … 가 없어요` | 서명 Secrets 미등록 | 인증서 주인(ESeungJun)에게 docs/배포.md 「처음 한 번」을 부탁한다 |
| 공증 `403` · `agreement` | Apple 개발자 약관 갱신 | 인증서 주인이 developer.apple.com 에서 약관에 동의한 뒤 `gh run rerun <id> --failed` |
| `태그 … 와 macos/VERSION … 이 달라요` | 버전 파일과 태그가 다름 | 태그를 지우지 말고 다음 버전으로 `start` 부터 다시 |
| `main 에 없는 커밋` | release PR 머지 전에 태그를 닮 | PR을 머지하고 다음 버전으로 다시 |
