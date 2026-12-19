"""ARMADRILLO v2 chassis generator (Blender 5.x, units = mm, scene unit scale 0.001).

Axes: +X forward, +Y left, +Z up, ground at z = 0.
Naming: PRT_ = printed (PLA, Bambu A1 256 mm bed), BUY_ = bought part (placeholder),
        HW_ = screws / pins / bearings.
Re-run safe: deletes and rebuilds everything in the V2_* collections.

!! MEASURE YOUR TT MOTOR AND EDIT THE "TT" BLOCK BEFORE PRINTING !!
"""
import bpy, bmesh, math
from mathutils import Matrix, Vector

# ------------------------------------------------------------------ parameters
P      = 15.0                      # track pitch
NT     = 10                        # sprocket teeth
R      = P / (2 * math.sin(math.pi / NT))   # pitch radius (24.27)
L      = 225.0                     # sprocket centre distance (15 pitches -> 40 links)
TW     = 40.0                      # track width
PIN_Z  = 4.0                       # pin line height on bottom run (grouser face on ground)
AX_Z   = PIN_Z + R                 # sprocket axle height (28.27)
FR_IN  = 62.0                      # frame inner face |y|
FR_T   = 6.0                       # frame thickness
TC     = FR_IN + FR_T + 2 + TW / 2 # track centre |y| (90)
FR_LEN = 248.0                     # side frame length (fits 256 bed)
DECK_Z = 48.0                      # deck underside
DECK_T = 4.0
DECK_X = (-120.0, 120.0)
DECK_Y = FR_IN + FR_T              # deck half width (68)

# TT gear motor (typical "yellow TT 1:48" listing values) -- VERIFY WITH CALIPERS
TT = dict(gb_len=37.0, can_len=27.0, can_r=9.2, h=22.5, t=18.8,
          shaft_from_end=11.0, shaft_d=5.4, shaft_flat=3.7, shaft_out=9.5)
MOTOR_POCKET = 3.0                 # motor face recessed into frame so the shaft reaches the sprocket

ROAD_X = (-54.0, -18.0, 18.0, 54.0)       # outboard of the motor cans (cans end at |x| = 59.5)
WHEEL_R = 12.0
WHEEL_Z = PIN_Z + 2.5 + WHEEL_R    # rides on knuckle tops

DECK_SCREW_X = (-75.0, -20.0, 20.0, 75.0)   # clear of motor cradles so nuts fit under the flange
# ---- drill (user decision: massive, ~body width, ALWAYS ON from own 3.7 V 180 mAh LiPo + switch, NO driver)
DRILL_R   = 70.0                           # 140 mm cutter (v1 "2x" size)
DRILL_LEN = 128.0
HEAD_AX_Z = DRILL_R + 4.0                  # 4 mm floor clearance
DM = dict(d=36.0, len=40.0, shaft_d=2.3, shaft_out=10.0)   # "36x40" drill motor from v1 -- VERIFY
LIPO = (30.0, 20.0, 5.5)                   # 180 mAh 1S pouch (L x W x T) -- VERIFY
BAY_CL = 2.0                               # user rule: 2 mm push-in clearance around every board
CAM_TILT = 12.0                            # deg down: centre line just clears the drill top
SEG = 40

# ------------------------------------------------------------------ helpers
def coll(name):
    c = bpy.data.collections.get(name)
    if c is None:
        c = bpy.data.collections.new(name)
        bpy.context.scene.collection.children.link(c)
    return c

def wipe(names):
    for n in names:
        c = bpy.data.collections.get(n)
        if c:
            for o in list(c.objects):
                me = o.data if o.type == 'MESH' else None
                bpy.data.objects.remove(o, do_unlink=True)
                if me and me.users == 0:
                    bpy.data.meshes.remove(me)

def mat(name, rgb, metal=0.0, rough=0.5):
    m = bpy.data.materials.get(name) or bpy.data.materials.new(name)
    m.use_nodes = True
    b = next(n for n in m.node_tree.nodes if n.type == 'BSDF_PRINCIPLED')
    b.inputs['Base Color'].default_value = (*rgb, 1)
    b.inputs['Metallic'].default_value = metal
    b.inputs['Roughness'].default_value = rough
    m.diffuse_color = (*rgb, 1)
    return m

M = dict(
    pla=mat("V2_PLA_orange", (0.85, 0.32, 0.05)),
    pla2=mat("V2_PLA_grey", (0.18, 0.19, 0.21)),
    track=mat("V2_PLA_black", (0.03, 0.03, 0.035), rough=0.8),
    tt=mat("V2_TT_yellow", (0.95, 0.75, 0.05)),
    can=mat("V2_motor_can", (0.7, 0.7, 0.72), metal=1, rough=0.3),
    pcb=mat("V2_PCB_green", (0.02, 0.25, 0.08)),
    pcbb=mat("V2_PCB_blue", (0.02, 0.08, 0.35)),
    dark=mat("V2_component_dark", (0.05, 0.05, 0.05)),
    steel=mat("V2_steel", (0.75, 0.75, 0.78), metal=1, rough=0.25),
    led=mat("V2_LED", (1, 1, 0.9)),
)

def box(bm, mn, mx, rot=None, pivot=(0, 0, 0)):
    c = Vector([(a + b) / 2 for a, b in zip(mn, mx)])
    s = [b - a for a, b in zip(mn, mx)]
    m = Matrix.Translation(c) @ Matrix.Diagonal((*s, 1))
    if rot is not None:
        pv = Vector(pivot)
        m = Matrix.Translation(pv) @ rot @ Matrix.Translation(-pv) @ m
    bmesh.ops.create_cube(bm, size=1.0, matrix=m)

def cyl(bm, p0, p1, r, r2=None, segs=SEG):
    p0, p1 = Vector(p0), Vector(p1)
    d = p1 - p0
    q = Vector((0, 0, 1)).rotation_difference(d.normalized())
    m = Matrix.Translation((p0 + p1) / 2) @ q.to_matrix().to_4x4()
    bmesh.ops.create_cone(bm, cap_ends=True, segments=segs, radius1=r,
                          radius2=r if r2 is None else r2, depth=d.length, matrix=m)

def obj(name, bm, material, collection, matrix=None):
    me = bpy.data.meshes.new(name + "_mesh")
    bm.normal_update(); bm.to_mesh(me); bm.free()
    o = bpy.data.objects.new(name, me)
    o.data.materials.append(material)
    collection.objects.link(o)
    if matrix is not None:
        o.matrix_world = matrix
    return o

