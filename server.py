
import os
import sys
import json
import urllib.request
import urllib.error
import urllib.parse
import ctypes
import threading
import subprocess
import time
import hmac
import secrets
import tempfile
import hashlib

def get_visible_windows():
    user32 = ctypes.windll.user32
    windows = set()
    @ctypes.WINFUNCTYPE(ctypes.c_bool, ctypes.c_void_p, ctypes.c_void_p)
    def enum_cb(hwnd, lparam):
        if user32.IsWindowVisible(hwnd):
            windows.add(hwnd)
        return True
    user32.EnumWindows(enum_cb, 0)
    return windows

def force_foreground(hwnd):
    user32 = ctypes.windll.user32
    kernel32 = ctypes.windll.kernel32
    SW_RESTORE = 9
    user32.ShowWindow(hwnd, SW_RESTORE)

    current_thread = kernel32.GetCurrentThreadId()
    fg_hwnd = user32.GetForegroundWindow()
    fg_thread = user32.GetWindowThreadProcessId(fg_hwnd, None)

    if fg_thread != current_thread:
        user32.AttachThreadInput(current_thread, fg_thread, True)

    HWND_TOPMOST = -1
    HWND_NOTOPMOST = -2
    SWP_NOSIZE = 0x0001
    SWP_NOMOVE = 0x0002
    SWP_SHOWWINDOW = 0x0040

    user32.SetWindowPos(hwnd, HWND_TOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_SHOWWINDOW)
    user32.SetWindowPos(hwnd, HWND_NOTOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_SHOWWINDOW)
    user32.SetForegroundWindow(hwnd)
    user32.BringWindowToTop(hwnd)

    if fg_thread != current_thread:
        user32.AttachThreadInput(current_thread, fg_thread, False)

def _bring_to_front_worker(target_path):
    target_path = os.path.normpath(target_path)
    before_windows = get_visible_windows()

    if os.path.isfile(target_path):
        subprocess.Popen(f'explorer.exe /select,"{target_path}"')
        folder_name = os.path.basename(os.path.dirname(target_path)).lower()
    else:
        subprocess.Popen(f'explorer.exe "{target_path}"')
        folder_name = os.path.basename(target_path).lower()

    user32 = ctypes.windll.user32
    for _ in range(30):
        time.sleep(0.1)
        now_windows = get_visible_windows()
        diff = now_windows - before_windows
        found = []
        @ctypes.WINFUNCTYPE(ctypes.c_bool, ctypes.c_void_p, ctypes.c_void_p)
        def enum_cb(hwnd, lparam):
            if user32.IsWindowVisible(hwnd):
                class_buff = ctypes.create_unicode_buffer(256)
                user32.GetClassNameW(hwnd, class_buff, 256)
                if class_buff.value in ('CabinetWClass', 'ExploreWClass'):
                    length = user32.GetWindowTextLengthW(hwnd)
                    buff = ctypes.create_unicode_buffer(length + 1)
                    user32.GetWindowTextW(hwnd, buff, length + 1)
                    title = buff.value.lower()
                    if hwnd in diff or folder_name in title or 'majra' in title:
                        found.append(hwnd)
            return True
        user32.EnumWindows(enum_cb, 0)
        if found:
            for h in found:
                force_foreground(h)
            break

def _open_path_native(path):
    path = os.path.normpath(str(path))
    if os.name == 'nt':
        return os.startfile(path)
    if sys.platform == 'darwin':
        return subprocess.Popen(['open', path])
    return subprocess.Popen(['xdg-open', path])


def open_folder_topmost(folder_path):
    if os.name != 'nt':
        try:
            _open_path_native(folder_path)
        except Exception:
            pass
        return
    threading.Thread(target=_bring_to_front_worker, args=(folder_path,), daemon=True).start()

import os
import sys

os.environ["PYTHONUTF8"] = "1"
os.environ["PYTHONIOENCODING"] = "utf-8"

import subprocess
import webbrowser
import threading
from flask import Flask, render_template, request, jsonify, Response, stream_with_context

# Add backend directory to sys.path
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from backend.downloader import MajraEngine
from backend import update_security as upd_sec
from backend import engine_updater

if getattr(sys, 'frozen', False):
    _base_app_dir = sys._MEIPASS
else:
    _base_app_dir = os.path.dirname(os.path.abspath(__file__))

template_dir = os.path.join(_base_app_dir, 'templates')
static_dir = os.path.join(_base_app_dir, 'static')
app = Flask(__name__, template_folder=template_dir, static_folder=static_dir)

import time
last_heartbeat = time.time()

@app.route('/api/heartbeat', methods=['POST'])
def heartbeat():
    global last_heartbeat
    last_heartbeat = time.time()
    return jsonify({"status": "ok"})

app.config['JSON_AS_ASCII'] = False
app.json.ensure_ascii = False

# Per-process API token: required in the X-Majra-Token header on every
# state-changing request so random local processes / CSRF cannot drive the API.
SESSION_TOKEN = secrets.token_urlsafe(32)

engine = MajraEngine()


def _extension_key_path():
    return os.path.join(engine.state_dir, 'extension_key.txt')


def _load_or_create_extension_key(force_new=False):
    path = _extension_key_path()
    if not force_new:
        try:
            with open(path, encoding='utf-8') as stream:
                key = stream.read().strip()
            if len(key) >= 24:
                return key
        except OSError:
            pass
    key = secrets.token_hex(16)
    try:
        tmp = path + '.tmp'
        with open(tmp, 'w', encoding='utf-8') as stream:
            stream.write(key)
        os.replace(tmp, path)
        if os.name != 'nt':
            try:
                os.chmod(path, 0o600)
            except OSError:
                pass
    except OSError:
        pass
    return key


