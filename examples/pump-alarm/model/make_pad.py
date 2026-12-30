# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0
"""Builds the low concrete pad a pump stands on, with a soft contact shadow on the floor round it, in Blender, and
exports it as a binary glTF.

Usage:
    blender --background --factory-startup --python make_pad.py -- <texture dir> <out.glb> [height length depth]

<texture dir> is the output of prepare_textures.py. The pad is 0.18 m high, 1.3 m long and 0.75 m deep by default
(a little larger than the pump's base plate), with bevelled edges; its origin is the middle of its top face, so it
goes at the same pose as the pump on it. +Y up in the glTF, its length along +X.
"""

import os
import sys

import bpy
import bmesh
from mathutils import Vector

argv = sys.argv[sys.argv.index("--") + 1:]
TEX, OUT = argv[0], argv[1]
HEIGHT = float(argv[2]) if len(argv) > 2 else 0.18
LENGTH = float(argv[3]) if len(argv) > 3 else 1.3
DEPTH = float(argv[4]) if len(argv) > 4 else 0.75

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene


def image(name, non_color=False):
    img = bpy.data.images.load(os.path.join(TEX, name))
    if non_color:
        img.colorspace_settings.name = "Non-Color"
    return img


# Concrete.
m = bpy.data.materials.new("Concrete")
m.use_nodes = True
m.use_backface_culling = True
nt = m.node_tree
bsdf = nt.nodes["Principled BSDF"]
tc = nt.nodes.new("ShaderNodeTexImage")
tc.image = image("concrete_color.jpg")
nt.links.new(tc.outputs["Color"], bsdf.inputs["Base Color"])
trm = nt.nodes.new("ShaderNodeTexImage")
trm.image = image("concrete_rm.jpg", True)
sep = nt.nodes.new("ShaderNodeSeparateColor")
nt.links.new(trm.outputs["Color"], sep.inputs["Color"])
nt.links.new(sep.outputs["Green"], bsdf.inputs["Roughness"])
nt.links.new(sep.outputs["Blue"], bsdf.inputs["Metallic"])
tn = nt.nodes.new("ShaderNodeTexImage")
tn.image = image("concrete_normal.jpg", True)
nm = nt.nodes.new("ShaderNodeNormalMap")
nt.links.new(tn.outputs["Color"], nm.inputs["Color"])
nt.links.new(nm.outputs["Normal"], bsdf.inputs["Normal"])

# The contact shadow: black, blended by the texture's alpha.
sm = bpy.data.materials.new("ContactShadow")
sm.use_nodes = True
sm.blend_method = "BLEND"
snt = sm.node_tree
sb = snt.nodes["Principled BSDF"]
sb.inputs["Base Color"].default_value = (0, 0, 0, 1)
sb.inputs["Roughness"].default_value = 1.0
st = snt.nodes.new("ShaderNodeTexImage")
st.image = image("contact_shadow.png")
snt.links.new(st.outputs["Alpha"], sb.inputs["Alpha"])


def obj_from(bm, name, mat):
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    o = bpy.data.objects.new(name, me)
    scene.collection.objects.link(o)
    o.data.materials.append(mat)
    return o


bm = bmesh.new()
bmesh.ops.create_cube(bm, size=1.0)
bmesh.ops.scale(bm, vec=Vector((LENGTH, DEPTH, HEIGHT)), verts=bm.verts)
bmesh.ops.translate(bm, vec=Vector((0, 0, -HEIGHT / 2)), verts=bm.verts)
pad = obj_from(bm, "pad", m)
for p in pad.data.polygons:
    p.use_smooth = True
b = pad.modifiers.new("bevel", "BEVEL")
b.width = 0.025
b.segments = 3
b.harden_normals = True
pad.modifiers.new("smooth", "WEIGHTED_NORMAL").keep_sharp = True

# The shadow quad on the floor, a little larger than the pad, its UVs the whole texture.
bm = bmesh.new()
s = bmesh.ops.create_grid(bm, x_segments=1, y_segments=1, size=0.5)
bmesh.ops.scale(bm, vec=Vector((LENGTH + 0.5, DEPTH + 0.5, 1)), verts=bm.verts)
bmesh.ops.translate(bm, vec=Vector((0, 0, -HEIGHT + 0.003)), verts=bm.verts)
uv = bm.loops.layers.uv.new("UVMap")
for f in bm.faces:
    for loop in f.loops:
        co = loop.vert.co
        loop[uv].uv = (co.x / (LENGTH + 0.5) + 0.5, co.y / (DEPTH + 0.5) + 0.5)
shadow = obj_from(bm, "contact_shadow", sm)

bpy.ops.object.select_all(action="DESELECT")
bpy.context.view_layer.objects.active = pad
pad.select_set(True)
bpy.ops.object.convert(target="MESH")
bpy.ops.object.mode_set(mode="EDIT")
bpy.ops.mesh.select_all(action="SELECT")
bpy.ops.uv.cube_project(cube_size=0.8, scale_to_bounds=False, correct_aspect=True)
bpy.ops.object.mode_set(mode="OBJECT")

bpy.ops.object.select_all(action="DESELECT")
pad.select_set(True)
shadow.select_set(True)
bpy.ops.export_scene.gltf(
    filepath=OUT, export_format="GLB", use_selection=True, export_apply=True, export_yup=True,
    export_image_format="AUTO", export_materials="EXPORT", export_cameras=False, export_lights=False,
    export_animations=False,
)
print(f"PAD glb: {os.path.getsize(OUT)} bytes")