def cut(target, build_cutter):
    """Boolean-difference a cutter (built by callback into a bmesh) out of target, applied."""
    bm = bmesh.new(); build_cutter(bm)
    me = bpy.data.meshes.new("_cut"); bm.to_mesh(me); bm.free()
    c = bpy.data.objects.new("_cut", me)
    bpy.context.scene.collection.objects.link(c)
    c.matrix_world = target.matrix_world.copy()
    mod = target.modifiers.new("cut", 'BOOLEAN')
    mod.operation = 'DIFFERENCE'; mod.solver = 'EXACT'; mod.object = c
    mod.use_self = True            # parts are built from overlapping primitives -> union them first
    mod.use_hole_tolerant = True
    dg = bpy.context.evaluated_depsgraph_get()
    new = bpy.data.meshes.new_from_object(target.evaluated_get(dg))
    old = target.data
    target.modifiers.clear(); target.data = new
    new.name = old.name
    bpy.data.meshes.remove(old)
    bpy.data.objects.remove(c, do_unlink=True); bpy.data.meshes.remove(me)
    target["v2_solid"] = 1

def roty(deg):
    return Matrix.Rotation(math.radians(deg), 4, 'Y')

# ------------------------------------------------------------------ build
CP, CB, CH = "V2_printed", "V2_bought", "V2_hardware"
wipe([CP, CB, CH])
cp, cb, ch = coll(CP), coll(CB), coll(CH)

SIDES = (("L", 1), ("R", -1))

# ---------- track link (one shared mesh, local frame: u along chord, v across, w outward)
def link_mesh():
    bm = bmesh.new()
    KA = ((-20, -10.2), (0.2, 10))                             # knuckles at pin u=0
    KB = ((-10, -0.2), (10.2, 20))                             # knuckles at pin u=15
    CL = 2.5 + 0.4                                             # neighbour knuckle radius + running clearance
    box(bm, (CL, -TW/2, -1.5), (P - CL, TW/2, 1.5))           # plate core
    for v0, v1 in KA: box(bm, (0, v0, -1.5), (CL + 0.1, v1, 1.5))      # tabs into own knuckles
    for v0, v1 in KB: box(bm, (P - CL - 0.1, v0, -1.5), (P, v1, 1.5))
    box(bm, (5.5, -TW/2, 1.5), (9.5, TW/2, 4.0))              # grouser
    for v0, v1 in KA:
        cyl(bm, (0, v0, 0), (0, v1, 0), 2.5, segs=16)
    for v0, v1 in KB:
        cyl(bm, (P, v0, 0), (P, v1, 0), 2.5, segs=16)
        box(bm, (5.0, -2.5, -9.0), (10.0, 2.5, -1.5))             # centre guide horn
    me = bpy.data.meshes.new("PRT_track_link_mesh"); bm.to_mesh(me); bm.free()
    tmp = bpy.data.objects.new("PRT_track_link_master", me); cp.objects.link(tmp)
    tmp.data.materials.append(M['track'])
    def cutter(b):
        for vc in (-10, 10):                                  # sprocket tooth windows
            box(b, (4.0, vc - 3.2, -3), (11.0, vc + 3.2, 5))
        for u in (0, P):                                      # 1.9 mm pin bores
            cyl(b, (u, -21, 0), (u, 21, 0), 0.95, segs=12)
    cut(tmp, cutter)
    return tmp

def pin_positions():
    pts = []
    for k in range(16):                                         # bottom run, +x
        pts.append(Vector((-L/2 + P*k, PIN_Z)))
    for j in range(1, 5):                                       # front wrap
        a = math.radians(-90 + 36*j)
        pts.append(Vector((L/2 + R*math.cos(a), AX_Z + R*math.sin(a))))
    for k in range(16):                                         # top run, -x
        pts.append(Vector((L/2 - P*k, AX_Z + R)))
    for j in range(1, 5):                                       # rear wrap
        a = math.radians(90 + 36*j)
        pts.append(Vector((-L/2 + R*math.cos(a), AX_Z + R*math.sin(a))))
    return pts

link_master = link_mesh()
pins = pin_positions()
assert len(pins) == 40
for side, s in SIDES:
    hw = bmesh.new()
    for i in range(40):
        a, b = pins[i], pins[(i + 1) % 40]
        d = (b - a).normalized()
        u = Vector((d.x, 0, d.y)); w = Vector((d.y, 0, -d.x)); v = w.cross(u)
        m = Matrix((u, v, w)).transposed().to_4x4()
        m.translation = Vector((a.x, s*TC, a.y))
        o = bpy.data.objects.new(f"PRT_track_link_{side}_{i:02d}", link_master.data)
        cp.objects.link(o); o.matrix_world = m
        cyl(hw, (a.x, s*TC - TW/2, a.y), (a.x, s*TC + TW/2, a.y), 0.875, segs=8)
    obj(f"HW_track_pins_{side}_1.75filament", hw, M['steel'], ch)
bpy.data.objects.remove(link_master)

# ---------- sprockets (rear fixed, front on tension slot)
def dshaft(b, x, z, y0, y1, d=None, flat=None, cl=0.1, segs=32):
    """Double-flat (TT style) bore prism along Y: circle d+2cl clipped to |dz| <= flat/2+cl."""
    d = TT['shaft_d'] if d is None else d
    flat = TT['shaft_flat'] if flat is None else flat
    r, h = d/2 + cl, flat/2 + cl
    pts = []
    for k in range(segs):
        a = 2*math.pi*k/segs
        px, pz = r*math.cos(a), r*math.sin(a)
        pts.append((px, max(-h, min(h, pz))))
    ring0 = [b.verts.new((x + px, y0, z + pz)) for px, pz in pts]
    ring1 = [b.verts.new((x + px, y1, z + pz)) for px, pz in pts]
    for k in range(segs):
        b.faces.new((ring0[k], ring0[(k+1) % segs], ring1[(k+1) % segs], ring1[k]))
    b.faces.new(ring0[::-1]); b.faces.new(ring1)
    bmesh.ops.recalc_face_normals(b, faces=b.faces[-(segs+2):])

def teeth(bm, x, ya, yb):
    for j in range(NT):
        bb = bmesh.new()
        box(bb, (20.0, min(ya, yb), -2.6), (27.6, max(ya, yb), 2.6))
        bmesh.ops.transform(bb, matrix=Matrix.Translation((x, 0, AX_Z)) @ roty(-36*j), verts=bb.verts)
        tm = bpy.data.meshes.new("_t"); bb.to_mesh(tm); bb.free(); bm.from_mesh(tm); bpy.data.meshes.remove(tm)

