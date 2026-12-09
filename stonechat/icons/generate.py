# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

"""Regenerates the Stonechat launcher and notification icon assets from the geometry in the icon spec.

Run from the repository root:  python3 stonechat/icons/generate.py
Needs: shapely, cairosvg.

Writes:
- stonechat/icons/*.svg                 the SVG sources (coral and graphite foreground, one-colour layer, notification icon)
- appicon/stonechat/src/main/res/...    vector drawables, legacy and round launcher PNGs
- app/src/main/res/drawable/ic_notification.xml   notification icon (overrides Element's by resource merging)
- stonechat/build-log/img/M01/*.png     rendered previews (only with --previews)
- stonechat/build-log/img/M13a/*.png    rendered previews of both schemes (only with --previews-m13a)

M13a: also writes the graphite scheme (ic_launcher_graphite_*), for the launcher alias the user picks in Settings > Appearance.
Same geometry, same one-colour layer; only the colours differ (icon-spec.md, "Colours").
"""

import sys
from pathlib import Path

import cairosvg
from shapely import affinity
from shapely.geometry import LineString, Point, Polygon
from shapely.ops import unary_union

ROOT = Path(__file__).resolve().parents[2]
ICONS = ROOT / "stonechat" / "icons"
RES = ROOT / "appicon" / "stonechat" / "src" / "main" / "res"
APP_RES = ROOT / "app" / "src" / "main" / "res"
IMG = ROOT / "stonechat" / "build-log" / "img" / "M01"
IMG_M13A = ROOT / "stonechat" / "build-log" / "img" / "M13a"

CORAL = "#FF8A73"
GRAPHITE = "#1E1E20"
BIRD_DARK = "#141415"

XML_HEAD = """<?xml version="1.0" encoding="utf-8"?>
<!--
  ~ Copyright (c) 2026 gureet
  ~
  ~ SPDX-License-Identifier: AGPL-3.0-only
  ~ Please see LICENSE files in the repository root for full details.
  -->
"""


def foreground_svg(bird: str, eye: str) -> str:
    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M55 67L52.33 108" fill="none" stroke="{bird}" stroke-width="2.6" stroke-linecap="round"/>
  <path d="M45 63L36 75" fill="none" stroke="{bird}" stroke-width="6" stroke-linecap="round"/>
  <circle cx="52" cy="56" r="13" fill="{bird}"/>
  <path d="M59 40.5L56.5 46" fill="none" stroke="{bird}" stroke-width="17" stroke-linecap="round"/>
  <path d="M65.5 37.5L72.5 40.5L65.5 43.5Z" fill="{bird}"/>
  <ellipse cx="52.5" cy="53.5" rx="4.6" ry="2.4" transform="rotate(-15 52.5 53.5)" fill="#FFFFFF"/>
  <circle cx="61.6" cy="38.6" r="1.4" fill="{eye}"/>
</svg>
"""


MONO_SVG = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <defs>
    <mask id="holes">
      <rect width="108" height="108" fill="#FFFFFF"/>
      <ellipse cx="52.5" cy="53.5" rx="4.6" ry="2.4" transform="rotate(-15 52.5 53.5)" fill="#000000"/>
      <circle cx="61.6" cy="38.6" r="1.4" fill="#000000"/>
    </mask>
  </defs>
  <g mask="url(#holes)">
    <path d="M55 67L52.33 108" fill="none" stroke="#000000" stroke-width="2.6" stroke-linecap="round"/>
    <path d="M45 63L36 75" fill="none" stroke="#000000" stroke-width="6" stroke-linecap="round"/>
    <circle cx="52" cy="56" r="13" fill="#000000"/>
    <path d="M59 40.5L56.5 46" fill="none" stroke="#000000" stroke-width="17" stroke-linecap="round"/>
    <path d="M65.5 37.5L72.5 40.5L65.5 43.5Z" fill="#000000"/>
  </g>
</svg>
"""


def mono_shape():
    """The one-colour layer as one polygon with real holes (vector drawables have no masks)."""
    q = 48
    stem = LineString([(55, 67), (52.33, 108)]).buffer(1.3, quad_segs=q)
    tail = LineString([(45, 63), (36, 75)]).buffer(3, quad_segs=q)
    body = Point(52, 56).buffer(13, quad_segs=q)
    head = LineString([(59, 40.5), (56.5, 46)]).buffer(8.5, quad_segs=q)
    beak = Polygon([(65.5, 37.5), (72.5, 40.5), (65.5, 43.5)])
    shape = unary_union([stem, tail, body, head, beak])
    patch = affinity.rotate(affinity.scale(Point(52.5, 53.5).buffer(1, quad_segs=q), 4.6, 2.4), -15, origin=(52.5, 53.5))
    eye = Point(61.6, 38.6).buffer(1.4, quad_segs=q)
    return shape.difference(patch).difference(eye).simplify(0.005)


