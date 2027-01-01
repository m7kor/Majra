"""Self-updating yt-dlp engine for Majra desktop builds.

Majra ships with a bundled yt-dlp, but extractors go stale quickly. This module
downloads the official yt-dlp wheel from PyPI, verifies its SHA-256 digest
against the PyPI JSON API, extracts it safely into a per-user engine directory
and activates it on the next start (no admin rights required).

Security properties:
- HTTPS-only requests to pypi.org / files.pythonhosted.org.
- Digest verification against PyPI's published sha256.
- Zip extraction rejects absolute paths, drive letters, `..` traversal and
  anything outside the yt_dlp / yt_dlp_ejs packages.
- Size caps on wheels and extracted files.
- Atomic activation via `active.json` written with os.replace.
"""
from __future__ import annotations

import hashlib
import io
import json
import os
import re
import shutil
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.request
import zipfile
from datetime import datetime, timezone
from typing import Any, Dict, List, Optional, Tuple

PYPI_YTDLP_URL = "https://pypi.org/pypi/yt-dlp/json"
PYPI_EJS_URL = "https://pypi.org/pypi/yt-dlp-ejs/json"
MAX_WHEEL_BYTES = 30 * 1024 * 1024
MAX_EXTRACTED_BYTES = 120 * 1024 * 1024
MAX_EXTRACTED_FILES = 4000
ALLOWED_PACKAGE_ROOTS = ("yt_dlp/", "yt_dlp_ejs/")

_lock = threading.Lock()
_sys_path_activated = False


def _is_windows() -> bool:
    return os.name == "nt"


def engine_root() -> str:
    override = os.environ.get("MAJRA_ENGINE_DIR")
    if override:
        return os.path.abspath(override)
    if _is_windows():
        base = os.environ.get("LOCALAPPDATA") or os.path.expanduser("~")
        return os.path.join(base, "Majra", "engine")
    base = os.environ.get("XDG_DATA_HOME") or os.path.join(os.path.expanduser("~"), ".local", "share")
    return os.path.join(base, "majra", "engine")


def _active_file() -> str:
    return os.path.join(engine_root(), "active.json")


def _read_active() -> Optional[Dict[str, Any]]:
    try:
        with open(_active_file(), encoding="utf-8") as stream:
            data = json.load(stream)
        if isinstance(data, dict) and isinstance(data.get("dir"), str):
            return data
    except (OSError, ValueError, TypeError):
        pass
    return None


def active_packages_dir() -> Optional[str]:
    """Return the verified active engine directory, or None for the bundled engine."""
    data = _read_active()
    if not data:
        return None
    root = os.path.realpath(engine_root())
    candidate = os.path.realpath(os.path.join(root, data["dir"]))
    if not (candidate == root or candidate.startswith(root + os.sep)):
        return None
    if not os.path.isfile(os.path.join(candidate, "yt_dlp", "version.py")):
        return None
    return candidate


def _active_engine_compatible(directory: str) -> bool:
    """Refuse to activate an engine wheel that needs a newer Python than this build."""
    spec = ""
    try:
        with open(os.path.join(directory, "requires_python.txt"), encoding="utf-8") as stream:
            spec = stream.read().strip()
    except OSError:
        data = _read_active() or {}
        version = normalize_version(str(data.get("yt_dlp") or ""))
        # yt-dlp 2026.12.12+ dropped Python 3.10 support.
        if sys.version_info < (3, 11) and version >= normalize_version("2026.12.12"):
            return False
    if spec and not python_requirement_supported(spec):
        return False
    return True


def activate() -> Optional[str]:
    """Prepend the self-updated engine package to sys.path (call before importing yt_dlp)."""
    global _sys_path_activated
    directory = active_packages_dir()
    if not directory:
        return None
    if not _active_engine_compatible(directory):
        return None
    if directory in sys.path:
        try:
            sys.path.remove(directory)
        except ValueError:
            pass
    sys.path.insert(0, directory)
    _sys_path_activated = True
    return directory


def normalize_version(version: str) -> Tuple[int, ...]:
    """yt-dlp versions look like 2026.10.21 or 2026.10.21.232000."""
    parts = []
    for piece in re.split(r"[.\-+]", str(version or "").strip()):
        if not piece:
            continue
        match = re.match(r"^(\d+)", piece)
        if not match:
            break
        parts.append(int(match.group(1)))
    return tuple(parts) if parts else (0,)


def is_newer(latest: str, installed: str) -> bool:
    return normalize_version(latest) > normalize_version(installed)


def installed_version() -> str:
    try:
        import yt_dlp.version as yt_version  # type: ignore
        return str(getattr(yt_version, "__version__", "") or "")
    except Exception:
        return ""