SPK_SCREWS = (90.0, 270.0)       # 180 deg apart = exactly 5 teeth, so the two rings always index correctly
def sprocket(name, x, s):
    """Two pieces, each printed with its toothed ring flat on the bed (no overhangs):
       A (inner): hub + drum + ring 1, carries the D-bore and M2 clamp.  B (outer): drum + ring 2.
       Joined by 2x M3 axial screws."""
    yA0, yA1 = FR_IN + FR_T + 0.5, TC - 10 + 2.5        # 68.5 .. 82.5
    yB1 = TC + 10 + 2.5                                  # 102.5
    bm = bmesh.new()
    cyl(bm, (x, s*yA0, AX_Z), (x, s*(FR_IN + FR_T + 7), AX_Z), 7.5)
    cyl(bm, (x, s*yA0, AX_Z), (x, s*yA1, AX_Z), 13.0)
    cyl(bm, (x, s*(yA1 - 5), AX_Z), (x, s*yA1, AX_Z), 21.0)
    teeth(bm, x, s*(yA1 - 5), s*yA1)
    A = obj(name + "_A_inner", bm, M['pla2'], cp)
    def cutA(b):
        dshaft(b, x, AX_Z, s*(FR_IN + FR_T - 1), s*(FR_IN + FR_T + 9))
        cyl(b, (x, s*(FR_IN + FR_T + 4), AX_Z), (x, s*(FR_IN + FR_T + 4), AX_Z + 9), 0.8, segs=12)   # M2 clamp
        for ang in SPK_SCREWS:
            px, pz = 9.5*math.cos(math.radians(ang)), 9.5*math.sin(math.radians(ang))
            cyl(b, (x + px, s*(yA1 - 12), AX_Z + pz), (x + px, s*(yA1 + 1), AX_Z + pz), 1.3, segs=12)  # M3 self-tap
    cut(A, cutA)
    bm = bmesh.new()
    cyl(bm, (x, s*yA1, AX_Z), (x, s*yB1, AX_Z), 13.0)
    cyl(bm, (x, s*(yB1 - 5), AX_Z), (x, s*yB1, AX_Z), 21.0)
    teeth(bm, x, s*(yB1 - 5), s*yB1)
    B = obj(name + "_B_outer", bm, M['pla2'], cp)
    def cutB(b):
        cyl(b, (x, s*(yA1 - 1), AX_Z), (x, s*(yB1 + 1), AX_Z), 3.5, segs=24)              # shaft-end clearance
        for ang in SPK_SCREWS:
            px, pz = 9.5*math.cos(math.radians(ang)), 9.5*math.sin(math.radians(ang))
            cyl(b, (x + px, s*(yA1 - 1), AX_Z + pz), (x + px, s*(yB1 + 1), AX_Z + pz), 1.7, segs=12)   # M3 clearance
            cyl(b, (x + px, s*(yB1 - 3), AX_Z + pz), (x + px, s*(yB1 + 1), AX_Z + pz), 3.0, segs=16)   # head counterbore
    cut(B, cutB)

for side, s in SIDES:
    sprocket(f"PRT_drive_sprocket_rear_{side}", -L/2, s)
    sprocket(f"PRT_drive_sprocket_front_{side}", L/2, s)

# ---------- road wheels (twin disc straddling guide horn) + top return roller
for side, s in SIDES:
    hw = bmesh.new()
    for i, x in enumerate(ROAD_X):
        # split into two identical halves (disc + half hub, printed disc-face down) + a spacer tube:
        # a one-piece twin wheel has an unsupported flat ring in every orientation.
        for half, (d0, d1, h0, h1) in (("inner", (-16, -4, -4, 0)), ("outer", (4, 16, 0, 4))):
            bm = bmesh.new()
            cyl(bm, (x, s*(TC + d0), WHEEL_Z), (x, s*(TC + d1), WHEEL_Z), WHEEL_R)
            cyl(bm, (x, s*(TC + h0), WHEEL_Z), (x, s*(TC + h1), WHEEL_Z), 4.0)
            o = obj(f"PRT_road_wheel_{side}_{i}_{half}", bm, M['pla2'], cp)
            cut(o, lambda b, x=x: cyl(b, (x, s*(FR_IN), WHEEL_Z), (x, s*(TC + 20), WHEEL_Z), 1.7, segs=12))
        bm = bmesh.new()
        cyl(bm, (x, s*(FR_IN + FR_T + 0.3), WHEEL_Z), (x, s*(TC - 16), WHEEL_Z), 4.0)          # spacer (0.3 running gap)
        o = obj(f"PRT_road_wheel_spacer_{side}_{i}", bm, M['pla2'], cp)
        cut(o, lambda b, x=x: cyl(b, (x, s*(FR_IN), WHEEL_Z), (x, s*(TC + 20), WHEEL_Z), 1.7, segs=12))
        cyl(hw, (x, s*(FR_IN - 3), WHEEL_Z), (x, s*(TC + 18), WHEEL_Z), 1.5, segs=12)        # M3x50
        cyl(hw, (x, s*(FR_IN - 5), WHEEL_Z), (x, s*(FR_IN - 3), WHEEL_Z), 2.75, segs=6)       # head
    bm = bmesh.new()
    rz = AX_Z + R - 2.5 - 6.2
    cyl(bm, (0, s*(FR_IN + FR_T + 1), rz), (0, s*(TC - 4), rz), 6.0)
    o = obj(f"PRT_return_roller_{side}", bm, M['pla2'], cp)
    cut(o, lambda b: cyl(b, (0, s*FR_IN, rz), (0, s*TC, rz), 1.7, segs=12))
    cyl(hw, (0, s*(FR_IN - 3), rz), (0, s*(TC - 3), rz), 1.5, segs=12)
    obj(f"HW_axle_screws_M3_{side}", hw, M['steel'], ch)

# ---------- TT motors, cradles, encoders
def tt_motor(name, x, s, inward):
    """Shaft axis along Y at (x, AX_Z). Body extends toward robot centre (inward = -1 for front)."""
    bm = bmesh.new()
    y_face = s*(FR_IN + MOTOR_POCKET)          # outer face of gearbox (in frame pocket)
    y_in = y_face - s*TT['t']
    ys = sorted((y_face, y_in))
    x0 = x - inward*TT['shaft_from_end']
    x1 = x0 + inward*TT['gb_len']
    box(bm, (min(x0, x1), ys[0], AX_Z - TT['h']/2), (max(x0, x1), ys[1], AX_Z + TT['h']/2))
    o1 = obj(name + "_gearbox", bm, M['tt'], cb)
    bm = bmesh.new()
    yc = (ys[0] + ys[1]) / 2
    cyl(bm, (x1, yc, AX_Z), (x1 + inward*TT['can_len'], yc, AX_Z), TT['can_r'])
    obj(name + "_can", bm, M['can'], cb)
    bm = bmesh.new()
    cyl(bm, (x, y_face + s*TT['shaft_out'], AX_Z), (x, y_in - s*TT['shaft_out'], AX_Z), TT['shaft_d']/2, segs=16)
    obj(name + "_shaft", bm, M['steel'], cb)
    return x0, x1, ys

def add_rot(target, build, matrix):
    """Build geometry into a temp bmesh, transform it, merge into target bmesh."""
    bb = bmesh.new(); build(bb)
    bmesh.ops.transform(bb, matrix=matrix, verts=bb.verts)
    tm = bpy.data.meshes.new("_tmp"); bb.to_mesh(tm); bb.free(); target.from_mesh(tm); bpy.data.meshes.remove(tm)

