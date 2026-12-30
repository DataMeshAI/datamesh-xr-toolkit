# The pump model

`app/src/main/assets/models/pump.glb` is a generic end-suction centrifugal pump made for this example: a motor with
cooling fins, a fan cowl and a terminal box with a blank nameplate, a coupling guard, a bearing bracket, a volute
casing with suction and discharge flanges and their bolts, on a base plate. It is about 1 m long, in metres, +Y up, the
shaft along +X; the app shows it at bench scale. It has no text, logo or brand, and is not a model of any real product.

It is built by the two scripts here, from CC0 material sets, and can be rebuilt:

1. Download the 1K-JPG sets `PaintedMetal002`, `PaintedMetal004`, `Metal009`, `Rubber004` and `Concrete031` from
   [ambientCG](https://ambientcg.com) (`https://ambientcg.com/get?file=<Set>_1K-JPG.zip`) and unzip each into a
   directory of its own name.
2. `python3 prepare_textures.py <download dir> <texture dir>` (needs Pillow): tinted colour maps, normal maps and
   roughness-metallic maps as JPEGs, at most 1024 px.
3. `blender --background --factory-startup --python make_pump.py -- <texture dir> pump.glb` (Blender 4.2 or later):
   the geometry, with bevelled edges and weighted normals, five PBR materials (blue and grey paint with light wear,
   safety-orange paint, brushed steel, rubber) and the glTF export, about 36,000 triangles and 1.9 MB.
   Add `render.png hdri.hdr` to render it under an HDRI for a look (any CC0 HDRI, for example from
   [Poly Haven](https://polyhaven.com/hdris)).

`app/src/main/assets/models/pump-cutaway.glb` is the same pump cut open, for the sensor view (`industrial.cutaway`,
`mode: variant`): `blender --background --factory-startup --python make_pump.py -- --cutaway <texture dir>
pump-cutaway.glb`. The front half of the casing, the suction and the discharge (the side the wearer sees, +Z in the
glTF) is cut away, the section faces painted in the safety orange, and an impeller is inside. Both models have the
temperature sensor: a generic probe in a thermowell entering the discharge from the back, its tip on the discharge's
axis, which the cutaway shows. About 41,000 triangles and 2.1 MB (it carries its own copy of the textures). It is
illustrative, not to scale.

`app/src/main/assets/models/pad.glb` is the low concrete pad each pump stands on (1.3 m by 0.75 m, 0.18 m high,
bevelled, its origin the middle of its top face) with a soft contact shadow on the floor round it, built by
`make_pad.py` the same way from the `Concrete031` set (add it to step 1; the shadow's texture is drawn by
`prepare_textures.py`): `blender --background --factory-startup --python make_pad.py -- <texture dir> pad.glb`.

The material sets are CC0 1.0 Universal; see [NOTICE](../../../NOTICE). `PumpModelTest` keeps the pump under 2 MB and
the cutaway under 3 MB.
