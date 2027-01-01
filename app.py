import traceback

def log_exc(msg=""):
    try:
        if os.name == 'nt':
            log_dir = os.path.dirname(sys.executable if getattr(sys, 'frozen', False) else __file__)
        else:
            data_home = os.environ.get('XDG_DATA_HOME') or os.path.join(os.path.expanduser('~'), '.local', 'share')
            log_dir = os.path.join(data_home, 'majra')
        os.makedirs(log_dir, exist_ok=True)
        p = os.path.join(log_dir, "crash.log")
        with open(p, "a", encoding="utf-8") as f:
            f.write(f"--- {time.ctime()} {msg} ---\n" + traceback.format_exc() + "\n\n")
    except Exception:
        pass

import os
import sys

# Ensure bundled modules can be resolved
if getattr(sys, 'frozen', False):
    base_dir = sys._MEIPASS
    if base_dir not in sys.path:
        sys.path.insert(0, base_dir)

import server
import backend.downloader


os.environ["PYTHONUTF8"] = "1"
os.environ["PYTHONIOENCODING"] = "utf-8"

import time
import socket
import urllib.request
import subprocess
import threading

# Find a free local port
def find_free_port() -> int:
    s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    s.bind(('127.0.0.1', 0))
    port = s.getsockname()[1]
    s.close()
    return port

# Locate a Chromium-based browser for native App Mode (Windows / Linux / macOS)
def find_browser_exe() -> str:
    import shutil
    override = os.environ.get("MAJRA_BROWSER", "").strip()
    if override and os.path.exists(override):
        return override
    candidates = [
        r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Google\Chrome\Application\chrome.exe",
        r"C:\Program Files (x86)\Google\Chrome\Application\chrome.exe",
        os.path.expanduser(r"~\AppData\Local\Microsoft\Edge\Application\msedge.exe"),
        os.path.expanduser(r"~\AppData\Local\Google\Chrome\Application\chrome.exe"),
        "/usr/bin/google-chrome",
        "/usr/bin/google-chrome-stable",
        "/usr/bin/chromium",
        "/usr/bin/chromium-browser",
        "/usr/lib/chromium/chromium",
        "/usr/lib/chromium-browser/chromium-browser",
        "/usr/bin/microsoft-edge",
        "/usr/bin/microsoft-edge-stable",
        "/usr/bin/brave-browser",
        "/snap/bin/chromium",
        "/snap/bin/brave",
        "/var/lib/flatpak/exports/bin/org.chromium.Chromium",
        "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
        "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
    ]
    for p in candidates:
        if os.path.exists(p) and os.access(p, os.X_OK):
            return p
    for name in ("google-chrome", "google-chrome-stable", "chromium", "chromium-browser",
                 "microsoft-edge", "microsoft-edge-stable", "brave-browser"):
        found = shutil.which(name)
        if found:
            return found
    return ""


def find_firefox_exe() -> str:
    import shutil
    for p in ("/usr/bin/firefox", "/usr/bin/firefox-esr", "/snap/bin/firefox",
              "/Applications/Firefox.app/Contents/MacOS/firefox"):
        if os.path.exists(p) and os.access(p, os.X_OK):
            return p
    for name in ("firefox", "firefox-esr"):
        found = shutil.which(name)
        if found:
            return found
    return ""


def build_app_window_command(browser_exe: str, url: str, profile_dir: str, port: int):
    if "firefox" in os.path.basename(browser_exe).lower():
        return [browser_exe, "-no-remote", "-profile", profile_dir, "--new-window", url]
    return [
        browser_exe,
        f"--app={url}",
        f"--user-data-dir={profile_dir}",
        "--window-size=1360,900",
        "--window-position=60,30",
        "--disable-features=Translate,CalculateNativeWinOcclusion,IntensiveWakeUpThrottling,ThrottleDisplayNoneAndVisibilityHiddenCrossOriginIframes",
        "--disable-background-timer-throttling",
        "--disable-backgrounding-occluded-windows",
        "--disable-renderer-backgrounding",
        "--disable-extensions",
        "--no-first-run",
    ]