def cradle_and_encoder(tag, x, s, inward, x0, x1, ys, slotted):
    """Cradle = top/bottom straps + inner back plate + two encoder sensor sleeves (one print).
    Sensors sit on the inner/lower side of the disc: clear of deck, mast and head housing.
    Quadrature: second sensor 29.25 deg (= 3.25 slot periods) below the first."""
    xa, xb = sorted((x0, x1))
    y_back = ys[0] if s > 0 else ys[1]                  # gearbox inner face
    yb0, yb1 = sorted((y_back, y_back - s*2.5))        # back plate
    zt, zb = AX_Z + TT['h']/2, AX_Z - TT['h']/2
    y_disc = y_back - s*5.0
    yd0, yd1 = sorted((y_disc, y_disc - s*1.6))
    a1 = 0.0 if inward > 0 else 180.0
    angs = (a1, a1 - inward*29.25)
    rot = lambda ang: Matrix.Translation((x, 0, AX_Z)) @ roty(-ang)
    y_plate_in = y_back - s*2.2
    hy0, hy1 = sorted((y_plate_in, y_disc - s*(1.6 + 5.5)))
    sensor_shape = lambda b: (box(b, (11.0, yd0 - 4.5, -3.0), (24.0, yd0 - 1.0, 3.0)),
                              box(b, (11.0, yd1 + 1.0, -3.0), (24.0, yd1 + 4.5, 3.0)),
                              box(b, (19.0, yd0 - 4.5, -3.0), (24.0, yd1 + 4.5, 3.0)))
    bm = bmesh.new()
    for z0, z1 in ((zt, zt + 2.5), (zb - 2.5, zb)):
        box(bm, (xa + 4, min(yb0, s*FR_IN), z0), (xb - 2, max(yb1, s*FR_IN), z1))
    box(bm, (xa + 4, yb0, zb - 2.5), (xb - 2, yb1, zt + 2.5))
    for ang in angs:                                     # sensor sleeves
        add_rot(bm, lambda b: box(b, (11.0, hy0, -4.5), (27.0, hy1, 4.5)), rot(ang))
    o = obj(f"PRT_motor_cradle_{tag}" + ("_tension" if slotted else ""), bm, M['pla'], cp)
    def cutter(b):
        cyl(b, (x, yb0 - 2, AX_Z), (x, yb1 + 2, AX_Z), 5.5, segs=24)                 # shaft/hub window
        cyl(b, (x, yd0 - 0.7, AX_Z), (x, yd1 + 0.7, AX_Z), 17.5, segs=48)           # disc running slot
        for ang in angs:                                                             # sensor pockets
            add_rot(b, lambda bb: box(bb, (10.0, yd0 - 4.7, -3.2), (24.2, yd1 + 4.7, 3.2)), rot(ang))
    cut(o, cutter)
    # encoder disc (40 slots) on the inner shaft end
    bm = bmesh.new()
    cyl(bm, (x, y_disc, AX_Z), (x, y_disc - s*1.6, AX_Z), 16.0, segs=80)
    cyl(bm, (x, y_disc, AX_Z), (x, y_disc - s*5.5, AX_Z), 5.0, segs=24)
    d = obj(f"PRT_encoder_disc_{tag}", bm, M['pla2'], cp)
    def slots(b):
        for k in range(40):
            add_rot(b, lambda bb: box(bb, (12.0, yd0 - 1, -0.9), (14.5, yd1 + 1, 0.9)),
                    Matrix.Translation((x, 0, AX_Z)) @ roty(k*9))
        dshaft(b, x, AX_Z, y_disc + s, y_disc - s*7)
    cut(d, slots)
    bm = bmesh.new()
    for ang in angs:
        add_rot(bm, sensor_shape, rot(ang))
    obj(f"BUY_ir_slot_sensor_x2_{tag}", bm, M['dark'], cb)

for side, s in SIDES:
    for end, x, inward in (("rear", -L/2, 1), ("front", L/2, -1)):
        tag = f"{end}_{side}"
        x0, x1, ys = tt_motor(f"BUY_TT_motor_{tag}", x, s, inward)
        cradle_and_encoder(tag, x, s, inward, x0, x1, ys, slotted=(end == "front"))

# ---------- side frames (C-channel, one piece, 248 mm)
for side, s in SIDES:
    bm = bmesh.new()
    y0, y1 = sorted((s*FR_IN, s*(FR_IN + FR_T)))
    box(bm, (-FR_LEN/2, y0, 6.0), (FR_LEN/2, y1, DECK_Z))                       # web
    f0, f1 = sorted((s*(FR_IN - 6), s*(FR_IN + FR_T)))
    box(bm, (-FR_LEN/2, f0, DECK_Z - 4), (FR_LEN/2, f1, DECK_Z))                # top flange
    box(bm, (-FR_LEN/2 + 20, f0, 6.0), (FR_LEN/2 - 20, f1, 10.0))               # bottom flange
    for x in (-L/2, L/2):                                                        # axle bosses
        cyl(bm, (x, y0, AX_Z), (x, y1, AX_Z), 13)   # r13 -> frame 251 mm, fits 256 bed square-on
    o = obj(f"PRT_side_frame_{side}", bm, M['pla'], cp)
    def cutter(b, s=s, y0=y0, y1=y1):
        # rear: round shaft hole; front: tension slot +-4 mm
        cyl(b, (-L/2, y0 - 1, AX_Z), (-L/2, y1 + 1, AX_Z), 4.5)
        box(b, (L/2 - 4, y0 - 1, AX_Z - 4.5), (L/2 + 4, y1 + 1, AX_Z + 4.5))
        # motor face pockets
        for x, inward in ((-L/2, 1), (L/2, -1)):
            xa = x - inward*TT['shaft_from_end']; xb = xa + inward*(TT['gb_len'] + TT['can_len'])
            slack = 4.3 if inward < 0 else 0.3                                   # front pocket allows tension travel
            pa, pb = sorted((s*(FR_IN - 0.01), s*(FR_IN + MOTOR_POCKET)))
            box(b, (min(xa, xb) - slack, pa, AX_Z - TT['h']/2 - 0.3), (max(xa, xb) + slack, pb, AX_Z + TT['h']/2 + 0.3))
        for x in ROAD_X + (0.0,):
            z = WHEEL_Z if x != 0.0 else AX_Z + R - 8.7
            cyl(b, (x, y0 - 1, z), (x, y1 + 1, z), 1.7, segs=12)
        for x in DECK_SCREW_X:                                                   # deck screws: M3 + nut under flange
            cyl(b, (x, s*(FR_IN - 3), DECK_Z - 12), (x, s*(FR_IN - 3), DECK_Z + 1), 1.7, segs=12)
        for x in (-36, 0, 36):                                                   # lightening windows (between axles)
            box(b, (x - 10 if x else x - 8, y0 - 1, 12), (x + 10 if x else x + 8, y1 + 1, 30))
    cut(o, cutter)