def _fetch_json(url: str, timeout: int = 15) -> Dict[str, Any]:
    req = urllib.request.Request(url, headers={
        "User-Agent": "Majra-EngineUpdater/1.0",
        "Accept": "application/json",
    })
    # Fixed https://pypi.org endpoint, no user-controlled URL.
    with urllib.request.urlopen(req, timeout=timeout) as resp:  # nosec B310
        if resp.status != 200:
            raise RuntimeError(f"PyPI returned HTTP {resp.status}")
        raw = resp.read(2 * 1024 * 1024)
    data = json.loads(raw.decode("utf-8"))
    if not isinstance(data, dict):
        raise RuntimeError("Invalid PyPI response")
    return data


def python_requirement_supported(spec: str) -> bool:
    """Best-effort check of PEP 440 specifiers such as '>=3.11' against the running Python."""
    if not spec or not str(spec).strip():
        return True
    current = sys.version_info[:3]
    for clause in str(spec).split(","):
        clause = clause.strip()
        match = re.match(r"^(>=|<=|==|!=|>|<)\s*(\d+(?:\.\d+)*)$", clause)
        if not match:
            continue
        op, raw_version = match.groups()
        wanted = tuple(int(p) for p in raw_version.split("."))
        have = current[:len(wanted)]
        if op == ">=" and have < wanted: return False
        if op == ">" and have <= wanted: return False
        if op == "<=" and have > wanted: return False
        if op == "<" and have >= wanted: return False
        if op == "==" and have != wanted: return False
        if op == "!=" and have == wanted: return False
    return True


def _pick_wheel(payload: Dict[str, Any], dist_name: str) -> Dict[str, str]:
    info = payload.get("info") or {}
    version = str(info.get("version") or "").strip()
    if not version:
        raise RuntimeError("PyPI did not report a version")
    requires_python = str(info.get("requires_python") or "").strip()
    if not python_requirement_supported(requires_python):
        raise RuntimeError(
            f"{dist_name} {version} requires Python {requires_python} but this build runs Python "
            f"{sys.version_info.major}.{sys.version_info.minor}"
        )
    prefix = dist_name.replace("-", "_") + "-" + version + "-"
    candidates = []
    for item in payload.get("urls") or []:
        if not isinstance(item, dict):
            continue
        filename = str(item.get("filename") or "")
        if item.get("packagetype") != "bdist_wheel":
            continue
        if not filename.startswith(prefix) or not filename.endswith(".whl"):
            continue
        digest = str((item.get("digests") or {}).get("sha256") or "").lower()
        url = str(item.get("url") or "")
        size = int(item.get("size") or 0)
        if not re.fullmatch(r"[0-9a-f]{64}", digest) or not url.startswith("https://files.pythonhosted.org/"):
            continue
        if size <= 0 or size > MAX_WHEEL_BYTES:
            continue
        candidates.append({
            "version": version,
            "filename": filename,
            "url": url,
            "sha256": digest,
            "size": size,
            "requires_python": requires_python,
        })
    if not candidates:
        raise RuntimeError(f"No wheel found for {dist_name} {version}")
    return candidates[0]


def _download_wheel(wheel: Dict[str, str], timeout: int = 30) -> bytes:
    req = urllib.request.Request(wheel["url"], headers={"User-Agent": "Majra-EngineUpdater/1.0"})
    digest = hashlib.sha256()
    chunks: List[bytes] = []
    total = 0
    # Wheel URL is validated to be https://files.pythonhosted.org/ by _pick_wheel.
    with urllib.request.urlopen(req, timeout=timeout) as resp:  # nosec B310
        if resp.status != 200:
            raise RuntimeError(f"Wheel download failed (HTTP {resp.status})")
        while True:
            chunk = resp.read(64 * 1024)
            if not chunk:
                break
            total += len(chunk)
            if total > MAX_WHEEL_BYTES:
                raise RuntimeError("Wheel exceeds size limit")
            digest.update(chunk)
            chunks.append(chunk)
    data = b"".join(chunks)
    if len(data) != int(wheel["size"]):
        raise RuntimeError("Wheel size does not match PyPI metadata")
    if digest.hexdigest().lower() != wheel["sha256"]:
        raise RuntimeError("Wheel SHA-256 does not match PyPI metadata")
    return data


def _safe_member_path(name: str) -> Optional[str]:
    normalized = name.replace("\\", "/")
    if normalized.startswith("/") or re.match(r"^[A-Za-z]:", normalized):
        raise RuntimeError("Unsafe absolute path in wheel")
    parts = [p for p in normalized.split("/") if p]
    if any(p in ("..",) for p in parts):
        raise RuntimeError("Path traversal in wheel")
    if not normalized.startswith(ALLOWED_PACKAGE_ROOTS):
        return None
    return "/".join(parts)


