#!/usr/bin/env bash
# Build a Debian/Ubuntu .deb package around the PyInstaller Linux binary.
# Usage: bash linux/build_deb.sh [version] [binary-path]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="${1:-3.9.1}"
VERSION="${VERSION#v}"
BINARY="${2:-$ROOT/dist/Majra}"
OUT_DIR="$ROOT/dist_linux"
PKG_NAME="majra"
ARCH="amd64"
PKG_DIR="$ROOT/build/deb/${PKG_NAME}_${VERSION}_${ARCH}"

if [ ! -f "$BINARY" ]; then
  echo "Linux binary not found: $BINARY (run pyinstaller Majra-linux.spec first)" >&2
  exit 1
fi
if [ ! -f "$ROOT/linux/majra.png" ]; then
  echo "Missing linux/majra.png" >&2
  exit 1
fi

rm -rf "$PKG_DIR"
mkdir -p "$PKG_DIR/DEBIAN" \
         "$PKG_DIR/opt/majra" \
         "$PKG_DIR/usr/bin" \
         "$PKG_DIR/usr/share/applications" \
         "$PKG_DIR/usr/share/icons/hicolor/256x256/apps" \
         "$PKG_DIR/usr/share/doc/$PKG_NAME"

install -m 0755 "$BINARY" "$PKG_DIR/opt/majra/Majra"
install -m 0755 "$ROOT/linux/majra.sh" "$PKG_DIR/usr/bin/majra"
install -m 0644 "$ROOT/linux/majra.desktop" "$PKG_DIR/usr/share/applications/majra.desktop"
install -m 0644 "$ROOT/linux/majra.png" "$PKG_DIR/opt/majra/majra.png"
install -m 0644 "$ROOT/linux/majra.png" "$PKG_DIR/usr/share/icons/hicolor/256x256/apps/majra.png"
install -m 0644 "$ROOT/SECURITY.md" "$PKG_DIR/usr/share/doc/$PKG_NAME/SECURITY.md"
install -m 0644 "$ROOT/LICENSE" "$PKG_DIR/usr/share/doc/$PKG_NAME/copyright"

cat > "$PKG_DIR/DEBIAN/control" <<EOF
Package: $PKG_NAME
Version: $VERSION
Section: video
Priority: optional
Architecture: $ARCH
Maintainer: m7kor <m7kor@users.noreply.github.com>
Installed-Size: $(du -sk "$PKG_DIR" | cut -f1)
Depends: libc6 (>= 2.31), ffmpeg, xdg-utils
Recommends: chromium | google-chrome-stable | microsoft-edge-stable, nodejs, fonts-ibm-plex
Description: Majra media download studio
 Majra downloads video and audio from YouTube, TikTok, Instagram and X
 using a bundled yt-dlp engine with FFmpeg processing. It runs a local
 server and opens a focused app window in your installed browser.
EOF

cat > "$PKG_DIR/DEBIAN/postinst" <<'EOF'
#!/bin/sh
set -e
if command -v update-desktop-database >/dev/null 2>&1; then
  update-desktop-database -q /usr/share/applications || true
fi
if command -v gtk-update-icon-cache >/dev/null 2>&1; then
  gtk-update-icon-cache -q -t -f /usr/share/icons/hicolor || true
fi
exit 0
EOF
chmod 0755 "$PKG_DIR/DEBIAN/postinst"

cat > "$PKG_DIR/DEBIAN/postrm" <<'EOF'
#!/bin/sh
set -e
if command -v update-desktop-database >/dev/null 2>&1; then
  update-desktop-database -q /usr/share/applications || true
fi
exit 0
EOF
chmod 0755 "$PKG_DIR/DEBIAN/postrm"

mkdir -p "$OUT_DIR"
DEB_PATH="$OUT_DIR/${PKG_NAME}_${VERSION}_${ARCH}.deb"
# xz compression is supported by every dpkg version (zstd breaks older Debian 11 installs).
dpkg-deb -Zxz --build --root-owner-group "$PKG_DIR" "$DEB_PATH"
echo "Built $DEB_PATH"
