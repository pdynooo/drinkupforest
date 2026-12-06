# drink up forest

업무 중 물 마시기를 챙기는 맥 위젯. 메뉴바와 화면 위에 떠 있는 작은 섬 숲이 물을 마실수록 자라고, 오래 안 마시면 가뭄이 들어 말라 간다.

- `widget/index.html` — 위젯 페이지(Claude 아티팩트, 데스크톱 앱으로 설치). 기록은 브라우저 localStorage `water-widget-v1`.
- `blender/forest.py` — 숲 프레임 렌더러. `blender -b -P blender/forest.py -- OUTDIR [성장% 가뭄% ...]`. 인자가 없으면 30장(성장 0~9단계 = 0·11·22·…·100% × 가뭄 0·50·100%)을 `f_{성장}_{가뭄}.png`로 만든다.
- `blender/animals.py` — 메타볼 도우미(forest.py가 불러 씀). 캐릭터 모델은 지금은 쓰지 않는다.
- `blender/towebp.py` — 렌더 PNG를 `widget/frames/f_{성장}_{가뭄}.webp`로 바꾼다. `python3 blender/towebp.py OUTDIR widget/frames`
- 위젯은 「섬만 띄우기」(기본)와 카드 두 모드. 섬을 누르면 기본 컵만큼 기록, 마우스를 올리면 오늘 마신 양.
- `previews/` — 톤 확인용 테스트 렌더.

## 빠르게 렌더하기

apt로 설치한 Blender 4.0에는 디노이저(OIDN)가 없어서 샘플을 많이 써야 했다(한 장 약 3~4분). pip의 `bpy` 5.x에는 OIDN이 들어 있어서 샘플을 64로 줄이고 디노이저로 노이즈를 지운다(한 장 약 40초).

```
python3 -m venv bpyenv && bpyenv/bin/pip install bpy==5.3.0
SPP=64 DENOISE=1 RES=720 bpyenv/bin/python blender/forest.py -- OUTDIR [성장% 가뭄% ...]
```

`RES=720`은 720×576. 위젯 섬은 화면에서 340px 안팎이라 레티나(2배)에도 충분하다.

## Mac 앱 (Claude 없이 단독으로)

`mac/`은 위젯 페이지를 그대로 감싼 Electron 앱이다. 메뉴바(오늘 마신 양 · 컵 기록 메뉴), 화면 위에 떠 있는 섬, 알림, 단축키(⌥⇧W = 한 컵)가 된다. 기록은 앱 안에 저장된다.

### 받기 · 설치
1. 저장소 **Releases**에서 `Drink Up Forest-x.y.z-universal.dmg`를 받는다(태그를 푸시하면 자동으로 올라간다). 태그 전 빌드는 **Actions → mac app → 최근 실행 → Artifacts**에서 받는다.
2. dmg를 열고 앱을 「응용 프로그램」으로 끌어 놓는다.
3. 서명 · 공증을 하지 않은 앱이라 처음 한 번은 막힌다. 「응용 프로그램」에서 앱을 **우클릭 → 열기 → 열기**. 「손상되었다」고 나오면 터미널에서 한 번:
   `xattr -cr "/Applications/Drink Up Forest.app"`
4. 처음 열면 알림 권한을 허용한다. 창을 닫아도 메뉴바에 남고, 메뉴바 메뉴의 「종료」로 끈다.

### 직접 빌드 (Mac)
```
cd mac
npm install
npm start          # 바로 실행
npm run dist       # dist/에 .dmg · .zip
```
`npm run web`이 `../widget`을 앱 안(`web/`)으로 복사하므로, 위젯을 고치면 다시 빌드만 하면 된다.

### 새 버전 올리기
`mac/package.json`의 version을 올리고 같은 이름의 태그를 푸시한다: `git tag v1.0.1 && git push origin v1.0.1`

## 업데이트

- **화면(widget/)**: 앱이 켜질 때와 30분마다 GitHub `main`의 `widget/`을 받아 반영한다. 다시 설치할 필요가 없다. 메뉴바 「업데이트 확인」으로 바로 받을 수도 있다.
- **앱 자체(mac/)**: `mac/package.json` 버전이 올라가면 알림과 메뉴바 「새 앱 버전 받기」가 뜬다. 이때만 다시 설치한다.
- 새 화면이 새 앱 기능을 쓰면 `widget/app.json`의 `minApp`을 올린다. 앱이 그보다 낮으면 화면을 받지 않는다.