def _extract_wheel(data: bytes, dest_dir: str) -> int:
    total_files = 0
    total_bytes = 0
    dest_real = os.path.realpath(dest_dir)
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        for info in archive.infolist():
            if info.is_dir():
                continue
            relative = _safe_member_path(info.filename)
            if not relative:
                continue
            total_files += 1
            total_bytes += info.file_size
            if total_files > MAX_EXTRACTED_FILES or total_bytes > MAX_EXTRACTED_BYTES:
                raise RuntimeError("Extracted engine package exceeds limits")
            target = os.path.realpath(os.path.join(dest_real, *relative.split("/")))
            if not (target.startswith(dest_real + os.sep)):
                raise RuntimeError("Unsafe extraction target")
            os.makedirs(os.path.dirname(target), exist_ok=True)
            with archive.open(info) as src, open(target, "wb") as dst:
                shutil.copyfileobj(src, dst, length=64 * 1024)
    return total_files


def _cleanup_old_versions(keep_dir_name: str, keep: int = 2) -> None:
    packages = os.path.join(engine_root(), "packages")
    try:
        entries = [e for e in os.listdir(packages) if os.path.isdir(os.path.join(packages, e))]
    except OSError:
        return
    entries.sort(key=lambda name: os.path.getmtime(os.path.join(packages, name)), reverse=True)
    kept = 0
    for name in entries:
        if name == keep_dir_name:
            kept += 1
            continue
        if kept < keep:
            kept += 1
            continue
        shutil.rmtree(os.path.join(packages, name), ignore_errors=True)


def check_latest() -> Dict[str, Any]:
    payload = _fetch_json(PYPI_YTDLP_URL)
    wheel = _pick_wheel(payload, "yt_dlp")
    installed = installed_version()
    return {
        "installed": installed,
        "latest": wheel["version"],
        "update_available": is_newer(wheel["version"], installed),
        "wheel": wheel,
    }


def perform_update(installed: Optional[str] = None) -> Dict[str, Any]:
    """Download, verify and stage the latest yt-dlp (+ yt-dlp-ejs when available)."""
    with _lock:
        installed = installed or installed_version()
        info = check_latest()
        latest = info["latest"]
        if not info["update_available"]:
            return {
                "ok": True,
                "status": "up_to_date",
                "installed": installed,
                "latest": latest,
                "message": "المحرك محدّث بالفعل",
                "restart_required": False,
            }
        wheel = info["wheel"]
        ytdlp_bytes = _download_wheel(wheel)

        ejs_wheel = None
        try:
            ejs_payload = _fetch_json(PYPI_EJS_URL)
            ejs_wheel = _pick_wheel(ejs_payload, "yt_dlp_ejs")
            ejs_bytes = _download_wheel(ejs_wheel)
        except Exception:
            ejs_wheel = None
            ejs_bytes = b""

        root = engine_root()
        packages_dir = os.path.join(root, "packages")
        os.makedirs(packages_dir, exist_ok=True)
        staging = tempfile.mkdtemp(prefix=".staging-", dir=root)
        try:
            files = _extract_wheel(ytdlp_bytes, staging)
            if ejs_wheel is not None:
                files += _extract_wheel(ejs_bytes, staging)
            if files <= 0 or not os.path.isfile(os.path.join(staging, "yt_dlp", "version.py")):
                raise RuntimeError("Downloaded wheel does not contain yt_dlp")
            with open(os.path.join(staging, "requires_python.txt"), "w", encoding="utf-8") as stream:
                stream.write(str(wheel.get("requires_python") or ""))
            dir_name = f"yt-dlp-{latest}-{int(time.time())}"
            final_dir = os.path.join(packages_dir, dir_name)
            os.replace(staging, final_dir)
            staging = None
            active = {
                "yt_dlp": latest,
                "yt_dlp_ejs": (ejs_wheel or {}).get("version", ""),
                "dir": os.path.join("packages", dir_name),
                "requires_python": wheel.get("requires_python", ""),
                "sha256": wheel["sha256"],
                "updated_at": datetime.now(timezone.utc).isoformat(),
            }
            tmp_active = _active_file() + ".tmp"
            with open(tmp_active, "w", encoding="utf-8") as stream:
                json.dump(active, stream, ensure_ascii=False, indent=2)
            os.replace(tmp_active, _active_file())
            _cleanup_old_versions(dir_name)
            return {
                "ok": True,
                "status": "updated",
                "installed": installed,
                "latest": latest,
                "message": "تم تنزيل المحرك الجديد؛ سيُستخدم بعد إعادة تشغيل التطبيق",
                "restart_required": True,
                "yt_dlp_ejs": active["yt_dlp_ejs"],
            }
        finally:
            if staging:
                shutil.rmtree(staging, ignore_errors=True)


def status() -> Dict[str, Any]:
    active = _read_active() or {}
    installed = installed_version()
    directory = active_packages_dir()
    return {
        "installed": installed,
        "active_override": active.get("yt_dlp") or "",
        "active_dir": directory or "",
        "yt_dlp_ejs": active.get("yt_dlp_ejs") or "",
        "updated_at": active.get("updated_at") or "",
        "engine_root": engine_root(),
    }
