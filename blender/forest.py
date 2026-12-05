# 물 마시기 위젯 — 숲 섬 장면을 Cycles로 렌더링한다.
# blender -b -P forest.py -- OUTDIR [g d ...]
import bpy, bmesh, math, sys, os
from mathutils import Vector, Matrix

argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
OUT = argv[0] if argv else "/tmp/forest"
ONLY = [(int(argv[i]), int(argv[i + 1])) for i in range(1, len(argv) - 1, 2)]
os.makedirs(OUT, exist_ok=True)

clamp = lambda v, a=0, b=1: max(a, min(b, v))
def hx(h): return [int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)]
SAT = 1.1   # 전체 채도 보정(1 = 그대로)
def sat(h):
    c = hx(h); l = .3 * c[0] + .59 * c[1] + .11 * c[2]
    return [clamp(l + (v - l) * SAT) for v in c]
def tohex(c): return "#" + "".join("%02x" % round(clamp(v) * 255) for v in c)
def mix(a, b, t):
    A, B = hx(a), hx(b); t = clamp(t)
    return tohex([A[i] + (B[i] - A[i]) * t for i in range(3)])
def ramp(w, cols):
    n = len(cols) - 1; x = clamp(w) * n; i = min(n - 1, int(x))
    return mix(cols[i], cols[i + 1], x - i)
DRY = ["#b7b25c", "#c29b58", "#9c7952", "#80644a"]
def dry(c, w): return c if w <= 0 else ramp(w, [c] + DRY)
PAL = dict(deep="#3b7140", mid="#5f9a4a", lime="#98bd5a", yellow="#cad277", sage="#8eb27c")
# 단계: 0(맨땅) ~ 9(폭포 · 만개). 하루 9시간 근무를 기준으로 한 시간에 한 단계씩.
STAGES = 9
# (u, v, 종류, 색, 크기, 나타나는 단계)
# 가운데 대각선(뒤 바위 → 앞 연못)은 물길이라 비워 두고, 숲은 양옆에 둔다
ITEMS = [
 (.28, .78, "grass", "mid", .85, 1), (.95, .62, "grass", "lime", .85, 1), (.52, .18, "fern", "deep", 1.0, 1), (.36, .56, "fern", "deep", .9, 1),
 (.16, .48, "bush", "mid", .95, 2), (.78, .54, "fan", "lime", 1.0, 2), (.94, .60, "fern", "lime", .85, 2), (.04, .94, "fern", "mid", .75, 2),
 (.30, .62, "tree", "mid", 1.0, 3), (.86, .40, "bush", "deep", 1.0, 3), (.40, .76, "fan", "lime", .7, 3),
 (.62, .12, "pine", "deep", 1.1, 4), (.12, .64, "pine", "mid", 1.0, 4), (.46, .92, "fan", "yellow", .85, 4),
 (.70, .30, "tree", "deep", .95, 5), (.52, .38, "flower", "mid", .9, 5), (.34, .50, "flower", "mid", .85, 5),
 (.82, .12, "pine", "mid", .95, 6), (.10, .82, "pine", "deep", .95, 6), (.26, .92, "bush", "lime", .85, 6),
 (.94, .24, "pine", "deep", .85, 7), (.96, .06, "fern", "mid", .8, 7), (.62, .50, "flower", "mid", .8, 7),
 (.44, .62, "flower", "mid", .85, 8), (.97, .80, "fern", "mid", .7, 8), (.58, .26, "flower", "mid", .75, 8),
 (.20, .74, "flower", "mid", .75, 9), (.80, .66, "flower", "mid", .7, 9)]
# 시냇물(뒤 바위 폭포 아래 → 연못)과 연못에서 왼쪽 앞 가장자리로 흘러 떨어지는 물길
STREAM = [(.22, .22), (.32, .30), (.42, .43), (.52, .52), (.60, .62), (.66, .70)]
OUTFLOW = [(.70, .86), (.70, .96), (.70, 1.06)]
# 꽃밭: 마지막 두 단계에 잔디 위로 작은 꽃이 핀다
BLOOM = [(.20, .56), (.40, .82), (.56, .80), (.24, .86), (.36, .96), (.84, .78), (.96, .72), (.74, .20), (.90, .48), (.40, .30),
         (.06, .72), (.60, .40), (.98, .34), (.30, .42), (.82, .92), (.14, .96), (.48, .66), (.68, .44), (.86, .60), (.50, .30)]

# 블렌더 좌표: Z 위. 화면 오른쪽 = (1,1,0), 화면 앞쪽(카메라 쪽) = (1,-1,0)
VIEW = Vector((1, 1, 0)).normalized()
DEPTH = Vector((1, -1, 0)).normalized()
def XY(u, v): return Vector(((u - .5) * 2.7, -(v - .5) * 2.7, 0))

# ---------- 장면 기본 ----------
bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene
sc.render.engine = "CYCLES"
sc.cycles.device = "CPU"
# 빠른 렌더: 디노이저(OIDN)가 있는 Blender(pip bpy 5.x)면 샘플을 크게 줄이고 노이즈는 디노이저가 지운다
SPP = int(os.environ.get("SPP", "320")); DENOISE = os.environ.get("DENOISE", "0") == "1"
sc.cycles.samples = SPP
sc.cycles.use_adaptive_sampling = True
sc.cycles.adaptive_threshold = 0.008 if not DENOISE else 0.03
sc.cycles.use_denoising = DENOISE
if DENOISE:
    sc.cycles.denoiser = "OPENIMAGEDENOISE"
    try: sc.cycles.denoising_input_passes = "RGB_ALBEDO_NORMAL"
    except Exception: pass
sc.render.use_persistent_data = True
pass
pass
sc.cycles.max_bounces = 6
sc.render.film_transparent = True
RES = int(os.environ.get("RES", "960"))
sc.render.resolution_x, sc.render.resolution_y = RES, RES * 4 // 5
sc.render.image_settings.file_format = "PNG"
sc.render.image_settings.color_mode = "RGBA"
sc.view_settings.view_transform = "AgX"
try: sc.view_settings.look = "AgX - Base Contrast"
except Exception: pass

world = bpy.data.worlds.new("w"); sc.world = world; world.use_nodes = True
bg = world.node_tree.nodes["Background"]; bg.inputs[0].default_value = (0.62, 0.8, 1.0, 1); bg.inputs[1].default_value = 0.6

