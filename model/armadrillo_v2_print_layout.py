"""Build the print layout from the v2 assembly.

Run inside Blender with Armadrillo_chassis_v2.blend open (after armadrillo_v2_gen.py).
It saves a COPY as Armadrillo_v2_print_layout.blend and, in that copy only:
  - deletes everything that is not printed (bought parts, hardware, v1 reference, render rig)
  - bakes every printed part to its own mesh at its assembled pose
  - picks the best of 6 face-down orientations (least overhang > 45 deg, most bed contact)
  - packs parts per filament colour onto Bambu A1 plates (256 x 256, 2 mm margin, 6 mm gaps)
  - lays the plates out side by side on one big board, with labels
"""
import bpy, bmesh, math, os
from mathutils import Matrix, Vector

SRC = r"C:\Users\achyu\OneDrive\Desktop\Projects\Armadillo\MODEL\Armadrillo_chassis_v2.blend"
DST = r"C:\Users\achyu\OneDrive\Desktop\Projects\Armadillo\MODEL\Armadrillo_v2_print_layout.blend"
BED, MARGIN, GAP, PLATE_GAP = 256.0, 2.0, 6.0, 60.0
USABLE = BED - 2 * MARGIN

assert os.path.normcase(bpy.data.filepath) == os.path.normcase(SRC), "open the v2 assembly first"
bpy.ops.wm.save_mainfile()
bpy.ops.wm.save_as_mainfile(filepath=DST, copy=False)      # from here on we only touch the layout copy

# ---- 1. strip to printed parts
for cname in ("V1_reference", "V2_bought", "V2_hardware", "V2_render"):
    c = bpy.data.collections.get(cname)
    if c:
        for o in list(c.objects):
            bpy.data.objects.remove(o, do_unlink=True)
        bpy.data.collections.remove(c)
for m in list(bpy.data.meshes):
    if m.users == 0:
        bpy.data.meshes.remove(m)
printed = sorted(bpy.data.collections["V2_printed"].objects, key=lambda o: o.name)

# ---- 2. orientation candidates: which local direction goes DOWN onto the bed
DOWN = {"-Z": Matrix.Identity(3), "+Z": Matrix.Rotation(math.pi, 3, 'X'),
        "-Y": Matrix.Rotation(math.pi / 2, 3, 'X'), "+Y": Matrix.Rotation(-math.pi / 2, 3, 'X'),
        "-X": Matrix.Rotation(-math.pi / 2, 3, 'Y'), "+X": Matrix.Rotation(math.pi / 2, 3, 'Y')}

def score(bm, rot):
    zs = [(rot @ v.co).z for v in bm.verts]; z0 = min(zs)
    over = contact = 0.0
    for f in bm.faces:
        n = rot @ f.normal
        a = f.calc_area()
        fz = min((rot @ v.co).z for v in f.verts) - z0
        if n.z < -0.98 and fz < 0.05 and max((rot @ v.co).z for v in f.verts) - z0 < 0.05:
            contact += a
        elif n.z < -0.7071 and fz > 0.3:
            over += a * (-n.z)
    height = max(zs) - z0
    return over - 0.5 * contact + 0.01 * height, over, contact

parts = []
for o in printed:
    me = o.data.copy()                                       # single-user copy (track links shared one mesh)
    me.transform(o.matrix_world)
    o.data = me; o.matrix_world = Matrix.Identity(4)
    bm = bmesh.new(); bm.from_mesh(me)
    best = min(DOWN.items(), key=lambda kv: score(bm, kv[1])[0])
    s, over, contact = score(bm, best[1])
    bm.free()
    me.transform(best[1].to_4x4())
    vs = [v.co for v in me.vertices]
    mn = Vector([min(v[i] for v in vs) for i in range(3)]); mx = Vector([max(v[i] for v in vs) for i in range(3)])
    me.transform(Matrix.Translation(-Vector((mn.x, mn.y, mn.z))))        # min corner -> origin, sits on z = 0
    w, d, h = mx - mn
    if d > w:                                                            # long side along X for shelf packing
        me.transform(Matrix.Translation((d, 0, 0)) @ Matrix.Rotation(math.pi / 2, 4, 'Z'))
        w, d = d, w
    o["print_down"] = best[0]; o["overhang_mm2"] = round(over); o["bed_contact_mm2"] = round(contact)
    mat = o.data.materials[0].name if o.data.materials else "PLA"
    parts.append(dict(o=o, w=w, d=d, h=h, mat=mat))
    assert w <= USABLE + 1e-6 and d <= USABLE + 1e-6, f"{o.name} does not fit the bed: {w:.0f} x {d:.0f}"

