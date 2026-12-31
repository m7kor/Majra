#!/usr/bin/env python3
"""Generate an Ed25519 key pair for Majra update manifests.

Usage:
    python scripts/generate_update_key.py

Store the printed PRIVATE key as the GitHub Actions secret
MAJRA_UPDATE_SIGNING_KEY (never commit it). Put the PUBLIC key into:
  - backend/update_security.py  (UPDATE_PUBLIC_KEY_B64)
  - android/app/src/main/java/com/majra/app/data/UpdateVerifier.kt (PUBLIC_KEY_B64)
"""
import base64

from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey


def main():
    private_key = Ed25519PrivateKey.generate()
    private_raw = private_key.private_bytes(
        serialization.Encoding.Raw,
        serialization.PrivateFormat.Raw,
        serialization.NoEncryption(),
    )
    public_raw = private_key.public_key().public_bytes(
        serialization.Encoding.Raw,
        serialization.PublicFormat.Raw,
    )
    print("MAJRA_UPDATE_SIGNING_KEY=" + base64.b64encode(private_raw).decode("ascii"))
    print("UPDATE_PUBLIC_KEY_B64=" + base64.b64encode(public_raw).decode("ascii"))


if __name__ == "__main__":
    main()