cam_data = bpy.data.cameras.new("cam"); cam_data.type = "ORTHO"; cam_data.ortho_scale = 5.5
cam = bpy.data.objects.new("cam", cam_data); sc.collection.objects.link(cam); sc.camera = cam
cam.location = (10, -10, 8.9)
cam.rotation_euler = (Vector((0, 0.0, -0.05)) - cam.location).to_track_quat("-Z", "Y").to_euler()
cam_data.shift_y = 0.04

def light(name, kind, loc, power, size, color=(1, 1, 1)):
    d = bpy.data.lights.new(name, kind); d.energy = power; d.color = color
    if kind == "AREA": d.size = size
    o = bpy.data.objects.new(name, d); o.location = loc; sc.collection.objects.link(o)
    o.rotation_euler = (Vector((0, 0, 0)) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
    return o
light("key", "AREA", (3.5, -1.5, 7.5), 1150, 4, (1, .92, .78))
light("fill", "AREA", (-5, -5, 3), 200, 6, (.72, .84, 1))
light("rim", "AREA", (-2, 5, 5), 260, 4)

MATS = {}
def mat(c, rough=.36, coat=.55, sss=.0):
    k = (c, rough, coat, sss)
    if k in MATS: return MATS[k]
    m = bpy.data.materials.new("m%d" % len(MATS)); m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*[v ** 2.2 for v in sat(c)], 1)
    b.inputs["Roughness"].default_value = rough
    for nm in ("Coat Weight", "Clearcoat"):
        if nm in b.inputs: b.inputs[nm].default_value = coat; break
    for nm in ("Coat Roughness", "Clearcoat Roughness"):
        if nm in b.inputs: b.inputs[nm].default_value = .18; break
    if sss and "Subsurface Weight" in b.inputs:
        b.inputs["Subsurface Weight"].default_value = sss
        b.inputs["Subsurface Radius"].default_value = (.05, .04, .03)
    MATS[k] = m; return m

def smooth_mesh(bm, name):
    me = bpy.data.meshes.new(name); bm.to_mesh(me); bm.free()
    for p in me.polygons: p.use_smooth = True
    me.materials.append(None)
    return me
def sphere_mesh():
    bm = bmesh.new(); bmesh.ops.create_uvsphere(bm, u_segments=40, v_segments=24, radius=1)
    return smooth_mesh(bm, "sph")
SPH = sphere_mesh()
CAPS = {}
def capsule_mesh(ratio):  # 반지름 1, 원통 길이 = ratio
    k = round(ratio, 2)
    if k in CAPS: return CAPS[k]
    bm = bmesh.new(); bmesh.ops.create_uvsphere(bm, u_segments=32, v_segments=24, radius=1)
    for v in bm.verts:
        if v.co.z > 1e-4: v.co.z += k
    bm.verts.ensure_lookup_table()
    for v in bm.verts: v.co.z += 1
    CAPS[k] = smooth_mesh(bm, "cap"); return CAPS[k]

COL = bpy.data.collections.new("dyn"); sc.collection.children.link(COL)
def obj(me, m, M, coll=None):
    o = bpy.data.objects.new("o", me); (coll or COL).objects.link(o)
    o.matrix_world = M
    o.material_slots[0].link = "OBJECT"; o.material_slots[0].material = m
    return o
T = Matrix.Translation
def R(axis, ang): return Matrix.Rotation(ang, 4, axis)
def S(x, y, z): return Matrix.Diagonal((x, y, z, 1))

# ---------- 바닥 타일 ----------
def slab(name, size, h, bevel, z_top, corner):
    bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1)
    bmesh.ops.scale(bm, vec=(size, size, h), verts=bm.verts)
    vert = [e for e in bm.edges if abs((e.verts[0].co - e.verts[1].co).normalized().z) > .9]
    bmesh.ops.bevel(bm, geom=vert, offset=corner, segments=14, affect="EDGES", profile=.5)
    me = bpy.data.meshes.new(name); bm.to_mesh(me); bm.free()
    o = bpy.data.objects.new(name, me); sc.collection.objects.link(o)
    o.location = (0, 0, z_top - h / 2)
    mb = o.modifiers.new("b", "BEVEL"); mb.width = bevel; mb.segments = 10; mb.limit_method = "ANGLE"; mb.angle_limit = math.radians(50)
    ms = o.modifiers.new("s", "SUBSURF"); ms.levels = 1; ms.render_levels = 2
    for p in me.polygons: p.use_smooth = True
    me.materials.append(None); o.material_slots[0].link = "OBJECT"
    return o
grass = slab("grass", 3.3, .34, .15, 0, .62)
soil = slab("soil", 3.2, .5, .12, -.3, .58)
catcher_me = bpy.data.meshes.new("c"); bm = bmesh.new(); bmesh.ops.create_grid(bm, x_segments=1, y_segments=1, size=8); bm.to_mesh(catcher_me); bm.free()
catcher = bpy.data.objects.new("catcher", catcher_me); sc.collection.objects.link(catcher); catcher.location = (0, 0, -.82); catcher.is_shadow_catcher = True
dome_bm = bmesh.new(); bmesh.ops.create_uvsphere(dome_bm, u_segments=48, v_segments=32, radius=1)
bmesh.ops.delete(dome_bm, geom=[v for v in dome_bm.verts if v.co.z < -0.02], context="VERTS")
dome_me = smooth_mesh(dome_bm, "dome")
dome = bpy.data.objects.new("dome", dome_me); sc.collection.objects.link(dome)
dome.matrix_world = T(XY(.3, .3) + Vector((0, 0, -.02))) @ S(.62, .62, .55)
dome.material_slots[0].link = "OBJECT"
dome.hide_render = True   # 하얀 돔은 뺀다(2026-12-05)

# ---------- 식물 ----------
def leaf(base, c, rx, ry, rz, tilt_side, tilt_depth=0.0, yaw=0.0):
    M = T(base) @ R("Z", yaw) @ R(DEPTH, tilt_side) @ R(VIEW, -tilt_depth) @ T((0, 0, rz * .92)) @ S(rx, ry, rz)
    return obj(SPH, mat(c), M)