EXTENSION_PAIRING_KEY = _load_or_create_extension_key()
EXTENSION_ALLOWED_PATHS = frozenset({'/api/analyze', '/api/download', '/api/extension/ping'})
EXTENSION_ORIGIN_PREFIXES = ('chrome-extension://', 'moz-extension://', 'safari-web-extension://')


def _is_extension_origin(origin):
    return isinstance(origin, str) and origin.startswith(EXTENSION_ORIGIN_PREFIXES)


def _session_authorized():
    supplied = request.headers.get('X-Majra-Token', '')
    return bool(supplied) and hmac.compare_digest(supplied, SESSION_TOKEN)


def _extension_authorized():
    supplied = request.headers.get('X-Majra-Pairing', '')
    return bool(supplied) and hmac.compare_digest(supplied, EXTENSION_PAIRING_KEY)


@app.after_request
def add_extension_cors_headers(resp):
    origin = request.headers.get('Origin', '')
    if origin and _is_extension_origin(origin):
        resp.headers['Access-Control-Allow-Origin'] = origin
        resp.headers['Vary'] = 'Origin'
        resp.headers['Access-Control-Allow-Headers'] = 'Content-Type, X-Majra-Pairing, X-Majra-Client'
        resp.headers['Access-Control-Allow-Methods'] = 'GET, POST, OPTIONS'
    return resp

@app.route('/')
def index():
    return render_template('index.html', api_token=SESSION_TOKEN)

@app.route('/api/analyze', methods=['POST'])
def api_analyze():
    data = request.get_json(silent=True) or {}
    url = str(data.get('url') or '').strip()
    if not url:
        return jsonify({'error': 'يرجى تقديم رابط صالح'}), 400
    try:
        meta = engine.analyze_url(url)
        return jsonify(meta)
    except ValueError as e:
        return jsonify({'error': str(e)}), 400
    except Exception as e:
        with open(os.path.join(engine.state_dir, 'error.log'), "a", encoding="utf-8") as f:
            import traceback
            f.write(traceback.format_exc() + "\n")
        return jsonify({'error': str(e)}), 500

@app.route('/api/download', methods=['POST'])
def api_download():
    data = request.get_json(silent=True) or {}
    if not data.get('url'):
        return jsonify({'error': 'رابط الفيديو مفقود'}), 400
    try:
        job = engine.add_job(data)
        return jsonify(job.to_dict())
    except (ValueError, TypeError, OSError) as e:
        return jsonify({'error': str(e)}), 400
    except Exception as e:
        return jsonify({'error': str(e)}), 500

def _progress_payload():
    with engine._lock:
        jobs = list(engine.jobs.values())
        history = list(engine.history)
    active_jobs = [j.to_dict() for j in jobs if j.status in ('queued', 'meta', 'downloading', 'merging')]

    # Calculate totals
    total_speed = sum(j['speed'] for j in active_jobs if j['status'] == 'downloading')
    active_count = sum(1 for j in active_jobs if j['status'] in ('meta', 'downloading', 'merging'))
    queued_count = sum(1 for j in active_jobs if j['status'] == 'queued')
    done_count = sum(1 for h in history if h.get('status') == 'done')
    session_bytes = sum(h.get('downloaded', 0) for h in history if h.get('status') == 'done') + sum(j.get('downloaded', 0) for j in active_jobs)

    return {
        'jobs': active_jobs,
        'history': history[:500],
        'stats': {
            'active': active_count,
            'queued': queued_count,
            'done': done_count,
            'total_speed': total_speed,
            'total_speed_mb': round(total_speed / (1024 * 1024), 2),
            'session_bytes': session_bytes
        },
        'update': _pending_update_public(),
    }

@app.route('/api/progress', methods=['GET'])
def api_progress():
    return jsonify(_progress_payload())

@app.route('/api/events', methods=['GET'])
def api_events():
    """Server-Sent Events stream: pushes a snapshot only when it actually changes."""
    def generate():
        last = None
        while True:
            try:
                payload = _progress_payload()
                raw = json.dumps(payload, ensure_ascii=False, separators=(',', ':'))
                if raw != last:
                    last = raw
                    yield f"data: {raw}\n\n"
                else:
                    yield ": keepalive\n\n"
            except GeneratorExit:
                raise
            except Exception:
                yield "event: error\ndata: {}\n\n"
            time.sleep(0.5)
    return Response(
        stream_with_context(generate()),
        mimetype='text/event-stream',
        headers={'Cache-Control': 'no-cache', 'X-Accel-Buffering': 'no'}
    )

@app.route('/api/jobs/<job_id>/cancel', methods=['POST'])
def api_cancel_job(job_id):
    if job_id not in engine.jobs:
        return jsonify({'error': 'المهمة غير موجودة'}), 404
    engine.cancel_job(job_id)
    return jsonify({'ok': True})

@app.route('/api/jobs/<job_id>/open-file', methods=['POST'])
def api_open_file(job_id):
    job = engine.jobs.get(job_id)
    target = None
    if job and job.final_filepath and os.path.exists(job.final_filepath):
        target = job.final_filepath
    else:
        for h in engine.history:
            if h.get('id') == job_id or h.get('videoId') == job_id:
                if h.get('finalPath') and os.path.exists(h['finalPath']):
                    target = h['finalPath']
                    break

    if target and os.path.exists(target):
        try:
            _open_path_native(target)
            return jsonify({'ok': True})
        except Exception as exc:
            return jsonify({'error': f'تعذر فتح الملف: {exc}'}), 500

    return jsonify({'error': 'الملف غير موجود'}), 404

