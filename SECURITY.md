# Majra Security Model

This document describes the security controls added after the December 2026 audit.

## 1. Signed updates (Windows + Android)

Both applications verify releases against the **same Ed25519 public key embedded in the
source code**:

- `backend/update_security.py` → `UPDATE_PUBLIC_KEY_B64`
- `android/app/src/main/java/com/majra/app/data/UpdateVerifier.kt` → `PUBLIC_KEY_B64`

Every installable release asset must be accompanied by two extra GitHub Release assets:

| Asset | Content |
| --- | --- |
| `<asset-name>.manifest.json` | `{"version":"vX.Y.Z","asset_name":"<asset-name>","sha256":"<hex>","size":<bytes>}` |
| `<asset-name>.manifest.json.sig` | base64 Ed25519 signature over the exact manifest bytes |

The applications only offer in-app installation when:

1. The asset URL belongs to `https://github.com/<repo>/releases/download/...` for the same repo.
2. The manifest signature verifies with the embedded public key.
3. The manifest `version` and `asset_name` match the release being installed.
4. The downloaded file size and SHA-256 match the manifest, and a hard size cap is enforced
   (300 MB for both `.exe` and `.apk`).
5. The file was downloaded into a private staging location (Android: random `.part` file in
   `cacheDir/updates`, sanitized basename, canonical-path check; Windows: per-download temp dir).
6. On Windows the current executable is backed up (`Majra.exe.bak`) and automatically restored if
   the new version exits within 15 seconds.

Without a valid signed manifest, the app shows a notice and falls back to a manual download link;
it never auto-installs the release.

### One-time setup for maintainers

1. Generate a key pair (if you rotate keys):
   ```bash
   python scripts/generate_update_key.py
   ```
2. Store the printed private key as the GitHub Actions secret
   `MAJRA_UPDATE_SIGNING_KEY` (base64 raw 32-byte Ed25519 seed). **Never commit it.**
3. Put the printed public key into `UPDATE_PUBLIC_KEY_B64` and `PUBLIC_KEY_B64`.
4. Configure release secrets:
   - Android signing: `MAJRA_KEYSTORE_BASE64`, `MAJRA_KEYSTORE_PASSWORD`, `MAJRA_KEY_ALIAS`,
     `MAJRA_KEY_PASSWORD` (release builds fail without them; debug signing is never used for release).
   - Update manifest signing: `MAJRA_UPDATE_SIGNING_KEY` (release tags fail without it).

The CI workflows generate the manifest and signature automatically for every release tag.

### Authenticode (Windows, optional defence in depth)

The signed manifest is the primary trust anchor. For an additional publisher check:

- Sign `Majra.exe` with an Authenticode certificate in your pipeline, and/or
- Pin the signer certificate SHA-1 thumbprint(s) in `UPDATE_SIGNER_THUMBPRINTS` inside
  `backend/update_security.py`, or run with `MAJRA_REQUIRE_AUTHENTICODE=1`.

When thumbprints are pinned, any update must carry a valid Authenticode signature from that
signer. An executable with an invalid Authenticode signature is always rejected.

## 2. Outbound URL / SSRF policy

- Windows: `backend.update_security.validate_outbound_url` rejects non-HTTP(S) schemes, embedded
  credentials, non-standard ports, literal IPs, and any hostname with a non-public A/AAAA record
  (loopback, RFC1918, CGNAT, link-local/metadata, multicast, ULA, documentation ranges, IPv4-mapped
  private addresses). `t.co` redirects are followed manually and every hop is re-validated against
  the platform allowlist and the DNS policy; fxtwitter media URLs are validated too.
- Android: `UrlValidator.validateResolved` performs the same DNS-based check and is enforced in
  analysis, enqueueing, preview preparation, `t.co` redirect resolution and direct HTTP media
  downloads. `HttpURLConnection.instanceFollowRedirects` is disabled for those flows; every
  redirect hop is validated manually.

## 3. Local API authentication

The Flask server on `127.0.0.1` generates a random per-process token (`SESSION_TOKEN`). The web UI
receives it in the rendered page and sends it in `X-Majra-Token` on every request. Every
state-changing `/api/*` request (POST/DELETE) is rejected with `403` unless the token matches
(constant-time comparison). Host and Origin checks remain enforced. GET endpoints are read-only.

## 4. Android storage, backup and service lifecycle

- `cookies.txt` and the durable download queue live in `noBackupFilesDir`, and both
  `backup_rules.xml` (API ≤ 30) and `data_extraction_rules.xml` (API 31+) explicitly exclude them
  from cloud backup and device-to-device transfer. Existing `filesDir/cookies.txt` and
  `pending_queue.json` are migrated once on startup.
- The download queue is a durable state file (`queue_state.json`) that records every QUEUED and
  RUNNING job with its full request. Nothing is truncated to 20 items, nothing is deleted before it
  is executed, and interrupted jobs are re-queued on the next start.
- `MajraDownloadService.onTimeout()` (Android 15 dataSync limit) persists the queue, stops yt-dlp
  workers and stops the service promptly; the jobs resume on the next launch.
- Queue size is capped (`MAX_QUEUE_SIZE = 150`), disk space is checked before enqueueing, and
  direct HTTP fallback downloads are capped at 2 GB.
- `FileProvider` exposes only `Download/Majra/` and `cache/updates/` — not the whole cache.

## 4.1 Browser extension pairing

- Browser extensions do **not** receive `SESSION_TOKEN`. Instead the desktop app keeps a separate
  persistent pairing key in `extension_key.txt` inside the state directory (0600 on Unix), shown
  in Settings → Browser extension.
- The pairing header `X-Majra-Pairing` unlocks only `POST /api/extension/ping`,
  `POST /api/analyze` and `POST /api/download`. Every other `/api/*` route still requires the
  session token from the local UI, and reading the pairing key itself requires the session token.
- CORS headers are only emitted for `chrome-extension://`, `moz-extension://` and
  `safari-web-extension://` origins. OPTIONS preflight is handled without credentials.
- The key can be rotated at any time from the UI (`POST /api/extension/regenerate`).

## 4.2 Self-updating yt-dlp engine

- `backend/engine_updater.py` fetches wheel metadata from PyPI over HTTPS, verifies the published
  SHA-256 digest and exact byte size, rejects absolute paths / drive letters / `..` traversal and
  extracts only `yt_dlp/` and `yt_dlp_ejs/` with file-count and size caps.
- Wheels are staged in `%LOCALAPPDATA%\Majra\engine` (Linux: `~/.local/share/majra/engine`),
  activated atomically through `active.json` and only take effect on the next start.
- Automatic checks run at most once per 24h; manual checks and status are exposed through
  `/api/engine/status` and `/api/engine/update` (session token required).

## 4.3 Linux package

- The Debian package bundles a PyInstaller build of the same signed code and runs entirely as the
  unprivileged user (state in `~/.local/share/majra`). It depends on the system `ffmpeg`; install
  only from the official GitHub Releases page (release assets carry a signed manifest).

## 5. Build and supply chain

- Python dependencies are pinned with hashes in `requirements.lock`; CI installs with
  `--require-hashes`, runs `pip-audit` and Bandit, and runs the regression tests.
- GitHub Actions are pinned to full commit SHAs; workflow-level permissions are `contents: read`
  and only the release jobs receive `contents: write`.
- CodeQL runs on push, pull request and weekly schedule.
- Android release builds refuse to run without a real release signing config.