def build(it, k, lw, side, yaw):
    u, v, t, cname, z, n = it
    base = XY(u, v)
    c = dry(PAL[cname], lw); s = z * 2.1 * (.4 + .6 * k); squash = 1 - .45 * lw; flop = lw * .75
    Ry = R("Z", yaw)
    view = (Ry @ VIEW.to_4d()).to_3d(); depth = (Ry @ DEPTH.to_4d()).to_3d()
    if t == "grass":
        # 끝이 둥근 가는 잎 6장이 바깥으로 휘어진다
        for i in range(5):
            a = (i / 4 - .5) * 2.0; L = (.3 + .12 * math.cos(a * 1.4)) * s * squash
            yaw2 = (i % 2) * .5 - .25
            dirv = (view * math.sin(a) + depth * (math.sin(yaw2) * .5)).normalized() if abs(a) > .05 else depth * .2
            pts, rad = [], []
            for j in range(11):
                tt = j / 10; out = (math.sin(a) * (.35 + flop * .8)) * tt * tt
                pts.append(base + view * (out * L + math.sin(a) * .02 * s) + depth * (yaw2 * .12 * tt * L) + Vector((0, 0, L * tt * (1 - .35 * abs(math.sin(a)) * tt) * (1 - flop * .6 * tt))))
                rad.append(max(.5, 1 - tt * .5) * (1 + .25 * math.sin(tt * math.pi)))
            curve_line(pts, .058 * s, mat(mix(c, "#ffffff", (i % 3) * .07) if i % 2 else c), rad)
            obj(SPH, mat(mix(c, "#ffffff", (i % 3) * .07) if i % 2 else c), T(pts[-1]) @ S(*(.03 * s,) * 3))
        return
    if t == "pine":
        trunk = mat(dry("#7a4b2c", lw * .5), rough=.5, coat=.3)
        obj(capsule_mesh(3), trunk, T(base) @ S(.045 * s, .045 * s, .045 * s))
        z = .14 * s; lean = side * lw * .25
        for i, (rad, hh) in enumerate([(.3, .34), (.24, .3), (.17, .28)]):
            r_ = rad * s * (1 - .3 * lw); h_ = hh * s * squash
            bm = bmesh.new(); bmesh.ops.create_cone(bm, cap_ends=True, segments=28, radius1=r_, radius2=r_ * .12, depth=h_)
            me = smooth_mesh(bm, "pine")
            o = obj(me, mat(mix(c, "#ffffff", i * .1)), T(base + view * (lean * z) + Vector((0, 0, z + h_ / 2))) @ R(depth, lean))
            ms = o.modifiers.new("s", "SUBSURF"); ms.levels = 1; ms.render_levels = 2
            z += h_ * .55
        return
    if t == "tree":
        trunk = mat(dry("#7a4b2c", lw * .5), rough=.5, coat=.3)
        th = .32 * s * squash
        obj(capsule_mesh(th / (.05 * s) - 2 if th / (.05 * s) > 2.2 else .2), trunk, T(base) @ R(depth, side * lw * .2) @ S(.05 * s, .05 * s, .05 * s))
        cz = th + .16 * s * (1 - .3 * lw); R0 = .2 * s * (1 - .35 * lw)
        cc = base + view * (side * lw * .08 * s) + Vector((0, 0, cz))
        meta(mat(c), [(cc, (R0, R0, R0 * .95)), (cc + view * (.15 * s) + Vector((0, 0, -.05 * s)), (R0 * .75,) * 3), (cc - view * (.14 * s) + Vector((0, 0, -.04 * s)), (R0 * .72,) * 3),
                      (cc + depth * (.1 * s) + Vector((0, 0, -.07 * s)), (R0 * .7,) * 3), (cc + Vector((0, 0, .12 * s)), (R0 * .7,) * 3)])
        return
    if t == "pill":
        hs = [1, .72, .52][:n]
        for i, h in enumerate(hs):
            r = .085 * s * (1 - .3 * lw); H = .62 * h * s * squash
            off = (i - (len(hs) - 1) / 2) * .16 * s
            p = base + view * off + depth * ((-.05 if i % 2 else .04) * s)
            tilt = (i - 1) * .1 + side * lw * .4
            M = T(p) @ R(depth, tilt) @ S(r, r, r)
            obj(capsule_mesh(max(.01, H - 2 * r) / r), mat(mix(c, "#ffffff", i * .12) if i else c), M)
    elif t == "fan":
        for i, a in enumerate([-1, -.5, 0, .5, 1]):
            L = (.24 if i == 2 else .21 if i % 2 else .16) * s * squash
            ang = a * (.95 + flop * .6) + (0 if a else side * flop)
            M = T(base) @ R(depth, ang) @ R(view, -((.25 if i % 2 else -.15) - flop * .3)) @ T((0, 0, L * .92)) @ S(.085 * s, .055 * s, L)
            obj(SPH, mat(mix(c, "#ffffff", .1) if i % 2 else c), M)
    elif t == "fern":
        for a, L, y in [(-.85, .11, 0), (.85, .11, 0), (-.6, .13, .1), (.6, .13, .1), (-.4, .11, .2), (.4, .11, .2)]:
            ang = a + math.copysign(flop, a); LL = L * s * squash
            M = T(base + Vector((0, 0, y * s * squash))) @ R(depth, ang) @ R(view, -(-.2 - flop * .3)) @ T((0, 0, LL * .92)) @ S(.06 * s, .045 * s, LL)
            obj(SPH, mat(mix(c, "#000000", .06)), M)
        LL = .2 * s * squash
        M = T(base) @ R(depth, side * flop * .6) @ T((0, 0, LL * .92)) @ S(.075 * s, .06 * s, LL)
        obj(SPH, mat(c), M)
    elif t == "bush":
        Rr = .2 * s * (1 - .25 * lw)
        for dx, dy, rr, dk, fwd in [(-.7, .7, .7, .08, 0), (.7, .75, .72, .04, 0), (0, 1, 1, 0, 0), (.1, .55, .6, 0, .6)]:
            p = base + view * (dx * Rr) + depth * (fwd * Rr) + Vector((0, 0, dy * Rr * squash))
            obj(SPH, mat(mix(c, "#000000", dk)), T(p) @ S(Rr * rr, Rr * rr, Rr * rr * squash))
    elif t == "flower":
        H = .4 * s * (1 - .3 * lw); bend = side * lw * .3
        top = base + view * bend + Vector((0, 0, H - lw * H * .35))
        mid = base + view * (bend * .2) + Vector((0, 0, H * .7))
        cu = bpy.data.curves.new("st", "CURVE"); cu.dimensions = "3D"; cu.bevel_depth = .016 * s; cu.bevel_resolution = 4
        sp = cu.splines.new("BEZIER"); sp.bezier_points.add(1)
        a, b = sp.bezier_points
        a.co, b.co = base, top
        a.handle_left, a.handle_right = base, base + (mid - base) * .8
        b.handle_left, b.handle_right = top + (mid - top) * .8, top
        co = bpy.data.objects.new("stem", cu); COL.objects.link(co); cu.materials.append(mat(dry("#4f8d5a", lw)))
        pc = mix("#fbe3ee", "#a9886a", lw * 1.1); keep = round(5 * (1 - clamp((lw - .35) / .5)))
        def qp(t): return base * (1 - t) ** 2 + mid * 2 * (1 - t) * t + top * t * t
        for i in range(5):
            if i < 5 - keep: continue
            p = qp(.4 + i * .15) + view * ((.045 if i % 2 else -.045) * s)
            for ox, oz, od in [(-.03, 0, 0), (.03, 0, 0), (0, .028, .01), (0, -.005, .03)]:
                q = p + view * (ox * s) + depth * (od * s) + Vector((0, 0, oz * s))
                obj(SPH, mat(pc, rough=.5, coat=.3, sss=.15), T(q) @ S(.032 * s, .032 * s, .032 * s))

