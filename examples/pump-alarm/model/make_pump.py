# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0
"""Builds the example's generic centrifugal pump (a motor, a coupling guard, a bearing bracket and a volute casing on
a base plate) in Blender and exports it as a binary glTF with PBR materials. See README.md in this directory.

Usage:
    blender --background --factory-startup --python make_pump.py -- <texture dir> <out.glb> [render.png hdri.hdr]
    blender --background --factory-startup --python make_pump.py -- --cutaway <texture dir> <out.glb> [render.png hdri.hdr]

<texture dir> is the output of prepare_textures.py. With a PNG path and an HDRI, it also renders the model under the
HDRI (Cycles) for a look before it goes into the app. The model is in metres, +Y up in the glTF, the pump shaft along
+X (motor at -X, suction at +X), discharge up; the origin is the middle of the base plate's underside.

With --cutaway it builds the cutaway version instead: the same pump with the front half of the casing, the suction and
the discharge cut away, an impeller inside, and the temperature sensor's probe in the discharge in view. The app shows
it in place of the whole pump for the sensor view (industrial.cutaway, mode variant). It is illustrative, not to scale.
"""

import math
import os
import sys

import bpy
import bmesh
from mathutils import Matrix, Vector

argv = sys.argv[sys.argv.index("--") + 1:]
CUTAWAY = "--cutaway" in argv
argv = [a for a in argv if a != "--cutaway"]
TEX, OUT = argv[0], argv[1]
RENDER = argv[2] if len(argv) > 2 else None
HDRI = argv[3] if len(argv) > 3 else None

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene

AX = 0.30          # shaft height above the floor
BASE_TOP = 0.07    # top of the base plate

# --- Materials -------------------------------------------------------------------------------------------------------


def image(name):
    img = bpy.data.images.load(os.path.join(TEX, name))
    return img


def material(name, color, normal, rm, normal_strength=1.0, non_color=True):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    m.use_backface_culling = True
    nt = m.node_tree
    bsdf = nt.nodes["Principled BSDF"]
    tc = nt.nodes.new("ShaderNodeTexImage")
    tc.image = image(color)
    nt.links.new(tc.outputs["Color"], bsdf.inputs["Base Color"])
    trm = nt.nodes.new("ShaderNodeTexImage")
    trm.image = image(rm)
    trm.image.colorspace_settings.name = "Non-Color"
    sep = nt.nodes.new("ShaderNodeSeparateColor")
    nt.links.new(trm.outputs["Color"], sep.inputs["Color"])
    nt.links.new(sep.outputs["Green"], bsdf.inputs["Roughness"])
    nt.links.new(sep.outputs["Blue"], bsdf.inputs["Metallic"])
    tn = nt.nodes.new("ShaderNodeTexImage")
    tn.image = image(normal)
    tn.image.colorspace_settings.name = "Non-Color"
    nm = nt.nodes.new("ShaderNodeNormalMap")
    nm.inputs["Strength"].default_value = normal_strength
    nt.links.new(tn.outputs["Color"], nm.inputs["Color"])
    nt.links.new(nm.outputs["Normal"], bsdf.inputs["Normal"])
    return m


MAT = {
    "blue": material("PaintBlue", "paint_blue_color.jpg", "paint_normal.jpg", "paint_rm.jpg", 0.5),
    "grey": material("PaintGrey", "paint_grey_color.jpg", "paint_normal.jpg", "paint_rm.jpg", 0.5),
    "orange": material("PaintOrange", "paint_orange_color.jpg", "paint_orange_normal.jpg", "paint_orange_rm.jpg", 0.5),
    "steel": material("Steel", "steel_color.jpg", "steel_normal.jpg", "steel_rm.jpg"),
    "rubber": material("Rubber", "rubber_color.jpg", "rubber_normal.jpg", "rubber_rm.jpg", 0.6),
}
# Cube-projection size per material: how many metres one texture repeat covers.
UV_SIZE = {"blue": 0.3, "grey": 0.35, "orange": 0.25, "steel": 0.15, "rubber": 0.1}

PARTS = {k: [] for k in MAT}

# --- Primitives ------------------------------------------------------------------------------------------------------