@app.route('/api/jobs/<job_id>/open-folder', methods=['POST'])
def api_open_folder(job_id):
    job = engine.jobs.get(job_id)
    target = None
    if job and job.final_filepath and os.path.exists(job.final_filepath):
        target = job.final_filepath
    else:
        for h in engine.history:
            if h.get('id') == job_id or h.get('videoId') == job_id:
                if h.get('finalPath') and os.path.exists(h['finalPath']):
                    target = h['finalPath']
                    break

    if target and os.path.exists(target):
        open_folder_topmost(target)
        return jsonify({'ok': True})

    folder = os.path.normpath(engine.default_output_dir)
    if os.path.exists(folder):
        open_folder_topmost(folder)
        return jsonify({'ok': True})

    return jsonify({'error': 'المجلد غير موجود'}), 404

@app.route('/api/open-downloads', methods=['POST'])
def api_open_downloads():
    try:
        downloads_dir = os.path.normpath(engine.default_output_dir)
        if os.path.exists(downloads_dir):
            open_folder_topmost(downloads_dir)
            return jsonify({'ok': True})
        return jsonify({'error': 'المجلد غير موجود'}), 404
    except Exception as e:
        return jsonify({'error': str(e)}), 500

@app.route('/api/settings', methods=['GET', 'POST'])
def api_settings():
    if request.method == 'POST':
        try:
            engine.update_settings(request.get_json(silent=True) or {})
        except (ValueError, TypeError, OSError) as exc:
            return jsonify({'error': str(exc)}), 400
    return jsonify(engine.settings())

@app.route('/api/history', methods=['DELETE'])
def api_clear_history():
    engine.clear_history()
    return jsonify({'ok': True})

@app.before_request
def validate_local_request():
    from urllib.parse import urlsplit
    if request.host.split(':')[0] not in ('127.0.0.1', 'localhost', '[::1]'):
        return jsonify({'error': 'Invalid host'}), 403
    origin = request.headers.get('Origin')
    is_ext_origin = _is_extension_origin(origin)
    if origin and not is_ext_origin and urlsplit(origin).netloc != request.host:
        return jsonify({'error': 'Invalid origin'}), 403
    if request.method == 'OPTIONS':
        return ('', 204)
    if request.path.startswith('/api/') and request.method not in ('GET', 'HEAD', 'OPTIONS'):
        if _session_authorized():
            pass
        elif _extension_authorized() and request.path in EXTENSION_ALLOWED_PATHS:
            pass
        else:
            return jsonify({'error': 'غير مصرح: رمز الجلسة مفقود أو غير صالح'}), 403
    if request.method == 'POST' and request.is_json and not isinstance(request.get_json(silent=True), dict):
        return jsonify({'error': 'يجب إرسال كائن JSON صالح'}), 400


# ==========================================
# Browser Extension Bridge
# ==========================================
@app.route('/api/extension/status', methods=['GET'])
def api_extension_status():
    if not _session_authorized():
        return jsonify({'error': 'غير مصرح'}), 403
    return jsonify({
        'ok': True,
        'pairing_key': EXTENSION_PAIRING_KEY,
        'api_url': f'http://{request.host}',
        'allowed_paths': sorted(EXTENSION_ALLOWED_PATHS),
    })


@app.route('/api/extension/regenerate', methods=['POST'])
def api_extension_regenerate():
    global EXTENSION_PAIRING_KEY
    EXTENSION_PAIRING_KEY = _load_or_create_extension_key(force_new=True)
    return jsonify({'ok': True, 'pairing_key': EXTENSION_PAIRING_KEY})


@app.route('/api/extension/ping', methods=['POST'])
def api_extension_ping():
    return jsonify({'ok': True, 'paired': True, 'name': 'Majra', 'version': CURRENT_VERSION})


# ==========================================
# Managed Cookies (cookies.txt for YouTube/Instagram sign-in)
# ==========================================
COOKIES_MAX_BYTES = 2 * 1024 * 1024


def _managed_cookies_path():
    return os.path.join(engine.state_dir, 'cookies.txt')


def _cookies_status():
    path = _managed_cookies_path()
    exists = os.path.isfile(path) and os.path.getsize(path) > 0
    return {
        'ok': True,
        'has_cookies': exists,
        'size': os.path.getsize(path) if exists else 0,
        'updated_at': os.path.getmtime(path) if exists else 0,
        'browser': engine.settings().get('cookiesBrowser', ''),
    }


@app.route('/api/cookies/status', methods=['GET'])
def api_cookies_status():
    return jsonify(_cookies_status())