def polygon_path(geom, dx=0.0, dy=0.0) -> str:
    polys = [geom] if geom.geom_type == "Polygon" else list(geom.geoms)
    parts = []
    for poly in polys:
        for ring in [poly.exterior, *poly.interiors]:
            pts = list(ring.coords)[:-1]
            seg = " ".join(f"L{x - dx:.2f},{y - dy:.2f}" for x, y in pts[1:])
            parts.append(f"M{pts[0][0] - dx:.2f},{pts[0][1] - dy:.2f} {seg}Z")
    return " ".join(parts)


def circle_path(cx, cy, r) -> str:
    return f"M{cx - r:g},{cy:g} a{r:g},{r:g} 0 1,0 {2 * r:g},0 a{r:g},{r:g} 0 1,0 {-2 * r:g},0z"


def foreground_xml(bird: str = BIRD_DARK, eye: str = CORAL) -> str:
    return XML_HEAD + f"""<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:pathData="M55,67L52.33,108"
        android:strokeColor="{BIRD_DARK}"
        android:strokeWidth="2.6"
        android:strokeLineCap="round" />
    <path
        android:pathData="M45,63L36,75"
        android:strokeColor="{BIRD_DARK}"
        android:strokeWidth="6"
        android:strokeLineCap="round" />
    <path
        android:fillColor="{BIRD_DARK}"
        android:pathData="{circle_path(52, 56, 13)}" />
    <path
        android:pathData="M59,40.5L56.5,46"
        android:strokeColor="{BIRD_DARK}"
        android:strokeWidth="17"
        android:strokeLineCap="round" />
    <path
        android:fillColor="{BIRD_DARK}"
        android:pathData="M65.5,37.5L72.5,40.5L65.5,43.5Z" />
    <group
        android:pivotX="52.5"
        android:pivotY="53.5"
        android:rotation="-15">
        <path
            android:fillColor="#FFFFFF"
            android:pathData="M47.9,53.5 a4.6,2.4 0 1,0 9.2,0 a4.6,2.4 0 1,0 -9.2,0z" />
    </group>
    <path
        android:fillColor="{CORAL}"
        android:pathData="{circle_path(61.6, 38.6, 1.4)}" />
</vector>
"""


def mono_xml(width_dp, viewport, dx, dy, shape) -> str:
    return XML_HEAD + f"""<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{width_dp}dp"
    android:height="{width_dp}dp"
    android:viewportWidth="{viewport}"
    android:viewportHeight="{viewport}">
    <path
        android:fillColor="#000000"
        android:fillType="evenOdd"
        android:pathData="{polygon_path(shape, dx, dy)}" />
</vector>
"""


def background_xml(color: str = CORAL) -> str:
    return XML_HEAD + f"""<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="{color}"
        android:pathData="M0,0h108v108h-108z" />
</vector>
"""


def adaptive_xml(prefix: str = "ic_launcher") -> str:
    # The one-colour layer is shared by both schemes.
    return XML_HEAD + f"""<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/{prefix}_background" />
    <foreground android:drawable="@drawable/{prefix}_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
"""


