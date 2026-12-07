# drink up forest

업무 중 물 마시기를 챙기는 맥 위젯. 메뉴바와 화면 위에 떠 있는 작은 섬 숲이 물을 마실수록 자라고, 오래 안 마시면 가뭄이 들어 말라 간다.

출근하면 카드나 메뉴바의 「출근」을 누른다. 그 시각부터 근무 + 점심 시간(기본 8 + 1시간) 뒤가 퇴근 시각이 되고, 물 알림 · 숲 마름이 그 시간에 맞춰지며, 퇴근 시각에 알림이 한 번 온다. 출근을 누르지 않은 날은 설정의 기본 업무 시간을 쓴다.

**받기**: [최신 릴리스](https://github.com/pdynooo/drinkupforest/releases/latest)에서
- 맥: `DrinkUpForest.dmg` (서명 · 공증된 맥 앱, 설치 뒤에는 앱이 스스로 업데이트)
- 갤럭시 폰: `DrinkUpForest-android.apk` (폰에서 받아 설치, 「출처를 알 수 없는 앱」 허용)
- 갤럭시 워치: `DrinkUpForest-wear.apk` (설치 방법: [docs/안드로이드.md](docs/안드로이드.md) 「설치」)

구글로 로그인하면 맥 · 폰 · 워치의 기록이 맞춰진다. 워치는 폰 앱 「워치 연결」에 워치의 6자리 코드를 넣어 로그인한다.

## 함께 작업하기 (어느 Claude 에서든)

이 저장소는 Claude 와 이야기하며 고치고 내보낸다. 맥의 Claude Code, 클라우드 claude.ai/code, 셸 없는 Claude 앱 어디서 작업해도 **같은 방법 · 같은 결과**가 나온다. 앱 서명 · 공증 · 배포를 GitHub Actions 한 곳에서 같은 인증서로 하기 때문이다(작업자는 인증서가 필요 없다).

- Claude 에게 처음 할 말: 「CLAUDE.md 읽고 시작해 줘」. Claude Code 는 [CLAUDE.md](CLAUDE.md) 를 저절로 읽는다. 지금 상태 · 환경별 방법 · 막혔을 때 할 일이 다 있다.
- 고치기: `develop` 에서 `feature/<이름>` → PR → 점검 빌드(`mac app`) 통과 → 머지
- 내보내기: `scripts/release.sh start X.Y.Z` → release PR 머지 → `scripts/release.sh finish X.Y.Z` (태그 push 가 안 되는 곳이면 Actions → release → Run workflow)
- 흐름 그림 · 서명 Secrets(인증서 주인만) · 저장소 권장 설정: [docs/배포.md](docs/배포.md)

| 브랜치 | 쓰임 |
|---|---|
| `main` | 사용자에게 나간 버전만 (release · hotfix PR 로만 바뀐다) |
| `develop` | 다음 릴리스를 모으는 곳 |
| `feature/*` · `release/X.Y.Z` · `hotfix/X.Y.Z` | 작업 · 릴리스 준비 · 급한 수정 |

## 파일

- `widget/index.html` — 위젯 페이지(Claude 아티팩트, 데스크톱 앱으로 설치). 기록은 브라우저 localStorage `water-widget-v1`.
- `blender/forest.py` — 숲 프레임 렌더러. `blender -b -P blender/forest.py -- OUTDIR [성장% 가뭄% ...]`. 인자가 없으면 30장(성장 0~9단계 = 0·11·22·…·100% × 가뭄 0·50·100%)을 `f_{성장}_{가뭄}.png`로 만든다.
- `blender/animals.py` — 메타볼 도우미(forest.py가 불러 씀). 캐릭터 모델은 지금은 쓰지 않는다.
- `blender/towebp.py` — 렌더 PNG를 `widget/frames/f_{성장}_{가뭄}.webp`로 바꾼다. `python3 blender/towebp.py OUTDIR widget/frames`
- 위젯은 「섬만 띄우기」(기본)와 카드 두 모드. 섬을 누르면 기본 컵만큼 기록, 마우스를 올리면 오늘 마신 양.
- `previews/` — 톤 확인용 테스트 렌더.
- `tests/widget/` — 위젯 계산 시험(출퇴근). `TZ=Asia/Seoul node --test tests/widget/*.test.mjs`
- `android/` — 갤럭시 폰(`phone`) · 워치(`wear`) 앱과 둘이 함께 쓰는 계산 · 동기화(`core`). 시험 `cd android && ./gradlew :core:test`. 설계 [docs/안드로이드.md](docs/안드로이드.md)
- `supabase/` — 서버 표 · 권한(`migrations/`)과 워치 연결 함수(`functions/watch-pair`). 설계 [docs/동기화.md](docs/동기화.md)

## 빠르게 렌더하기

apt로 설치한 Blender 4.0에는 디노이저(OIDN)가 없어서 샘플을 많이 써야 했다(한 장 약 3~4분). pip의 `bpy` 5.x에는 OIDN이 들어 있어서 샘플을 64로 줄이고 디노이저로 노이즈를 지운다(한 장 약 40초).

```
python3 -m venv bpyenv && bpyenv/bin/pip install bpy==5.3.0
SPP=64 DENOISE=1 RES=720 bpyenv/bin/python blender/forest.py -- OUTDIR [성장% 가뭄% ...]
```

`RES=720`은 720×576. 위젯 섬은 화면에서 340px 안팎이라 레티나(2배)에도 충분하다.

## Mac 앱 (Claude 없이 단독으로)

`macos/`는 위젯 페이지를 Mac에 들어 있는 WebKit으로 띄우는 Swift 앱이다(약 3MB, Apple 실리콘 · Intel 유니버설, macOS 12 이상). 메뉴바(오늘 마신 양 · 컵 기록 메뉴), 화면 위에 떠 있는 섬, 알림, 단축키(⌥⇧W = 한 컵)가 된다.

- `main.swift` — 창 · 메뉴바 · 알림 · 단축키 · 화면 자동 업데이트 · 앱 업데이트 설치
- `Updater.swift` — 버전 비교 · 새 앱 서명 확인(같은 Team ID · 번들 ID) · 앱 바꿔 끼우기. 시험은 `test/UpdaterTests.swift`
- 카드 창은 리퀴드 글래스: 창 뒤에 Mac 흐림 효과(NSVisualEffectView)를 깔고 페이지가 `window.setGlass`로 켠다(2.1+).
- `bridge.js` — 페이지에 `window.claude.use("desktop")`를 만들어 준다(아티팩트와 같은 API라 위젯을 고치지 않는다). 창 끌기(CSS `app-region`)도 여기서 흉내 낸다.
- `build.sh` — Mac에서 `./macos/build.sh` → `macos/dist/`에 .app · .zip · .dmg (ad-hoc 서명). `SIGN_IDENTITY` 를 주면 그 인증서로 서명한다. develop 에 push 하거나 PR을 열면 Actions(`mac app`)가 빌드하고 실제로 띄워 화면을 찍어 본다.
- `VERSION` — 앱 버전. `mac/package.json`은 예전 Electron 앱(1.x)이 새 버전을 알아보려고 읽는 파일이라 같이 올린다.

### 받기 · 설치
1. [최신 릴리스](https://github.com/pdynooo/drinkupforest/releases/latest)에서 `DrinkUpForest.dmg` 를 받는다.
2. dmg를 열어 앱을 「응용 프로그램」으로 끌어 놓는다. Developer ID 서명 · 공증된 앱이라 바로 열린다.
3. 처음 열면 알림 권한을 허용한다. 메뉴바 메뉴의 「종료」로 끈다.

2.1.1 이하(예전 ad-hoc 앱)를 쓰고 있으면 위처럼 한 번만 덮어 설치한다. 기록은 그대로 남는다.

## 업데이트 · 배포

- **배포**: git flow 로 `main` 에 릴리스를 합치고 `vX.Y.Z` 태그를 올리거나 Actions 에서 `release` 를 수동 실행하면, Actions 가 Developer ID 로 서명 · 공증해서 GitHub Release(`DrinkUpForest-mac.zip` · `DrinkUpForest.dmg`)를 만든다. 「함께 작업하기」 참고.
- **앱 자체**: 앱이 켜질 때와 30분마다 최신 릴리스를 확인한다. 새 버전이면 알림과 메뉴바 「새 버전 설치」가 뜨고, 누르면 내려받아 같은 개발자 서명인지 확인한 뒤 바꿔 끼우고 다시 연다.
- **화면(widget/)**: 최신 릴리스 태그의 `widget/` 을 받아 반영한다. 앱을 다시 설치할 필요가 없다. 메뉴바 「업데이트 확인」으로 바로 받을 수도 있다.
- 새 화면이 새 앱 기능을 쓰면 `widget/app.json`의 `minApp`을 올린다. 앱이 그보다 낮으면 화면을 받지 않는다.