@app.route('/api/cookies/import', methods=['POST'])
def api_cookies_import():
    if request.is_json:
        data = request.get_json(silent=True) or {}
        text = str(data.get('content') or '') if isinstance(data, dict) else ''
    else:
        raw = request.get_data(cache=False)
        if len(raw) > COOKIES_MAX_BYTES:
            return jsonify({'ok': False, 'error': 'ملف الكوكيز أكبر من الحد المسموح (2 ميجابايت)'}), 413
        text = raw.decode('utf-8', errors='replace')
    if len(text.encode('utf-8')) > COOKIES_MAX_BYTES:
        return jsonify({'ok': False, 'error': 'ملف الكوكيز أكبر من الحد المسموح (2 ميجابايت)'}), 413
    text = text.replace('\r\n', '\n').replace('\r', '\n').strip('\n')
    if not text.strip():
        return jsonify({'ok': False, 'error': 'ملف الكوكيز فارغ'}), 400
    valid_lines = [
        line for line in text.split('\n')
        if line.strip() and not line.lstrip().startswith('#') and line.count('\t') >= 6
    ]
    if not valid_lines:
        return jsonify({'ok': False, 'error': 'الملف ليس بصيغة Netscape cookies.txt الصحيحة'}), 400
    target = _managed_cookies_path()
    try:
        tmp = target + '.tmp'
        with open(tmp, 'w', encoding='utf-8', newline='\n') as stream:
            stream.write(text + '\n')
        os.replace(tmp, target)
        if os.name != 'nt':
            try:
                os.chmod(target, 0o600)
            except OSError:
                pass
    except OSError as exc:
        return jsonify({'ok': False, 'error': f'تعذر حفظ ملف الكوكيز: {exc}'}), 500
    return jsonify(_cookies_status())


@app.route('/api/cookies/clear', methods=['POST'])
def api_cookies_clear():
    try:
        if os.path.exists(_managed_cookies_path()):
            os.remove(_managed_cookies_path())
    except OSError as exc:
        return jsonify({'ok': False, 'error': f'تعذر حذف ملف الكوكيز: {exc}'}), 500
    return jsonify(_cookies_status())


# ==========================================
# yt-dlp Engine Auto-Updater (PyPI wheels)
# ==========================================
ENGINE_STATUS_LOCK = threading.Lock()
engine_update_state = {
    'status': 'idle',
    'message': '',
    'error': '',
    'installed': engine_updater.installed_version(),
    'latest': '',
    'last_checked': 0,
    'restart_required': False,
}
engine_update_thread = None


def _engine_stamp_path():
    return os.path.join(engine.state_dir, 'engine_update.json')


def _read_engine_stamp():
    try:
        with open(_engine_stamp_path(), encoding='utf-8') as stream:
            data = json.load(stream)
        return data if isinstance(data, dict) else {}
    except (OSError, ValueError):
        return {}


def _write_engine_stamp(data):
    try:
        tmp = _engine_stamp_path() + '.tmp'
        with open(tmp, 'w', encoding='utf-8') as stream:
            json.dump(data, stream, ensure_ascii=False)
        os.replace(tmp, _engine_stamp_path())
    except OSError:
        pass


def _engine_update_worker():
    try:
        result = engine_updater.perform_update()
        with ENGINE_STATUS_LOCK:
            engine_update_state.update({
                'status': result.get('status', 'idle'),
                'message': result.get('message', ''),
                'error': '',
                'latest': result.get('latest', ''),
                'restart_required': bool(result.get('restart_required')),
                'last_checked': time.time(),
            })
            if result.get('status') == 'updated':
                engine_update_state['installed'] = result.get('latest', engine_update_state['installed'])
        _write_engine_stamp({'last_checked': time.time(), 'result': result.get('status')})
    except Exception as exc:
        with ENGINE_STATUS_LOCK:
            engine_update_state.update({
                'status': 'error',
                'message': 'تعذر تحديث محرك yt-dlp',
                'error': str(exc),
                'last_checked': time.time(),
            })
        _write_engine_stamp({'last_checked': time.time(), 'result': 'error', 'error': str(exc)})


def engine_auto_update_tick():
    """Automatic pass: check PyPI once per 24h and stage a signed yt-dlp wheel update."""
    if not engine.settings().get('autoUpdateEngine', True):
        return
    stamp = _read_engine_stamp()
    try:
        last = float(stamp.get('last_checked') or 0)
    except (TypeError, ValueError):
        last = 0
    if time.time() - last < 24 * 3600:
        return
    with ENGINE_STATUS_LOCK:
        if engine_update_state['status'] == 'updating':
            return
        engine_update_state['status'] = 'updating'
        engine_update_state['message'] = 'جارٍ فحص تحديث محرك yt-dlp...'
        engine_update_state['error'] = ''
    threading.Thread(target=_engine_update_worker, daemon=True, name='majra-engine-update').start()


def _engine_update_loop(delay, interval):
    time.sleep(delay)
    while True:
        try:
            engine_auto_update_tick()
        except Exception:
            pass
        time.sleep(interval)


def start_engine_updater(delay=25, interval=6 * 3600):
    global engine_update_thread
    if engine_update_thread is not None and engine_update_thread.is_alive():
        return engine_update_thread
    engine_update_thread = threading.Thread(
        target=_engine_update_loop, args=(delay, interval), daemon=True, name='majra-engine-scheduler'
    )
    engine_update_thread.start()
    return engine_update_thread


@app.route('/api/engine/status', methods=['GET'])
def api_engine_status():
    with ENGINE_STATUS_LOCK:
        state = dict(engine_update_state)
    info = engine_updater.status()
    info.update({
        'ok': True,
        'state': state,
        'auto_update': bool(engine.settings().get('autoUpdateEngine', True)),
    })
    return jsonify(info)


@app.route('/api/engine/update', methods=['POST'])
def api_engine_update():
    with ENGINE_STATUS_LOCK:
        if engine_update_state['status'] == 'updating':
            return jsonify({'ok': False, 'error': 'يوجد فحص تحديث للمحرك قيد التنفيذ'}), 409
        engine_update_state['status'] = 'updating'
        engine_update_state['message'] = 'جارٍ فحص وتنزيل أحدث محرك yt-dlp...'
        engine_update_state['error'] = ''
    threading.Thread(target=_engine_update_worker, daemon=True, name='majra-engine-update-manual').start()
    return jsonify({'ok': True})


