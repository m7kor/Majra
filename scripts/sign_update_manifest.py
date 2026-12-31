#!/usr/bin/env python3
"""Create a signed update manifest for a release asset.

Writes two files next to each other in --out-dir:
    <asset-name>.manifest.json       canonical JSON manifest
    <asset-name>.manifest.json.sig   base64 Ed25519 signature over the manifest bytes

The private key is read from the MAJRA_UPDATE_SIGNING_KEY environment variable
(base64 raw 32-byte Ed25519 seed, stored as a GitHub Actions secret) or from
--key-file. If the key is absent the script exits with code 0 and prints a
warning unless --require-key is passed, so unsigned builds still publish but
are never auto-installed by Majra.
"""
import argparse
import base64
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from backend.update_security import build_manifest  # noqa: E402


def load_private_key(key_file: str | None):
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

    raw = os.environ.get("MAJRA_UPDATE_SIGNING_KEY", "").strip()
    if not raw and key_file:
        text = Path(key_file).read_text(encoding="utf-8")
        for line in text.splitlines():
            line = line.strip()
            if line.startswith("MAJRA_UPDATE_SIGNING_KEY="):
                raw = line.split("=", 1)[1].strip()
                break
        if not raw:
            raw = text.strip()
    if not raw:
        return None
    seed = base64.b64decode("".join(raw.split()), validate=True)
    if len(seed) != 32:
        raise SystemExit("MAJRA_UPDATE_SIGNING_KEY must be a base64 raw 32-byte Ed25519 seed")
    return Ed25519PrivateKey.from_private_bytes(seed)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--asset", required=True, help="Path to the built .exe or .apk")
    parser.add_argument("--version", required=True, help="Release tag/version, e.g. v3.9.0")
    parser.add_argument("--out-dir", default=None, help="Output directory (default: asset directory)")
    parser.add_argument("--key-file", default=None)
    parser.add_argument("--require-key", action="store_true")
    args = parser.parse_args()

    asset_path = Path(args.asset)
    if not asset_path.is_file():
        raise SystemExit(f"asset not found: {asset_path}")
    out_dir = Path(args.out_dir) if args.out_dir else asset_path.parent
    out_dir.mkdir(parents=True, exist_ok=True)

    private_key = load_private_key(args.key_file)
    if private_key is None:
        msg = "MAJRA_UPDATE_SIGNING_KEY is not configured; skipping signed manifest generation"
        if args.require_key:
            raise SystemExit(msg)
        print(f"::warning::{msg}")
        return 0

    manifest = build_manifest(args.version, asset_path.name, str(asset_path))
    signature = private_key.sign(manifest)

    manifest_path = out_dir / f"{asset_path.name}.manifest.json"
    signature_path = out_dir / f"{asset_path.name}.manifest.json.sig"
    manifest_path.write_bytes(manifest)
    signature_path.write_text(base64.b64encode(signature).decode("ascii"), encoding="ascii")
    print(f"Signed manifest created: {manifest_path.name} + {signature_path.name}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