def legacy_svg(round_icon: bool, ground: str = CORAL, bird: str = BIRD_DARK, eye: str = CORAL) -> str:
    clip = '<circle cx="54" cy="54" r="36"/>' if round_icon else '<rect x="18" y="18" width="72" height="72" rx="14"/>'
    inner = foreground_svg(bird, eye).split("\n", 1)[1].rsplit("</svg>", 1)[0]
    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72">
  <clipPath id="c">{clip}</clipPath>
  <g clip-path="url(#c)"><rect width="108" height="108" fill="{ground}"/>
{inner}  </g>
</svg>
"""


def write(path: Path, text: str):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)


def main():
    previews = "--previews" in sys.argv
    previews_m13a = "--previews-m13a" in sys.argv
    shape = mono_shape()
    # SVG sources
    write(ICONS / "foreground-coral.svg", foreground_svg(BIRD_DARK, CORAL))
    write(ICONS / "foreground-graphite.svg", foreground_svg(CORAL, GRAPHITE))
    write(ICONS / "monochrome.svg", MONO_SVG)
    notif_svg = MONO_SVG.replace('viewBox="0 0 108 108"', 'viewBox="28 30 50 50"')
    write(ICONS / "notification.svg", notif_svg)
    # Adaptive icon
    write(RES / "drawable" / "ic_launcher_background.xml", background_xml())
    write(RES / "drawable" / "ic_launcher_foreground.xml", foreground_xml())
    write(RES / "drawable" / "ic_launcher_monochrome.xml", mono_xml(108, 108, 0, 0, shape))
    write(RES / "mipmap-anydpi-v26" / "ic_launcher.xml", adaptive_xml())
    write(RES / "mipmap-anydpi-v26" / "ic_launcher_round.xml", adaptive_xml())
    # Legacy (API 24-25) icons
    for density, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        for name, rnd in (("ic_launcher", False), ("ic_launcher_round", True)):
            out = RES / f"mipmap-{density}" / f"{name}.png"
            out.parent.mkdir(parents=True, exist_ok=True)
            cairosvg.svg2png(bytestring=legacy_svg(rnd).encode(), write_to=str(out), output_width=px, output_height=px)
    # M13a: the graphite scheme. Coral bird, graphite ground, graphite eye; the white neck patch and the one-colour layer are shared.
    write(RES / "drawable" / "ic_launcher_graphite_background.xml", background_xml(GRAPHITE))
    write(RES / "drawable" / "ic_launcher_graphite_foreground.xml", foreground_xml(CORAL, GRAPHITE))
    write(RES / "mipmap-anydpi-v26" / "ic_launcher_graphite.xml", adaptive_xml("ic_launcher_graphite"))
    write(RES / "mipmap-anydpi-v26" / "ic_launcher_graphite_round.xml", adaptive_xml("ic_launcher_graphite"))
    for density, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        for name, rnd in (("ic_launcher_graphite", False), ("ic_launcher_graphite_round", True)):
            out = RES / f"mipmap-{density}" / f"{name}.png"
            cairosvg.svg2png(bytestring=legacy_svg(rnd, GRAPHITE, CORAL, GRAPHITE).encode(), write_to=str(out), output_width=px, output_height=px)
    # Notification icon: the one-colour layer cropped to viewBox 28 30 50 50
    write(APP_RES / "drawable" / "ic_notification.xml", mono_xml(24, 50, 28, 30, shape))
    if previews:
        IMG.mkdir(parents=True, exist_ok=True)
        # Launcher icon as an adaptive icon seen through a circle mask (visible area is the centre 72x72)
        fg = foreground_svg(BIRD_DARK, CORAL).split("\n", 1)[1].rsplit("</svg>", 1)[0]
        for name, clip in (("launcher-coral-circle", '<circle cx="54" cy="54" r="36"/>'),
                           ("launcher-coral-square", '<rect x="18" y="18" width="72" height="72" rx="14"/>')):
            svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72"><clipPath id="c">{clip}</clipPath><g clip-path="url(#c)"><rect width="108" height="108" fill="{CORAL}"/>{fg}</g></svg>'
            cairosvg.svg2png(bytestring=svg.encode(), write_to=str(IMG / f"{name}.png"), output_width=432, output_height=432)
        # One-colour layer from the drawable's polygon, tinted as a themed icon, on the full 108 canvas
        d = polygon_path(shape)
        svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108"><rect width="108" height="108" fill="#2F3133"/>'
               f'<circle cx="54" cy="54" r="36" fill="#3A3D40"/><path d="{d}" fill="#C3E0F6" fill-rule="evenodd"/></svg>')
        cairosvg.svg2png(bytestring=svg.encode(), write_to=str(IMG / "launcher-monochrome-themed.png"), output_width=432, output_height=432)
        # Notification icon: the drawable's polygon at 50x50, white on dark status-bar grey, large and at 24 px
        d = polygon_path(shape, 28, 30)
        svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 50 50"><rect width="50" height="50" fill="#202124"/><path d="{d}" fill="#FFFFFF" fill-rule="evenodd"/></svg>'
        cairosvg.svg2png(bytestring=svg.encode(), write_to=str(IMG / "notification-large.png"), output_width=400, output_height=400)
        cairosvg.svg2png(bytestring=svg.encode(), write_to=str(IMG / "notification-24px.png"), output_width=24, output_height=24)
        cairosvg.svg2png(bytestring=svg.encode(), write_to=str(IMG / "notification-72px.png"), output_width=72, output_height=72)
        # Reference render straight from the spec's SVG source (masked), to compare against the polygon render
        cairosvg.svg2png(bytestring=MONO_SVG.replace("<g mask", '<rect width="108" height="108" fill="#fff"/><g mask').encode(),
                         write_to=str(IMG / "spec-monochrome-reference.png"), output_width=432, output_height=432)

    if previews_m13a:
        IMG_M13A.mkdir(parents=True, exist_ok=True)
        # Both schemes as adaptive icons seen through a circle and a rounded square, and the legacy PNG source (API 24 and 25).
        for scheme, ground, bird, eye in (("coral", CORAL, BIRD_DARK, CORAL), ("graphite", GRAPHITE, CORAL, GRAPHITE)):
            fg = foreground_svg(bird, eye).split("\n", 1)[1].rsplit("</svg>", 1)[0]
            for shape, clip in (("circle", '<circle cx="54" cy="54" r="36"/>'), ("square", '<rect x="18" y="18" width="72" height="72" rx="14"/>')):
                svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72"><clipPath id="c">{clip}</clipPath>'
                       f'<g clip-path="url(#c)"><rect width="108" height="108" fill="{ground}"/>{fg}</g></svg>')
                cairosvg.svg2png(bytestring=svg.encode(), write_to=str(IMG_M13A / f"launcher-{scheme}-{shape}.png"), output_width=432, output_height=432)
            cairosvg.svg2png(bytestring=legacy_svg(True, ground, bird, eye).encode(), write_to=str(IMG_M13A / f"launcher-{scheme}-legacy-round-192px.png"),
                             output_width=192, output_height=192)


if __name__ == "__main__":
    main()