# ---------- 연못: 잔디를 파낸 몽글몽글한 웅덩이 ----------
exec(open("/tmp/claude-0/s/321376371343/scratchpad/blend/animals.py").read())
# 배치: back(기본) = 뒤 모서리 바위에서 앞으로 / left = 왼쪽 모서리 바위에서 오른쪽 앞으로
LAYOUT = os.environ.get("LAYOUT", "back")
FWD, WID, POND_UV = DEPTH, VIEW, (.70, .78)
if LAYOUT == "left":
    # 바위 언덕은 왼쪽 뒤 가장자리 가운데, 폭포는 카메라 쪽으로 떨어지고 시냇물은 앞쪽을 따라 오른쪽 연못으로
    POND_UV = (.76, .64)
    STREAM = [(.25, .68), (.34, .77), (.46, .81), (.58, .80), (.68, .74), (.74, .68)]
    OUTFLOW = [(.90, .64), (.98, .64), (1.06, .64)]
    def _near_water(u, v):
        d = min(math.hypot(u - a, v - b) for a, b in STREAM)
        return d < .13 or math.hypot(u - POND_UV[0], v - POND_UV[1]) < .26 or (u < .32 and .34 < v < .8)
    # 큰 나무 · 덤불은 서로 붙지 않게 간격을 두고 오른쪽 뒤에 따로 놓는다
    BIG = [(.62, .20, "tree", "mid", .78, 3), (.88, .46, "tree", "deep", .72, 5), (.38, .10, "pine", "deep", .85, 4),
           (.86, .12, "pine", "mid", .8, 6), (.44, .38, "pine", "deep", .7, 7), (.30, .28, "bush", "lime", .85, 2)]
    ITEMS = [it for it in ITEMS if not _near_water(it[0], it[1]) and it[2] not in ("tree", "pine", "bush")
             and min(math.hypot(it[0] - b[0], it[1] - b[1]) for b in BIG) > .12] + BIG
    BLOOM = [(u, v) for u, v in BLOOM if not _near_water(u, v)] + [(.40, .66), (.56, .92), (.86, .86), (.30, .92), (.94, .50), (.62, .64)]
POND_C = XY(*POND_UV)
BLOBS = [(0, 0, .58, .46), (-.05, -.36, .36, .34), (.1, .38, .32, .28)]   # (앞, 가로, 앞반지름, 가로반지름)
def pond_meta(z, rz, scale, c, coll_obj=False):
    parts = [(POND_C + DEPTH * f + VIEW * v + Vector((0, 0, z)), (a * scale, b * scale, rz)) for f, v, a, b in BLOBS]
    return meta(c, parts, res=.01)
# 잔디 면을 오목하게 눌러 연못 · 물길 자리를 만든다: 마스크 이미지 → Displace (단계마다 다시 그린다)
N_IMG, EXT = 320, 1.75
def smooth(e0, e1, x): t = clamp((x - e0) / (e1 - e0)); return t * t * (3 - 2 * t)
def catmull(pts, n=10):
    P = [XY(u, v) for u, v in pts]; P = [P[0]] + P + [P[-1]]; out = []
    for i in range(1, len(P) - 2):
        a, b, c, d = P[i - 1], P[i], P[i + 1], P[i + 2]
        for j in range(n):
            t = j / n
            out.append(.5 * ((2 * b) + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (-a + 3 * b - 3 * c + d) * t ** 3))
    out.append(P[-2]); return out
def seg_dist(p, a, b):
    ab = b - a; t = clamp((p - a).dot(ab) / max(ab.dot(ab), 1e-9)); return (p - (a + ab * t)).length
_img = bpy.data.images.new("pondmask", N_IMG, N_IMG, float_buffer=True)
def paint_mask(pscale, channels):
    """channels: [(점 목록, 반폭, 깊이 0~1)]"""
    px = [0.0] * (N_IMG * N_IMG * 4)
    boxes = [(min(q.x for q in pts) - hw - .1, max(q.x for q in pts) + hw + .1, min(q.y for q in pts) - hw - .1, max(q.y for q in pts) + hw + .1) for pts, hw, dp in channels]
    for j in range(N_IMG):
        y = (j / (N_IMG - 1) * 2 - 1) * EXT
        for i in range(N_IMG):
            x = (i / (N_IMG - 1) * 2 - 1) * EXT
            q = Vector((x, y, 0)) - POND_C; f = q.dot(DEPTH); v = q.dot(VIEW)
            d = min((math.sqrt(((f - bf * pscale) / (ba * pscale)) ** 2 + ((v - bv * pscale) / (bb * pscale)) ** 2) - 1) * min(ba, bb) * pscale for bf, bv, ba, bb in BLOBS)
            m = smooth(.09, -.09, d)
            pt = Vector((x, y, 0))
            for (pts, hw, dp), (x0, x1, y0, y1) in zip(channels, boxes):
                if not (x0 < x < x1 and y0 < y < y1): continue
                dd = min(seg_dist(pt, pts[k], pts[k + 1]) for k in range(len(pts) - 1)) - hw
                m = max(m, smooth(.05, -.05, dd) * dp)
            k = (j * N_IMG + i) * 4
            px[k] = px[k + 1] = px[k + 2] = m; px[k + 3] = 1
    _img.pixels = px; _img.update()
_tex = bpy.data.textures.new("pondtex", "IMAGE"); _tex.image = _img; _tex.extension = "EXTEND"
_emp = bpy.data.objects.new("pondmap", None); sc.collection.objects.link(_emp); _emp.scale = (EXT, EXT, EXT)
for m in list(grass.modifiers): grass.modifiers.remove(m)
_m1 = grass.modifiers.new("b", "BEVEL"); _m1.width = .15; _m1.segments = 10; _m1.limit_method = "ANGLE"; _m1.angle_limit = math.radians(50)
_m2 = grass.modifiers.new("dense", "SUBSURF"); _m2.subdivision_type = "SIMPLE"; _m2.levels = 1; _m2.render_levels = 5
_m3 = grass.modifiers.new("pond", "DISPLACE"); _m3.texture = _tex; _m3.texture_coords = "OBJECT"; _m3.texture_coords_object = _emp
_m3.direction = "Z"; _m3.mid_level = 0; _m3.strength = -.15
_m4 = grass.modifiers.new("s", "SUBSURF"); _m4.levels = 1; _m4.render_levels = 1

