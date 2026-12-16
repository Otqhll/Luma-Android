# Built-in wallpapers

![Black hole, Mars, Saturn and the Matterhorn](preview.jpg)

From left to right, the first three scenes are live. The Matterhorn uses a still render. The image shows the renderer at rest with no app controls, glass, tint or dimming. The renderer runs offline. Its [packaged maps and credits](../../TMessagesProj/src/mod/assets/wallpapers/) are committed alongside the app. Android builds need no external model tools.

## Sources

* [Mars GLB](https://science.nasa.gov/wp-content/uploads/2023/09/Mars_1_6792.glb) and [Saturn with rings](https://science.nasa.gov/resource/saturn-3d-model/) courtesy of NASA. Saturn by NASA Visualization Technology Applications and Development (VTAD). See [NASA media usage guidelines](https://www.nasa.gov/nasa-brand-center/images-and-media/).
* [Deep Star Maps 2020](https://svs.gsfc.nasa.gov/4851/) by NASA/Goddard Space Flight Center Scientific Visualization Studio. Gaia DR2 by ESA/Gaia/DPAC.
* [Black hole demo](https://ebruneton.github.io/black_hole_shader/demo/demo.html) and [ray tracer](https://github.com/ebruneton/black_hole_shader/tree/e72b3f293409893a6fa25528b29572c96fc57f57) by Eric Bruneton. The [ray tracer license](../../TMessagesProj/src/mod/assets/wallpapers/BLACK_HOLE_LICENSE.txt) and [dimensional_types license](../../TMessagesProj/src/mod/assets/wallpapers/DIMENSIONAL_TYPES_LICENSE.txt) ship with the assets.
* [Matterhorn](https://map.geo.admin.ch/?lang=en&topic=ech&E=2617044&N=1091627&zoom=6) elevation data © Federal Office of Topography swisstopo, [swissALTI3D](https://www.swisstopo.admin.ch/en/height-model-swissalti3d). See [open geodata terms](https://www.swisstopo.admin.ch/en/terms-of-use-free-geodata-and-geoservices).

## Regenerating the assets

Run the following sections in the same Bash session, starting at the repository root. Files are written to a temporary directory for inspection before copying them into the app. The examples use Python 3, ImageMagick 7 with WebP, FFmpeg with OpenEXR, a C++17 compiler, GDAL, and Blender 4.3 with Cycles.

```bash
set -euo pipefail
scripts="$PWD/Tools/wallpapers"
assets="$PWD/TMessagesProj/src/mod/assets/wallpapers"
work="$(mktemp -d)"
cd "$work"
mkdir output
```

### Planets and sky

The packer checks both NASA model hashes. It keeps the indexed positions, normals, texture coordinates and base color maps. One ring surface is sufficient for the two-sided projection. The app lights each body, draws the rear half of the rings behind the planet and composites the front half last.

```bash
curl -fLsS https://science.nasa.gov/wp-content/uploads/2023/09/Mars_1_6792.glb -o Mars.glb
curl -fLsS https://assets.science.nasa.gov/content/dam/science/psd/solar/2023/09/s/Saturn_1_120536.glb -o Saturn.glb
python3 "$scripts/pack_planets.py" output
curl -fLsS https://svs.gsfc.nasa.gov/vis/a000000/a004800/a004851/starmap_2020_4k.exr -o milky.exr
ffmpeg -loglevel error -i milky.exr -vf 'exposure=exposure=0.4,crop=1800:1800:1960:144,format=rgb24,scale=1536:1536' -frames:v 1 -quality 91 output/stars.webp
```

### Black hole

The preprocessor samples Bruneton’s TraceRay at two viewing angles and follows two paths to each disk radius. The viewer interpolates the resulting projections as the phone tilts. The plasma pattern, color, glow and rotation are artistic choices. The background stars move with parallax and do not undergo ray tracing.

```bash
git clone --no-checkout https://github.com/ebruneton/black_hole_shader.git lens
git -C lens checkout e72b3f293409893a6fa25528b29572c96fc57f57
git clone --no-checkout https://github.com/ebruneton/dimensional_types.git units
git -C units checkout 1bf62b699f91d380ae9cfe6516891a89af77186d
g++ -O3 -std=c++17 -Ilens -Iunits "$scripts/lens.cpp" lens/black_hole/preprocess/functions.cc -o lens_map
./lens_map > output/deflection.mesh
g++ -O3 -std=c++17 "$scripts/plasma.cpp" -o plasma
./plasma | magick -size 1024x512 -depth 8 rgba:- -quality 91 output/plasma.webp
```

### Matterhorn

These 72 elevation tiles cover 9 by 8 km in the Swiss LV95 grid. Resample to 4 m spacing. Blender uses the terrain normals and altitude to place snow, with warm side lighting and a cool sky. The wallpaper keeps the peak visible across gallery and phone aspect ratios.

```bash
mkdir alps
for x in {2614..2622}; do
    for y in {1090..1097}; do
        tile="swissalti3d_2024_${x}-${y}"
        curl -fLsS "https://data.geo.admin.ch/ch.swisstopo.swissalti3d/${tile}/${tile}_2_2056_5728.tif" -o "alps/${tile}.tif"
    done
done
gdalbuildvrt -q alps.vrt alps/*.tif
gdal_translate -q -of ENVI -ot Float32 -outsize 2250 2000 -r average alps.vrt alps.f32
blender -b --factory-startup -t 2 -noaudio -P "$scripts/alpine.py"
magick matterhorn.png -colorspace sRGB -resize 1792x2112 -quality 91 output/matterhorn.webp
```

Inspect the rendered maps in `$work/output`. To install the new maps locally, run `cp output/*.mesh output/*.webp "$assets/"`. The two license files and CREDITS.txt remain in that directory.
