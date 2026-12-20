
import os
import sys
import json
import urllib.request
import urllib.error
import ctypes
import threading
import subprocess
import time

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

def open_folder_topmost(folder_path):
    threading.Thread(target=_bring_to_front_worker, args=(folder_path,), daemon=True).start()

import os
import sys

os.environ["PYTHONUTF8"] = "1"
os.environ["PYTHONIOENCODING"] = "utf-8"

import subprocess
import webbrowser
import threading
from flask import Flask, render_template, request, jsonify

# Add backend directory to sys.path
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from backend.downloader import MajraEngine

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
engine = MajraEngine()

@app.route('/')
def index():
    return render_template('index.html')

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

@app.route('/api/progress', methods=['GET'])
def api_progress():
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

    return jsonify({
        'jobs': active_jobs,
        'history': history[:500],
        'stats': {
            'active': active_count,
            'queued': queued_count,
            'done': done_count,
            'total_speed': total_speed,
            'total_speed_mb': round(total_speed / (1024 * 1024), 2),
            'session_bytes': session_bytes
        }
    })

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
            os.startfile(os.path.normpath(target))
            return jsonify({'ok': True})
        except Exception:
            subprocess.Popen(['explorer', os.path.normpath(target)])
            return jsonify({'ok': True})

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
    if origin and urlsplit(origin).netloc != request.host:
        return jsonify({'error': 'Invalid origin'}), 403
    if request.method == 'POST' and request.is_json and not isinstance(request.get_json(silent=True), dict):
        return jsonify({'error': 'يجب إرسال كائن JSON صالح'}), 400

# ==========================================
# GitHub Auto-Updater System
# ==========================================
CURRENT_VERSION = "3.7.2"
DEFAULT_GITHUB_REPO = "B7BE1/Majra"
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

auto_update_failures = {}   # version tag -> number of failed automatic download attempts
auto_update_thread = None   # handle of the background auto-update loop


class UpdateCheckError(Exception):
    """Raised when GitHub could not be reached or answered with an error."""


def _normalize_repo(repo):
    import re
    repo = (repo or DEFAULT_GITHUB_REPO).strip()
    repo = repo.replace('https://github.com/', '').replace('http://github.com/', '').strip().strip('/')
    if not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', repo):
        raise UpdateCheckError('صيغة المستودع غير صحيحة. يجب أن تكون username/repo')
    return repo


def fetch_update_info(repo=DEFAULT_GITHUB_REPO):
    """Query GitHub for the latest release of `repo`.

    Returns a dict describing the release (same shape as /api/update/check)
    and registers any .exe asset in `verified_updates`.
    Raises UpdateCheckError on failure.
    """
    repo = _normalize_repo(repo)
    api_url = f"https://api.github.com/repos/{repo}/releases/latest"
    req = urllib.request.Request(api_url, headers={
        'User-Agent': f'Majra-App/{CURRENT_VERSION}',
        'Accept': 'application/vnd.github.v3+json'
    })

    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            if resp.status != 200:
                raise UpdateCheckError(f'خطأ من GitHub ({resp.status})')
            rel = json.loads(resp.read().decode('utf-8'))
    except urllib.error.HTTPError as e:
        if e.code == 404:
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

    download_url = None
    asset_name = None
    asset_size = 0
    for a in rel.get('assets', []):
        name = a.get('name', '')
        if name.lower().endswith('.exe'):
            download_url = a.get('browser_download_url')
            asset_name = name
            asset_size = a.get('size', 0)
            break

    if download_url:
        verified_updates[download_url] = tag
    return {
        'install_supported': bool(getattr(sys, 'frozen', False)),
        'ok': True,
        'has_update': has_update,
        'current_version': 'v' + CURRENT_VERSION.lstrip('v'),
        'latest_version': tag if tag else ('v' + CURRENT_VERSION.lstrip('v')),
        'title': rel.get('name') or tag,
        'notes': rel.get('body') or '',
        'html_url': rel.get('html_url') or f"https://github.com/{repo}/releases",
        'download_url': download_url,
        'asset_name': asset_name,
        'asset_size': asset_size,
        'repo': repo
    }

@app.route('/api/update/check', methods=['POST'])
def api_update_check():
    data = request.get_json(silent=True) or {}
    try:
        return jsonify(fetch_update_info(data.get('repo') or DEFAULT_GITHUB_REPO))
    except UpdateCheckError as e:
        status = 403 if 'حد طلبات' in str(e) else 500
        return jsonify({'ok': False, 'error': str(e)}), status