# 잔디 재질: 패인 곳(낮은 곳)은 진흙색
GMATS = {}
def grass_mat(c, mud):
    k = (c, mud)
    if k in GMATS: return GMATS[k]
    m = mat(c, rough=.42, coat=.45); m = m.copy(); nt = m.node_tree
    b = nt.nodes["Principled BSDF"]
    geo = nt.nodes.new("ShaderNodeNewGeometry"); sep = nt.nodes.new("ShaderNodeSeparateXYZ"); rp = nt.nodes.new("ShaderNodeValToRGB")
    nt.links.new(geo.outputs["Position"], sep.inputs[0]); nt.links.new(sep.outputs["Z"], rp.inputs[0])
    rp.color_ramp.elements[0].position = 0.0; rp.color_ramp.elements[1].position = 1.0
    # 위치 Z를 -0.16~0 범위로 쓰기 위해 Map Range
    mr = nt.nodes.new("ShaderNodeMapRange"); mr.inputs["From Min"].default_value = -.13; mr.inputs["From Max"].default_value = -.04
    nt.links.new(sep.outputs["Z"], mr.inputs["Value"]); nt.links.new(mr.outputs["Result"], rp.inputs[0])
    rp.color_ramp.elements[0].color = (*[v ** 2.2 for v in sat(mud)], 1)
    rp.color_ramp.elements[1].color = (*[v ** 2.2 for v in sat(c)], 1)
    nt.links.new(rp.outputs["Color"], b.inputs["Base Color"])
    GMATS[k] = m; return m


def lily(p, r, c, rot):
    bm = bmesh.new(); n = 40; notch = .32
    verts = [bm.verts.new((0, 0, 0))]
    for i in range(n + 1):
        a = notch + (math.tau - 2 * notch) * i / n
        verts.append(bm.verts.new((math.cos(a), math.sin(a), 0)))
    for i in range(1, n + 1): bm.faces.new((verts[0], verts[i], verts[i + 1]))
    bm.faces.new((verts[0], verts[n + 1], verts[1])) if False else None
    ext = bmesh.ops.extrude_face_region(bm, geom=bm.faces[:])
    for v in [e for e in ext["geom"] if isinstance(e, bmesh.types.BMVert)]: v.co.z += 1
    me = smooth_mesh(bm, "lily")
    o = obj(me, mat(c, rough=.35, coat=.6), T(p) @ R("Z", rot) @ S(r, r, .022))
    mb = o.modifiers.new("b", "BEVEL"); mb.width = .4; mb.segments = 4; mb.limit_method = "ANGLE"
    return o

def cattail(base, h, w):
    lw = clamp(w * 1.2); bend = lw * .5
    stem_c, head_c = dry("#45a63c", lw), mix("#8a5532", "#6b4a33", lw)
    top = base + VIEW * (bend * h * .6) + Vector((0, 0, h * (1 - .3 * lw)))
    mid = base + Vector((0, 0, h * .6))
    pts = [base * (1 - t) ** 2 + mid * 2 * (1 - t) * t + top * t * t for t in [i / 12 for i in range(13)]]
    curve_line(pts, .026, mat(stem_c, rough=.4, coat=.5))
    d = (pts[-1] - pts[-3]).normalized()
    hp = pts[-1] - d * .02
    ang = Vector((0, 0, 1)).rotation_difference(d).to_matrix().to_4x4()
    obj(capsule_mesh(2.2), mat(head_c, rough=.45, coat=.4), T(hp) @ ang @ S(.065, .065, .065))
    obj(capsule_mesh(1.5), mat(head_c, rough=.45, coat=.4), T(hp + d * .27) @ ang @ S(.02, .02, .02))
    for sd, ln in ((-1, .7), (1, .55)):
        lp = base + VIEW * (sd * .05)
        tip = lp + VIEW * (sd * (.12 + lw * .2)) + Vector((0, 0, h * ln * (1 - .55 * lw)))
        pts = [lp * (1 - t) ** 2 + (lp + Vector((0, 0, h * ln * .6))) * 2 * (1 - t) * t + tip * t * t for t in [i / 10 for i in range(11)]]
        curve_line(pts, .034, mat(stem_c, rough=.4, coat=.5), [1 - i / 12 for i in range(11)])

def water_chain(pts, hw, z, c_band, c_in):
    """물길 위 물: 납작한 메타볼을 촘촘히 잇는다"""
    seq, acc = [pts[0]], 0
    for a, b in zip(pts, pts[1:]):
        acc += (b - a).length
        if acc >= .05: seq.append(b); acc = 0
    meta(c_band, [(p + Vector((0, 0, z - .006)), (hw * 1.25, hw * 1.25, .012)) for p in seq], res=.01)
    meta(c_in, [(p + Vector((0, 0, z)), (hw, hw, .012)) for p in seq], res=.01)

def sheet(pts, half, m, wdir=Vector((1, 0, 0))):
    """물줄기: 경로를 따라 폭이 있는 얇은 띠"""
    bm = bmesh.new(); rows = []
    for i, p in enumerate(pts):
        h = half * (1 + .25 * i / max(1, len(pts) - 1))
        rows.append((bm.verts.new(p - wdir * h), bm.verts.new(p + wdir * h)))
    for (a, b), (c, d) in zip(rows, rows[1:]): bm.faces.new((a, b, d, c))
    me = smooth_mesh(bm, "fall"); o = obj(me, m, Matrix.Identity(4))
    so = o.modifiers.new("t", "SOLIDIFY"); so.thickness = .035; so.offset = 0
    ss = o.modifiers.new("s", "SUBSURF"); ss.levels = 1; ss.render_levels = 2
    return o

def fall_path(top, bottom, out, n=14):
    """가장자리에서 살짝 앞으로 나왔다가 아래로 떨어지는 포물선"""
    pts = []
    for i in range(n + 1):
        t = i / n
        pts.append(top + out * (math.sin(t * math.pi / 2) * 1.0) + Vector((0, 0, (bottom.z - top.z) * t * t)) + (Vector((bottom.x, bottom.y, 0)) - Vector((top.x, top.y, 0)) - out) * t * t)
    return pts

