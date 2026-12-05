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
ITEMS = [
 (.74, .58, "fan", "lime", 1.0, 3), (.30, .74, "tree", "mid", 1.0, 3), (.80, .28, "bush", "deep", 1.15, 3), (.58, .46, "flower", "mid", 1, 3),
 (.20, .30, "fern", "deep", 1.1, 3), (.92, .50, "grass", "lime", .9, 3), (.48, .88, "fan", "yellow", .85, 3), (.15, .60, "bush", "mid", .95, 3),
 (.66, .12, "fern", "mid", 1.15, 3), (.14, .16, "pine", "deep", 1.15, 3), (.32, .54, "flower", "mid", .9, 3), (.50, .20, "pine", "mid", .95, 3),
 (.42, .40, "fan", "lime", .75, 3), (.54, .64, "grass", "mid", .85, 3), (.95, .30, "fern", "lime", .85, 3), (.62, .36, "flower", "mid", .8, 3),
 (.36, .12, "bush", "lime", 1.05, 3), (.10, .86, "fern", "mid", .75, 3)]
POND = (.74, .80)

# 블렌더 좌표: Z 위. 화면 오른쪽 = (1,1,0), 화면 앞쪽(카메라 쪽) = (1,-1,0)
VIEW = Vector((1, 1, 0)).normalized()
DEPTH = Vector((1, -1, 0)).normalized()
def XY(u, v): return Vector(((u - .5) * 2.7, -(v - .5) * 2.7, 0))

# ---------- 장면 기본 ----------
bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene
sc.render.engine = "CYCLES"
sc.cycles.device = "CPU"
sc.cycles.samples = 384
sc.cycles.use_adaptive_sampling = True
sc.cycles.adaptive_threshold = 0.008
sc.cycles.use_denoising = False
pass
pass
sc.cycles.max_bounces = 6
sc.render.film_transparent = True
sc.render.resolution_x, sc.render.resolution_y = 960, 768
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
POND_C = XY(.70, .78)
BLOBS = [(0, 0, .58, .46), (-.05, -.36, .36, .34), (.1, .38, .32, .28)]   # (앞, 가로, 앞반지름, 가로반지름)
def pond_meta(z, rz, scale, c, coll_obj=False):
    parts = [(POND_C + DEPTH * f + VIEW * v + Vector((0, 0, z)), (a * scale, b * scale, rz)) for f, v, a, b in BLOBS]
    return meta(c, parts, res=.01)
# 잔디 면을 오목하게 눌러 연못 자리를 만든다: 마스크 이미지 → Displace
N_IMG, EXT = 384, 1.75
def smooth(e0, e1, x): t = clamp((x - e0) / (e1 - e0)); return t * t * (3 - 2 * t)
_img = bpy.data.images.new("pondmask", N_IMG, N_IMG, float_buffer=True)
_px = [0.0] * (N_IMG * N_IMG * 4)
for j in range(N_IMG):
    for i in range(N_IMG):
        x = (i / (N_IMG - 1) * 2 - 1) * EXT; y = (j / (N_IMG - 1) * 2 - 1) * EXT
        q = Vector((x, y, 0)) - POND_C; f = q.dot(DEPTH); v = q.dot(VIEW)
        d = min((math.sqrt(((f - bf) / ba) ** 2 + ((v - bv) / bb) ** 2) - 1) * min(ba, bb) for bf, bv, ba, bb in BLOBS)
        m = smooth(.09, -.09, d); k = (j * N_IMG + i) * 4
        _px[k] = _px[k + 1] = _px[k + 2] = m; _px[k + 3] = 1
_img.pixels = _px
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

CRACKS = [(-.6, .4, .5, .4), (.5, .3, .6, -.6), (.1, .9, .4, 1.1), (.9, -.4, .45, .3), (-.9, -.1, .4, -.9), (-.2, .2, .35, .2)]

def scene_state(r, w):
    for o in list(COL.objects): bpy.data.objects.remove(o, do_unlink=True)
    grass.material_slots[0].material = grass_mat(ramp(w, ["#8db05a", "#aab05a", "#c4a35e", "#c9ae86"]), ramp(w, ["#5b7440", "#76703e", "#8f7652", "#a88d68"]))
    soil.material_slots[0].material = mat(ramp(w, ["#8a5530", "#9a6a42", "#a88258"]), rough=.55, coat=.3)
    dome.material_slots[0].material = mat(dry("#c3d5c0", w * .9), rough=.3, coat=.6)
    if w > .45:
        cm = mat(mix("#5a4330", ramp(w, ["#8db05a", "#aab05a", "#c4a35e", "#c9ae86"]), 1 - clamp((w - .45) * 2.2) * .8), rough=.8, coat=0)
        for x, y, l, a in CRACKS:
            obj(SPH, cm, T((x, -y, .002)) @ R("Z", a) @ S(l / 2, .018, .006))
    N = len(ITEMS)
    for i, it in enumerate(ITEMS):
        k = clamp((r - i / N * .92) * N / 1.6)
        if k <= 0: continue
        u, v = it[0], it[1]
        lw = clamp(w * 1.25 - (1 - u * .5 - v * .5) * .2)
        build(it, k, lw, 1 if u > v else -1, ((i * 1.7) % .5) - .25)
    # 연못: 가뭄이면 수위가 내려가며 줄어들고 바닥 진흙이 드러난다
    wr = 1 - .8 * clamp(w * 1.1)
    if wr > .12:
        zt = -.07 - .05 * clamp(w)
        pond_meta(zt - .006, .012, .96 * wr, mat(mix("#8fe0ee", "#a9a987", w), rough=.05, coat=1))
        pond_meta(zt, .012, .84 * wr, mat(mix("#3a9fc4", "#8f9a70", w), rough=.03, coat=1))
    # 연잎: 홈이 파인 동그란 잎
    for i, (dv, df, rr, at) in enumerate([(-.22, .02, .17, .3), (.18, .14, .14, .6), (-.02, -.2, .12, .95)]):
        if r >= at:
            pad = POND_C + VIEW * (dv * max(wr, .45)) + DEPTH * (df * max(wr, .45))
            zp = (-.062 - .05 * clamp(w)) if wr > .12 else -.13
            lily(pad + Vector((0, 0, zp)), rr, dry("#6cc443", w * 1.2), i * 1.4 + .6)
    # 부들: 연못 뒤 가장자리에서 자란다
    for i, (dv, df, h, at) in enumerate([(.5, -.1, .95, .3), (.6, .06, .8, .6), (.4, .12, .68, .95)]):
        if r >= at:
            cattail(POND_C + VIEW * dv + DEPTH * (df - .3), h, w)
    if r == 0:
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
todo = ONLY or [(g, d) for g in (0, 33, 67, 100) for d in (0, 50, 100)]
for g, d in todo:
    scene_state(g / 100, d / 100)
    sc.render.filepath = os.path.join(OUT, "f_%d_%d.png" % (g, d))
    bpy.ops.render.render(write_still=True)
    print("DONE", g, d, flush=True)
