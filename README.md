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