def foam(p, r, n=7, seed=0):
    m = mat("#f4fbfc", rough=.25, coat=.8)
    for i in range(n):
        a = i / n * math.tau + seed; rr = r * (.55 + .45 * ((i * 37) % 10) / 10)
        q = p + Vector((math.cos(a) * r * .9, math.sin(a) * r * .9, rr * .2))
        obj(SPH, m, T(q) @ S(rr, rr, rr * .7))
    obj(SPH, m, T(p + Vector((0, 0, r * .25))) @ S(r * 1.1, r * 1.1, r * .8))

# 뒤 모서리 바위 언덕: (u, v, 반지름, 높이, 바닥 높이)
# 뒤 모서리 바위: 두 기둥 사이 틈에서 물이 흘러나온다. (u, v, 반지름, 높이, 바닥 높이)
ROCKS = [(.06, .26, .27, 1.1, 0), (.26, .06, .27, 1.1, 0), (.07, .25, .18, .45, .9), (.25, .07, .18, .45, .9),
         (.07, .07, .3, .78, 0), (.38, .04, .2, .52, 0), (.04, .40, .2, .48, 0), (.48, .02, .15, .32, 0), (.02, .52, .15, .3, 0),
         (.31, .17, .11, .16, 0), (.17, .31, .11, .15, 0)]
GAP, LEDGE = (.12, .12), .74
EDGE_FALL = False   # 섬 옆면으로 흘러내리는 폭포는 넣지 않는다(2026-12-06)
if LAYOUT == "left":
    ROCKS = [(.02, .65, .27, 1.1, 0), (.22, .45, .27, 1.1, 0), (.03, .64, .18, .45, .9), (.21, .46, .18, .45, .9),
             (.05, .50, .3, .78, 0), (.03, .30, .2, .52, 0), (.03, .84, .2, .46, 0), (.05, .18, .15, .32, 0), (.02, .96, .14, .28, 0),
             (.29, .58, .1, .15, 0), (.13, .72, .1, .14, 0)]
    GAP = (.12, .55)
ROCK_TOP = 1.3

from mathutils import Quaternion
def flow(path, widths, thick, c, q=None):
    """통통한 물줄기: 경로를 따라 겹친 납작한 메타볼. widths는 경로 비율별 반폭"""
    parts = []
    for i, p in enumerate(path):
        t = i / max(1, len(path) - 1); hw = widths[0] + (widths[1] - widths[0]) * t
        parts.append((p, (thick, hw, .055), q) if q else (p, (thick, hw, .055)))
    return meta(c, parts, res=.008)

def ripples(path, widths, off, every, q=None, side=None):
    """흐르는 물 위 하얀 물줄기 결: 폭 방향으로 몇 줄, 군데군데 끊어지게"""
    m = mat("#ffffff", rough=.2, coat=.8); side = side or VIEW
    for j, (o, a0, a1) in enumerate([(-.55, .1, .55), (.05, .3, .9), (.5, .05, .4), (-.2, .62, .95)]):
        parts = []
        for i, p in enumerate(path):
            t = i / max(1, len(path) - 1)
            if not (a0 <= t <= a1): continue
            hw = widths[0] + (widths[1] - widths[0]) * t
            parts.append((p + off + side * (o * hw), (.01, .01, .022)))
        if len(parts) > 2: meta(m, parts, res=.005)

def bubbles(p, r, spread, seed=0):
    m = mat("#f7fcfd", rough=.22, coat=.9)
    pts = [(0, 0, 1.0), (.9, .2, .7), (-.8, .4, .75), (.3, -.9, .6), (-.4, -.7, .55), (1.3, -.4, .45), (-1.3, -.2, .5), (.1, .9, .6), (.6, .8, .4)]
    for i, (x, y, k) in enumerate(pts):
        rr = r * k; a = seed
        q = p + spread[0] * (x * r) + spread[1] * (y * r) + Vector((0, 0, rr * .35))
        obj(SPH, m, T(q) @ S(rr, rr, rr * .8))

def fall_mat(top, mid, bot, fade=0.0, lip=0.0):
    """폭포 재질: 흐르는 방향(V)으로 색이 바뀌고, 세로로 늘인 노이즈가 하얀 물줄기 결을 만든다"""
    m = bpy.data.materials.new("fall%d" % len(MATS)); m.use_nodes = True; nt = m.node_tree; N = nt.nodes; L = nt.links.new
    b = N["Principled BSDF"]
    b.inputs["Roughness"].default_value = .12
    for nm in ("Coat Weight", "Clearcoat"):
        if nm in b.inputs: b.inputs[nm].default_value = .6; break
    uv = N.new("ShaderNodeUVMap"); sep = N.new("ShaderNodeSeparateXYZ"); L(uv.outputs[0], sep.inputs[0])
    g = N.new("ShaderNodeValToRGB"); L(sep.outputs["Y"], g.inputs[0])
    els = g.color_ramp.elements
    els[0].position, els[1].position = 0, 1
    lin = lambda h: (*[v ** 2.2 for v in sat(h)], 1)
    els[0].color = lin(top); els[1].color = lin(bot)
    e = els.new(.45); e.color = lin(mid)
    if lip: e2 = els.new(lip); e2.color = lin(mid); els[0].color = lin("#f2fbfd")
    # 세로 물줄기 결
    mp = N.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = (14, 1.6, 1); L(uv.outputs[0], mp.inputs[0])
    nz = N.new("ShaderNodeTexNoise"); nz.inputs["Scale"].default_value = 2.2; nz.inputs["Detail"].default_value = 3; L(mp.outputs[0], nz.inputs["Vector"])
    st = N.new("ShaderNodeValToRGB"); L(nz.outputs["Fac"], st.inputs[0])
    st.color_ramp.elements[0].position = .5; st.color_ramp.elements[1].position = .58
    mx = N.new("ShaderNodeMixRGB"); mx.inputs["Color2"].default_value = lin("#ffffff")
    L(st.outputs["Color"], mx.inputs["Fac"]); L(g.outputs["Color"], mx.inputs["Color1"])
    L(mx.outputs["Color"], b.inputs["Base Color"])
    if fade:   # 끝으로 갈수록 투명하게 사라진다
        mr = N.new("ShaderNodeMapRange"); mr.inputs["From Min"].default_value = 1 - fade; mr.inputs["From Max"].default_value = 1
        mr.inputs["To Min"].default_value = 1; mr.inputs["To Max"].default_value = 0
        L(sep.outputs["Y"], mr.inputs["Value"]); L(mr.outputs["Result"], b.inputs["Alpha"])
    return m