def _run_download_update(download_url, new_ver):
    global update_progress
    update_progress['status'] = 'downloading'
    update_progress['percent'] = 0
    update_progress['downloaded'] = 0
    update_progress['total'] = 0
    update_progress['error'] = ''
    update_progress['new_version'] = new_ver
    
    try:
        temp_dir = os.environ.get('TEMP', os.path.dirname(os.path.abspath(__file__)))
        import tempfile
        fd, new_exe_path = tempfile.mkstemp(prefix='Majra_update_', suffix='.exe', dir=temp_dir)
        os.close(fd)
        
        req = urllib.request.Request(download_url, headers={'User-Agent': f'Majra-App/{CURRENT_VERSION}'})
        with urllib.request.urlopen(req, timeout=60) as resp, open(new_exe_path, 'wb') as out_f:
            total_len = int(resp.headers.get('content-length', 0))
            update_progress['total'] = total_len
            downloaded = 0
            block_size = 64 * 1024
            while True:
                chunk = resp.read(block_size)
                if not chunk:
                    break
                out_f.write(chunk)
                downloaded += len(chunk)
                update_progress['downloaded'] = downloaded
                if total_len > 0:
                    update_progress['percent'] = round((downloaded / total_len) * 100, 1)
        
        if total_len and downloaded != total_len:
            raise RuntimeError('ملف التحديث غير مكتمل')
        with open(new_exe_path, 'rb') as check:
            if check.read(2) != b'MZ':
                raise RuntimeError('ملف التحديث ليس برنامج Windows صالحًا')
        update_progress['status'] = 'ready'
        update_progress['percent'] = 100
        _apply_and_restart(new_exe_path)
    except Exception as e:
        update_progress['status'] = 'error'
        update_progress['error'] = str(e)

def _apply_and_restart(new_exe_path):
    if not getattr(sys, 'frozen', False):
        return

    current_exe = os.path.abspath(sys.executable)
    current_pid = os.getpid()
    temp_dir = os.environ.get('TEMP', os.path.dirname(current_exe))
    bat_file = os.path.join(temp_dir, f"majra_updater_{current_pid}.bat")
    
    bat_content = f"""@echo off
chcp 65001 >nul
timeout /t 2 /nobreak >nul
:waitloop
tasklist /FI "PID eq {current_pid}" 2>NUL | find /I /N "{current_pid}">NUL
if "%ERRORLEVEL%"=="0" (
    timeout /t 1 /nobreak >nul
    goto waitloop
)
timeout /t 1 /nobreak >nul
copy /y "{new_exe_path}" "{current_exe}" >nul
if "%ERRORLEVEL%"=="0" (
    del /f /q "{new_exe_path}" >nul 2>nul
    start "" "{current_exe}"
)
del /f /q "%~f0" >nul 2>nul
"""
    with open(bat_file, 'w', encoding='utf-8') as f:
        f.write(bat_content)
    
    subprocess.Popen(['cmd.exe', '/c', bat_file], creationflags=0x08000000 if os.name == 'nt' else 0)
    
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
    if download_url not in verified_updates or verified_updates[download_url] != new_version:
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

def auto_update_tick():
    """One automatic pass: if GitHub has a newer release, download and install it now."""
    if not getattr(sys, 'frozen', False):
        return  # running from source: the interface shows the update notice instead
    st = engine.settings()
    if not st.get('autoUpdate', True):
        return
    if update_progress['status'] in ('downloading', 'ready'):
        return
    if any(j.status in ('queued', 'meta', 'downloading', 'merging') for j in list(engine.jobs.values())):
        return  # never replace the program while a download is running
    try:
        info = fetch_update_info(st.get('githubRepo') or DEFAULT_GITHUB_REPO)
    except UpdateCheckError:
        return  # network hiccup or rate limit: try again on the next interval
    if not info.get('has_update') or not info.get('download_url'):
        return
    tag = info['latest_version']
    if update_progress['status'] == 'error' and update_progress.get('new_version') == tag:
        if auto_update_failures.get(tag, 0) >= AUTO_UPDATE_MAX_FAILURES:
            return  # this release failed too many times; stop retrying it
        auto_update_failures[tag] = auto_update_failures.get(tag, 0) + 1
    with update_lock:
        if update_progress['status'] in ('downloading', 'ready'):
            return
        update_progress['status'] = 'downloading'
        threading.Thread(target=_run_download_update, args=(info['download_url'], tag), daemon=True).start()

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
    print("==================================================")
    print(" مَجْرَى — استوديو تحميل يوتيوب قيد التشغيل الآن")
    print(" http://127.0.0.1:5000")
    print("==================================================")
    app.run(host='127.0.0.1', port=5000, debug=False)
