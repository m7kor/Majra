import os
import sys
import json
import math
from urllib.parse import urlsplit
import re
import time
import shutil
import threading
import subprocess
from typing import Dict, Any, List, Optional

# Activate a self-updated yt-dlp engine (if one was installed from PyPI) before
# importing yt-dlp so the newer extractors take precedence over the bundled copy.
try:
    from backend import engine_updater as _engine_updater
    _engine_updater.activate()
except Exception:
    _engine_updater = None

import yt_dlp

MAX_QUEUE_SIZE = 100
MAX_ANALYZE_CONCURRENT = 2
MIN_FREE_DISK_BYTES = 200 * 1024 * 1024
COOKIE_BROWSERS = ('', 'edge', 'chrome', 'chromium', 'firefox', 'brave', 'opera', 'vivaldi', 'safari', 'whale')


class DownloadJob:
    def __init__(self, job_id: str, opts: Dict[str, Any]):
        self.id = job_id
        self.url = opts.get('url', '')
        self.video_id = opts.get('videoId', '')
        self.title = opts.get('title', 'Video')
        self.channel = opts.get('channel', 'YouTube')
        self.thumb = opts.get('thumb', '')
        self.duration = opts.get('duration', 0)
        
        self.mode = opts.get('mode', 'av') # 'av', 'v', 'a'
        self.q = opts.get('q', {})         # quality dict (id, label, mbps, etc.)
        self.a = opts.get('a', {})         # audio dict (id, ext, kbps, etc.)
        self.container = opts.get('container', 'mp4') # 'mp4', 'mkv', 'webm'
        self.subs = opts.get('subs', 'none') # 'none', 'ar-e', 'ar-s', 'en-s'
        self.thumb_on = opts.get('thumbOn', True)
        self.meta_on = opts.get('metaOn', True)
        self.trim = opts.get('trim', False)
        self.from_s = opts.get('from', 0)
        self.to_s = opts.get('to', 0)
        self.filename = opts.get('filename', '')
        self.output_dir = opts.get('output_dir', os.path.join(os.path.expanduser('~'), 'Downloads', 'Majra'))

        self.status = 'queued' # 'queued', 'meta', 'downloading', 'merging', 'done', 'cancelled', 'error'
        self.error_msg = ''
        self.downloaded_bytes = 0
        self.total_bytes = opts.get('total_bytes', 0)
        self.speed = 0.0 # bytes/sec
        self.eta = 0     # seconds
        self.percent = 0.0
        self.stage_text = 'في الانتظار'
        self.final_filepath = ''
        self.speed_hist: List[float] = [] # in MB/s for sparkline

        self.created_at = time.time()
        self.cancel_event = threading.Event()

    def to_dict(self) -> Dict[str, Any]:
        return {
            'id': self.id,
            'videoId': self.video_id,
            'url': self.url,
            'title': self.title,
            'channel': self.channel,
            'thumb': self.thumb,
            'duration': self.duration,
            'mode': self.mode,
            'q': self.q,
            'a': self.a,
            'container': self.container,
            'subs': self.subs,
            'thumbOn': self.thumb_on,
            'metaOn': self.meta_on,
            'trim': self.trim,
            'from': self.from_s,
            'to': self.to_s,
            'filename': self.filename,
            'status': self.status,
            'error': self.error_msg,
            'downloaded': self.downloaded_bytes,
            'total': self.total_bytes,
            'speed': self.speed,
            'speedMB': round(self.speed / (1024 * 1024), 2),
            'eta': self.eta,
            'percent': round(self.percent, 1),
            'stage': self.stage_text,
            'finalPath': self.final_filepath,
            'speedHist': self.speed_hist[-30:] if self.speed_hist else [],
            'ts': int(self.created_at * 1000)
        }

class SilentLogger:
    def debug(self, msg): pass
    def info(self, msg): pass
    def warning(self, msg): pass
    def error(self, msg): pass