def fall_sheet(path, w0, w1, wdir, m, bulge=.018):
    """물줄기 띠: 가로로 살짝 볼록한 단면, UV(가로 u, 흐름 v)"""
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new(); cols = 7; rows = []
    for i, p in enumerate(path):
        t = i / (len(path) - 1)
        tan = (path[min(i + 1, len(path) - 1)] - path[max(i - 1, 0)]).normalized()
        nrm = tan.cross(wdir).normalized()
        hw = w0 + (w1 - w0) * t
        rows.append([bm.verts.new(p + wdir * (hw * (j / (cols - 1) * 2 - 1)) + nrm * (bulge * math.sin(j / (cols - 1) * math.pi))) for j in range(cols)])
    for i in range(len(rows) - 1):
        for j in range(cols - 1):
            f = bm.faces.new((rows[i][j], rows[i][j + 1], rows[i + 1][j + 1], rows[i + 1][j]))
            for lp, (uu, vv) in zip(f.loops, ((j, i), (j + 1, i), (j + 1, i + 1), (j, i + 1))):
                lp[uvl].uv = (uu / (cols - 1), vv / (len(rows) - 1))
    me = bpy.data.meshes.new("fall"); bm.to_mesh(me); bm.free()
    for pg in me.polygons: pg.use_smooth = True
    o = bpy.data.objects.new("fall", me); COL.objects.link(o); me.materials.append(m)
    so = o.modifiers.new("t", "SOLIDIFY"); so.thickness = .012; so.offset = 0
    ss = o.modifiers.new("s", "SUBSURF"); ss.levels = 1; ss.render_levels = 2
    return o

def splash(p, r, seed=0):
    """떨어진 자리의 하얀 물보라: 가운데 솟은 거품 + 둘레 고리"""
    m = mat("#f7fcfd", rough=.25, coat=.8)
    meta(m, [(p + Vector((0, 0, r * .25)), (r * .7, r * .7, r * .55))] +
            [(p + Vector((math.cos(a) * r * 1.05, math.sin(a) * r * 1.05, r * .08)), (r * .32, r * .32, r * .22)) for a in [k / 9 * math.tau + seed for k in range(9)]], res=.006)

def cascade(big, zt, w):
    """두 바위 기둥 사이 틈에서 앞으로 떨어지는 폭포 → 아래 작은 웅덩이"""
    gap = XY(*GAP)
    lipp = gap + FWD * .3 + Vector((0, 0, LEDGE))
    pool = gap + FWD * .5 + Vector((0, 0, zt + .015))
    path = []
    n = 22
    for i in range(n + 1):
        t = i / n
        hz = lipp.z + (pool.z - lipp.z) * t * t                 # 포물선으로 떨어진다
        hp = lipp + (pool - lipp) * (.15 * t + .85 * t ** 1.6)
        path.append(Vector((hp.x, hp.y, hz)) + FWD * (.06 * math.sin(t * math.pi)))
    m = fall_mat("#bfeaf4", "#8fd6ec", "#e9f8fc")
    fall_sheet(path, .045 + .03 * big, .075 + .05 * big, WID, m)
    # 틈 위 물웅덩이(물이 흘러나오는 곳)
    c = mat(mix("#8fd6ec", "#b9b49a", w), rough=.05, coat=1)
    meta(c, [(gap + FWD * (.1 + .07 * k) + Vector((0, 0, LEDGE - .01 - .005 * k)), (.08, .07 + .03 * big, .022)) for k in range(4)], res=.008)
    splash(pool + Vector((0, 0, .005)), .07 + .03 * big)

def edge_fall(zt, w):
    """연못 물이 앞 가장자리를 둥글게 넘어 흙벽 앞으로 떨어지고, 아래에서 옅어진다"""
    # 물길이 닿는 면: back 배치는 왼쪽 앞면(-y), left 배치는 오른쪽 앞면(+x)
    if LAYOUT == "left": out, cross, c0 = Vector((1, 0, 0)), Vector((0, 1, 0)), XY(*OUTFLOW[-1]).y
    else: out, cross, c0 = Vector((0, -1, 0)), Vector((1, 0, 0)), XY(*OUTFLOW[-1]).x
    path = []
    n = 26
    for i in range(n + 1):
        t = i / n
        if t < .22:
            a = t / .22 * math.pi / 2
            y = 1.48 + .22 * math.sin(a); z = zt + .012 - .09 * (1 - math.cos(a))
        else:
            tt = (t - .22) / .78; y = 1.70 + .05 * tt; z = zt - .08 - .62 * tt
        path.append(cross * c0 + out * y + Vector((0, 0, z)))
    m = fall_mat("#bfeaf4", "#8fd6ec", "#e9f8fc", fade=.3, lip=.12)
    fall_sheet(path, .15, .21, cross if LAYOUT == "left" else cross, m, .016)


def rocks(hk, w):
    cols = [dry("#b3ab9d", w * .4), dry("#c6bdac", w * .4), dry("#a09a90", w * .4)]
    for i, (u, v, r, h, z0) in enumerate(ROCKS):
        if z0 and hk < .9: continue
        p = XY(u, v); H = h * hk; Z = z0 * hk
        if H < .04: continue
        c = cols[i % 3]
        obj(SPH, mat(c, rough=.5, coat=.35), T(p + Vector((0, 0, Z - .03))) @ R("Z", i * .7) @ S(r, r * .88, H))
        obj(SPH, mat(mix(c, "#ffffff", .14), rough=.5, coat=.35), T(p + Vector((0, 0, Z + H * .45)) + DEPTH * (r * .18)) @ R("Z", i * 1.3) @ S(r * .7, r * .64, H * .55))
        if hk > .9 and i in (2, 3, 5, 6):   # 꼭대기 이끼
            obj(SPH, mat(dry(PAL["mid"], w), rough=.45, coat=.4), T(p + Vector((0, 0, Z + H * .9))) @ S(r * .55, r * .5, r * .18))

def bloom_flower(p, c, k):
    m = mat(c, rough=.5, coat=.3, sss=.15); r = .028 * k
    for a in range(5):
        aa = a / 5 * math.tau
        obj(SPH, m, T(p + Vector((math.cos(aa) * r, math.sin(aa) * r, .03 * k))) @ S(r * .8, r * .8, r * .45))
    obj(SPH, mat("#f6c64a", rough=.4, coat=.5), T(p + Vector((0, 0, .036 * k))) @ S(r * .55, r * .55, r * .4))
    leaf(p, PAL["mid"], .012 * k, .01 * k, .03 * k, -.4); leaf(p, PAL["lime"], .012 * k, .01 * k, .03 * k, .4)