# ---------- deck with integrated push-in bays (2 mm clearance) -------------------------------
TOP = DECK_Z + DECK_T
PI = dict(cx=22.0, cy=0.0, w=85.0, d=56.0)                 # Pi 5: front half, near the camera
PI_X0, PI_Y0 = PI['cx'] - PI['w']/2, PI['cy'] - PI['d']/2
pi_holes = [(PI_X0 + 3.5 + dx, PI_Y0 + 3.5 + dy) for dx in (0, 58) for dy in (0, 49)]
ESP = dict(cx=-70.0, cy=0.0, w=55.0, d=28.0, ledge=15.0)   # ESP32 WROOM board (user: 55x28x13), rear
DRV = dict(w=20.3, d=12.7, ledge=12.0)                    # DRV8833 carrier, pins down
DRV_POS = ((-70.0, 42.0), (-70.0, -42.0))                 # one per side, rear
IMU = dict(cx=0.0, cy=-48.0, w=21.0, d=16.0, ledge=10.0)  # GY-521 at the track mid-point (x = 0)
WALL = 2.0

def bay(bm, cx, cy, w, d, h, ledge=None):
    """Open-top bay: inner = part + 2 mm each side. Optional end ledges hold a pins-down board at `ledge`."""
    iw, idp = w + 2*BAY_CL, d + 2*BAY_CL
    x0, x1, y0, y1 = cx - iw/2, cx + iw/2, cy - idp/2, cy + idp/2
    box(bm, (x0 - WALL, y0 - WALL, TOP), (x1 + WALL, y0, TOP + h))
    box(bm, (x0 - WALL, y1, TOP), (x1 + WALL, y1 + WALL, TOP + h))
    box(bm, (x0 - WALL, y0, TOP), (x0, y1, TOP + h))
    box(bm, (x1, y0, TOP), (x1 + WALL, y1, TOP + h))
    if ledge is not None:   # ledges under the board's short ends, inside the clearance gap
        box(bm, (x0, y0, TOP), (x0 + BAY_CL + 2.0, y1, TOP + ledge))
        box(bm, (x1 - BAY_CL - 2.0, y0, TOP), (x1, y1, TOP + ledge))
    return x0, x1, y0, y1

bm = bmesh.new()
box(bm, (DECK_X[0], -DECK_Y, DECK_Z), (DECK_X[1], DECK_Y, TOP))
# (no underside ribs: they would make the deck print as bridges; bay walls stiffen it instead)
bay(bm, PI['cx'], PI['cy'], PI['w'], PI['d'], 6.0)
for x, y in pi_holes:
    cyl(bm, (x, y, TOP), (x, y, TOP + 3), 3.0, segs=16)                               # Pi standoffs
esp_b = bay(bm, ESP['cx'], ESP['cy'], ESP['w'], ESP['d'], ESP['ledge'] + 4, ESP['ledge'])
for cx, cy in DRV_POS:
    bay(bm, cx, cy, DRV['w'], DRV['d'], DRV['ledge'] + 3, DRV['ledge'])
bay(bm, IMU['cx'], IMU['cy'], IMU['d'], IMU['w'], IMU['ledge'] + 3, IMU['ledge'])   # rotated 90 deg
deck = obj("PRT_deck_with_bays", bm, M['pla'], cp)

DM_X1 = 128.0                         # drill motor front face
DM_X0 = DM_X1 - DM['len']
MOUNT_X = (70.0, 142.0)
mount_screws = [(76.0, 26.0), (76.0, -26.0), (114.0, 26.0), (114.0, -26.0)]   # all on the deck (ends x 120)
cap_screws = [(137.0, 22.0), (137.0, -22.0)]                                  # bearing cap -> mount base
MAST_X = (-120.0, -114.0)
mast_screws = [(-108.0, 18.0), (-108.0, -18.0)]
clamp_screws = [(-112.0, -50.0), (-96.0, -50.0)]
def deck_cut(b):
    for s in (1, -1):
        for x in DECK_SCREW_X:
            cyl(b, (x, s*(FR_IN - 3), DECK_Z - 6), (x, s*(FR_IN - 3), TOP + 30), 1.7, segs=12)
        for xs in (-100.0, 100.0):                                                    # motor + encoder cable slots
            box(b, (xs - 10, s*38 - 4, DECK_Z - 6), (xs + 10, s*38 + 4, TOP + 1))
    for x, y in pi_holes:
        cyl(b, (x, y, DECK_Z - 6), (x, y, TOP + 4), 1.35, segs=12)                   # M2.5 self-tap
    for x, y in mount_screws + mast_screws + clamp_screws:
        cyl(b, (x, y, DECK_Z - 6), (x, y, TOP + 1), 1.7, segs=12)
    box(b, (-60, -8, DECK_Z - 6), (-44, 8, TOP + 1))                                  # wires up into ESP32 bay
    box(b, (PI_X0 + 10, -8, DECK_Z - 6), (PI_X0 + 26, 8, TOP + 1))                    # wires up into Pi bay
    # wire notches in bay walls (towards neighbours)
    box(b, (esp_b[1] - 1, -6, TOP + 2), (esp_b[1] + WALL + 1, 6, TOP + 30))
    box(b, (PI_X0 - BAY_CL - WALL - 1, PI_Y0, TOP + 0.01), (PI_X0 - BAY_CL + 1, PI_Y0 + PI['d'], TOP + 30))   # open for USB/ETH plugs
    box(b, (PI_X0 + 66, PI_Y0 - BAY_CL - WALL - 1, TOP + 0.01), (PI_X0 + 82, PI_Y0 - BAY_CL + 1, TOP + 30))  # USB-C plug
    for cx, cy in DRV_POS:
        yi = cy - (DRV['d']/2 + BAY_CL + WALL/2) * (1 if cy > 0 else -1)
        box(b, (cx - 5, yi - WALL, TOP + 2), (cx + 5, yi + WALL, TOP + 30))
    box(b, (IMU['cx'] - 5, IMU['cy'] + IMU['w']/2 + BAY_CL - 1, TOP + 2), (IMU['cx'] + 5, IMU['cy'] + IMU['w']/2 + BAY_CL + WALL + 1, TOP + 30))
cut(deck, deck_cut)

# ---------- bought boards, modelled from datasheet outlines --------------------------------
def part(name, build, material):
    bm = bmesh.new(); build(bm); return obj(name, bm, material, cb)

def pi5(b):
    z = TOP + 3
    box(b, (PI_X0, PI_Y0, z), (PI_X0 + 85, PI_Y0 + 56, z + 1.6))