class MajraEngine:
    def __init__(self, state_dir=None, start_worker=True):
        self.jobs: Dict[str, DownloadJob] = {}
        self.job_queue: List[str] = []
        self.history: List[Dict[str, Any]] = []
        self.max_concurrent = 3
        self.speed_limit_mb = 0 # 0 = unlimited
        self.auto_update = True
        self.auto_update_engine = True
        self.compatible_mp4 = True
        self.cookies_browser = ''
        self.github_repo = 'm7kor/Majra'
        self._analyze_sem = threading.BoundedSemaphore(MAX_ANALYZE_CONCURRENT)
        self.default_output_dir = os.path.join(os.path.expanduser('~'), 'Downloads', 'Majra')
        os.makedirs(self.default_output_dir, exist_ok=True)

        self._lock = threading.RLock()
        if state_dir:
            _resolved_state_dir = state_dir
        elif os.environ.get('MAJRA_DATA_DIR'):
            _resolved_state_dir = os.environ['MAJRA_DATA_DIR']
        elif os.name == 'nt' or os.environ.get('LOCALAPPDATA'):
            _resolved_state_dir = os.path.join(os.environ.get('LOCALAPPDATA', os.path.expanduser('~')), 'Majra')
        else:
            _xdg = os.environ.get('XDG_DATA_HOME') or os.path.join(os.path.expanduser('~'), '.local', 'share')
            _resolved_state_dir = os.path.join(_xdg, 'majra')
        self.state_dir = os.path.abspath(_resolved_state_dir)
        os.makedirs(self.state_dir, exist_ok=True)
        try:
            with open(os.path.join(self.state_dir, 'state.json'), encoding='utf-8') as stream:
                state = json.load(stream)
            self.history = state.get('history', [])[:500]
            self.update_settings(state.get('settings', {}))
        except (OSError, ValueError, TypeError):
            pass
        self._running = set()
        self._worker_thread = threading.Thread(target=self._queue_loop, daemon=True)
        if start_worker:
            self._worker_thread.start()

    @staticmethod
    def validate_url(url):
        if not isinstance(url, str):
            raise ValueError('الرابط غير صالح')
        url = url.strip()
        parts = urlsplit(url)
        host = (parts.hostname or '').lower().rstrip('.')
        domains = ('youtube.com', 'youtu.be', 'tiktok.com', 'instagram.com', 'twitter.com', 'x.com', 'fxtwitter.com', 'vxtwitter.com', 't.co')
        if parts.scheme not in ('http', 'https') or parts.username or parts.password or parts.port not in (None, 80, 443) or not any(host == d or host.endswith('.' + d) for d in domains):
            raise ValueError('أدخل رابط يوتيوب أو تيك توك أو إنستغرام أو X (تويتر) صالحًا')
        return url

    @staticmethod
    def _is_twitter_url(url: str) -> bool:
        host = (urlsplit(url).hostname or '').lower()
        return host == 'x.com' or host.endswith('.x.com') or 'twitter.com' in host or host == 't.co'

    @staticmethod
    def _validate_outbound_url(url: str) -> str:
        """Reject non-public outbound destinations (SSRF guard for redirects/media)."""
        from backend.update_security import validate_outbound_url
        try:
            return validate_outbound_url(url)
        except ValueError as exc:
            raise ValueError('رابط التحويل أو الوسائط يشير إلى عنوان غير مسموح به') from exc

    @staticmethod
    def _clean_twitter_url(url: str) -> str:
        from urllib.parse import urljoin
        import urllib.request
        import urllib.error

        class _NoRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, req, fp, code, msg, headers, newurl):
                fp.close()
                return None

        parts = urlsplit(url)
        host = (parts.hostname or '').lower()
        if host == 't.co':
            opener = urllib.request.build_opener(_NoRedirect)
            current = url
            seen = set()
            resolved = None
            for _ in range(5):
                MajraEngine._validate_outbound_url(current)
                req = urllib.request.Request(current, method='HEAD', headers={'User-Agent': 'Majra-App/2.5'})
                try:
                    with opener.open(req, timeout=10) as resp:
                        resolved = current if 200 <= resp.status < 300 else None
                        break
                except urllib.error.HTTPError as exc:
                    code = exc.code
                    location = exc.headers.get('Location') if exc.headers else None
                    exc.close()
                    if code in (301, 302, 303, 307, 308) and location:
                        nxt = urljoin(current, location)
                        # Re-validate EVERY hop against the platform allowlist and DNS policy.
                        try:
                            current = MajraEngine.validate_url(nxt)
                            MajraEngine._validate_outbound_url(current)
                        except ValueError as err:
                            raise ValueError('رابط التحويل غير مسموح به') from err
                        if current in seen:
                            raise ValueError('إعادة توجيه دائرية')
                        seen.add(current)
                        continue
                    raise ValueError('تعذر تتبع رابط t.co')
                except Exception as exc:
                    raise ValueError('تعذر تتبع رابط t.co') from exc
            if not resolved:
                raise ValueError('عدد إعادات التوجيه أكبر من المسموح')
            url = resolved
            parts = urlsplit(url)
            host = (parts.hostname or '').lower()
        if host == 'x.com' or host.endswith('.x.com') or 'twitter.com' in host:
            return f"https://x.com{parts.path}"
        return url

    @staticmethod
    def _fetch_fxtwitter(url: str):
        import urllib.request
        m = re.search(r'/status/(\d+)', url)
        if not m:
            return None
        status_id = m.group(1)
        try:
            req = urllib.request.Request(
                f'https://api.fxtwitter.com/status/{status_id}',
                headers={'User-Agent': 'Majra-App/2.5', 'Accept': 'application/json'}
            )
            # Fixed https://api.fxtwitter.com endpoint (host is hard-coded, ID is digits-only).
            with urllib.request.urlopen(req, timeout=15) as resp:  # nosec B310
                data = json.loads(resp.read().decode('utf-8'))
            tweet = data.get('tweet') or {}
            videos = (tweet.get('media') or {}).get('videos') or []
            if not videos:
                return None
            vid = videos[0]
            mp4_url = vid.get('url') or ''
            if not mp4_url.startswith('https://'):
                return None
            try:
                mp4_url = MajraEngine._validate_outbound_url(mp4_url)
            except ValueError:
                return None
            author = tweet.get('author') or {}
            channel = author.get('name') or author.get('screen_name') or 'X'
            text = re.sub(r'https?://\S+', '', tweet.get('text') or '').strip()
            title = (text or f'X Video {status_id}')[:120]
            h = max(int(vid.get('height') or 720), 360)
            dur = int(round(float(vid.get('duration') or 0)))
            meta = {
                'id': status_id,
                'url': f'https://x.com/i/status/{status_id}',
                'platform': 'X (Twitter)',
                'kind': 'video',
                'title': title,
                'channel': channel,
                'duration': dur,
                'views': int(tweet.get('views') or 0),
                'age': 'حديثًا',
                'thumb': vid.get('thumbnail_url') or '',
                'real': True,
                'video_qualities': [{
                    'id': f'{h}p30', 'res': h, 'label': f'{h}p',
                    'name': 'Full HD' if h >= 1080 else ('HD' if h >= 720 else 'SD'),
                    'fps': 30, 'codec': 'H.264', 'mbps': 3.5,
                    'hdr': False, 'best': False, 'compat': True
                }]
            }
            return meta, mp4_url
        except Exception:
            return None

    def _save_state(self):
        with self._lock:
            os.makedirs(self.state_dir, exist_ok=True)
            target = os.path.join(self.state_dir, 'state.json')
            with open(target + '.tmp', 'w', encoding='utf-8') as stream:
                json.dump({'settings': self.settings(), 'history': self.history[:500]}, stream, ensure_ascii=False)
            os.replace(target + '.tmp', target)

    def settings(self):
        return {
            'path': self.default_output_dir,
            'maxConcurrent': self.max_concurrent,
            'speedLimit': self.speed_limit_mb,
            'autoUpdate': self.auto_update,
            'autoUpdateEngine': self.auto_update_engine,
            'compatibleMp4': self.compatible_mp4,
            'cookiesBrowser': self.cookies_browser,
            'githubRepo': self.github_repo,
        }

    def update_settings(self, data):
        path = os.path.abspath(os.path.expanduser(str(data.get('path') or self.default_output_dir)))
        concurrent = int(data.get('maxConcurrent', self.max_concurrent))
        speed = float(data.get('speedLimit', self.speed_limit_mb))
        if not 1 <= concurrent <= 6 or not math.isfinite(speed) or speed < 0:
            raise ValueError('إعدادات عدد التحميلات أو السرعة غير صالحة')
        auto_update = self.auto_update
        if 'autoUpdate' in data:
            if not isinstance(data['autoUpdate'], bool):
                raise ValueError('إعداد التحديث التلقائي غير صالح')
            auto_update = data['autoUpdate']
        github_repo = self.github_repo
        if 'githubRepo' in data:
            repo = str(data['githubRepo'] or '').strip()
            if not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', repo):
                raise ValueError('صيغة مستودع GitHub غير صحيحة. يجب أن تكون username/repo')
            github_repo = repo
        auto_update_engine = self.auto_update_engine
        if 'autoUpdateEngine' in data:
            if not isinstance(data['autoUpdateEngine'], bool):
                raise ValueError('إعداد التحديث التلقائي للمحرك غير صالح')
            auto_update_engine = data['autoUpdateEngine']
        cookies_browser = self.cookies_browser
        if 'cookiesBrowser' in data:
            candidate = data['cookiesBrowser']
            if not isinstance(candidate, str) or candidate.strip().lower() not in COOKIE_BROWSERS:
                raise ValueError('متصفح الكوكيز غير مدعوم')
            cookies_browser = candidate.strip().lower()
        compatible_mp4 = self.compatible_mp4
        if 'compatibleMp4' in data:
            if not isinstance(data['compatibleMp4'], bool):
                raise ValueError('إعداد توافق MP4 غير صالح')
            compatible_mp4 = data['compatibleMp4']
        os.makedirs(path, exist_ok=True)
        with self._lock:
            self.default_output_dir, self.max_concurrent, self.speed_limit_mb = path, concurrent, speed
            self.auto_update, self.github_repo = auto_update, github_repo
            self.auto_update_engine = auto_update_engine
            self.compatible_mp4 = compatible_mp4
            self.cookies_browser = cookies_browser
            self._save_state()

    def clear_history(self):
        with self._lock:
            self.history.clear()
            self.jobs = {k: v for k, v in self.jobs.items() if v.status in ('queued', 'meta', 'downloading', 'merging')}
            self._save_state()

    def _record(self, job):
        with self._lock:
            self.history = [h for h in self.history if h.get('id') != job.id]
            self.history.insert(0, job.to_dict())
            self.history = self.history[:500]
            self._save_state()

    @staticmethod
    def _find_ffmpeg_dir() -> Optional[str]:
        candidates = []
        # 1. Bundled inside PyInstaller single-file EXE (sys._MEIPASS)
        meipass = getattr(sys, '_MEIPASS', None)
        if meipass:
            candidates.append(meipass)
        # 2. Next to executable or repo root
        if getattr(sys, 'frozen', False):
            candidates.append(os.path.dirname(sys.executable))
        candidates.append(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
        # 3. Common real Windows install folders FIRST (avoid Scoop/WinGet tiny shims!)
        if os.name == 'nt':
            home = os.path.expanduser('~')
            candidates.extend([
                os.path.join(home, 'scoop', 'apps', 'ffmpeg', 'current', 'bin'),
                os.path.join(home, 'AppData', 'Local', 'Programs', 'YTSage'),
                r'C:\ffmpeg\bin',
                r'C:\ProgramData\chocolatey\lib\ffmpeg\tools\ffmpeg\bin',
            ])
        # 4. PATH fallback (resolved via realpath)
        which_ff = shutil.which('ffmpeg')
        if which_ff:
            candidates.append(os.path.dirname(os.path.realpath(which_ff)))
        for d in candidates:
            if not d or not os.path.isdir(d):
                continue
            ff = os.path.join(d, 'ffmpeg.exe' if os.name == 'nt' else 'ffmpeg')
            fp = os.path.join(d, 'ffprobe.exe' if os.name == 'nt' else 'ffprobe')
            if os.path.isfile(ff) and os.path.isfile(fp):
                # Skip tiny shim launchers (< 2 MB) on Windows; yt-dlp needs the real binaries
                if os.name == 'nt' and os.path.getsize(ff) < 2_000_000:
                    continue
                return d
        return None

    def _base_ydl_opts(self) -> Dict[str, Any]:
        opts: Dict[str, Any] = {
            'quiet': True,
            'no_warnings': True,
            'logger': SilentLogger(),
            'encoding': 'utf-8',
            'noplaylist': True,
            'socket_timeout': 25,
            'retries': 3,
            'extractor_retries': 2,
            'concurrent_fragment_downloads': 4,
        }
        ffmpeg_dir = MajraEngine._find_ffmpeg_dir()
        if ffmpeg_dir:
            opts['ffmpeg_location'] = ffmpeg_dir
        # Locate node.exe explicitly to solve YouTube bot check challenges
        node_candidates = [
            shutil.which('node'),
            shutil.which('node.exe'),
            "C:/Program Files/nodejs/node.exe",
            "C:/Program Files (x86)/nodejs/node.exe",
            os.path.expandvars("%APPDATA%/npm/node.exe"),
        ]
        for p in node_candidates:
            if p and os.path.exists(p):
                opts['js_runtimes'] = {'node': {'path': p}}
                break

        # Managed cookies file imported from the UI first, then legacy locations.
        candidates_cookies = [
            os.path.join(self.state_dir, 'cookies.txt'),
            os.path.join(os.path.dirname(sys.executable) if getattr(sys, 'frozen', False) else os.path.dirname(os.path.dirname(__file__)), 'cookies.txt'),
            os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'cookies.txt'),
        ]
        for cpath in candidates_cookies:
            if os.path.isfile(cpath) and os.path.getsize(cpath) > 0:
                opts['cookiefile'] = cpath
                break
        if self.cookies_browser:
            opts['cookiesfrombrowser'] = (self.cookies_browser,)

        return opts

    @staticmethod
    def _is_youtube_url(url: str) -> bool:
        host = (urlsplit(url).hostname or '').lower()
        return host == 'youtu.be' or host == 'youtube.com' or host.endswith('.youtube.com')

    def _youtube_attempts(self, url: str) -> List[Optional[Dict[str, Any]]]:
        if not self._is_youtube_url(url):
            return [None]
        attempts: List[Optional[Dict[str, Any]]] = [
            None,  # yt-dlp native defaults first
            {'youtube': {'player_client': ['android_vr', 'tv', 'web_safari']}},
            {'youtube': {'player_client': ['ios', 'mweb', 'web_embedded']}},
            {'youtube': {'player_client': ['tv_simply', 'android', 'web']}},
        ]
        return attempts

    @staticmethod
    def _should_retry_youtube_error(exc: Exception) -> bool:
        low = str(exc).lower()
        triggers = (
            'not a bot', 'sign in to confirm', 'confirm you', '403', 'forbidden',
            'requested format is not available', 'unable to extract', 'player response',
            'po_token', 'failed to extract', 'age', 'login required', 'cookies',
        )
        return any(t in low for t in triggers)

    @staticmethod
    def _friendly_error(exc: Exception) -> str:
        msg = str(exc or '')
        low = msg.lower()
        if ('not a bot' in low or 'sign in to confirm' in low or '--cookies' in low
                or 'cookies for the authentication' in low or 'login required' in low):
            return ('يوتيوب طلب التحقق من أنك لست روبوتًا (Bot Check). '
                    'افتح الإعدادات ← كوكيز YouTube واختر المتصفح المسجّل فيه الدخول '
                    '(Edge أو Chrome أو Firefox) أو استورد ملف cookies.txt بصيغة Netscape ثم أعد المحاولة.')
        if 'private video' in low or 'this video is private' in low:
            return 'هذا الفيديو خاص ولا يمكن تنزيله بدون حساب مصرّح له (استخدم كوكيز YouTube).'
        if 'age' in low and ('restrict' in low or 'confirm your age' in low):
            return 'هذا الفيديو مقيّد بالعمر ويتطلب تسجيل الدخول عبر كوكيز YouTube.'
        if 'video is unavailable' in low or 'video unavailable' in low or 'has been removed' in low:
            return 'هذا الفيديو غير متاح حاليًا (قد يكون محذوفًا أو خاصًا أو مقيّدًا في منطقتك).'
        if 'requested format is not available' in low:
            return 'الصيغة المطلوبة غير متاحة لهذا الفيديو؛ جرّب جودة أخرى أو حدّث المحرك من الإعدادات.'
        return msg

    def _extract_with_fallback(self, url: str, ydl_opts: Dict[str, Any], download: bool = False, use_sem: bool = False) -> Any:
        last_exc: Optional[Exception] = None
        for extra_args in self._youtube_attempts(url):
            opts = dict(ydl_opts)
            if extra_args:
                opts['extractor_args'] = extra_args
            try:
                if use_sem:
                    with self._analyze_sem:
                        with yt_dlp.YoutubeDL(opts) as ydl:
                            return ydl.extract_info(url, download=download)
                with yt_dlp.YoutubeDL(opts) as ydl:
                    return ydl.extract_info(url, download=download)
            except Exception as exc:  # noqa: BLE001
                last_exc = exc
                if not self._is_youtube_url(url) or not self._should_retry_youtube_error(exc):
                    raise
        if last_exc is not None:
            raise last_exc
        raise RuntimeError('تعذر استخراج بيانات الفيديو')

    def analyze_url(self, url: str) -> Dict[str, Any]:
        """
        Extracts video metadata and real available qualities from YouTube, TikTok, Instagram, and X (Twitter).
        """
        url = self.validate_url(url)
        is_twitter = self._is_twitter_url(url)
        if is_twitter:
            url = self._clean_twitter_url(url)
        ydl_opts = self._base_ydl_opts()
        ydl_opts.update({
            'skip_download': True,
        })

        try:
            info = self._extract_with_fallback(url, ydl_opts, download=False, use_sem=True)
        except Exception as exc:  # noqa: BLE001
            if is_twitter:
                fx = self._fetch_fxtwitter(url)
                if fx:
                    return fx[0]
            raise ValueError(self._friendly_error(exc)) from exc

        if not info:
            if is_twitter:
                fx = self._fetch_fxtwitter(url)
                if fx:
                    return fx[0]
            raise ValueError("لم نتمكن من جلب معلومات هذا الرابط")

        with yt_dlp.YoutubeDL(ydl_opts) as _unused:
            if 'entries' in info:
                raise ValueError('هذا الرابط يحتوي عدة عناصر. استخدم رابط فيديو أو ريل واحد؛ الألبومات وقوائم التشغيل غير مدعومة حاليًا.')
            if info.get('is_live'):
                raise ValueError('البث المباشر غير مدعوم؛ انتظر انتهاء البث.')
            netloc = urlsplit(url).netloc.lower()
            platform = 'TikTok' if 'tiktok' in netloc else ('Instagram' if 'instagram' in netloc else ('X (Twitter)' if self._is_twitter_url(url) else 'YouTube'))

            video_id = info.get('id', '')
            title = info.get('title', 'Unknown Title')
            channel = info.get('uploader') or info.get('channel', 'YouTube Channel')
            duration = int(info.get('duration') or 0)
            views = int(info.get('view_count') or 0)
            
            # Age/Date calculation
            upload_date = info.get('upload_date') # YYYYMMDD
            age_str = "حديثًا"
            if upload_date and len(upload_date) == 8:
                try:
                    import datetime
                    dt = datetime.datetime.strptime(upload_date, "%Y%m%d")
                    days = (datetime.datetime.now() - dt).days
                    if days < 7:
                        age_str = "هذا الأسبوع"
                    elif days < 30:
                        age_str = f"قبل {days // 7} أسابيع"
                    elif days < 365:
                        age_str = f"قبل {days // 30} أشهر"
                    else:
                        age_str = f"قبل {days // 365} سنوات"
                except Exception:
                    pass

            # Best thumbnail
            thumbs = info.get('thumbnails', [])
            thumb_url = info.get('thumbnail') or ''
            if thumbs:
                sorted_thumbs = sorted(thumbs, key=lambda t: t.get('width', 0) or 0, reverse=True)
                thumb_url = sorted_thumbs[0].get('url', thumb_url)

            # Analyze video qualities
            raw_formats = info.get('formats', [])
            valid_by_h: Dict[int, List[Dict[str, Any]]] = {}
            for f in raw_formats:
                h = f.get('height')
                if not h or h < 144 or f.get('vcodec') == 'none':
                    continue
                if h not in valid_by_h:
                    valid_by_h[h] = []
                valid_by_h[h].append(f)

            available_video_q = []
            for h in sorted(valid_by_h.keys(), reverse=True):
                formats = valid_by_h[h]
                best_f = sorted(formats, key=lambda x: (x.get('fps') or 0, x.get('tbr') or 0), reverse=True)[0]
                fps = int(round(best_f.get('fps') or 30))
                codec_raw = best_f.get('vcodec') or ''
                codec = 'AV1' if 'av01' in codec_raw else ('VP9' if 'vp9' in codec_raw else 'H.264')
                
                # Name mapping
                if h >= 4320:
                    name = '8K فائقة الوضوح'
                    qid = '4320p'
                elif h >= 2160:
                    name = '4K فائقة الوضوح'
                    qid = '2160p'
                elif h >= 1440:
                    name = 'QHD'
                    qid = '1440p'
                elif h >= 1080:
                    name = 'Full HD'
                    qid = f'1080p{fps}' if fps > 30 else '1080p'
                elif h >= 720:
                    name = 'HD'
                    qid = f'720p{fps}' if fps > 30 else '720p'
                elif h >= 480:
                    name = 'SD'
                    qid = '480p'
                else:
                    name = 'SD'
                    qid = f'{h}p'

                # Calculate bitrate/size
                v_size = best_f.get('filesize') or best_f.get('filesize_approx')
                mbps = 0.0
                if duration and duration > 0:
                    if v_size:
                        mbps = round((v_size * 8) / (duration * 1e6), 2)
                    elif best_f.get('tbr'):
                        mbps = round(best_f.get('tbr') / 1000.0, 2)
                
                if mbps <= 0:
                    mbps = 20.0 if h >= 2160 else (8.0 if h >= 1080 else (2.5 if h >= 720 else 1.0))

                available_video_q.append({
                    'id': f'{h}p{fps}',
                    'res': h,
                    'label': f'{h}p',
                    'name': name,
                    'fps': fps,
                    'codec': codec,
                    'mbps': mbps,
                    'hdr': ('hdr' in str(best_f.get('format_note', '')).lower()),
                    'best': (h >= 2160),
                    'compat': (h == 1080 and fps <= 30) or (h == 720 and fps <= 30)
                })

            if not available_video_q:
                if not raw_formats and not info.get('url'):
                    raise ValueError('لم يتم العثور على فيديو قابل للتنزيل في الرابط')
                available_video_q.append({'id': 'best', 'res': 0, 'label': 'أفضل جودة', 'name': 'الدقة غير معلنة', 'fps': 0, 'codec': 'المصدر', 'mbps': 0})

            return {
                'id': video_id,
                'url': self.validate_url(info.get('webpage_url') or url),
                'platform': platform,
                'kind': 'video',
                'title': title,
                'channel': channel,
                'duration': duration,
                'views': views,
                'age': age_str,
                'thumb': thumb_url,
                'real': True,
                'video_qualities': available_video_q
            }

    def add_job(self, opts: Dict[str, Any]) -> DownloadJob:
        opts = dict(opts)
        opts['url'] = self.validate_url(opts.get('url', ''))
        if opts.get('mode', 'av') not in ('a', 'av', 'v') or opts.get('container', 'mp4') not in ('mp4', 'mkv', 'webm'):
            raise ValueError('صيغة التنزيل غير صالحة')
        if not isinstance(opts.get('q', {}), dict) or not isinstance(opts.get('a', {}), dict):
            raise ValueError('خيارات الجودة غير صالحة')
        res = float(opts.get('q', {}).get('res') or 0)
        if not math.isfinite(res) or res < 0 or res > 16384:
            raise ValueError('الدقة غير صالحة')
        if opts.get('trim'):
            start, end = float(opts.get('from') or 0), float(opts.get('to') or 0)
            if not math.isfinite(start) or not math.isfinite(end) or start < 0 or end <= start or (opts.get('duration') and end > float(opts['duration']) + 1):
                raise ValueError('أوقات القص غير صالحة')
            opts['from'], opts['to'] = start, end
        if not self._find_ffmpeg_dir():
            raise ValueError('يلزم تثبيت FFmpeg و ffprobe وإضافتهما إلى PATH ثم إعادة تشغيل التطبيق')
        with self._lock:
            import uuid
            pending_jobs = sum(
                1 for j in self.jobs.values()
                if j.status in ('queued', 'meta', 'downloading', 'merging')
            )
            if pending_jobs >= MAX_QUEUE_SIZE:
                raise ValueError(f'قائمة الانتظار ممتلئة (الحد الأقصى {MAX_QUEUE_SIZE} مهمة)')
            job_id = f"j-{int(time.time())}-{uuid.uuid4().hex[:6]}"

            # Ensure output dir exists and there is enough free disk space
            output_dir = os.path.abspath(os.path.expanduser(opts.get('output_dir') or self.default_output_dir))
            opts['output_dir'] = output_dir
            os.makedirs(output_dir, exist_ok=True)
            try:
                free_bytes = shutil.disk_usage(output_dir).free
            except OSError:
                free_bytes = 0
            if free_bytes < MIN_FREE_DISK_BYTES:
                raise ValueError('المساحة الحرة على القرص غير كافية لبدء التحميل')

            job = DownloadJob(job_id, opts)
            self.jobs[job_id] = job
            self.job_queue.append(job_id)
            return job

    def cancel_job(self, job_id: str):
        with self._lock:
            if job_id in self.jobs and self.jobs[job_id].status in ('queued', 'meta', 'downloading', 'merging'):
                job = self.jobs[job_id]
                job.cancel_event.set()
                job.status = 'cancelled'
                job.stage_text = 'أُلغي التحميل'
                if job_id in self.job_queue:
                    self.job_queue.remove(job_id)
                self._record(job)

    def _queue_loop(self):
        while True:
            time.sleep(0.4)
            with self._lock:
                active_count = len(self._running)
                if active_count < self.max_concurrent and self.job_queue:
                    next_id = self.job_queue.pop(0)
                    job = self.jobs.get(next_id)
                    if job and job.status == 'queued':
                        self._running.add(job.id)
                        job.status = 'meta'
                        job.stage_text = 'جلب معلومات الفيديو…'
                        t = threading.Thread(target=self._execute_job, args=(job,), daemon=True)
                        t.start()

    def _execute_job(self, job: DownloadJob):
        try:
            if job.cancel_event.is_set():
                return
            job.status = 'downloading'
            job.stage_text = 'بدء التحميل…'

            # Progress hook
            def ydl_hook(d: Dict[str, Any]):
                if job.cancel_event.is_set():
                    raise Exception("تم إلغاء التحميل من قبل المستخدم")

                status = d.get('status')
                if status == 'downloading':
                    job.status = 'downloading'
                    downloaded = d.get('downloaded_bytes') or 0
                    total = d.get('total_bytes') or d.get('total_bytes_estimate') or 0
                    job.downloaded_bytes = downloaded
                    if total > 0:
                        job.total_bytes = total
                        job.percent = min(99.0, (downloaded / total) * 100.0)

                    speed = d.get('speed') or 0.0
                    job.speed = speed
                    mb_speed = speed / (1024 * 1024)
                    job.speed_hist.append(round(mb_speed, 2))
                    if len(job.speed_hist) > 40:
                        job.speed_hist.pop(0)

                    job.eta = int(d.get('eta') or 0)
                    job.stage_text = f"جاري التحميل · {job.percent:.1f}%"
                elif status == 'finished':
                    job.status = 'merging'
                    job.stage_text = 'دمج المسارات ومعالجة الوسائط (FFmpeg)…'
                    job.percent = 100.0

            ydl_opts = self._base_ydl_opts()
            
            # Filename template with Parabolic-inspired MAX_PATH guard (<= 240 chars incl. extension)
            clean_name = re.sub(r'[\\/:*?"<>|\x00-\x1f]', '-', job.filename).strip().rstrip('. ')
            if not clean_name:
                clean_name = '%(title).150B.%(ext)s'
            else:
                base_name, _ = os.path.splitext(clean_name)
                if os.name == 'nt':
                    max_base = max(16, 240 - len(job.output_dir) - 16)
                    if len(base_name) > max_base:
                        base_name = base_name[:max_base].rstrip('. ')
                clean_name = f"{base_name.replace('%', '%%')}.%(ext)s"

            outtmpl = os.path.join(job.output_dir, clean_name)
            ydl_opts.update({
                'outtmpl': outtmpl,
                'windowsfilenames': True,
                'restrictfilenames': False,
                'progress_hooks': [ydl_hook],
                'continuedl': True,
                'overwrites': False,
                'postprocessor_hooks': [lambda d: ydl_hook({'status': 'processing'})],
            })

            # Speed limit
            if self.speed_limit_mb > 0:
                ydl_opts['ratelimit'] = int(self.speed_limit_mb * 1024 * 1024 / max(1, self.max_concurrent))

            # Mode & Format Setup
            if job.mode == 'a':
                # Audio extraction
                codec = job.a.get('ext', 'mp3')
                if codec not in ['mp3', 'm4a', 'opus', 'flac', 'wav']:
                    codec = 'mp3'
                
                ydl_opts['format'] = 'bestaudio/best'
                postprocessors = [
                    {
                        'key': 'FFmpegExtractAudio',
                        'preferredcodec': codec,
                        'preferredquality': str(min(int(job.a.get('kbps') or 160), 256) if codec == 'opus' else int(job.a.get('kbps') or 320)),
                    }
                ]
                if job.meta_on:
                    postprocessors.append({'key': 'FFmpegMetadata', 'add_metadata': True})
                if job.thumb_on and codec in ['mp3', 'm4a', 'flac']:
                    postprocessors.append({'key': 'EmbedThumbnail'})
                    ydl_opts['writethumbnail'] = True

                ydl_opts['postprocessors'] = postprocessors

            else:
                # Video (av or v)
                res = int(job.q.get('res') or 16384)
                target_container = job.container if job.container in ['mp4', 'mkv', 'webm'] else 'mp4'

                if job.mode == 'v':
                    ydl_opts['format'] = f"bestvideo[height<=?{res}]/best[height<=?{res}]/best"
                else:
                    ydl_opts['format'] = f"bestvideo[height<=?{res}]+bestaudio/best[height<=?{res}]/bestvideo+bestaudio/best"
                
                # Merge into a permissive container before WebM transcoding.
                ydl_opts['merge_output_format'] = 'mkv' if target_container == 'webm' else target_container

                postprocessors = [{'key': 'FFmpegVideoConvertor', 'preferedformat': target_container}] if target_container == 'webm' else [{'key': 'FFmpegVideoRemuxer', 'preferedformat': target_container}]
                if job.meta_on:
                    postprocessors.append({'key': 'FFmpegMetadata', 'add_metadata': True})
                embed_thumb = job.thumb_on and target_container in ['mp4', 'mkv']
                if target_container == 'mp4' and self.compatible_mp4:
                    # Attached-picture cover streams make TikTok/Snapchat/Instagram reject MP4 uploads.
                    embed_thumb = False
                if embed_thumb:
                    postprocessors.append({'key': 'EmbedThumbnail'})
                    ydl_opts['writethumbnail'] = True

                # Subtitles
                if job.subs != 'none':
                    lang = 'ar' if 'ar' in job.subs else 'en'
                    ydl_opts['writesubtitles'] = True
                    ydl_opts['writeautomaticsub'] = True
                    ydl_opts['subtitlesformat'] = 'srt/best'
                    postprocessors.append({'key': 'FFmpegSubtitlesConvertor', 'format': 'srt'})
                    ydl_opts['subtitleslangs'] = [lang + '.*']
                    if job.subs == 'ar-e':
                        postprocessors.append({'key': 'FFmpegEmbedSubtitle'})

                ydl_opts['postprocessors'] = postprocessors

            # Execute yt-dlp with YouTube anti-bot client fallbacks
            final_path = ''
            last_ydl_error: Optional[Exception] = None
            for attempt_index, extra_args in enumerate(self._youtube_attempts(job.url)):
                if job.cancel_event.is_set():
                    return
                attempt_opts = dict(ydl_opts)
                if extra_args:
                    attempt_opts['extractor_args'] = extra_args
                    job.stage_text = f'إعادة محاولة YouTube بطريقة بديلة ({attempt_index})…'
                try:
                    with yt_dlp.YoutubeDL(attempt_opts) as ydl:
                        info = ydl.extract_info(job.url, download=True)
                        if job.cancel_event.is_set():
                            return
                        final_path = (info or {}).get('filepath') or ''
                        if not final_path and info and 'requested_downloads' in info and info['requested_downloads']:
                            final_path = info['requested_downloads'][0].get('filepath') or ""
                        if not final_path or not os.path.exists(final_path):
                            prep = ydl.prepare_filename(info)
                            base, _ = os.path.splitext(prep)
                            ext = job.a.get('ext', 'mp3') if job.mode == 'a' else job.container
                            cand = f"{base}.{ext}"
                            if os.path.exists(cand):
                                final_path = cand
                            elif os.path.exists(prep):
                                final_path = prep
                    last_ydl_error = None
                    break
                except Exception as exc:  # noqa: BLE001
                    last_ydl_error = exc
                    if job.cancel_event.is_set():
                        raise
                    if not (self._is_youtube_url(job.url) and self._should_retry_youtube_error(exc)):
                        raise
            if last_ydl_error is not None:
                raise RuntimeError(self._friendly_error(last_ydl_error)) from last_ydl_error

            if not final_path or not os.path.isfile(final_path):
                raise RuntimeError('لم يتم العثور على الملف النهائي بعد التنزيل')
            if job.mode == 'v':
                base, ext = os.path.splitext(final_path)
                silent = base + '.silent' + ext
                self._run_ffmpeg(['-i', final_path, '-map', '0:v:0', '-c:v', 'copy', '-an', silent], job)
                os.replace(silent, final_path)
            # Check if trimming was requested
            if job.trim and final_path and os.path.exists(final_path):
                job.stage_text = 'قص المقطع المحدد (FFmpeg)…'
                final_path = self._apply_trim(final_path, job.from_s, job.to_s, job)

            # Make MP4 files safe for TikTok / Reels / Shorts uploads:
            # H.264 + yuv420p, AAC stereo, no attached cover/data/subtitle streams, faststart.
            if self.compatible_mp4 and job.mode != 'a' and final_path.lower().endswith('.mp4'):
                final_path = self._ensure_mp4_compatible(final_path, job)

            if job.cancel_event.is_set():
                return
            job.filename = os.path.basename(final_path)
            job.final_filepath = final_path
            job.status = 'done'
            job.stage_text = 'اكتمل التحميل'
            job.percent = 100.0
            job.speed = 0
            if final_path and os.path.exists(final_path):
                job.total_bytes = os.path.getsize(final_path)
                job.downloaded_bytes = job.total_bytes

            # Add to history
            with self._lock:
                self._record(job)

        except Exception as e:
            if not job.cancel_event.is_set():
                friendly = self._friendly_error(e)
                job.status = 'error'
                job.error_msg = friendly
                job.stage_text = f"خطأ: {friendly[:50]}"
                with self._lock:
                    self._record(job)

        finally:
            with self._lock:
                self._running.discard(job.id)

    @classmethod
    def _ffmpeg_executable(cls) -> str:
        ffmpeg_dir = cls._find_ffmpeg_dir()
        if ffmpeg_dir:
            candidate = os.path.join(ffmpeg_dir, 'ffmpeg.exe' if os.name == 'nt' else 'ffmpeg')
            if os.path.isfile(candidate):
                return candidate
        return shutil.which('ffmpeg') or 'ffmpeg'

    @classmethod
    def _ffprobe_executable(cls) -> str:
        ffmpeg_dir = cls._find_ffmpeg_dir()
        if ffmpeg_dir:
            candidate = os.path.join(ffmpeg_dir, 'ffprobe.exe' if os.name == 'nt' else 'ffprobe')
            if os.path.isfile(candidate):
                return candidate
        return shutil.which('ffprobe') or 'ffprobe'

    def _ensure_mp4_compatible(self, filepath: str, job=None) -> str:
        """Normalize an MP4 so social platforms (TikTok/Reels/Shorts) accept it.

        Stream-copies H.264/AAC tracks when possible (fast), otherwise transcodes
        only the non-compliant track. Cover-art/data/subtitle streams are dropped.
        """
        if not filepath or not os.path.isfile(filepath) or not filepath.lower().endswith('.mp4'):
            return filepath
        if job is not None and job.cancel_event.is_set():
            raise RuntimeError('تم إلغاء المعالجة')
        try:
            probe = subprocess.run(
                [self._ffprobe_executable(), '-v', 'error', '-show_streams', '-of', 'json', filepath],
                capture_output=True, text=True, timeout=45,
                creationflags=0x08000000 if os.name == 'nt' else 0,
            )
            streams = json.loads(probe.stdout or '{}').get('streams', [])
        except Exception:
            return filepath
        videos = [
            s for s in streams
            if s.get('codec_type') == 'video' and not (s.get('disposition') or {}).get('attached_pic')
        ]
        attached = [
            s for s in streams
            if s.get('codec_type') == 'video' and (s.get('disposition') or {}).get('attached_pic')
        ]
        audios = [s for s in streams if s.get('codec_type') == 'audio']
        others = [s for s in streams if s.get('codec_type') not in ('video', 'audio')]
        if not videos:
            return filepath
        v = videos[0]
        a = audios[0] if audios else None
        try:
            width, height = int(v.get('width') or 0), int(v.get('height') or 0)
        except (TypeError, ValueError):
            width = height = 0
        even_dims = width > 0 and height > 0 and width % 2 == 0 and height % 2 == 0
        video_ok = v.get('codec_name') == 'h264' and v.get('pix_fmt') == 'yuv420p' and even_dims
        audio_ok = (a is None) or (
            len(audios) == 1 and a.get('codec_name') == 'aac' and int(a.get('channels') or 0) <= 2
        )
        clean_streams = len(videos) == 1 and len(attached) == 0 and len(others) == 0 and len(audios) <= 1
        if video_ok and audio_ok and clean_streams:
            return filepath  # already TikTok-safe; avoid an unnecessary remux

        if job is not None:
            job.status = 'merging'
            job.stage_text = 'تحسين توافق MP4 لمنصات التواصل (H.264/AAC)…'
        base, _ = os.path.splitext(filepath)
        temp_out = base + '.compat.mp4'
        args = ['-i', filepath, '-map', '0:v:0']
        if a is not None:
            args += ['-map', '0:a:0?']
        if video_ok:
            args += ['-c:v', 'copy']
        else:
            args += [
                '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '18',
                '-pix_fmt', 'yuv420p', '-vf', 'scale=trunc(iw/2)*2:trunc(ih/2)*2',
            ]
        if a is None:
            args += ['-an']
        elif audio_ok:
            args += ['-c:a', 'copy']
        else:
            args += ['-c:a', 'aac', '-b:a', '192k', '-ac', '2']
        args += ['-sn', '-dn', '-map_chapters', '-1', '-map_metadata', '0', '-movflags', '+faststart', temp_out]
        try:
            self._run_ffmpeg(args, job)
            if os.path.isfile(temp_out) and os.path.getsize(temp_out) > 1000:
                os.replace(temp_out, filepath)
        except Exception:
            if job is not None and job.cancel_event.is_set():
                raise
        finally:
            if os.path.exists(temp_out):
                try:
                    os.remove(temp_out)
                except OSError:
                    pass
        return filepath

    def _run_ffmpeg(self, args, job=None):
        import tempfile
        with tempfile.TemporaryFile() as errors:
            proc = subprocess.Popen([self._ffmpeg_executable(), '-nostdin', '-y', *args], stdout=subprocess.DEVNULL, stderr=errors, creationflags=0x08000000 if os.name == 'nt' else 0)
            while proc.poll() is None:
                if job and job.cancel_event.wait(0.1):
                    proc.terminate()
                    proc.wait()
                    raise RuntimeError('تم إلغاء المعالجة')
                if not job:
                    time.sleep(0.1)
            if proc.returncode:
                errors.seek(0)
                raise RuntimeError('فشلت معالجة FFmpeg: ' + errors.read().decode('utf-8', errors='replace')[-1500:])

    def _apply_trim(self, filepath, from_s, to_s, job=None):
        if from_s < 0 or to_s <= from_s:
            raise ValueError('أوقات القص غير صالحة')
        base, ext = os.path.splitext(filepath)
        trimmed = base + '.trimmed' + ext
        try:
            # Re-encode to honor exact boundaries rather than keyframe-only cuts.
            self._run_ffmpeg(['-i', filepath, '-ss', str(from_s), '-t', str(to_s - from_s), trimmed], job)
            os.replace(trimmed, filepath)
            return filepath
        finally:
            if os.path.exists(trimmed):
                os.remove(trimmed)