# ---- 3. shelf-pack per filament colour, placing parts one by one
plates = []      # list of dict(mat, items)
order = sorted(parts, key=lambda p: (p['mat'], -p['d'], -p['w']))
cur = None
for p in order:
    if cur is None or cur['mat'] != p['mat']:
        cur = dict(mat=p['mat'], items=[], x=0.0, y=0.0, row=0.0); plates.append(cur)
    if cur['x'] + p['w'] > USABLE:                           # next shelf
        cur['x'] = 0.0; cur['y'] += cur['row'] + GAP; cur['row'] = 0.0
    if cur['y'] + p['d'] > USABLE:                           # next plate, same colour
        cur = dict(mat=p['mat'], items=[], x=0.0, y=0.0, row=0.0); plates.append(cur)
    cur['items'].append((p, cur['x'], cur['y']))
    cur['x'] += p['w'] + GAP; cur['row'] = max(cur['row'], p['d'])

# ---- 4. board, plates, labels
board_c = bpy.data.collections.new("PRINT_board"); bpy.context.scene.collection.children.link(board_c)
def flat_mat(name, rgb):
    m = bpy.data.materials.get(name) or bpy.data.materials.new(name)
    m.use_nodes = True
    b = next(n for n in m.node_tree.nodes if n.type == 'BSDF_PRINCIPLED')
    b.inputs['Base Color'].default_value = (*rgb, 1); b.inputs['Roughness'].default_value = 0.9
    m.diffuse_color = (*rgb, 1); return m
m_board, m_bed, m_txt = flat_mat("PRINT_board", (0.12, 0.12, 0.13)), flat_mat("PRINT_A1_bed", (0.32, 0.33, 0.35)), flat_mat("PRINT_label", (0.95, 0.95, 0.95))
def slab(name, x0, y0, x1, y1, z0, z1, mat):
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0, matrix=Matrix.Translation(((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)) @ Matrix.Diagonal((x1 - x0, y1 - y0, z1 - z0, 1)))
    me = bpy.data.meshes.new(name); bm.to_mesh(me); bm.free()
    ob = bpy.data.objects.new(name, me); ob.data.materials.append(mat); board_c.objects.link(ob); return ob

cols = min(4, len(plates)); rows = math.ceil(len(plates) / cols)
pitch = BED + PLATE_GAP
nice = {"V2_PLA_orange": "orange PLA", "V2_PLA_grey": "grey PLA", "V2_PLA_black": "black PLA"}
log = []
for i, pl in enumerate(plates):
    ox, oy = (i % cols) * pitch, -(i // cols) * pitch
    slab(f"PRINT_plate_{i+1:02d}_bed", ox, oy, ox + BED, oy + BED, -1.5, 0.0, m_bed)
    t = bpy.data.curves.new(f"PRINT_plate_{i+1:02d}_label", 'FONT')
    t.body = f"Plate {i+1}  -  {nice.get(pl['mat'], pl['mat'])}  -  {len(pl['items'])} parts"
    t.size = 12.0
    to = bpy.data.objects.new(t.name, t); to.location = (ox, oy + BED + 8, 0); to.data.materials.append(m_txt); board_c.objects.link(to)
    for p, x, y in pl['items']:
        o = p['o']
        o.location = (ox + MARGIN + x, oy + MARGIN + y, 0.0)
        log.append((i + 1, o.name, o["print_down"], round(p['w']), round(p['d']), round(p['h'])))
slab("PRINT_board", -PLATE_GAP, -(rows - 1) * pitch - PLATE_GAP, cols * pitch, BED + PLATE_GAP, -4.0, -1.5, m_board)

bpy.ops.wm.save_mainfile()
summary = {}
for pl_i, name, down, w, d, h in log:
    summary.setdefault(pl_i, []).append(name)
for i, pl in enumerate(plates):
    hmax = max(p['h'] for p, _, _ in pl['items'])
    print(f"plate {i+1}: {nice.get(pl['mat'], pl['mat'])}, {len(pl['items'])} parts, tallest {hmax:.0f} mm")
print("total parts:", len(log))
print("worst overhang:", sorted(((o['overhang_mm2'], o.name, o['print_down']) for o in printed), reverse=True)[:8])