pz = TOP + 3 + 1.6
part("BUY_raspberry_pi_5_pcb", pi5, M['pcb'])
part("BUY_raspberry_pi_5_usb_eth", lambda b: (
    box(b, (PI_X0 - 2.5, PI_Y0 + 2.0, pz), (PI_X0 + 15.0, PI_Y0 + 15.5, pz + 16.0)),     # ethernet (rear edge)
    box(b, (PI_X0 - 2.5, PI_Y0 + 20.5, pz), (PI_X0 + 15.0, PI_Y0 + 34.0, pz + 16.0)),    # USB 3 pair
    box(b, (PI_X0 - 2.5, PI_Y0 + 38.5, pz), (PI_X0 + 15.0, PI_Y0 + 52.0, pz + 16.0))), M['can'])   # USB 2 pair
part("BUY_raspberry_pi_5_gpio_header", lambda b: box(b, (PI_X0 + 27.0, PI_Y0 + 50.0, pz), (PI_X0 + 78.0, PI_Y0 + 55.0, pz + 8.5)), M['dark'])
part("BUY_raspberry_pi_5_active_cooler", lambda b: (
    box(b, (PI_X0 + 22.0, PI_Y0 + 6.0, pz + 2.0), (PI_X0 + 77.0, PI_Y0 + 46.0, pz + 4.5)),
    cyl(b, (PI_X0 + 52.0, PI_Y0 + 26.0, pz + 4.5), (PI_X0 + 52.0, PI_Y0 + 26.0, pz + 9.5), 15.0)), M['can'])
part("BUY_raspberry_pi_5_csi_ports", lambda b: (
    box(b, (PI_X0 + 77.0, PI_Y0 + 12.0, pz), (PI_X0 + 82.0, PI_Y0 + 28.0, pz + 3.0)),
    box(b, (PI_X0 + 77.0, PI_Y0 + 32.0, pz), (PI_X0 + 82.0, PI_Y0 + 48.0, pz + 3.0))), M['dark'])
part("BUY_raspberry_pi_5_usbc_power", lambda b: box(b, (PI_X0 + 69.5, PI_Y0 - 1.5, pz), (PI_X0 + 78.5, PI_Y0 + 6.0, pz + 3.3)), M['can'])

ez = TOP + ESP['ledge']
EX0, EY0 = ESP['cx'] - ESP['w']/2, ESP['cy'] - ESP['d']/2
part("BUY_esp32_wroom_board", lambda b: box(b, (EX0, EY0, ez), (EX0 + ESP['w'], EY0 + ESP['d'], ez + 1.6)), M['dark'])
part("BUY_esp32_wroom_module_can", lambda b: box(b, (EX0 + ESP['w'] - 25.5, EY0 + 5.0, ez + 1.6), (EX0 + ESP['w'], EY0 + 23.0, ez + 4.7)), M['can'])
part("BUY_esp32_microusb", lambda b: box(b, (EX0 - 1.0, EY0 + 10.0, ez + 1.6), (EX0 + 5.0, EY0 + 18.0, ez + 4.6)), M['can'])
part("BUY_esp32_pin_headers_down", lambda b: (
    box(b, (EX0 + 5, EY0 + 0.5, ez - 8.5), (EX0 + 50, EY0 + 3.0, ez)),
    box(b, (EX0 + 5, EY0 + ESP['d'] - 3.0, ez - 8.5), (EX0 + 50, EY0 + ESP['d'] - 0.5, ez))), M['dark'])
for i, (cx, cy) in enumerate(DRV_POS):
    side = "left" if cy > 0 else "right"
    dz = TOP + DRV['ledge']
    part(f"BUY_drv8833_{side}_pcb", lambda b, cx=cx, cy=cy, dz=dz: box(b, (cx - DRV['w']/2, cy - DRV['d']/2, dz), (cx + DRV['w']/2, cy + DRV['d']/2, dz + 1.6)), M['pcbb'])
    part(f"BUY_drv8833_{side}_chip", lambda b, cx=cx, cy=cy, dz=dz: box(b, (cx - 2.5, cy - 2.0, dz + 1.6), (cx + 2.5, cy + 2.0, dz + 2.6)), M['dark'])
iz = TOP + IMU['ledge']
part("BUY_mpu6050_gy521_pcb", lambda b: box(b, (IMU['cx'] - IMU['d']/2, IMU['cy'] - IMU['w']/2, iz), (IMU['cx'] + IMU['d']/2, IMU['cy'] + IMU['w']/2, iz + 1.6)), M['pcbb'])
part("BUY_mpu6050_chip", lambda b: box(b, (IMU['cx'] - 2, IMU['cy'] - 2, iz + 1.6), (IMU['cx'] + 2, IMU['cy'] + 2, iz + 2.5)), M['dark'])

# ---------- rear gas mast: MQ-4 only, sensor OUTSIDE, PCB slides down into grooved rails ------
bm = bmesh.new()
box(bm, (MAST_X[0], -25, TOP), (MAST_X[0] + 18, 25, TOP + 3))                     # foot
box(bm, (MAST_X[0], -25, TOP), (MAST_X[1], 25, TOP + 52))                        # upright
for y in (-25, 22):                                                             # gussets
    bb = bmesh.new()
    v = [bb.verts.new(q) for q in ((MAST_X[1], y, TOP + 3), (MAST_X[0] + 18, y, TOP + 3), (MAST_X[1], y, TOP + 40),
                                     (MAST_X[1], y + 3, TOP + 3), (MAST_X[0] + 18, y + 3, TOP + 3), (MAST_X[1], y + 3, TOP + 40))]
    bb.faces.new((v[0], v[2], v[1])); bb.faces.new((v[3], v[4], v[5]))
    bb.faces.new((v[0], v[1], v[4], v[3])); bb.faces.new((v[1], v[2], v[5], v[4])); bb.faces.new((v[2], v[0], v[3], v[5]))
    tm = bpy.data.meshes.new("_g"); bb.to_mesh(tm); bb.free(); bm.from_mesh(tm); bpy.data.meshes.remove(tm)
for y0, y1 in ((-21.0, -16.2), (16.2, 21.0)):                                    # rails (PCB 32 wide)
    box(bm, (MAST_X[0] - 7, y0, TOP), (MAST_X[0], y1, TOP + 52))                 # rails grow from the foot
mast = obj("PRT_gas_mast_mq4", bm, M['pla'], cp)
def mast_cut(b):
    for y0, y1 in ((-16.6, -15.0), (15.0, 16.6)):                                 # PCB grooves (1.6 + 0.4)
        box(b, (MAST_X[0] - 5.0, y0 - 0.2, TOP + 16), (MAST_X[0] - 3.0, y1 + 0.2, TOP + 53))
    box(b, (MAST_X[0] - 1, -8, TOP + 22), (MAST_X[1] + 1, 8, TOP + 34))           # header / wire pass
    for x, y in mast_screws:
        cyl(b, (x, y, TOP - 1), (x, y, TOP + 4), 1.7, segs=12)