def finish(obj, mat, bevel, segments=3, angle=35):
    obj.data.materials.append(MAT[mat])
    for p in obj.data.polygons:
        p.use_smooth = True
    if bevel > 0:
        b = obj.modifiers.new("bevel", "BEVEL")
        b.width = bevel
        b.segments = segments
        b.limit_method = "ANGLE"
        b.angle_limit = math.radians(angle)
        b.harden_normals = True
    w = obj.modifiers.new("smooth", "WEIGHTED_NORMAL")
    w.keep_sharp = True
    PARTS[mat].append(obj)
    return obj


def new_obj(name, bm):
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    obj = bpy.data.objects.new(name, me)
    scene.collection.objects.link(obj)
    return obj


def mark_sharp(bm, angle=35):
    for e in bm.edges:
        if len(e.link_faces) == 2 and e.calc_face_angle(0) > math.radians(angle):
            e.smooth = False


def box(name, size, at, mat, bevel=0.004, rot=None):
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    bmesh.ops.scale(bm, vec=Vector(size), verts=bm.verts)
    if rot is not None:
        bmesh.ops.rotate(bm, matrix=rot, verts=bm.verts)
    bmesh.ops.translate(bm, vec=Vector(at), verts=bm.verts)
    mark_sharp(bm)
    return finish(new_obj(name, bm), mat, bevel)


def axis_matrix(axis):
    if axis == "X":
        return Matrix.Rotation(math.radians(90), 3, "Y")
    if axis == "Y":
        return Matrix.Rotation(math.radians(90), 3, "X")
    return Matrix.Identity(3)


def cyl(name, r, length, at, mat, axis="X", verts=None, bevel=0.003, r2=None, segments=2):
    if verts is None:
        # Enough sides for a smooth outline at arm's length, no more: about one per 2.5 mm of radius.
        verts = max(16, min(48, int(max(r, r2 or 0) * 400)))
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=True, cap_tris=False, segments=verts, radius1=r,
                          radius2=r if r2 is None else r2, depth=length)
    bmesh.ops.rotate(bm, matrix=axis_matrix(axis), verts=bm.verts)
    bmesh.ops.translate(bm, vec=Vector(at), verts=bm.verts)
    mark_sharp(bm)
    return finish(new_obj(name, bm), mat, bevel, segments)


def tube(name, r_out, r_in, length, at, mat, axis="X", verts=48, bevel=0.002):
    """A hollow cylinder (a pipe stub or a ring)."""
    bm = bmesh.new()
    outer = bmesh.ops.create_circle(bm, segments=verts, radius=r_out)["verts"]
    inner = bmesh.ops.create_circle(bm, segments=verts, radius=r_in)["verts"]
    edges_o = [e for e in bm.edges if e.verts[0] in outer]
    edges_i = [e for e in bm.edges if e.verts[0] in inner]
    bmesh.ops.bridge_loops(bm, edges=edges_o + edges_i)
    ext = bmesh.ops.extrude_face_region(bm, geom=bm.faces[:])
    bmesh.ops.translate(bm, vec=Vector((0, 0, length)), verts=[v for v in ext["geom"] if isinstance(v, bmesh.types.BMVert)])
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bmesh.ops.translate(bm, vec=Vector((0, 0, -length / 2)), verts=bm.verts)
    bmesh.ops.rotate(bm, matrix=axis_matrix(axis), verts=bm.verts)
    bmesh.ops.translate(bm, vec=Vector(at), verts=bm.verts)
    mark_sharp(bm)
    return finish(new_obj(name, bm), mat, bevel, 2)