def open_in_default_browser(url: str) -> bool:
    import shutil
    import webbrowser
    if os.name != "nt":
        opener = shutil.which("xdg-open")
        if opener:
            try:
                subprocess.Popen([opener, url], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                return True
            except Exception:
                pass
    try:
        return bool(webbrowser.open(url))
    except Exception:
        return False


def launch_ui_process(url: str, profile_dir: str):
    """Launch a dedicated app window; fall back through every available browser/opener.

    Returns the Popen of a dedicated app window (Chromium/Firefox) or None when the
    system default browser was used (in which case the server relies on heartbeats).
    """
    chromium = find_browser_exe()
    firefox = find_firefox_exe()
    attempts = []
    if chromium:
        attempts.append(("chromium", build_app_window_command(chromium, url, profile_dir, 0)))
    if firefox:
        attempts.append(("firefox", build_app_window_command(firefox, url, profile_dir, 0)))
    for kind, cmd in attempts:
        try:
            proc = subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            time.sleep(1.5)
            if proc.poll() is None:
                return proc
            log_exc(f"{kind} browser exited early with code {proc.returncode}: {cmd[0]}")
        except Exception:
            log_exc(f"failed to launch {kind} browser: {cmd[0]}")
    if open_in_default_browser(url):
        return None
    raise RuntimeError("No browser found. Install chromium/chrome or firefox and try again.")

def wait_for_server(port: int, timeout: float = 8.0) -> bool:
    start_time = time.time()
    url = f"http://127.0.0.1:{port}/"
    while time.time() - start_time < timeout:
        try:
            # Fixed loopback health-check URL: http://127.0.0.1:<port>/
            with urllib.request.urlopen(url, timeout=0.5) as resp:  # nosec B310
                if resp.status == 200:
                    return True
        except Exception:
            time.sleep(0.15)
    return False

def run_flask(port: int):
    try:
        from server import app
        import logging
        log = logging.getLogger('werkzeug')
        log.setLevel(logging.ERROR)
        app.run(host='127.0.0.1', port=port, debug=False, use_reloader=False)
    except Exception:
        log_exc("run_flask failed")

def main():
    if '--version' in sys.argv:
        print(f"Majra v{server.CURRENT_VERSION}")
        return
    # Optional local server mode for automated checks and browser-based use.
    if '--headless' in sys.argv:
        run_flask(int(os.environ.get('MAJRA_PORT', '54321')))
        return
    base_dir = os.path.dirname(os.path.abspath(__file__))
    os.chdir(base_dir)

    port = 54321
    # Check if 54321 is free, else get random free port
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        s.bind(('127.0.0.1', port))
        s.close()
    except Exception:
        port = find_free_port()

    # Start Flask in background thread
    flask_thread = threading.Thread(target=run_flask, args=(port,), daemon=True)
    flask_thread.start()

    # Wait until server is up
    if not wait_for_server(port):
        print("Failed to start local Majra server.")
        sys.exit(1)

    # Background auto-updater: check GitHub for new releases and install them automatically
    try:
        server.start_auto_updater()
    except Exception:
        log_exc("start_auto_updater failed")

    # Periodic yt-dlp engine refresh from PyPI (verified wheels, applied on next start)
    try:
        server.start_engine_updater()
    except Exception:
        log_exc("start_engine_updater failed")

    profile_dir = os.path.join(server.engine.state_dir, "app_profile")
    os.makedirs(profile_dir, exist_ok=True)

    # Remove locks to prevent Chromium from delegating to a zombie process
    for lock_file in ['SingletonLock', 'SingletonCookie']:
        lock_path = os.path.join(profile_dir, lock_file)
        try:
            if os.path.exists(lock_path):
                os.remove(lock_path)
        except Exception:
            pass

    url = f"http://127.0.0.1:{port}"
    proc = launch_ui_process(url, profile_dir)

    if proc is not None:
        # Monitor the dedicated app window: the server stays alive as long as the window is open
        try:
            while True:
                time.sleep(2)
                active = any(j.status in ('downloading', 'merging', 'queued', 'meta') for j in list(server.engine.jobs.values()))
                if not active and time.time() - server.last_heartbeat > 120:
                    break
        except KeyboardInterrupt:
            pass
        finally:
            if proc.poll() is None:
                try:
                    proc.terminate()
                except Exception:
                    pass
    else:
        # Default-browser fallback: keep the server alive while the tab heartbeats.
        while True:
            time.sleep(5)
            has_active = any(j.status in ('downloading', 'merging', 'queued', 'meta') for j in server.engine.jobs.values())
            if not has_active and (time.time() - server.last_heartbeat > 900):
                break

if __name__ == '__main__':
    try:
        main()
    except Exception:
        log_exc("main failed")