@app.route('/api/preflight', methods=['GET'])
def api_preflight():
    import shutil as _shutil
    ffmpeg_dir = MajraEngine._find_ffmpeg_dir()

    def _tool(name):
        if ffmpeg_dir:
            candidate = os.path.join(ffmpeg_dir, name + ('.exe' if os.name == 'nt' else ''))
            if os.path.isfile(candidate):
                return candidate
        return _shutil.which(name) or ''

    ffmpeg = _tool('ffmpeg')
    ffprobe = _tool('ffprobe')
    node = _shutil.which('node') or _shutil.which('node.exe') or ''
    try:
        disk = _shutil.disk_usage(engine.default_output_dir)
        free_bytes = int(disk.free)
    except OSError:
        free_bytes = 0
    try:
        out_writable = os.access(engine.default_output_dir, os.W_OK)
    except OSError:
        out_writable = False
    version = engine_updater.installed_version()
    checks = [
        {'id': 'ffmpeg', 'label': 'FFmpeg', 'ok': bool(ffmpeg), 'detail': ffmpeg or 'غير متوفر'},
        {'id': 'ffprobe', 'label': 'ffprobe', 'ok': bool(ffprobe), 'detail': ffprobe or 'غير متوفر'},
        {'id': 'node', 'label': 'Node.js (JS runtime)', 'ok': bool(node), 'detail': node or 'غير متوفر (اختياري)'},
        {'id': 'ytdlp', 'label': 'محرك yt-dlp', 'ok': bool(version), 'detail': version or 'غير متوفر'},
        {'id': 'output', 'label': 'مجلد الحفظ', 'ok': bool(out_writable), 'detail': engine.default_output_dir},
        {'id': 'disk', 'label': 'المساحة الحرة', 'ok': free_bytes > 200 * 1024 * 1024,
         'detail': f'{round(free_bytes / (1024 * 1024 * 1024), 1)} GB'},
        {'id': 'engine', 'label': 'مجلد المحرك القابل للتحديث', 'ok': True,
         'detail': engine_updater.engine_root()},
    ]
    return jsonify({'ok': all(c['ok'] for c in checks if c['id'] != 'node'), 'checks': checks})


# ==========================================
# GitHub Auto-Updater System
# ==========================================
CURRENT_VERSION = "3.9.3"
DEFAULT_GITHUB_REPO = "m7kor/Majra"
AUTO_UPDATE_DELAY = 20        # seconds after startup before the first check
AUTO_UPDATE_INTERVAL = 30 * 60  # seconds between automatic checks
AUTO_UPDATE_MAX_FAILURES = 3  # give up auto-retrying the same version after N failed downloads


def parse_semver(v: str):
    v = str(v).strip().lstrip('v').split('-')[0]
    parts = []
    for p in v.split('.'):
        try:
            parts.append(int(p))
        except ValueError:
            parts.append(0)
    while len(parts) < 3:
        parts.append(0)
    return parts

def is_newer_version(latest: str, current: str) -> bool:
    return parse_semver(latest) > parse_semver(current)

verified_updates = {}
update_lock = threading.Lock()

update_progress = {
    'status': 'idle',
    'percent': 0,
    'downloaded': 0,
    'total': 0,
    'error': '',
    'new_version': ''
}

auto_update_failures = {}   # kept for backward compatibility with older status consumers
auto_update_thread = None   # handle of the background auto-update loop

# Verified update waiting for the user to click "تحديث الآن" inside the app.
pending_update = None
pending_update_lock = threading.Lock()


def _set_pending_update(info):
    global pending_update
    if not isinstance(info, dict) or not info.get('has_update') or not info.get('update_verified') or not info.get('download_url'):
        with pending_update_lock:
            pending_update = None
        return
    with pending_update_lock:
        pending_update = {
            'has_update': True,
            'latest_version': info.get('latest_version') or '',
            'current_version': info.get('current_version') or '',
            'title': info.get('title') or '',
            'notes': info.get('notes') or '',
            'asset_size': info.get('asset_size') or 0,
            'download_url': info.get('download_url') or '',
            'update_verified': True,
            'install_supported': bool(info.get('install_supported')),
        }


def _pending_update_public():
    with pending_update_lock:
        return dict(pending_update) if pending_update else None


class UpdateCheckError(Exception):
    """Raised when GitHub could not be reached or answered with an error."""


def _normalize_repo(repo):
    import re
    repo = (repo or DEFAULT_GITHUB_REPO).strip()
    repo = repo.replace('https://github.com/', '').replace('http://github.com/', '').strip().strip('/')
    if not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', repo):
        raise UpdateCheckError('صيغة المستودع غير صحيحة. يجب أن تكون username/repo')
    return repo


