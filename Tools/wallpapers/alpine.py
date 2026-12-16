"""Render swisstopo's 2 m Matterhorn elevation model with Blender 4.3 / Cycles."""

import math
import os
import bpy
import numpy as np
from mathutils import Vector

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.engine = "CYCLES"
scene.cycles.max_bounces = 1
scene.cycles.diffuse_bounces = 0
scene.cycles.use_denoising = False
scene.render.image_settings.file_format = "PNG"
scene.view_settings.view_transform = "AgX"
scene.view_settings.look = "AgX - Medium High Contrast"
test = os.getenv("DRAFT") == "1"
scene.cycles.samples = 6 if test else 16
scene.render.resolution_x = 560 if test else 2240
scene.render.resolution_y = 660 if test else 2640
scene.render.resolution_percentage = 100
scene.render.filepath = os.path.abspath("matterhorn.png")

# LV95 origin at 2617044 E, 1091627 N. The grid is a resampling of the 9 x 8 km DEM.
z = np.fromfile("alps.f32", dtype="<f4").reshape(2000, 2250)
if test:
    z = z.reshape(1000, 2, 1125, 2).mean(axis=(1, 3))
rows, cols = z.shape
assert z.min() > 0 and 4450 < z.max() < 4500
x, y = np.meshgrid(np.arange(cols, dtype="f") + 0.5, np.arange(rows, dtype="f") + 0.5)
xyz = np.stack((9 * x / cols - 3.044, 6.373 - 8 * y / rows, z * 0.001), axis=-1).ravel()
i = np.arange(rows * cols, dtype=np.int32).reshape(rows, cols)[:-1, :-1]
quad = np.stack((i, i + cols, i + cols + 1, i + 1), axis=-1).ravel()
mesh = bpy.data.meshes.new("swissALTI3D")
mesh.vertices.add(rows * cols)
mesh.vertices.foreach_set("co", xyz)
mesh.loops.add(len(quad))
mesh.loops.foreach_set("vertex_index", quad)
mesh.polygons.add(i.size)
mesh.polygons.foreach_set("loop_start", np.arange(0, len(quad), 4, dtype="i"))
mesh.update(calc_edges=True)
rock = bpy.data.objects.new("Matterhorn", mesh)
scene.collection.objects.link(rock)
del xyz, quad, x, y


def node(kind, **values):
    n = tree.nodes.new("ShaderNode" + kind)
    for k, v in values.items():
        if isinstance(v, bpy.types.NodeSocket):
            tree.links.new(v, n.inputs[k])
        else:
            n.inputs[k].default_value = v
    return n


def mathop(op, a, b):
    n = node("Math")
    n.operation = op
    for i, v in enumerate((a, b)):
        if isinstance(v, bpy.types.NodeSocket):
            tree.links.new(v, n.inputs[i])
        else:
            n.inputs[i].default_value = v
    return n.outputs[0]


def ramp(value, stops):
    n = node("ValToRGB", Fac=value)
    r = n.color_ramp
    r.elements.remove(r.elements[1])
    for i, (p, c) in enumerate(stops):
        t = r.elements.new(p) if i else r.elements[0]
        t.position = p
        t.color = (*c, 1)
    return n.outputs[0]


def z_comp(v):
    return node("SeparateXYZ", Vector=v).outputs["Z"]


material = bpy.data.materials.new("Alpine schist and snow")
mesh.materials.append(material)
material.use_nodes = True
tree = material.node_tree
tree.nodes.clear()
g = node("NewGeometry")
noise = node("TexNoise", Vector=g.outputs["Position"], Scale=48, Detail=4).outputs["Fac"]
snow = mathop(
    "ADD", z_comp(g.outputs["Normal"]), mathop("MULTIPLY", mathop("SUBTRACT", noise, 0.5), 0.92)
)
snow = mathop(
    "ADD", snow, mathop("MULTIPLY", mathop("SUBTRACT", z_comp(g.outputs["Position"]), 3.4), 0.22)
)
diff = ramp(
    snow,
    [
        (0.0, (0.025, 0.032, 0.055)),
        (0.49, (0.08, 0.085, 0.11)),
        (0.67, (0.42, 0.51, 0.63)),
        (0.75, (0.89, 0.93, 1)),
    ],
)
bsdf = node("BsdfDiffuse", Color=diff)
tree.links.new(bsdf.outputs[0], node("OutputMaterial").inputs[0])

scene.world = bpy.data.worlds.new("Blue hour")
scene.world.use_nodes = True
tree = scene.world.node_tree
tree.nodes.clear()
camdir = z_comp(node("TexCoord").outputs["Generated"])
sky = ramp(
    mathop("ADD", mathop("MULTIPLY", camdir, 1.8), 0.18),
    [
        (0.0, (0.46, 0.19, 0.15)),
        (0.21, (1.7, 0.45, 0.17)),
        (0.30, (0.98, 0.274, 0.14)),
        (0.435, (0.22, 0.13, 0.245)),
        (0.67, (0.039, 0.081, 0.202)),
        (1.0, (0.003, 0.01, 0.040)),
    ],
)
light = node(
    "MixRGB",
    Fac=node("LightPath").outputs["Is Camera Ray"],
    Color1=(0.077, 0.13, 0.255, 1),
    Color2=sky,
)
bg = node("Background", Color=light.outputs[0])
tree.links.new(bg.outputs[0], node("OutputWorld").inputs["Surface"])
sun = bpy.data.lights.new("Sun", "SUN")
sun.energy = 8.5
sun.color = (1, 0.31, 0.095)
sun.angle = 0.018
lamp = bpy.data.objects.new("Sun", sun)
scene.collection.objects.link(lamp)
lamp.rotation_euler = Vector((-1, 0.33, -0.1)).to_track_quat("-Z", "Y").to_euler()
camera = bpy.data.cameras.new("Alpenglow")
cam = bpy.data.objects.new("Camera", camera)
scene.collection.objects.link(cam)
scene.camera = cam
cam.location = (3.9, 3.98, 3.08)
cam.rotation_euler = (Vector((0.0, 0.0, 3.79)) - cam.location).to_track_quat("-Z", "Y").to_euler()
camera.angle = math.radians(42)
camera.clip_start = 0.01
camera.clip_end = 30
bpy.ops.render.render(write_still=True)
