#!/usr/bin/env python3
"""Copy shared extension sources into the Chrome/Firefox folders and build zip packages."""
from __future__ import annotations

import shutil
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SHARED = ROOT / "extensions" / "shared"
TARGETS = ["chrome", "firefox"]
SHARED_FILES = ["popup.html", "popup.css", "popup.js", "background.js"]


def generate_icons() -> None:
    try:
        from PIL import Image, ImageDraw
    except Exception:
        return
    icons_dir = SHARED / "icons"
    icons_dir.mkdir(parents=True, exist_ok=True)
    for size in (16, 32, 48, 128):
        scale = 4
        big = size * scale
        img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
        draw = ImageDraw.Draw(img)
        radius = int(big * 0.28)
        draw.rounded_rectangle([0, 0, big - 1, big - 1], radius=radius, fill=(11, 11, 16, 255))
        # warm gradient wash in the corner
        for i in range(big):
            a = int(70 * (1 - i / big))
            draw.line([(0, i), (big, i)], fill=(255, 77, 109, a))
        # waveform arrow
        pts = []
        w = max(2, int(big * 0.085))
        for k in range(0, 101):
            t = k / 100
            x = big * (0.18 + 0.50 * t)
            y = big * (0.66 - 0.20 * (t ** 0.7) - 0.11 * (1 - abs(2 * t - 1)) * 2 * t)
            pts.append((x, y))
        draw.line(pts, fill=(255, 196, 120, 255), width=w, joint="curve")
        draw.line([(big * 0.62, big * 0.30), (big * 0.80, big * 0.26), (big * 0.82, big * 0.44)], fill=(255, 196, 120, 255), width=w, joint="curve")
        img = img.resize((size, size), Image.LANCZOS)
        img.save(icons_dir / f"icon{size}.png")


def sync_target(target: str) -> Path:
    dest = ROOT / "extensions" / target
    dest.mkdir(parents=True, exist_ok=True)
    for name in SHARED_FILES:
        shutil.copy2(SHARED / name, dest / name)
    icons_src = SHARED / "icons"
    icons_dst = dest / "icons"
    icons_dst.mkdir(exist_ok=True)
    if icons_src.is_dir():
        for icon in icons_src.glob("*.png"):
            shutil.copy2(icon, icons_dst / icon.name)
    return dest


def zip_dir(src: Path, out_zip: Path) -> None:
    out_zip.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(out_zip, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        for path in sorted(src.rglob("*")):
            if path.is_file() and path.name != "manifest.json.bak":
                archive.write(path, path.relative_to(src).as_posix())


def main() -> int:
    generate_icons()
    dist = ROOT / "dist" / "extensions"
    for target in TARGETS:
        folder = sync_target(target)
        if "--zip" in sys.argv:
            zip_dir(folder, dist / f"majra-{target}-extension.zip")
    print("Extensions synced:", ", ".join(TARGETS))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
