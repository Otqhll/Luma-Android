"""Pack only the indexed meshes and base-color maps used from the two NASA GLBs."""

import hashlib
import json
from pathlib import Path
import struct
import subprocess
import sys

sources = {
    "Mars": "0d27fc65fe3e6a5847cf0cd3a5c951538afdd49bd0513607d8a70e8ab1d8d7ac",
    "Saturn": "8dbfde533b13e938408d8aded1d1ce48a084806233f67775371d83013dba7d38",
}
out = Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=True)
for name, checksum in sources.items():
    data = Path(name + ".glb").read_bytes()
    if hashlib.sha256(data).hexdigest() != checksum:
        raise ValueError(f"Unexpected version of {name}.glb")
    n = struct.unpack_from("<I", data, 12)[0]
    doc = json.loads(data[20 : 20 + n])
    buffer = memoryview(data)[28 + n :]

    def view(i):
        v = doc["bufferViews"][i]
        offset = v.get("byteOffset", 0)
        return buffer[offset : offset + v["byteLength"]]

    def values(i, fmt):
        accessor = doc["accessors"][i]
        items = list(struct.iter_unpack("<" + fmt, view(accessor["bufferView"])))
        assert len(items) == accessor["count"]
        return items

    # Saturn's top and bottom have coincident geometry. The renderer draws both faces.
    for index, mesh in enumerate(doc["meshes"][:2]):
        stem = "rings" if index else name.lower()
        primitive = mesh["primitives"][0]
        attrs = primitive["attributes"]
        pos = values(attrs["POSITION"], "3f")
        normals = values(attrs["NORMAL"], "3f")
        uv = values(attrs["TEXCOORD_0"], "2f")
        faces = values(primitive["indices"], "H")
        assert len(pos) == len(normals) == len(uv) and len(faces) % 3 == 0
        with (out / (stem + ".mesh")).open("wb") as file:
            file.write(struct.pack(">4sHH", b"GLB1", len(pos), len(faces)))
            for p, normal, tex in zip(pos, normals, uv):
                file.write(
                    struct.pack(
                        ">6h2H",
                        *(round(v * 10000 / 500) for v in p),
                        *(round(v * 32767) for v in normal),
                        *(round(v * 65535) for v in tex),
                    )
                )
            for (i,) in faces:
                file.write(struct.pack(">H", i))
        pbr = doc["materials"][primitive["material"]]["pbrMetallicRoughness"]
        image = doc["textures"][pbr["baseColorTexture"]["index"]]["source"]
        png = view(doc["images"][image]["bufferView"])
        options = {
            "rings": ["-resize", "2048x8!", "-define", "webp:lossless=true"],
            "mars": ["-resize", "1536x1152!", "-modulate", "106,113", "-unsharp", "0x1+0.9+0.01"],
            "saturn": ["-resize", "1024x768!", "-level", "18%,96%,0.98", "-modulate", "105,97"],
        }
        subprocess.run(
            ["magick", "png:-", *options[stem], "-quality", "94", str(out / (stem + ".webp"))],
            input=png,
            check=True,
        )