def torus(name, major, minor, at, mat, axis="X", seg=40, ring=12):
    bm = bmesh.new()
    for i in range(seg):
        a = 2 * math.pi * i / seg
        for j in range(ring):
            b = 2 * math.pi * j / ring
            rr = major + minor * math.cos(b)
            bm.verts.new((rr * math.cos(a), rr * math.sin(a), minor * math.sin(b)))
    bm.verts.ensure_lookup_table()
    for i in range(seg):
        for j in range(ring):
            a = i * ring + j
            b = ((i + 1) % seg) * ring + j
            c = ((i + 1) % seg) * ring + (j + 1) % ring
            d = i * ring + (j + 1) % ring
            bm.faces.new((bm.verts[a], bm.verts[b], bm.verts[c], bm.verts[d]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bmesh.ops.rotate(bm, matrix=axis_matrix(axis), verts=bm.verts)
    bmesh.ops.translate(bm, vec=Vector(at), verts=bm.verts)
    return finish(new_obj(name, bm), mat, 0)


def bolt(at, axis_dir, size=0.009):
    """A hex bolt head with a washer, its axis along axis_dir ('X', 'Y', 'Z' with a sign: '+X', '-Z' ...)."""
    sign = 1 if axis_dir[0] == "+" else -1
    ax = axis_dir[1]
    d = Vector({"X": (1, 0, 0), "Y": (0, 1, 0), "Z": (0, 0, 1)}[ax]) * sign
    p = Vector(at)
    cyl("washer", size * 1.35, size * 0.25, p + d * size * 0.125, "steel", ax, 12, 0)
    cyl("bolt", size, size * 0.7, p + d * (size * 0.25 + size * 0.35), "steel", ax, 6, 0.0012, segments=1)
    cyl("stud", size * 0.55, size * 0.5, p + d * (size * 0.95 + size * 0.25), "steel", ax, 8, 0)


def bolt_circle(center, radius, n, axis_dir, size=0.009, start=0.0):
    c = Vector(center)
    ax = axis_dir[1]
    for i in range(n):
        a = start + 2 * math.pi * i / n
        if ax == "X":
            off = Vector((0, radius * math.cos(a), radius * math.sin(a)))
        elif ax == "Z":
            off = Vector((radius * math.cos(a), radius * math.sin(a), 0))
        else:
            off = Vector((radius * math.cos(a), 0, radius * math.sin(a)))
        bolt(c + off, axis_dir, size)

# --- Base plate ------------------------------------------------------------------------------------------------------


BASE_L, BASE_W = 1.04, 0.40
box("base_top", (BASE_L, BASE_W, 0.014), (0, 0, BASE_TOP - 0.007), "grey", 0.004)
for s in (-1, 1):
    box("base_side", (BASE_L, 0.016, BASE_TOP - 0.014), (0, s * (BASE_W / 2 - 0.008), (BASE_TOP - 0.014) / 2), "grey", 0.003)
    box("base_lip", (BASE_L, 0.05, 0.008), (0, s * (BASE_W / 2 - 0.025), 0.004), "grey", 0.002)
for s in (-1, 1):
    box("base_end", (0.016, BASE_W - 0.032, BASE_TOP - 0.014), (s * (BASE_L / 2 - 0.008), 0, (BASE_TOP - 0.014) / 2), "grey", 0.003)
# Anchor bolts and pads at the corners.
for sx in (-1, 1):
    for sy in (-1, 1):
        x, y = sx * (BASE_L / 2 - 0.045), sy * (BASE_W / 2 - 0.045)
        bolt((x, y, BASE_TOP), "+Z", 0.011)

# --- Motor -----------------------------------------------------------------------------------------------------------

M0, M1 = -0.46, -0.07          # motor body from the fan end to the drive end
MR = 0.118
mx = (M0 + M1) / 2
cyl("motor_body", MR, M1 - M0 - 0.03, (mx + 0.005, 0, AX), "blue", "X", None, 0.004)
cyl("end_shield_d", MR * 0.96, 0.035, (M1 - 0.012, 0, AX), "blue", "X", None, 0.006, r2=MR * 0.82)
cyl("end_shield_f", MR * 0.98, 0.02, (M0 + 0.03, 0, AX), "blue", "X", None, 0.004)
# Cooling fins round the body, except under it where the feet are.
fin_len = M1 - M0 - 0.09
for i in range(28):
    a = 2 * math.pi * i / 28
    if abs(math.degrees(a) - 270) < 32:
        continue
    r = MR + 0.012
    rot = Matrix.Rotation(a, 3, "X")
    p = rot @ Vector((0, 0, r))
    fin = box("fin", (fin_len, 0.005, 0.026), (mx + 0.01, p.y, AX + p.z), "blue", 0.0015, rot=rot)
    fin.modifiers["bevel"].segments = 1
# Fan cowl with a grille of rings at the back.
tube("fan_cowl", MR + 0.02, MR + 0.012, 0.09, (M0 - 0.03, 0, AX), "blue", "X", 48, 0.0025)
cyl("fan_cowl_back", MR + 0.02, 0.006, (M0 - 0.075, 0, AX), "blue", "X", None, 0.002)
for k, rr in enumerate((0.03, 0.055, 0.08, 0.105)):
    torus("grille", rr, 0.0035, (M0 - 0.08, 0, AX), "blue", "X", 48, 8)
# Feet.
for x in (M0 + 0.07, M1 - 0.07):
    h = AX - MR * 0.7 - BASE_TOP
    box("motor_foot", (0.055, 0.26, h), (x, 0, BASE_TOP + h / 2), "blue", 0.004)
    box("motor_foot_pad", (0.07, 0.26, 0.012), (x, 0, BASE_TOP + 0.006), "blue", 0.003)
    for sy in (-1, 1):
        bolt((x, sy * 0.105, BASE_TOP + 0.012), "+Z", 0.008)
# Terminal box (with a blank plate where a nameplate goes) and a cable gland.
TB = Vector((mx + 0.03, 0, AX + MR + 0.012 + 0.04))
box("terminal_box", (0.12, 0.13, 0.08), TB, "blue", 0.006)
box("terminal_lid", (0.128, 0.138, 0.014), TB + Vector((0, 0, 0.045)), "blue", 0.004)
for sx in (-1, 1):
    for sy in (-1, 1):
        bolt(TB + Vector((sx * 0.05, sy * 0.055, 0.052)), "+Z", 0.005)
cyl("gland", 0.014, 0.03, TB + Vector((0, 0.075, -0.01)), "rubber", "Y", 24, 0.002)
cyl("gland_nut", 0.017, 0.01, TB + Vector((0, 0.066, -0.01)), "steel", "Y", 6, 0.001)
# The nameplate faces the viewer (-Y here, +Z in the glTF); it is blank: no text, no brand.
box("nameplate", (0.085, 0.003, 0.05), TB + Vector((0, -0.066, -0.005)), "steel", 0.001)
for sx in (-1, 1):
    for sz in (-1, 1):
        cyl("rivet", 0.0025, 0.003, TB + Vector((sx * 0.036, -0.0685, -0.005 + sz * 0.018)), "steel", "Y", 10, 0.0008)
torus("lifting_eye", 0.022, 0.006, (M1 - 0.06, 0, AX + MR + 0.04), "steel", "Y", 32, 10)
cyl("lifting_eye_base", 0.012, 0.03, (M1 - 0.06, 0, AX + MR + 0.012), "steel", "Z", 16, 0.002)

# --- Coupling and guard ----------------------------------------------------------------------------------------------

G0, G1 = M1, 0.11
cyl("shaft", 0.022, G1 - G0 + 0.02, ((G0 + G1) / 2, 0, AX), "steel", "X", 24, 0.002)
# The guard: a hood over the coupling, open at the bottom like a sheet-metal guard, on two brackets.
bm = bmesh.new()
segs = 32
arc = [math.radians(-30 + 240 * i / segs) for i in range(segs + 1)]
gr = 0.088
rows = []
for x in (G0 + 0.004, G1 - 0.004):
    rows.append([bm.verts.new((x, gr * math.cos(a), AX + gr * math.sin(a))) for a in arc])
for i in range(segs):
    bm.faces.new((rows[0][i], rows[0][i + 1], rows[1][i + 1], rows[1][i]))
geom = bmesh.ops.solidify(bm, geom=bm.faces[:], thickness=0.004)
bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
mark_sharp(bm)
finish(new_obj("guard", bm), "orange", 0.0015, 2)
for x in (G0 + 0.02, G1 - 0.02):
    h = AX - gr * 0.5 - BASE_TOP
    box("guard_bracket", (0.004, 0.17, 0.03), (x, 0, AX - gr * 0.55), "orange", 0.0015)
    for sy in (-1, 1):
        box("guard_leg", (0.03, 0.008, h), (x, sy * 0.08, BASE_TOP + h / 2), "orange", 0.002)
        box("guard_leg_flange", (0.008, 0.03, h), (x, sy * 0.08 - sy * 0.011, BASE_TOP + h / 2), "orange", 0.002)
        box("guard_leg_foot", (0.05, 0.04, 0.006), (x, sy * 0.08, BASE_TOP + 0.003), "orange", 0.0015)
cyl("hub_m", 0.05, 0.045, (G0 + 0.04, 0, AX), "steel", "X", 32, 0.003)
cyl("hub_p", 0.05, 0.045, (G1 - 0.04, 0, AX), "steel", "X", 32, 0.003)
cyl("insert", 0.046, 0.02, ((G0 + G1) / 2, 0, AX), "rubber", "X", 32, 0.002)

# --- Bearing bracket -------------------------------------------------------------------------------------------------

B0, B1 = G1, 0.25
cyl("bracket", 0.066, B1 - B0, ((B0 + B1) / 2, 0, AX), "blue", "X", None, 0.004)
cyl("bracket_rib", 0.075, 0.016, (B0 + 0.012, 0, AX), "blue", "X", None, 0.003)
cyl("bracket_flare", 0.066, 0.05, (B1 + 0.02, 0, AX), "blue", "X", None, 0.004, r2=0.14)
h = AX - 0.066 - BASE_TOP
box("bracket_foot", (0.06, 0.2, h + 0.01), (0.18, 0, BASE_TOP + h / 2), "blue", 0.004)
for sy in (-1, 1):
    bolt((0.18, sy * 0.085, BASE_TOP + 0.002), "+Z", 0.008)
cyl("oil_cap", 0.012, 0.02, (0.2, 0, AX + 0.072), "steel", "Z", 6, 0.0015)

# --- Volute casing ---------------------------------------------------------------------------------------------------

C0, C1 = 0.29, 0.40            # casing from the back cover to the suction face
cx = (C0 + C1) / 2
cyl("back_cover", 0.165, 0.022, (C0 + 0.011, 0, AX), "blue", "X", None, 0.004)
bolt_circle((C0 - 0.002, 0, AX), 0.152, 12, "-X", 0.008, math.radians(15))
if CUTAWAY:
    # Hollow, so the cut shows walls and the impeller inside: a shell and a front wall round the suction eye.
    tube("casing_core", 0.15, 0.136, C1 - C0 - 0.03, (cx, 0, AX), "blue", "X", 64, 0.003)
    tube("casing_front", 0.15, 0.058, 0.012, (C1 - 0.021, 0, AX), "blue", "X", 64, 0.002)
else:
    cyl("casing_core", 0.15, C1 - C0 - 0.03, (cx, 0, AX), "blue", "X", None, 0.012)
# The volute: a tube spiralling once round the shaft with a growing section, its end turning into the discharge.
bm = bmesh.new()
steps, ring = 72, 20
R0, R1 = 0.13, 0.17            # spiral centre-line radius at the start and the end
r0, r1 = 0.022, 0.05           # tube radius at the start and the end
loops = []
for i in range(steps + 1):
    t = i / steps
    a = 2 * math.pi * t * 0.98 + 0.05
    R = R0 + (R1 - R0) * t
    rt = r0 + (r1 - r0) * t
    centre = Vector((cx, R * math.cos(a), AX + R * math.sin(a)))
    radial = Vector((0, math.cos(a), math.sin(a)))
    xdir = Vector((1, 0, 0))
    loop = []
    for j in range(ring):
        b = 2 * math.pi * j / ring
        # Squashed along the shaft so the volute stays within the casing's width.
        loop.append(bm.verts.new(centre + radial * (rt * math.cos(b)) + xdir * (rt * 0.85 * math.sin(b))))
    loops.append(loop)
for i in range(steps):
    for j in range(ring):
        bm.faces.new((loops[i][j], loops[i + 1][j], loops[i + 1][(j + 1) % ring], loops[i][(j + 1) % ring]))
bm.faces.new(list(reversed(loops[0])))
bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
finish(new_obj("volute", bm), "blue", 0)
# Discharge nozzle: straight up from the volute's end, with a flange.
a_end = 2 * math.pi * 0.98 + 0.05
DY = R1 * math.cos(a_end)
DZ0 = AX + R1 * math.sin(a_end)
D_TOP = AX + 0.33
if CUTAWAY:
    tube("discharge", 0.047, 0.037, D_TOP - DZ0, (cx, DY, (DZ0 + D_TOP) / 2), "blue", "Z", 48, 0.002)
    tube("discharge_neck", 0.056, 0.037, 0.03, (cx, DY, D_TOP - 0.03), "blue", "Z", 48, 0.003)
else:
    cyl("discharge", 0.05, D_TOP - DZ0, (cx, DY, (DZ0 + D_TOP) / 2), "blue", "Z", None, 0.003, r2=0.043)
    cyl("discharge_neck", 0.05, 0.03, (cx, DY, D_TOP - 0.03), "blue", "Z", None, 0.004, r2=0.06)
tube("discharge_flange", 0.085, 0.036, 0.022, (cx, DY, D_TOP), "blue", "Z", 48, 0.003)
if not CUTAWAY:
    cyl("discharge_bore", 0.037, 0.004, (cx, DY, D_TOP - 0.008), "rubber", "Z", 32, 0)
bolt_circle((cx, DY, D_TOP + 0.011), 0.068, 8, "+Z", 0.0075, math.radians(22.5))
# Suction nozzle along the shaft, with a flange.
S1 = C1 + 0.10
if CUTAWAY:
    tube("suction", 0.056, 0.046, S1 - C1 + 0.02, ((C1 + S1) / 2 - 0.01, 0, AX), "blue", "X", 48, 0.002)
else:
    cyl("suction", 0.06, S1 - C1 + 0.02, ((C1 + S1) / 2 - 0.01, 0, AX), "blue", "X", None, 0.003, r2=0.052)
tube("suction_flange", 0.1, 0.045, 0.024, (S1, 0, AX), "blue", "X", 48, 0.003)
if not CUTAWAY:
    cyl("suction_bore", 0.046, 0.004, (S1 - 0.01, 0, AX), "rubber", "X", 32, 0)
bolt_circle((S1 + 0.012, 0, AX), 0.08, 8, "+X", 0.0085, math.radians(22.5))
# Casing foot and drain plug.
h = AX - 0.15 - BASE_TOP + 0.01
box("casing_foot", (0.08, 0.24, h), (cx, 0, BASE_TOP + h / 2), "blue", 0.004)
box("casing_foot_pad", (0.1, 0.26, 0.012), (cx, 0, BASE_TOP + 0.006), "blue", 0.003)
for sy in (-1, 1):
    bolt((cx, sy * 0.11, BASE_TOP + 0.012), "+Z", 0.008)
cyl("drain", 0.011, 0.02, (C1 - 0.01, 0.09, AX - 0.12), "steel", "X", 6, 0.0015)
cyl("gauge_port", 0.009, 0.025, (cx, DY + 0.05, D_TOP - 0.06), "steel", "Y", 6, 0.0012)

# --- Temperature sensor ----------------------------------------------------------------------------------------------

# A generic probe in a thermowell, entering the discharge from the back (+Y here, -Z in the glTF), its tip on the
# discharge's axis at SENSOR_Z: the spot the app's PumpLayout.SensorAt gives, (0.35, 0.5, -0.17) in the glTF's axes.
SENSOR_Z = 0.5
cyl("thermowell", 0.007, 0.075, (cx, DY + 0.0275, SENSOR_Z), "steel", "Y", 16, 0.001)
cyl("sensor_tip", 0.007, 0.01, (cx, DY - 0.01, SENSOR_Z), "steel", "Y", 16, 0.0025)
cyl("sensor_boss", 0.014, 0.016, (cx, DY + 0.052, SENSOR_Z), "steel", "Y", 24, 0.0015)
cyl("sensor_hex", 0.016, 0.012, (cx, DY + 0.066, SENSOR_Z), "steel", "Y", 6, 0.0012, segments=1)
cyl("sensor_neck", 0.006, 0.03, (cx, DY + 0.087, SENSOR_Z), "steel", "Y", 12, 0.001)
cyl("sensor_head", 0.026, 0.036, (cx, DY + 0.12, SENSOR_Z), "grey", "Y", 40, 0.004)
cyl("sensor_cap", 0.027, 0.006, (cx, DY + 0.141, SENSOR_Z), "grey", "Y", 40, 0.002)
cyl("sensor_gland", 0.007, 0.018, (cx, DY + 0.12, SENSOR_Z + 0.033), "rubber", "Z", 16, 0.0015)

# --- Inside (the cutaway only) ---------------------------------------------------------------------------------------

if CUTAWAY:
    # The shaft on into the casing, and a closed impeller: back shroud, swept vanes, front shroud round the eye, hub.
    cyl("shaft_in", 0.02, cx - B1 + 0.01, ((B1 + cx) / 2, 0, AX), "steel", "X", 24, 0.002)
    IX = cx - 0.002
    cyl("impeller_back", 0.122, 0.006, (IX - 0.024, 0, AX), "steel", "X", 64, 0.0015)
    tube("impeller_front", 0.122, 0.052, 0.006, (IX + 0.024, 0, AX), "steel", "X", 64, 0.0015)
    cyl("impeller_hub", 0.035, 0.05, (IX - 0.004, 0, AX), "steel", "X", 32, 0.003)
    for i in range(7):
        a = 2 * math.pi * i / 7
        for k, (rr, sweep) in enumerate(((0.06, 0.15), (0.085, 0.4), (0.108, 0.65))):
            rot = Matrix.Rotation(a + sweep, 3, "X")
            p = Matrix.Rotation(a + sweep * 0.8, 3, "X") @ Vector((0, 0, rr))
            v = box("vane", (0.042, 0.005, 0.03), (IX, p.y, AX + p.z), "steel", 0.001, rot=rot)
            v.modifiers["bevel"].segments = 1

# --- The cut (the cutaway only) -------------------------------------------------------------------------------------

if CUTAWAY:
    # Two boxes cut the pump open on the side it shows the wearer (-Y here, +Z in the glTF): the front half of the
    # casing and the suction (at the shaft), and of the discharge (at its axis, down to the sensor's probe). The back
    # cover, the base and the drive stay whole; the bolts on the cut-away half go with it. The cut faces are painted
    # in the safety orange, as section faces are in a cutaway drawing.
    CUT_BOXES = [
        ((C0 + 0.022, -1.0, AX - 0.13), (S1 + 0.04, 0.0, AX + 0.21)),
        ((cx - 0.1, -1.0, AX + 0.12), (cx + 0.1, DY, D_TOP + 0.04)),
    ]
    cutters = bpy.data.collections.new("cutters")
    scene.collection.children.link(cutters)
    for k, (lo, hi) in enumerate(CUT_BOXES):
        bm = bmesh.new()
        bmesh.ops.create_cube(bm, size=1.0)
        bmesh.ops.scale(bm, vec=Vector([h - l for l, h in zip(lo, hi)]), verts=bm.verts)
        bmesh.ops.translate(bm, vec=Vector([(l + h) / 2 for l, h in zip(lo, hi)]), verts=bm.verts)
        me = bpy.data.meshes.new(f"cutter{k}")
        bm.to_mesh(me)
        bm.free()
        me.materials.append(MAT["orange"])   # the cut faces take it: section faces read as cut at a distance
        c = bpy.data.objects.new(f"cutter{k}", me)
        cutters.objects.link(c)
        c.hide_render = True
        c.display_type = "WIRE"

    def in_cut(p):
        return any(all(lo[i] <= p[i] <= hi[i] for i in range(3)) for lo, hi in CUT_BOXES)

    def overlaps_cut(lo_o, hi_o):
        return any(all(lo_o[i] < hi[i] and hi_o[i] > lo[i] for i in range(3)) for lo, hi in CUT_BOXES)

    INSIDE = ("thermowell", "sensor", "impeller", "vane", "shaft_in")
    FASTENERS = ("washer", "bolt", "stud")
    for key, objs in PARTS.items():
        for o in list(objs):
            if o.name.startswith(INSIDE):
                continue
            corners = [Vector(c) for c in o.bound_box]
            lo_o = Vector([min(c[i] for c in corners) for i in range(3)])
            hi_o = Vector([max(c[i] for c in corners) for i in range(3)])
            if o.name.startswith(FASTENERS):
                if in_cut((lo_o + hi_o) / 2):
                    objs.remove(o)
                    bpy.data.objects.remove(o)
                continue
            if not overlaps_cut(lo_o, hi_o):
                continue
            at = 0   # first, so the bevel and the weighted normals see the cut faces too
            if o.name.startswith("volute"):
                # The volute is a surface: give it a wall first, so the cut shows one.
                sol = o.modifiers.new("wall", "SOLIDIFY")
                sol.thickness = 0.006
                sol.offset = -1
                o.modifiers.move(len(o.modifiers) - 1, at)
                at += 1
            b = o.modifiers.new("cut", "BOOLEAN")
            b.operation = "DIFFERENCE"
            b.solver = "EXACT"
            b.operand_type = "COLLECTION"
            b.collection = cutters
            b.material_mode = "TRANSFER"
            o.modifiers.move(len(o.modifiers) - 1, at)

# --- Join per material, UVs, export ----------------------------------------------------------------------------------

joined = []
for key, objs in PARTS.items():
    if not objs:
        continue
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    bpy.ops.object.convert(target="MESH")
    bpy.ops.object.join()
    obj = bpy.context.view_layer.objects.active
    obj.name = "pump_" + key
    obj.data.name = obj.name
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.uv.cube_project(cube_size=UV_SIZE[key], scale_to_bounds=False, correct_aspect=True)
    bpy.ops.object.mode_set(mode="OBJECT")
    joined.append(obj)

tris = sum(sum(len(p.vertices) - 2 for p in o.data.polygons) for o in joined)
print(f"PUMP triangles: {tris}")

root = bpy.data.objects.new("pump", None)
scene.collection.objects.link(root)
for o in joined:
    o.parent = root

bpy.ops.object.select_all(action="DESELECT")
root.select_set(True)
for o in joined:
    o.select_set(True)
bpy.ops.export_scene.gltf(
    filepath=OUT, export_format="GLB", use_selection=True, export_apply=True, export_yup=True,
    export_image_format="AUTO", export_texcoords=True, export_normals=True, export_tangents=False,
    export_materials="EXPORT", export_cameras=False, export_lights=False, export_animations=False,
)
print(f"PUMP glb: {os.path.getsize(OUT)} bytes")

if RENDER:
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 96
    scene.cycles.use_denoising = True
    scene.render.resolution_x, scene.render.resolution_y = 1400, 900
    world = bpy.data.worlds.new("w")
    scene.world = world
    world.use_nodes = True
    env = world.node_tree.nodes.new("ShaderNodeTexEnvironment")
    env.image = bpy.data.images.load(HDRI)
    world.node_tree.links.new(env.outputs["Color"], world.node_tree.nodes["Background"].inputs["Color"])
    floor = bpy.data.meshes.new("floor")
    fbm = bmesh.new()
    bmesh.ops.create_grid(fbm, x_segments=1, y_segments=1, size=4)
    fbm.to_mesh(floor)
    fo = bpy.data.objects.new("floor", floor)
    scene.collection.objects.link(fo)
    fm = bpy.data.materials.new("floor")
    fm.use_nodes = True
    fm.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (0.32, 0.32, 0.31, 1)
    fm.node_tree.nodes["Principled BSDF"].inputs["Roughness"].default_value = 0.8
    floor.materials.append(fm)
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    scene.collection.objects.link(cam)
    scene.camera = cam
    cam.data.lens = 50
    target = Vector((0.0, 0, 0.27))
    cam.location = Vector((1.05, -1.45, 0.85))
    cam.rotation_euler = (target - cam.location).to_track_quat("-Z", "Y").to_euler()
    scene.render.filepath = RENDER
    bpy.ops.render.render(write_still=True)
