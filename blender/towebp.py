# 렌더 PNG → 위젯용 WebP. 그림자가 이미지 가장자리에서 잘려 네모가 보이지 않게, 그림자만 가장자리로 갈수록 옅게 만든다.
import sys, os, numpy as np
from PIL import Image
src, dst = sys.argv[1], sys.argv[2]; os.makedirs(dst, exist_ok=True)
for f in sorted(os.listdir(src)):
    if not f.endswith(".png"): continue
    a = np.asarray(Image.open(os.path.join(src, f)).convert("RGBA")).astype(np.float32)
    h, w = a.shape[:2]
    y, x = np.mgrid[0:h, 0:w]
    d = np.minimum.reduce([x / w, (w - 1 - x) / w, y / h, (h - 1 - y) / h])
    fade = np.clip(d / .14, 0, 1); fade = fade * fade * (3 - 2 * fade)
    shadow = np.clip(1 - a[..., :3].max(-1) / 40, 0, 1)        # 거의 검은 픽셀 = 그림자
    a[..., 3] *= 1 - shadow * (1 - fade)
    Image.fromarray(a.clip(0, 255).astype(np.uint8)).save(os.path.join(dst, f[:-4] + ".webp"), quality=88, method=6)
    print(f)