cut(mast, mast_cut)
mx = MAST_X[0] - 4.0
part("BUY_mq4_pcb", lambda b: box(b, (mx - 1.6, -16, TOP + 20), (mx, 16, TOP + 42)), M['pcbb'])
part("BUY_mq4_sensor_can", lambda b: cyl(b, (mx - 1.6, 0, TOP + 31), (mx - 17.0, 0, TOP + 31), 10.0), M['can'])

# wall-adapter cable strain relief (user: everything except the drill runs from a wall adapter)
bm = bmesh.new()
box(bm, (-118.0, -58.0, TOP), (-90.0, -42.0, TOP + 9.0))
cl = obj("PRT_cable_strain_relief", bm, M['pla'], cp)
def clamp_cut(b):
    cyl(b, (-120, -50, TOP + 4.0), (-88, -50, TOP + 4.0), 3.0)                    # 5.5 mm DC cable
    for x, y in clamp_screws:
        cyl(b, (x, y, TOP - 1), (x, y, TOP + 10), 1.7, segs=12)
cut(cl, clamp_cut)
part("BUY_wall_adapter_cable", lambda b: cyl(b, (-200, -50, TOP + 4.0), (-92, -50, TOP + 4.0), 2.75), M['dark'])

# ---------- front: drill motor mount + 608 bearing + LiPo/switch + camera mast (one print) ----
MX0, MX1 = MOUNT_X
bm = bmesh.new()
box(bm, (MX0, -32, TOP), (MX1, 32, TOP + 6))                                      # base plate (6 mm: carries the drill)
box(bm, (DM_X0 + 2, -24, TOP), (DM_X1 - 2, 24, HEAD_AX_Z + 25))                    # motor block (bore + clamp slot cut below)
box(bm, (DM_X1 - 2, -24, TOP), (DM_X1 + 4, 24, TOP + 14))                          # web block <-> wall
box(bm, (DM_X0 + 2, 24, TOP), (DM_X1 - 2, 24 + LIPO[2] + 2*1.6 + 0.8, TOP + LIPO[1] + 7))   # LiPo pocket shell
CMX = (MX0 + 4, MX0 + 12)                                                         # camera mast
box(bm, (CMX[0], -12, TOP), (DM_X0 + 3, 12, HEAD_AX_Z + 18))                       # mast root merges into block
box(bm, (CMX[0], -10, TOP), (CMX[1], 10, 150.0))                                   # mast
CAM_PIV = (CMX[1], 0, 150.0)
CAM_M = Matrix.Translation(CAM_PIV) @ roty(CAM_TILT) @ Matrix.Translation(-Vector(CAM_PIV))
bb = bmesh.new(); box(bb, (CMX[0], -34, 144.0), (CMX[1], 34, 174.0)); bmesh.ops.transform(bb, matrix=CAM_M, verts=bb.verts)
tm = bpy.data.meshes.new('_p'); bb.to_mesh(tm); bb.free(); bm.from_mesh(tm); bpy.data.meshes.remove(tm)
for sg in (1, -1):                                  # 45 deg gussets under the plate wings (print support-free)
    bb = bmesh.new()
    q = [(CMX[0], sg*9.5, 119.5), (CMX[0], sg*34, 144.5), (CMX[0], sg*9.5, 144.5)]
    v0 = [bb.verts.new(c) for c in q]; v1 = [bb.verts.new((CMX[1], c[1], c[2])) for c in q]
    for k in range(3): bb.faces.new((v0[k], v0[(k+1) % 3], v1[(k+1) % 3], v1[k]))
    bb.faces.new(v0[::-1]); bb.faces.new(v1)
    bmesh.ops.recalc_face_normals(bb, faces=bb.faces)
    bmesh.ops.transform(bb, matrix=CAM_M, verts=bb.verts)
    tm = bpy.data.meshes.new('_g'); bb.to_mesh(tm); bb.free(); bm.from_mesh(tm); bpy.data.meshes.remove(tm)
mount = obj("PRT_drill_mount_camera_mast", bm, M['pla'], cp)
def mount_cut(b):
    cyl(b, (DM_X0 - 1, 0, HEAD_AX_Z), (DM_X1 + 0.5, 0, HEAD_AX_Z), DM['d']/2 + 0.3, segs=64)   # motor push-in bore
    rb = DM['d']/2 + 0.3                                                          # teardrop roof over the bore
    tv = [(-rb*0.7071, rb*0.7071 - 1.0), (rb*0.7071, rb*0.7071 - 1.0), (0.0, rb*1.4142)]
    r0 = [b.verts.new((DM_X0 - 1, py, HEAD_AX_Z + pz)) for py, pz in tv]
    r1 = [b.verts.new((DM_X1 + 0.5, py, HEAD_AX_Z + pz)) for py, pz in tv]
    for k in range(3):
        b.faces.new((r0[k], r0[(k+1) % 3], r1[(k+1) % 3], r1[k]))
    b.faces.new(r0[::-1]); b.faces.new(r1)
    bmesh.ops.recalc_face_normals(b, faces=b.faces[-5:])
    box(b, (DM_X0 + 6, -2.5, HEAD_AX_Z), (DM_X1 + 1, 2.5, HEAD_AX_Z + 30))          # top slit: no bridging + clamp flex
    box(b, (DM_X0 + 4, 24 + 1.6, TOP + 6.01), (DM_X1 - 4, 24 + 1.6 + LIPO[2] + 0.8, TOP + LIPO[1] + 9))   # LiPo slot (drop in from top)
    box(b, (DM_X0 + 15.8, 6.0, HEAD_AX_Z + 21.5), (DM_X0 + 24.7, 14.6, HEAD_AX_Z + 25.01))   # switch pocket, top of block
    for xc in (DM_X0 + 12, DM_X1 - 10):                                           # 2x M3 clamp across the slit, above the bore
        cyl(b, (xc, -30, HEAD_AX_Z + 21), (xc, 30, HEAD_AX_Z + 21), 1.7, segs=12)
    for x, y in mount_screws + cap_screws:
        cyl(b, (x, y, TOP - 1), (x, y, TOP + 6), 1.7, segs=12)
cut(mount, mount_cut)
part("BUY_drill_motor_36x40", lambda b: cyl(b, (DM_X0, 0, HEAD_AX_Z), (DM_X1, 0, HEAD_AX_Z), DM['d']/2, segs=48), M['can'])
part("BUY_drill_motor_shaft", lambda b: cyl(b, (DM_X1, 0, HEAD_AX_Z), (DM_X1 + DM['shaft_out'], 0, HEAD_AX_Z), DM['shaft_d']/2, segs=16), M['steel'])
part("BUY_lipo_3v7_180mAh", lambda b: box(b, (DM_X0 + 5, 24 + 2.0, TOP + 6.5), (DM_X0 + 5 + LIPO[0], 24 + 2.0 + LIPO[2], TOP + 6.5 + LIPO[1])), M['pcbb'])
part("BUY_drill_switch_ss12d00", lambda b: (box(b, (DM_X0 + 16.0, 6.3, HEAD_AX_Z + 21.6), (DM_X0 + 24.5, 14.3, HEAD_AX_Z + 25.0)),
                                            box(b, (DM_X0 + 19.2, 9.0, HEAD_AX_Z + 25.0), (DM_X0 + 21.2, 11.6, HEAD_AX_Z + 29.0))), M['dark'])
