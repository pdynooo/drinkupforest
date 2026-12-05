# 숲 친구들: 메타볼로 녹여 붙인 클레이 피규어. forest.py 안에서 exec 된다.
from mathutils import Quaternion

VIS = .575                       # 메타볼 반지름 1의 실제 보이는 반지름
QF = Quaternion((0, 0, 1), -math.pi / 4)   # 요소의 x축 = 화면 앞(DEPTH), y축 = 화면 가로(VIEW)
_fam = [0]

def meta(c, parts, res=.008):
    """parts: (중심 Vector, (앞, 가로, 높이) 반지름[, 추가 회전 Quaternion])"""
    _fam[0] += 1
    name = "mb" + "abcdefghijklmnopqrstuvwxyz"[_fam[0] % 26] + "q" * (_fam[0] // 26)
    mb = bpy.data.metaballs.new(name); mb.resolution = .03; mb.render_resolution = res; mb.threshold = .6
    for p in parts:
        co, rr = p[0], p[1]; q = p[2] if len(p) > 2 else None
        e = mb.elements.new(type="ELLIPSOID"); e.co = co; e.radius = 1
        e.size_x, e.size_y, e.size_z = rr[0] / VIS, rr[1] / VIS, rr[2] / VIS
        e.rotation = (q @ QF) if q else QF
    o = bpy.data.objects.new(name, mb); COL.objects.link(o); mb.materials.append(c)
    return o

def gloss(c): return mat(c, rough=.12, coat=1)
def clay(c, sss=.12): return mat(c, rough=.5, coat=.15, sss=sss)
def ball(p, r, m): return obj(SPH, m, T(p) @ S(r, r, r))
def frame(base, k):
    Z = Vector((0, 0, 1))
    return lambda f, v, z: base + DEPTH * (f * k) + VIEW * (v * k) + Z * (z * k)

def eye(P, k, f, v, z, r, white=False):
    """카메라를 보는 반짝 눈"""
    p = P(f, v, z)
    if white:
        ball(p, r * k, gloss("#fbfbf6"))
        p = p + (DEPTH * .55 + Vector((0, 0, .1))) * (r * k)
        r = r * .55
    ball(p, r * k, gloss("#17110d"))
    ball(p + (DEPTH * .7 + Vector((0, 0, .45)) + VIEW * .2) * (r * k), r * .32 * k, mat("#ffffff", rough=.05, coat=1))

def curve_line(pts, radius, m, radii=None):
    cu = bpy.data.curves.new("ln", "CURVE"); cu.dimensions = "3D"; cu.bevel_depth = radius; cu.bevel_resolution = 6
    sp = cu.splines.new("POLY"); sp.points.add(len(pts) - 1)
    for i, p in enumerate(pts):
        sp.points[i].co = (*p, 1)
        if radii: sp.points[i].radius = radii[i]
    sp.use_smooth = True
    o = bpy.data.objects.new("ln", cu); COL.objects.link(o); cu.materials.append(m)
    return o

# ---------- 다람쥐: 앉아서 정면을 본다 ----------
def squirrel(base, k=1.0):
    P = frame(base, k)
    br, tail, cr, pk = clay("#9b5b37"), clay("#a8663f"), clay("#f4e8d6"), clay("#f2a6ab")
    meta(br, [(P(0, 0, .3), (.24 * k, .25 * k, .3 * k)), (P(.03, 0, .72), (.25 * k, .27 * k, .23 * k)),
              (P(.18, .09, .4), (.06 * k, .05 * k, .06 * k)), (P(.18, -.09, .4), (.06 * k, .05 * k, .06 * k)),
              (P(.15, .14, .04), (.1 * k, .07 * k, .05 * k)), (P(.15, -.14, .04), (.1 * k, .07 * k, .05 * k)),
              (P(0, .14, .97), (.05 * k, .06 * k, .11 * k), Quaternion(DEPTH, -.3)), (P(0, -.14, .97), (.05 * k, .06 * k, .11 * k), Quaternion(DEPTH, .3))])
    curl = [(-.24, .14, .16, .13), (-.33, .19, .33, .16), (-.37, .22, .53, .19), (-.33, .22, .74, .2), (-.21, .2, .88, .18), (-.08, .17, .93, .14), (.01, .15, .88, .1)]
    meta(tail, [(P(f, v, z), (r * k, r * k, r * k)) for f, v, z, r in curl])
    meta(cr, [(P(.12, 0, .3), (.14 * k, .17 * k, .21 * k)), (P(.16, .07, .65), (.11 * k, .1 * k, .09 * k)), (P(.16, -.07, .65), (.11 * k, .1 * k, .09 * k)), (P(.19, 0, .69), (.09 * k, .08 * k, .08 * k))])
    for sd in (-1, 1):
        obj(SPH, pk, T(P(.03, sd * .14, .99)) @ R(DEPTH, -sd * .3) @ S(.025 * k, .03 * k, .07 * k))
        eye(P, k, .24, sd * .11, .76, .05)
        obj(SPH, pk, T(P(.22, sd * .17, .64)) @ S(.02 * k, .045 * k, .03 * k))
    ball(P(.285, 0, .7), .022 * k, gloss("#3a2620"))

# ---------- 해달: 물 위에 등을 대고 눕는다 ----------
def otter(base, k=1.0):
    P = frame(base, k)
    br, cr = clay("#957659"), clay("#f1e3ce")
    tilt = Quaternion(DEPTH, .28)
    meta(br, [(P(0, .05, .14), (.22 * k, .4 * k, .17 * k), tilt), (P(.02, -.36, .3), (.22 * k, .23 * k, .21 * k)),
              (P(.1, .44, .26), (.07 * k, .07 * k, .08 * k)), (P(-.08, .44, .24), (.07 * k, .07 * k, .08 * k)),
              (P(.17, -.02, .3), (.05 * k, .05 * k, .05 * k)), (P(.17, .12, .3), (.05 * k, .05 * k, .05 * k)),
              (P(-.04, -.5, .44), (.05 * k, .05 * k, .05 * k)), (P(-.04, -.22, .44), (.05 * k, .05 * k, .05 * k))])
    meta(cr, [(P(.13, -.38, .3), (.12 * k, .17 * k, .14 * k)), (P(.07, .04, .22), (.13 * k, .27 * k, .09 * k), tilt)])
    for sd in (-1, 1):
        eye(P, k, .22, -.38 + sd * .085, .36, .04)
    obj(SPH, gloss("#1d1612"), T(P(.26, -.38, .3)) @ S(.035 * k, .045 * k, .028 * k))

# ---------- 개구리: 연잎 위에 앉는다 ----------
def frog(base, k=1.0):
    P = frame(base, k)
    g, lt, dk = clay("#8cc63f", .08), clay("#c4e27a", .08), gloss("#26331a")
    meta(g, [(P(0, 0, .2), (.28 * k, .32 * k, .2 * k)), (P(.05, 0, .36), (.25 * k, .33 * k, .19 * k)),
             (P(.05, .17, .52), (.1 * k, .1 * k, .1 * k)), (P(.05, -.17, .52), (.1 * k, .1 * k, .1 * k)),
             (P(.22, .17, .1), (.07 * k, .06 * k, .1 * k)), (P(.22, -.17, .1), (.07 * k, .06 * k, .1 * k)),
             (P(-.02, .3, .1), (.17 * k, .12 * k, .1 * k)), (P(-.02, -.3, .1), (.17 * k, .12 * k, .1 * k)),
             (P(.17, .38, .03), (.1 * k, .06 * k, .03 * k)), (P(.17, -.38, .03), (.1 * k, .06 * k, .03 * k))])
    meta(lt, [(P(.17, 0, .2), (.12 * k, .2 * k, .13 * k))])
    for sd in (-1, 1):
        eye(P, k, .12, sd * .17, .55, .07, white=True)
        ball(P(.27, sd * .21, .35), .025 * k, clay("#d8ef9c"))
    curve_line([P(.31, -.05, .36), P(.325, 0, .335), P(.31, .05, .36)], .008 * k, dk)

# ---------- 달팽이: 오른쪽으로 기어간다 ----------
def snail(base, k=1.0):
    P = frame(base, k)
    body, shell = clay("#e2c493", .15), mat("#a8673d", rough=.3, coat=.8)
    foot = [(-.5 + i * .1, .1 + .03 * min(i, 6) / 6) for i in range(9)]
    parts = [(P(0, v, r * .8), (.14 * k, r * k * 1.1, r * k)) for v, r in foot]
    parts += [(P(0, .34, .22), (.13 * k, .12 * k, .14 * k)), (P(0, .38, .38), (.14 * k, .13 * k, .14 * k)), (P(.0, .42, .52), (.15 * k, .15 * k, .15 * k))]
    for dv, tf in ((-.03, -.05), (.1, .05)):
        for i in range(7):
            t = i / 6
            parts.append((P(tf * t, .4 + dv * t, .62 + .22 * t), (.035 * k, .035 * k, .035 * k)))
        parts.append((P(tf, .4 + dv, .86), (.055 * k, .055 * k, .055 * k)))
    meta(body, parts)
    eye(P, k, .13, .5, .54, .035)
    # 껍데기: 둥근 몸통 + 앞면 소용돌이
    c = P(.0, -.08, .42)
    obj(SPH, shell, T(c) @ R("Z", -math.pi / 4) @ S(.2 * k, .32 * k, .32 * k))
    pts, radii = [], []
    for i in range(60):
        t = i / 59; a = t * math.pi * 3.4; rr = .27 * (1 - t * .9)
        pts.append(c + DEPTH * (.17 * k * (1 - t * .25)) + VIEW * (math.cos(a) * rr * k * .95) + Vector((0, 0, math.sin(a) * rr * k * .95)))
        radii.append(1 - t * .7)
    curve_line(pts, .05 * k, mat("#b97646", rough=.3, coat=.8), radii)