CRACKS = [(-.6, .4, .5, .4), (.5, .3, .6, -.6), (.1, .9, .4, 1.1), (.9, -.4, .45, .3), (-.9, -.1, .4, -.9), (-.2, .2, .35, .2)]

def scene_state(r, w):
    st = round(r * STAGES)            # 0 ~ 9
    for o in list(COL.objects): bpy.data.objects.remove(o, do_unlink=True)
    wr = 1 - .8 * clamp(w * 1.1)      # 가뭄이면 물이 줄어든다
    pscale = .62 + .38 * clamp(st / 3)
    flow = 0 if st < 4 else .45 if st == 4 else .75 if st == 5 else 1.0
    sp, op = catmull(STREAM), catmull(OUTFLOW, 6)
    ch = []
    if flow: ch.append((sp, .07 + .06 * flow, .55))
    if st >= 8 and EDGE_FALL: ch.append((op, .14, .5))
    paint_mask(pscale, ch)
    grass.material_slots[0].material = grass_mat(ramp(w, ["#8db05a", "#aab05a", "#c4a35e", "#c9ae86"]), ramp(w, ["#5b7440", "#76703e", "#8f7652", "#a88d68"]))
    soil.material_slots[0].material = mat(ramp(w, ["#8a5530", "#9a6a42", "#a88258"]), rough=.55, coat=.3)
    if w > .45:
        cm = mat(mix("#5a4330", ramp(w, ["#8db05a", "#aab05a", "#c4a35e", "#c9ae86"]), 1 - clamp((w - .45) * 2.2) * .8), rough=.8, coat=0)
        for x, y, l, a in CRACKS:
            obj(SPH, cm, T((x, -y, .002)) @ R("Z", a) @ S(l / 2, .018, .006))
    # 식물: 나타나는 단계부터 두 단계에 걸쳐 자란다
    for i, it in enumerate(ITEMS):
        k = clamp((st - it[5] + 1) / 2)
        if k <= 0: continue
        u, v = it[0], it[1]
        lw = clamp(w * 1.25 - (1 - u * .5 - v * .5) * .2)
        build(it[:5] + (3,), k, lw, 1 if u > v else -1, ((i * 1.7) % .5) - .25)
    # 바위: 4단계 샘물 돌 → 6단계부터 뒤쪽 바위 언덕
    hk = 0 if st < 4 else .28 if st < 6 else .6 if st == 6 else 1.0
    if hk: rocks(hk, w)
    band, inner = mat(mix("#8fe0ee", "#a9a987", w), rough=.05, coat=1), mat(mix("#3a9fc4", "#8f9a70", w), rough=.03, coat=1)
    zt = -.07 - .05 * clamp(w)
    if wr > .12:
        pond_meta(zt - .006, .012, .96 * wr * pscale, band)
        pond_meta(zt, .012, .84 * wr * pscale, inner)
    if flow and wr > .3:
        water_chain(sp, (.06 + .05 * flow) * wr, zt + .01, band, inner)
    # 폭포: 7단계 가는 물줄기 → 8단계부터 굵게, 연못 앞 가장자리로도 떨어진다
    fm = mat(mix("#d2f2f8", "#b9b49a", w), rough=.08, coat=1)
    if st >= 7 and w < .4:
        big = 1 if st >= 8 else .5
        cascade(big, zt, w)
    if st >= 8 and EDGE_FALL:
        if wr > .3: water_chain(op, .12 * wr, zt + .01, band, inner)
        if w < .4: edge_fall(zt, w)
    # 연잎 · 부들
    for i, (dv, df, rr, at) in enumerate([(-.22, .02, .17, 3), (.18, .14, .14, 5), (-.02, -.2, .12, 8)]):
        if st >= at:
            pad = POND_C + VIEW * (dv * max(wr, .45) * pscale) + DEPTH * (df * max(wr, .45) * pscale)
            zp = (-.062 - .05 * clamp(w)) if wr > .12 else -.13
            lily(pad + Vector((0, 0, zp)), rr, dry("#6cc443", w * 1.2), i * 1.4 + .6)
    for i, (dv, df, h, at) in enumerate([(.78, -.12, .95, 4), (.9, .02, .8, 6), (.7, .1, .68, 8)]):
        if st >= at:
            off = VIEW * dv + DEPTH * (df - .3)
            if LAYOUT == "left": off = -DEPTH * dv + VIEW * (df - .3)
            cattail(POND_C + off, h, w)
    # 꽃밭: 8단계에 절반, 9단계에 전부
    if w < .7:
        cols = ["#f7a9be", "#f6d36a", "#c4aef2", "#f59f8b", "#f9c6d6"]
        nb = 0 if st < 8 else len(BLOOM) // 2 if st == 8 else len(BLOOM)
        for i, (u, v) in enumerate(BLOOM[:nb]):
            bloom_flower(XY(u, v), mix(cols[i % 5], "#b9a07a", w * 1.2), 2.2 - w * .6)
    if st == 0:
        for u, v in [(.5, .7), (.72, .5), (.3, .45)]:
            b = XY(u, v)
            leaf(b, dry(PAL["lime"], w), .03, .02, .06, -.5); leaf(b, dry(PAL["mid"], w), .03, .02, .06, .5)

if argv[1:2] == ["LINEUP"]:
    for o in (grass, soil, dome): o.hide_render = True
    catcher.location.z = 0
    cam_data.ortho_scale = 3.4; cam_data.shift_y = 0
    cam.location = Vector((10, -10, 8.9)) * 1 + Vector((0, 0, .45))
    cam.rotation_euler = (Vector((0, 0, .45)) - cam.location).to_track_quat("-Z", "Y").to_euler()
    sc.render.resolution_x, sc.render.resolution_y = 1280, 720
    sc.cycles.samples = 200
    frog(VIEW * -1.35, 1); snail(VIEW * -.45 + DEPTH * .1, 1); squirrel(VIEW * .45, 1); otter(VIEW * 1.4 + DEPTH * .1, 1)
    sc.render.filepath = os.path.join(OUT, "lineup.png"); bpy.ops.render.render(write_still=True); print("DONE lineup"); sys.exit(0)

# 인자는 퍼센트: 자람 r%, 가뭄 w%
GROW = [round(i * 100 / STAGES) for i in range(STAGES + 1)]   # 0, 11, 22, ... 100
todo = ONLY or [(g, d) for g in GROW for d in (0, 50, 100)]
for g, d in todo:
    scene_state(g / 100, d / 100)
    sc.render.filepath = os.path.join(OUT, "f_%d_%d.png" % (g, d))
    bpy.ops.render.render(write_still=True)
    print("DONE", g, d, flush=True)