class _NoRedirectHandler(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _open_github_asset(url, repo, max_bytes):
    """Open a GitHub release asset with manual redirect validation and a size cap.

    Returns (response, final_url). Caller must close the response.
    """
    current = upd_sec.validate_github_asset_url(url, repo)
    opener = urllib.request.build_opener(_NoRedirectHandler)
    for _ in range(5):
        req = urllib.request.Request(current, headers={'User-Agent': f'Majra-App/{CURRENT_VERSION}'})
        try:
            resp = opener.open(req, timeout=25)
        except urllib.error.HTTPError as exc:
            if exc.code in (301, 302, 303, 307, 308):
                location = exc.headers.get('Location')
                exc.close()
                if not location:
                    raise UpdateCheckError('إعادة توجيه بدون عنوان')
                nxt = urllib.parse.urljoin(current, location)
                upd_sec.validate_github_redirect(nxt)
                current = nxt
                continue
            try:
                exc.close()
            except Exception:
                pass
            raise UpdateCheckError(f'خطأ من GitHub ({exc.code})')
        length = resp.headers.get('Content-Length')
        if length is not None:
            try:
                if int(length) > max_bytes:
                    resp.close()
                    raise UpdateCheckError('حجم أصل الإصدار يتجاوز الحد المسموح')
            except ValueError:
                pass
        return resp, current
    raise UpdateCheckError('عدد إعادات التوجيه أكبر من المسموح')


def _read_limited(resp, max_bytes):
    data = resp.read(max_bytes + 1)
    if len(data) > max_bytes:
        raise UpdateCheckError('حجم أصل الإصدار يتجاوز الحد المسموح')
    return data


def _fetch_verified_manifest(repo, tag, asset, assets_by_name):
    """Download and verify <asset>.manifest.json + .sig for a release asset.

    Returns the verified manifest dict, or raises UpdateCheckError.
    """
    asset_name = asset.get('name', '')
    manifest_name = upd_sec.manifest_asset_name(asset_name)
    sig_name = upd_sec.signature_asset_name(asset_name)
    manifest_asset = assets_by_name.get(manifest_name)
    sig_asset = assets_by_name.get(sig_name)
    if not manifest_asset or not sig_asset:
        raise UpdateCheckError('لا يوجد بيان تحديث موقّع لهذا الإصدار')
    resp, _ = _open_github_asset(sig_asset.get('browser_download_url', ''), repo, upd_sec.MAX_MANIFEST_BYTES)
    try:
        sig_bytes = _read_limited(resp, upd_sec.MAX_MANIFEST_BYTES)
    finally:
        resp.close()
    resp, _ = _open_github_asset(manifest_asset.get('browser_download_url', ''), repo, upd_sec.MAX_MANIFEST_BYTES)
    try:
        manifest_bytes = _read_limited(resp, upd_sec.MAX_MANIFEST_BYTES)
    finally:
        resp.close()
    sig_b64 = sig_bytes.decode('utf-8', errors='strict')
    try:
        manifest = upd_sec.verify_manifest_for_asset(manifest_bytes, sig_b64, tag, asset_name)
    except upd_sec.UpdateVerificationError as exc:
        raise UpdateCheckError(f'فشل التحقق من بيان التحديث: {exc}') from exc
    return manifest


def fetch_update_info(repo=DEFAULT_GITHUB_REPO):
    """Query GitHub for the latest release of `repo`.

    Returns a dict describing the release (same shape as /api/update/check).
    Only an executable whose signed manifest verifies against the embedded
    Ed25519 public key is registered in `verified_updates` and offered for
    in-app installation.
    Raises UpdateCheckError on failure.
    """
    repo = _normalize_repo(repo)
    api_url = f"https://api.github.com/repos/{repo}/releases/latest"
    req = urllib.request.Request(api_url, headers={
        'User-Agent': f'Majra-App/{CURRENT_VERSION}',
        'Accept': 'application/vnd.github.v3+json'
    })

    try:
        # URL is a fixed https://api.github.com endpoint; scheme is not user-controlled.
        with urllib.request.urlopen(req, timeout=15) as resp:  # nosec B310
            if resp.status != 200:
                raise UpdateCheckError(f'خطأ من GitHub ({resp.status})')
            rel = json.loads(resp.read().decode('utf-8'))
    except urllib.error.HTTPError as e:
        if e.code == 404:
            _set_pending_update(None)
            return {
                'ok': True,
                'has_update': False,
                'current_version': 'v' + CURRENT_VERSION.lstrip('v'),
                'latest_version': 'v' + CURRENT_VERSION.lstrip('v'),
                'repo': repo,
                'message': 'لا توجد إصدارات منشورة؛ تعذر تحديد أحدث إصدار.'
            }
        if e.code == 403:
            raise UpdateCheckError('تجاوزت حد طلبات GitHub المؤقت، يرجى المحاولة لاحقاً.')
        raise UpdateCheckError(f'خطأ من GitHub ({e.code})')
    except UpdateCheckError:
        raise
    except Exception as e:
        raise UpdateCheckError(f'تعذر الاتصال بـ GitHub: {str(e)}')

    tag = (rel.get('tag_name') or '').strip()
    has_update = is_newer_version(tag, CURRENT_VERSION)
    assets = rel.get('assets', []) or []
    assets_by_name = {a.get('name', ''): a for a in assets if isinstance(a, dict)}

    download_url = None
    asset_name = None
    asset_size = 0
    asset_sha256 = None
    update_verified = False
    unverified_reason = ''
    for a in assets:
        name = a.get('name', '')
        if isinstance(name, str) and name.lower().endswith('.exe'):
            asset_name = name
            asset_size = a.get('size', 0) or 0
            break

    if asset_name and has_update:
        try:
            manifest = _fetch_verified_manifest(repo, tag, assets_by_name[asset_name], assets_by_name)
            asset = assets_by_name[asset_name]
            candidate_url = asset.get('browser_download_url', '')
            upd_sec.validate_github_asset_url(candidate_url, repo)
            download_url = candidate_url
            asset_size = int(manifest['size'])
            asset_sha256 = str(manifest['sha256'])
            update_verified = True
            verified_updates[download_url] = {
                'version': tag,
                'asset_name': asset_name,
                'sha256': asset_sha256,
                'size': asset_size,
                'repo': repo,
            }
        except (UpdateCheckError, ValueError, upd_sec.UpdateVerificationError) as exc:
            download_url = None
            update_verified = False
            unverified_reason = str(exc)

    message = ''
    if has_update and not update_verified:
        message = (
            'يتوفر إصدار جديد لكنه لا يتضمن بيان تحديث موقّعًا وصالحًا، '
            'لذلك لن يُثبَّت تلقائيًا. نزّله يدويًا من صفحة الإصدارات.'
            + (f' ({unverified_reason})' if unverified_reason else '')
        )

    result = {
        'install_supported': bool(getattr(sys, 'frozen', False)),
        'ok': True,
        'has_update': has_update,
        'update_verified': update_verified,
        'current_version': 'v' + CURRENT_VERSION.lstrip('v'),
        'latest_version': tag if tag else ('v' + CURRENT_VERSION.lstrip('v')),
        'title': rel.get('name') or tag,
        'notes': rel.get('body') or '',
        'html_url': rel.get('html_url') or f"https://github.com/{repo}/releases",
        'download_url': download_url,
        'asset_name': asset_name,
        'asset_size': asset_size,
        'asset_sha256': asset_sha256,
        'repo': repo,
        'message': message,
    }
    _set_pending_update(result)
    return result

@app.route('/api/update/check', methods=['POST'])
def api_update_check():
    data = request.get_json(silent=True) or {}
    try:
        return jsonify(fetch_update_info(data.get('repo') or DEFAULT_GITHUB_REPO))
    except UpdateCheckError as e:
        status = 403 if 'حد طلبات' in str(e) else 500
        return jsonify({'ok': False, 'error': str(e)}), status

def _run_download_update(download_url, new_ver):
    update_progress['status'] = 'downloading'
    update_progress['percent'] = 0
    update_progress['downloaded'] = 0
    update_progress['total'] = 0
    update_progress['error'] = ''
    update_progress['new_version'] = new_ver

    staging_dir = None
    try:
        record = verified_updates.get(download_url)
        if not isinstance(record, dict) or record.get('version') != new_ver:
            raise RuntimeError('لم يتم التحقق من هذا التحديث؛ أعد فحص التحديثات أولًا')
        expected_sha256 = str(record['sha256'])
        expected_size = int(record['size'])
        if expected_size < upd_sec.MIN_UPDATE_BYTES or expected_size > upd_sec.MAX_UPDATE_BYTES:
            raise RuntimeError('حجم التحديث غير مسموح به')

        temp_dir = os.environ.get('TEMP', os.path.dirname(os.path.abspath(__file__)))
        staging_dir = tempfile.mkdtemp(prefix='Majra_update_', dir=temp_dir)
        staged_path = os.path.join(staging_dir, 'staged-update.exe')

        resp, _final_url = _open_github_asset(download_url, record['repo'], expected_size)
        try:
            total_len = int(resp.headers.get('content-length') or 0)
            if total_len and total_len != expected_size:
                raise RuntimeError('حجم التحديث المعلن لا يطابق البيان الموقّع')
            update_progress['total'] = expected_size
            digest = hashlib.sha256()
            downloaded = 0
            with open(staged_path, 'wb') as out_f:
                while True:
                    chunk = resp.read(64 * 1024)
                    if not chunk:
                        break
                    downloaded += len(chunk)
                    if downloaded > expected_size or downloaded > upd_sec.MAX_UPDATE_BYTES:
                        raise RuntimeError('ملف التحديث يتجاوز الحجم المسموح به')
                    digest.update(chunk)
                    out_f.write(chunk)
                    update_progress['downloaded'] = downloaded
                    update_progress['percent'] = round((downloaded / expected_size) * 100, 1)
        finally:
            resp.close()

        if downloaded != expected_size:
            raise RuntimeError('ملف التحديث غير مكتمل أو لا يطابق الحجم الموقّع')
        if digest.hexdigest().lower() != expected_sha256.lower():
            raise RuntimeError('بصمة SHA-256 لملف التحديث غير مطابقة للبيان الموقّع')

        upd_sec.verify_downloaded_executable(staged_path, expected_sha256, expected_size)
        upd_sec.enforce_authenticode_policy(staged_path)

        update_progress['status'] = 'ready'
        update_progress['percent'] = 100
        _apply_and_restart(staged_path)
        staging_dir = None  # ownership transferred to the updater script
    except Exception as e:
        update_progress['status'] = 'error'
        update_progress['error'] = str(e)
    finally:
        if staging_dir:
            try:
                import shutil
                shutil.rmtree(staging_dir, ignore_errors=True)
            except Exception:
                pass


_UPDATE_SCRIPT = r"""param(
    [int]$OldPid,
    [string]$Staged,
    [string]$Target,
    [string]$Backup,
    [string]$LogPath
)
$ErrorActionPreference = 'Continue'
function Write-UpdateLog([string]$Message) {
    try { Add-Content -LiteralPath $LogPath -Value ("{0} {1}" -f (Get-Date -Format o), $Message) } catch {}
}
try {
    $deadline = (Get-Date).AddSeconds(60)
    while ((Get-Date) -lt $deadline) {
        $alive = Get-Process -Id $OldPid -ErrorAction SilentlyContinue
        if (-not $alive) { break }
        Start-Sleep -Milliseconds 500
    }
    Start-Sleep -Milliseconds 800
    if (Test-Path -LiteralPath $Target) { Copy-Item -LiteralPath $Target -Destination $Backup -Force }
    Copy-Item -LiteralPath $Staged -Destination $Target -Force
    $proc = Start-Process -FilePath $Target -PassThru
    Start-Sleep -Seconds 15
    if ($proc.HasExited) {
        Write-UpdateLog "new version exited early (code $($proc.ExitCode)); rolling back"
        if (Test-Path -LiteralPath $Backup) {
            Copy-Item -LiteralPath $Backup -Destination $Target -Force
            Start-Process -FilePath $Target | Out-Null
            Write-UpdateLog "rolled back to previous version"
        }
    } else {
        Write-UpdateLog "new version running (pid $($proc.Id))"
    }
} catch {
    Write-UpdateLog "update error: $_"
    if (Test-Path -LiteralPath $Backup) {
        try { Copy-Item -LiteralPath $Backup -Destination $Target -Force } catch {}
    }
} finally {
    Remove-Item -LiteralPath $Staged -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $PSCommandPath -Force -ErrorAction SilentlyContinue
}
"""


def _apply_and_restart(new_exe_path):
    if not getattr(sys, 'frozen', False):
        return

    current_exe = os.path.abspath(sys.executable)
    current_pid = os.getpid()
    temp_dir = os.environ.get('TEMP', os.path.dirname(current_exe))
    script_file = os.path.join(temp_dir, f"majra_updater_{current_pid}.ps1")
    log_file = os.path.join(temp_dir, "majra_updater.log")
    backup_exe = current_exe + '.bak'

    with open(script_file, 'w', encoding='utf-8-sig') as f:
        f.write(_UPDATE_SCRIPT)

    subprocess.Popen(
        [
            'powershell.exe', '-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass',
            '-File', script_file,
            '-OldPid', str(current_pid),
            '-Staged', new_exe_path,
            '-Target', current_exe,
            '-Backup', backup_exe,
            '-LogPath', log_file,
        ],
        creationflags=0x08000000 if os.name == 'nt' else 0,
    )

    def _kill():
        time.sleep(1.2)
        os._exit(0)
    threading.Thread(target=_kill, daemon=True).start()

@app.route('/api/update/install', methods=['POST'])
def api_update_install():
    data = request.get_json(silent=True) or {}
    download_url = data.get('download_url')
    new_version = data.get('version', 'latest')
    if not getattr(sys, 'frozen', False):
        return jsonify({'ok': False, 'error': 'التحديث التلقائي متاح للنسخة التنفيذية فقط؛ حدّث نسخة المصدر يدويًا.'}), 400
    record = verified_updates.get(download_url)
    if not isinstance(record, dict) or record.get('version') != new_version:
        return jsonify({'ok': False, 'error': 'افحص التحديثات أولًا ثم اختر الإصدار الذي تم التحقق منه.'}), 400
    if any(j.status in ('queued', 'meta', 'downloading', 'merging') for j in list(engine.jobs.values())):
        return jsonify({'ok': False, 'error': 'انتظر اكتمال التحميلات قبل تثبيت التحديث.'}), 409
    if not download_url:
        return jsonify({'ok': False, 'error': 'رابط التحميل غير متوفر'}), 400

    with update_lock:
        if update_progress['status'] in ('downloading', 'ready'):
            return jsonify({'ok': False, 'error': 'يوجد تحديث قيد التنفيذ'}), 409
        update_progress['status'] = 'downloading'
        t = threading.Thread(target=_run_download_update, args=(download_url, new_version), daemon=True)
        t.start()
    return jsonify({'ok': True})

@app.route('/api/update/status', methods=['GET'])
def api_update_status():
    return jsonify(update_progress)


@app.route('/api/update/available', methods=['GET'])
def api_update_available():
    return jsonify({'ok': True, 'update': _pending_update_public()})


def auto_update_tick():
    """One automatic pass: detect a newer signed release and publish it to the in-app
    notification banner. Installation only starts when the user clicks the banner
    (POST /api/update/install), never silently in the background."""
    if not getattr(sys, 'frozen', False):
        _set_pending_update(None)
        return
    st = engine.settings()
    if not st.get('autoUpdate', True):
        return
    try:
        info = fetch_update_info(st.get('githubRepo') or DEFAULT_GITHUB_REPO)
    except UpdateCheckError:
        return  # network hiccup or rate limit: try again on the next interval
    if not info.get('has_update') or not info.get('download_url'):
        return
    record = verified_updates.get(info['download_url'])
    if not isinstance(record, dict) or record.get('version') != info.get('latest_version'):
        return  # never offer an update that lacks a verified signed manifest
    _set_pending_update(info)

def _auto_update_loop(delay, interval):
    time.sleep(delay)
    while True:
        try:
            auto_update_tick()
        except Exception:
            pass
        time.sleep(interval)

def start_auto_updater(delay=AUTO_UPDATE_DELAY, interval=AUTO_UPDATE_INTERVAL):
    """Start the background thread that checks GitHub and installs new releases automatically."""
    global auto_update_thread
    if auto_update_thread is not None and auto_update_thread.is_alive():
        return auto_update_thread
    auto_update_thread = threading.Thread(
        target=_auto_update_loop, args=(delay, interval), daemon=True, name='majra-auto-update'
    )
    auto_update_thread.start()
    return auto_update_thread

if __name__ == '__main__':
    start_auto_updater()
    start_engine_updater()
    print("==================================================")
    print(" مَجْرَى — استوديو تحميل يوتيوب قيد التشغيل الآن")
    print(" http://127.0.0.1:5000")
    print("==================================================")
    app.run(host='127.0.0.1', port=5000, debug=False)