# bearing cap: separate part so the motor can be pushed in from the front, then the cap locks it
bm = bmesh.new()
box(bm, (DM_X1 + 4, -30, TOP + 6), (MX1, 30, HEAD_AX_Z + 18))
cyl(bm, (DM_X1 + 4, 0, HEAD_AX_Z), (MX1, 0, HEAD_AX_Z), 18.0)
cap = obj("PRT_drill_bearing_cap", bm, M['pla'], cp)
cut(cap, lambda b: (cyl(b, (DM_X1 + 3, 0, HEAD_AX_Z), (MX1 - 7.0, 0, HEAD_AX_Z), 9.0),
                    cyl(b, (MX1 - 7.0, 0, HEAD_AX_Z), (MX1 + 1, 0, HEAD_AX_Z), 11.05),
                    *[cyl(b, (x, y, TOP + 5), (x, y, TOP + 30), 1.7, segs=12) for x, y in cap_screws]))
bm = bmesh.new(); cyl(bm, (MX1 - 7, 0, HEAD_AX_Z), (MX1, 0, HEAD_AX_Z), 11.0)
brg = obj("HW_608_bearing", bm, M['steel'], ch)
cut(brg, lambda b: cyl(b, (MX1 - 8, 0, HEAD_AX_Z), (MX1 + 1, 0, HEAD_AX_Z), 4.0))
bm = bmesh.new()
cyl(bm, (DM_X1 + 0.5, 0, HEAD_AX_Z), (MX1 - 7.5, 0, HEAD_AX_Z), 8.0)             # coupler on 2.3 mm shaft (M3 grub)
cyl(bm, (MX1 - 7.5, 0, HEAD_AX_Z), (MX1 + 6, 0, HEAD_AX_Z), 3.95)                # 8 mm stub through the 608
cp_o = obj("PRT_drill_coupler", bm, M['pla2'], cp)
cut(cp_o, lambda b: (cyl(b, (DM_X1 - 1, 0, HEAD_AX_Z), (DM_X1 + DM['shaft_out'] + 1, 0, HEAD_AX_Z), DM['shaft_d']/2 + 0.1, segs=16),
                     cyl(b, (DM_X1 + 5, 0, HEAD_AX_Z), (DM_X1 + 5, 0, HEAD_AX_Z + 10), 1.3, segs=12)))

def drill():
    bm = bmesh.new()
    x0, x1 = MX1 + 1.0, MX1 + 1.0 + DRILL_LEN
    cyl(bm, (x0, 0, HEAD_AX_Z), (x0 + 5, 0, HEAD_AX_Z), 30)                         # back disc = print face
    cyl(bm, (x0, 0, HEAD_AX_Z), (x1, 0, HEAD_AX_Z), 13)                             # hub
    cyl(bm, (x1, 0, HEAD_AX_Z), (x1 + 16, 0, HEAD_AX_Z), 13, 3)                     # nose cone
    n = 32; th = 5.0; twist = 60.0
    for blade in range(3):
        rings = []
        for i in range(n + 1):
            t = i / n
            x = x0 + (x1 - x0) * t                       # blades start ON the bed face (no floating undersides)
            a = math.radians(blade * 120 + twist * t)
            ro = DRILL_R - 30.0 * t**2
            ca, sa = math.cos(a), math.sin(a); pc, ps = -sa, ca
            rings.append([bm.verts.new((x, r*ca + off*pc, HEAD_AX_Z + r*sa + off*ps))
                          for r, off in ((10.0, -th/2), (ro, -th/2), (ro, th/2), (10.0, th/2))])
        for i in range(n):
            a_, b_ = rings[i], rings[i + 1]
            for k in range(4):
                bm.faces.new((a_[k], a_[(k + 1) % 4], b_[(k + 1) % 4], b_[k]))
        bm.faces.new(rings[0][::-1]); bm.faces.new(rings[-1])
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    o = obj("PRT_drill_head_140", bm, M['pla2'], cp)
    cut(o, lambda b: (cyl(b, (x0 - 1, 0, HEAD_AX_Z), (x0 + 8, 0, HEAD_AX_Z), 4.05, segs=24),            # stub bore
                      cyl(b, (x0 + 3, 0, HEAD_AX_Z - 20), (x0 + 3, 0, HEAD_AX_Z + 20), 1.6, segs=12)))  # M3 cross pin
    # (no sealed hollow hub: slicer infill does the weight saving, a closed void is just a second shell)
drill()

# camera + LED on the plate that is printed as part of the mast (tilted CAM_TILT down, above the drill)
def rot_add(target_bm, build):
    bb = bmesh.new(); build(bb)
    bmesh.ops.transform(bb, matrix=CAM_M, verts=bb.verts)
    tm = bpy.data.meshes.new("_r"); bb.to_mesh(tm); bb.free(); target_bm.from_mesh(tm); bpy.data.meshes.remove(tm)
cut(mount, lambda b: rot_add(b, lambda bb: [cyl(bb, (CMX[0] - 1, y, z), (CMX[1] + 1, y, z), 1.1, segs=10)
                                             for y in (-10.5, 10.5) for z in (152.0, 164.5)]))   # M2 camera holes (21 x 12.5)
part("BUY_pi_camera_module_v2", lambda b: rot_add(b, lambda bb: box(bb, (CMX[1] + 2, -12.5, 150.0), (CMX[1] + 3, 12.5, 174.0))), M['pcb'])
part("BUY_pi_camera_lens", lambda b: rot_add(b, lambda bb: cyl(bb, (CMX[1] + 3, 0, 162.0), (CMX[1] + 8.5, 0, 162.0), 4.0)), M['dark'])
part("BUY_led_2W_star", lambda b: rot_add(b, lambda bb: cyl(bb, (CMX[1], 24, 162.0), (CMX[1] + 2, 24, 162.0), 10.0)), M['led'])
part("BUY_led_heatsink", lambda b: rot_add(b, lambda bb: box(bb, (CMX[0] - 12, 15, 153.0), (CMX[0], 33, 171.0))), M['can'])

# ---------- make every printed part one watertight solid (union overlapping primitives)
for o in list(cp.objects):
    if not o.get("v2_solid") and o.data.users == 1:
        cut(o, lambda b: box(b, (9000, 9000, 9000), (9001, 9001, 9001)))

print("built:", len(cp.objects), "printed,", len(cb.objects), "bought,", len(ch.objects), "hardware")
