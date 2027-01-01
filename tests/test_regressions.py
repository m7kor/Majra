import base64
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import threading
import unittest
import urllib.error
from email.message import Message
from unittest.mock import patch

from backend.downloader import MajraEngine, DownloadJob
from backend import update_security as upd_sec


class EngineTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.engine = MajraEngine(self.tmp.name, start_worker=False)
        self.engine.default_output_dir = self.tmp.name

    def test_platform_urls(self):
        for url in [
            'https://youtu.be/abc',
            'https://vm.tiktok.com/abc/',
            'https://www.instagram.com/reel/abc/',
            'https://x.com/user/status/123',
            'https://twitter.com/user/status/123?s=20',
        ]:
            self.assertEqual(self.engine.validate_url(url), url)
        for url in [
            'file:///etc/passwd',
            'https://youtube.com.evil.test/a',
            'https://localhost/a',
            'https://user@youtube.com/a',
            'https://example.com/video',
        ]:
            with self.assertRaises(ValueError):
                self.engine.validate_url(url)

    def test_metadata_preserves_platform_and_vertical_resolution(self):
        for host, platform in [('www.tiktok.com/@demo/video/123', 'TikTok'), ('www.instagram.com/reel/abc/', 'Instagram'), ('www.youtube.com/watch?v=abc', 'YouTube')]:
            url = 'https://' + host
            info = {'id': '123', 'title': 'Test', 'webpage_url': url, 'duration': 3, 'formats': [{'height': 1920, 'width': 1080, 'vcodec': 'h264', 'fps': 30}], 'thumbnail': 'https://example.com/thumb.jpg'}
            with patch('backend.downloader.yt_dlp.YoutubeDL') as mock:
                mock.return_value.__enter__.return_value.extract_info.return_value = info
                result = self.engine.analyze_url(url)
            self.assertEqual(result['url'], url)
            self.assertEqual(result['platform'], platform)
            self.assertEqual(result['video_qualities'][0]['res'], 1920)

    def test_settings_and_history_survive_restart_and_clear(self):
        self.engine.update_settings({'path': self.tmp.name, 'maxConcurrent': 2, 'speedLimit': 1})
        job = DownloadJob('x', {'url': 'https://youtu.be/x'})
        job.status = 'done'
        self.engine._record(job)
        restored = MajraEngine(self.tmp.name, start_worker=False)
        self.assertEqual(restored.max_concurrent, 2)
        self.assertEqual(restored.history[0]['id'], 'x')
        restored.clear_history()
        self.assertEqual(MajraEngine(self.tmp.name, start_worker=False).history, [])

    def test_default_repo_points_to_m7kor(self):
        self.assertEqual(self.engine.github_repo, 'm7kor/Majra')
        self.assertEqual(self.engine.settings()['githubRepo'], 'm7kor/Majra')

    def test_cancel_is_idempotent_and_completed_is_immutable(self):
        job = self.engine.add_job({'url': 'https://youtu.be/x'})
        self.engine.cancel_job(job.id)
        self.engine.cancel_job(job.id)
        self.assertEqual(len(self.engine.history), 1)
        self.assertNotIn(job.id, self.engine.job_queue)
        job.status = 'done'
        self.engine.cancel_job(job.id)
        self.assertEqual(job.status, 'done')

    def test_options_and_missing_file_failure(self):
        job = self.engine.add_job({'url': 'https://youtu.be/x', 'thumb': 'https://example.com/thumb', 'thumbOn': False, 'metaOn': False})
        self.assertFalse(job.thumb_on)
        self.assertFalse(job.meta_on)
        with patch('backend.downloader.yt_dlp.YoutubeDL') as mock:
            ydl = mock.return_value.__enter__.return_value
            ydl.extract_info.return_value = {'id': 'x'}
            ydl.prepare_filename.return_value = str(Path(self.tmp.name) / 'missing.mp4')
            self.engine._execute_job(job)
            options = mock.call_args.args[0]
        self.assertEqual(job.status, 'error')
        self.assertNotIn('writethumbnail', options)
        self.assertNotIn('FFmpegMetadata', [p['key'] for p in options['postprocessors']])

    def test_invalid_trim_rejected(self):
        for start, end in [(-1, 2), (3, 2), (0, float('nan'))]:
            with self.assertRaises(ValueError):
                self.engine.add_job({'url': 'https://youtu.be/x', 'trim': True, 'from': start, 'to': end})

    def test_queue_limit_and_disk_space_are_enforced(self):
        with patch('backend.downloader.MAX_QUEUE_SIZE', 1):
            self.engine.add_job({'url': 'https://youtu.be/x'})
            with self.assertRaises(ValueError):
                self.engine.add_job({'url': 'https://youtu.be/y'})
        with patch('backend.downloader.MIN_FREE_DISK_BYTES', 10 ** 30):
            with self.assertRaises(ValueError):
                self.engine.add_job({'url': 'https://youtu.be/z'})

    def test_twitter_redirect_rejects_metadata_target(self):
        def fake_http_error(location):
            headers = Message()
            headers['Location'] = location
            return urllib.error.HTTPError('https://t.co/abc', 302, 'Found', headers, None)

        class FakeOpener:
            def __init__(self, responses):
                self.responses = iter(responses)

            def open(self, req, timeout=10):
                item = next(self.responses)
                if isinstance(item, Exception):
                    raise item
                return item

        class FakeResponse:
            status = 200

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

        with patch.object(MajraEngine, '_validate_outbound_url', side_effect=lambda u: u), \
             patch('urllib.request.build_opener', return_value=FakeOpener([fake_http_error('http://169.254.169.254/latest/meta-data')])):
            with self.assertRaises(ValueError):
                MajraEngine._clean_twitter_url('https://t.co/abc')

        with patch.object(MajraEngine, '_validate_outbound_url', side_effect=lambda u: u), \
             patch('urllib.request.build_opener', return_value=FakeOpener([fake_http_error('https://x.com/user/status/123?s=20'), FakeResponse()])):
            self.assertEqual(MajraEngine._clean_twitter_url('https://t.co/abc'), 'https://x.com/user/status/123')

    def test_mp4_compat_transcodes_video_and_keeps_faststart(self):
        src = str(Path(self.tmp.name) / 'incompatible.mp4')
        subprocess.run([
            'ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'color=c=red:s=161x121:r=25:d=1',
            '-f', 'lavfi', '-i', 'sine=frequency=440:duration=1',
            '-c:v', 'mpeg4', '-c:a', 'aac', '-shortest', src,
        ], check=True)
        before = os.path.getmtime(src)
        self.engine._ensure_mp4_compatible(src)
        after = os.path.getmtime(src)
        self.assertNotEqual(before, after)
        probe = json.loads(subprocess.check_output(['ffprobe', '-v', 'error', '-show_streams', '-of', 'json', src]))
        videos = [s for s in probe['streams'] if s['codec_type'] == 'video']
        audios = [s for s in probe['streams'] if s['codec_type'] == 'audio']
        self.assertEqual(len(videos), 1)
        self.assertEqual(videos[0]['codec_name'], 'h264')
        self.assertEqual(videos[0]['pix_fmt'], 'yuv420p')
        self.assertEqual(int(videos[0]['width']) % 2, 0)
        self.assertEqual(int(videos[0]['height']) % 2, 0)
        self.assertEqual(audios[0]['codec_name'], 'aac')
        with open(src, 'rb') as stream:
            data = stream.read()
        self.assertLess(data.find(b'moov'), data.find(b'mdat'))

    def test_mp4_compat_leaves_compliant_file_untouched(self):
        src = str(Path(self.tmp.name) / 'compatible.mp4')
        subprocess.run([
            'ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'color=c=blue:s=160x120:r=25:d=1',
            '-f', 'lavfi', '-i', 'sine=frequency=440:duration=1',
            '-c:v', 'libx264', '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-shortest', src,
        ], check=True)
        before = os.path.getmtime(src)
        self.engine._ensure_mp4_compatible(src)
        self.assertEqual(before, os.path.getmtime(src))

    def test_real_ffmpeg_trim_and_failure(self):
        path = str(Path(self.tmp.name) / 'sample.mp4')
        subprocess.run(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'color=c=blue:s=160x120:r=25:d=3', '-f', 'lavfi', '-i', 'sine=frequency=440:duration=3', '-c:v', 'libx264', '-c:a', 'aac', '-shortest', path], check=True)
        self.engine._apply_trim(path, 0.5, 1.5)
        result = json.loads(subprocess.check_output(['ffprobe', '-v', 'error', '-show_format', '-of', 'json', path]))
        self.assertAlmostEqual(float(result['format']['duration']), 1, delta=0.15)
        with self.assertRaises(RuntimeError):
            self.engine._apply_trim(str(Path(self.tmp.name) / 'missing.mp4'), 0, 1)


class UpdateSecurityTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        from cryptography.hazmat.primitives import serialization
        from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
        cls.private_key = Ed25519PrivateKey.generate()
        cls.public_b64 = base64.b64encode(cls.private_key.public_key().public_bytes(
            serialization.Encoding.Raw, serialization.PublicFormat.Raw)).decode('ascii')

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.asset = Path(self.tmp.name) / 'Majra-v9.9.9-Windows-x64.exe'
        self.asset.write_bytes(b'MZ' + os.urandom(150_000))
        self.version = 'v9.9.9'
        self.manifest = upd_sec.build_manifest(self.version, self.asset.name, str(self.asset))
        self.signature = base64.b64encode(self.private_key.sign(self.manifest)).decode('ascii')

    def test_signed_manifest_verifies(self):
        m = upd_sec.verify_manifest_for_asset(
            self.manifest, self.signature, self.version, self.asset.name, self.public_b64)
        self.assertEqual(m['asset_name'], self.asset.name)
        self.assertEqual(m['size'], self.asset.stat().st_size)
        self.assertEqual(m['sha256'], upd_sec.sha256_file(str(self.asset)))

    def test_tampered_manifest_or_wrong_binding_rejected(self):
        tampered = self.manifest.replace(b'"size":150002', b'"size":150004')
        if tampered == self.manifest:
            tampered = self.manifest + b' '
        with self.assertRaises(upd_sec.UpdateVerificationError):
            upd_sec.verify_manifest_for_asset(tampered, self.signature, self.version, self.asset.name, self.public_b64)
        with self.assertRaises(upd_sec.UpdateVerificationError):
            upd_sec.verify_manifest_for_asset(self.manifest, self.signature, 'v9.9.8', self.asset.name, self.public_b64)
        with self.assertRaises(upd_sec.UpdateVerificationError):
            upd_sec.verify_manifest_for_asset(self.manifest, self.signature, self.version, 'other.exe', self.public_b64)
        with self.assertRaises(upd_sec.UpdateVerificationError):
            upd_sec.verify_manifest_for_asset(self.manifest, 'not-base64!!', self.version, self.asset.name, self.public_b64)

    def test_wrong_public_key_rejected(self):
        from cryptography.hazmat.primitives import serialization
        from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
        other_pub = base64.b64encode(Ed25519PrivateKey.generate().public_key().public_bytes(
            serialization.Encoding.Raw, serialization.PublicFormat.Raw)).decode('ascii')
        with self.assertRaises(upd_sec.UpdateVerificationError):
            upd_sec.verify_manifest_for_asset(self.manifest, self.signature, self.version, self.asset.name, other_pub)

    def test_downloaded_file_digest_and_size_checked(self):
        expected = upd_sec.sha256_file(str(self.asset))
        upd_sec.verify_downloaded_executable(str(self.asset), expected, self.asset.stat().st_size)
        with self.assertRaises(upd_sec.UpdateVerificationError):
            upd_sec.verify_downloaded_executable(str(self.asset), '0' * 64, self.asset.stat().st_size)
        with self.assertRaises(upd_sec.UpdateVerificationError):
            upd_sec.verify_downloaded_executable(str(self.asset), expected, self.asset.stat().st_size + 1)
        not_exe = Path(self.tmp.name) / 'notexe.exe'
        not_exe.write_bytes(b'XX' + os.urandom(150_000))
        with self.assertRaises(upd_sec.UpdateVerificationError):
            upd_sec.verify_downloaded_executable(str(not_exe), upd_sec.sha256_file(str(not_exe)), not_exe.stat().st_size)

    def test_outbound_url_policy_blocks_local_targets(self):
        for ip in ['127.0.0.1', '10.0.0.5', '172.16.1.1', '192.168.1.1', '169.254.169.254',
                   '100.64.0.1', '0.0.0.0', '224.0.0.1', '::1', 'fc00::1', 'fe80::1', '::ffff:127.0.0.1']:
            self.assertFalse(upd_sec.is_public_ip(ip), ip)
        for ip in ['8.8.8.8', '1.1.1.1', '151.101.1.140', '2606:4700:4700::1111']:
            self.assertTrue(upd_sec.is_public_ip(ip), ip)
        with self.assertRaises(ValueError):
            upd_sec.validate_outbound_url('http://127.0.0.1/admin')
        with self.assertRaises(ValueError):
            upd_sec.validate_outbound_url('http://localhost/admin')
        with self.assertRaises(ValueError):
            upd_sec.validate_outbound_url('file:///etc/passwd')
        with patch('backend.update_security.resolve_host_addresses', return_value=['10.0.0.7']):
            with self.assertRaises(ValueError):
                upd_sec.validate_outbound_url('https://rebind.example/x')
        with patch('backend.update_security.resolve_host_addresses', return_value=['93.184.216.34']):
            self.assertEqual(upd_sec.validate_outbound_url('https://example.com/x'), 'https://example.com/x')

    def test_github_asset_url_must_match_repo(self):
        ok = 'https://github.com/m7kor/Majra/releases/download/v1.0.0/Majra.exe'
        self.assertEqual(upd_sec.validate_github_asset_url(ok, 'm7kor/Majra'), ok)
        for bad in [
            'https://github.com/evil/Majra/releases/download/v1.0.0/Majra.exe',
            'https://evil.example/m7kor/Majra/releases/download/v1.0.0/Majra.exe',
            'http://github.com/m7kor/Majra/releases/download/v1.0.0/Majra.exe',
        ]:
            with self.assertRaises(ValueError):
                upd_sec.validate_github_asset_url(bad, 'm7kor/Majra')


class ApiTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        os.environ['MAJRA_DATA_DIR'] = cls.tmp.name
        import server
        cls.server = server
        cls.client = server.app.test_client()

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def _post(self, path, **kwargs):
        headers = dict(kwargs.pop('headers', None) or {})
        headers.setdefault('X-Majra-Token', self.server.SESSION_TOKEN)
        return self.client.post(path, headers=headers, **kwargs)

    def _delete(self, path, **kwargs):
        headers = dict(kwargs.pop('headers', None) or {})
        headers.setdefault('X-Majra-Token', self.server.SESSION_TOKEN)
        return self.client.delete(path, headers=headers, **kwargs)

    def test_mutations_require_session_token(self):
        self.assertEqual(self.client.post('/api/settings', json={'maxConcurrent': 2}).status_code, 403)
        self.assertEqual(self.client.post('/api/heartbeat').status_code, 403)
        self.assertEqual(self.client.delete('/api/history').status_code, 403)
        self.assertEqual(self.client.post('/api/settings', json={'maxConcurrent': 2}, headers={'X-Majra-Token': 'wrong'}).status_code, 403)
        self.assertEqual(self._post('/api/heartbeat').status_code, 200)
        self.assertEqual(self.client.get('/api/settings').status_code, 200)

    def test_settings_validation_and_save(self):
        self.assertEqual(self._post('/api/settings', json={'maxConcurrent': 'bad'}).status_code, 400)
        self.assertEqual(self._post('/api/settings', json={'path': self.tmp.name, 'maxConcurrent': 2}).status_code, 200)
        self.assertEqual(self.client.get('/api/settings').json['maxConcurrent'], 2)

    def test_input_validation(self):
        for endpoint in ['/api/analyze', '/api/download', '/api/settings']:
            self.assertEqual(self._post(endpoint, json=['wrong']).status_code, 400)
        self.assertEqual(self._post('/api/analyze', json={'url': 'https://example.com'}).status_code, 400)
        self.assertEqual(self._post('/api/jobs/missing/cancel').status_code, 404)

    def test_history_clear_and_stats(self):
        job = DownloadJob('stats', {'url': 'https://youtu.be/x'})
        job.status, job.downloaded_bytes = 'done', 1234
        self.server.engine._record(job)
        self.assertEqual(self.client.get('/api/progress').json['stats']['session_bytes'], 1234)
        self.assertEqual(self._delete('/api/history').status_code, 200)
        self.assertEqual(self.client.get('/api/progress').json['history'], [])

    def test_cross_origin_and_source_update_rejected(self):
        self.assertEqual(self._post('/api/settings', json={}, headers={'Origin': 'https://evil.test'}).status_code, 403)
        self.assertEqual(self._post('/api/update/install', json={'download_url': 'https://evil.test/x.exe'}).status_code, 400)

    def test_settings_persist_auto_update_and_repo(self):
        self.assertEqual(self._post('/api/settings', json={'githubRepo': 'bad repo'}).status_code, 400)
        self.assertEqual(self._post('/api/settings', json={'autoUpdate': 'yes'}).status_code, 400)
        res = self._post('/api/settings', json={'githubRepo': 'B7BE1/Majra', 'autoUpdate': False})
        self.assertEqual(res.status_code, 200)
        self.assertFalse(self.client.get('/api/settings').json['autoUpdate'])
        self._post('/api/settings', json={'autoUpdate': True})

    def test_index_injects_api_token(self):
        res = self.client.get('/')
        self.assertEqual(res.status_code, 200)
        self.assertIn(self.server.SESSION_TOKEN.encode('utf-8'), res.data)

    def test_extension_pairing_and_cors(self):
        ext_headers = {
            'Origin': 'chrome-extension://abcdefghijklmnop',
            'X-Majra-Pairing': self.server.EXTENSION_PAIRING_KEY,
        }
        self.assertEqual(self.client.post('/api/extension/ping', json={}, headers=ext_headers).status_code, 200)
        self.assertEqual(self.client.post('/api/extension/ping', json={}, headers={'X-Majra-Pairing': 'wrong'}).status_code, 403)
        # pairing key must not grant access to arbitrary state-changing endpoints
        self.assertEqual(self.client.post('/api/settings', json={'maxConcurrent': 2}, headers=ext_headers).status_code, 403)
        # preflight is unauthenticated and reflects the extension origin
        opt = self.client.options('/api/analyze', headers={'Origin': 'chrome-extension://abcdefghijklmnop'})
        self.assertEqual(opt.status_code, 204)
        self.assertEqual(opt.headers.get('Access-Control-Allow-Origin'), 'chrome-extension://abcdefghijklmnop')
        # pairing key listing requires the session token
        self.assertEqual(self.client.get('/api/extension/status').status_code, 403)
        res = self.client.get('/api/extension/status', headers={'X-Majra-Token': self.server.SESSION_TOKEN})
        self.assertEqual(res.status_code, 200)
        self.assertEqual(res.json['pairing_key'], self.server.EXTENSION_PAIRING_KEY)
        # regenerate
        old_key = self.server.EXTENSION_PAIRING_KEY
        try:
            r = self._post('/api/extension/regenerate', json={})
            self.assertEqual(r.status_code, 200)
            self.assertNotEqual(r.json['pairing_key'], old_key)
        finally:
            self.server.EXTENSION_PAIRING_KEY = old_key

    def test_cookies_import_validation_and_clear(self):
        self.assertEqual(self._post('/api/cookies/import', data='not a cookies file', headers={'Content-Type': 'text/plain'}).status_code, 400)
        valid = "# Netscape HTTP Cookie File\n.youtube.com\tTRUE\t/\tTRUE\t2000000000\tSID\tabc\n"
        r = self._post('/api/cookies/import', data=valid, headers={'Content-Type': 'text/plain'})
        self.assertEqual(r.status_code, 200)
        self.assertTrue(r.json['has_cookies'])
        self.assertTrue(self.client.get('/api/cookies/status').json['has_cookies'])
        self.assertEqual(self._post('/api/cookies/clear', json={}).status_code, 200)
        self.assertFalse(self.client.get('/api/cookies/status').json['has_cookies'])

    def test_compatible_mp4_setting_validation(self):
        self.assertEqual(self._post('/api/settings', json={'compatibleMp4': 'yes'}).status_code, 400)
        self.assertEqual(self._post('/api/settings', json={'compatibleMp4': False}).status_code, 200)
        self.assertFalse(self.client.get('/api/settings').json['compatibleMp4'])
        self._post('/api/settings', json={'compatibleMp4': True})

    def test_cookies_browser_setting_validation(self):
        self.assertEqual(self._post('/api/settings', json={'cookiesBrowser': 'not-a-browser'}).status_code, 400)
        self.assertEqual(self._post('/api/settings', json={'cookiesBrowser': 'firefox'}).status_code, 200)
        self.assertEqual(self.client.get('/api/settings').json['cookiesBrowser'], 'firefox')
        self._post('/api/settings', json={'cookiesBrowser': ''})

    def test_engine_status_and_preflight_endpoints(self):
        status = self.client.get('/api/engine/status')
        self.assertEqual(status.status_code, 200)
        data = status.json
        self.assertTrue(data['ok'])
        self.assertIn('installed', data)
        self.assertIn('state', data)
        pre = self.client.get('/api/preflight')
        self.assertEqual(pre.status_code, 200)
        ids = {c['id'] for c in pre.json['checks']}
        self.assertTrue({'ffmpeg', 'ffprobe', 'ytdlp', 'output', 'disk'}.issubset(ids))


class EngineUpdaterTests(unittest.TestCase):
    def setUp(self):
        import io
        import zipfile
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.env = patch.dict(os.environ, {'MAJRA_ENGINE_DIR': self.tmp.name})
        self.env.start()
        self.addCleanup(self.env.stop)

        def make_wheel(version):
            buf = io.BytesIO()
            with zipfile.ZipFile(buf, 'w') as zf:
                zf.writestr('yt_dlp/version.py', f'__version__ = "{version}"\n')
                zf.writestr('yt_dlp/__init__.py', '')
                zf.writestr(f'yt_dlp-{version}.dist-info/METADATA', 'Name: yt-dlp\n')
            return buf.getvalue()

        self.ytdlp_wheel = make_wheel('2099.01.02')
        self.ejs_wheel = make_wheel('0.9.9')
        # ejs wheel needs files under yt_dlp_ejs when extracted
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, 'w') as zf:
            zf.writestr('yt_dlp_ejs/__init__.py', '')
        self.ejs_wheel = buf.getvalue()
        self.assets = {
            'https://pypi.org/pypi/yt-dlp/json': {
                'info': {'version': '2099.01.02'},
                'urls': [{
                    'filename': 'yt_dlp-2099.01.02-py3-none-any.whl',
                    'packagetype': 'bdist_wheel',
                    'digests': {'sha256': __import__('hashlib').sha256(self.ytdlp_wheel).hexdigest()},
                    'url': 'https://files.pythonhosted.org/packages/yt_dlp-2099.01.02-py3-none-any.whl',
                    'size': len(self.ytdlp_wheel),
                }],
            },
            'https://pypi.org/pypi/yt-dlp-ejs/json': {
                'info': {'version': '0.9.9'},
                'urls': [{
                    'filename': 'yt_dlp_ejs-0.9.9-py3-none-any.whl',
                    'packagetype': 'bdist_wheel',
                    'digests': {'sha256': __import__('hashlib').sha256(self.ejs_wheel).hexdigest()},
                    'url': 'https://files.pythonhosted.org/packages/yt_dlp_ejs-0.9.9-py3-none-any.whl',
                    'size': len(self.ejs_wheel),
                }],
            },
        }

    def test_version_comparison(self):
        from backend import engine_updater as eu
        self.assertTrue(eu.is_newer('2026.10.22', '2026.10.21'))
        self.assertTrue(eu.is_newer('2026.10.21.232000', '2026.10.21'))
        self.assertFalse(eu.is_newer('2026.10.21', '2026.10.21'))
        self.assertFalse(eu.is_newer('2026.9.30', '2026.10.1'))

    def test_unsafe_zip_entries_rejected(self):
        import io
        import zipfile
        from backend import engine_updater as eu
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, 'w') as zf:
            zf.writestr('../evil.py', 'x')
        with self.assertRaises(RuntimeError):
            eu._extract_wheel(buf.getvalue(), self.tmp.name)
        buf2 = io.BytesIO()
        with zipfile.ZipFile(buf2, 'w') as zf:
            zf.writestr('/abs/evil.py', 'x')
        with self.assertRaises(RuntimeError):
            eu._extract_wheel(buf2.getvalue(), self.tmp.name)

    def test_perform_update_verifies_and_activates(self):
        from backend import engine_updater as eu
        def fake_fetch(url, timeout=15):
            return self.assets[url]

        def fake_download(wheel, timeout=30):
            return self.ytdlp_wheel if 'yt_dlp-2099' in wheel['filename'] else self.ejs_wheel

        with patch.object(eu, '_fetch_json', side_effect=fake_fetch), \
             patch.object(eu, '_download_wheel', side_effect=fake_download):
            result = eu.perform_update(installed='2026.10.21')
        self.assertTrue(result['ok'])
        self.assertEqual(result['status'], 'updated')
        self.assertTrue(result['restart_required'])
        active = eu.active_packages_dir()
        self.assertIsNotNone(active)
        self.assertTrue(os.path.isfile(os.path.join(active, 'yt_dlp', 'version.py')))
        self.assertTrue(os.path.isfile(os.path.join(active, 'yt_dlp_ejs', '__init__.py')))
        self.assertTrue(active.startswith(os.path.realpath(self.tmp.name)))

    def test_incompatible_python_engine_not_activated(self):
        from backend import engine_updater as eu
        pkg = os.path.join(self.tmp.name, 'packages', 'yt-dlp-future')
        os.makedirs(os.path.join(pkg, 'yt_dlp'), exist_ok=True)
        with open(os.path.join(pkg, 'yt_dlp', 'version.py'), 'w', encoding='utf-8') as f:
            f.write('__version__ = "9999.01.01"\n')
        with open(os.path.join(pkg, 'requires_python.txt'), 'w', encoding='utf-8') as f:
            f.write('>=99.0')
        with open(os.path.join(self.tmp.name, 'active.json'), 'w', encoding='utf-8') as f:
            json.dump({'dir': 'packages/yt-dlp-future', 'yt_dlp': '9999.01.01'}, f)
        before = list(sys.path)
        try:
            self.assertIsNone(eu.activate())
            self.assertNotIn(os.path.realpath(pkg), sys.path)
        finally:
            sys.path[:] = before

    def test_wheel_digest_mismatch_rejected(self):
        from backend import engine_updater as eu
        payload = self.ytdlp_wheel

        class FakeResponse:
            status = 200

            def __init__(self, data):
                self._data = data
                self._pos = 0

            def read(self, n=-1):
                if n < 0:
                    out = self._data[self._pos:]
                    self._pos = len(self._data)
                    return out
                out = self._data[self._pos:self._pos + n]
                self._pos += len(out)
                return out

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

        wheel = {
            'url': 'https://files.pythonhosted.org/packages/x/yt_dlp-2099.01.02-py3-none-any.whl',
            'sha256': '0' * 64,
            'size': len(payload),
        }
        with patch.object(eu.urllib.request, 'urlopen', return_value=FakeResponse(payload)):
            with self.assertRaises(RuntimeError):
                eu._download_wheel(wheel)
        good = dict(wheel, sha256=__import__('hashlib').sha256(payload).hexdigest())
        with patch.object(eu.urllib.request, 'urlopen', return_value=FakeResponse(payload)):
            self.assertEqual(eu._download_wheel(good), payload)


class UpdateInfoTests(unittest.TestCase):
    """fetch_update_info must only offer an executable with a valid signed manifest."""

    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        os.environ['MAJRA_DATA_DIR'] = cls.tmp.name
        import server
        cls.server = server
        from cryptography.hazmat.primitives import serialization
        from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
        cls.private_key = Ed25519PrivateKey.generate()
        cls.public_b64 = base64.b64encode(cls.private_key.public_key().public_bytes(
            serialization.Encoding.Raw, serialization.PublicFormat.Raw)).decode('ascii')
        cls.repo = 'm7kor/Majra'
        cls.tag = 'v9.9.9'
        cls.exe_name = 'Majra-v9.9.9-Windows-x64.exe'
        cls.base = f'https://github.com/{cls.repo}/releases/download/{cls.tag}/'
        cls.file_bytes = b'MZ' + os.urandom(150_000)
        cls.manifest = json.dumps({
            'version': cls.tag,
            'asset_name': cls.exe_name,
            'sha256': __import__('hashlib').sha256(cls.file_bytes).hexdigest(),
            'size': len(cls.file_bytes),
        }, separators=(',', ':')).encode('utf-8')
        cls.signature = base64.b64encode(cls.private_key.sign(cls.manifest)).decode('ascii')

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def _release(self, with_manifest=True, with_signature=True, tamper_signature=False, manifest_asset_name=None):
        assets = [{
            'name': self.exe_name,
            'browser_download_url': self.base + self.exe_name,
            'size': len(self.file_bytes),
        }]
        manifest_name = manifest_asset_name or (self.exe_name + '.manifest.json')
        sig = self.signature
        if tamper_signature:
            sig = base64.b64encode(b'\x00' * 64).decode('ascii')
        if with_manifest:
            assets.append({
                'name': manifest_name,
                'browser_download_url': self.base + manifest_name,
                'size': len(self.manifest),
            })
        if with_signature:
            assets.append({
                'name': self.exe_name + '.manifest.json.sig',
                'browser_download_url': self.base + self.exe_name + '.manifest.json.sig',
                'size': len(sig),
            })
        return {
            'tag_name': self.tag,
            'name': 'Test release',
            'body': 'notes',
            'html_url': f'https://github.com/{self.repo}/releases/tag/{self.tag}',
            'assets': assets,
        }

    class _FakeResp:
        def __init__(self, data):
            self._data = data

        def read(self, n=-1):
            return self._data if n < 0 else self._data[:n]

        def close(self):
            pass

    def _run_fetch(self, release, sig_override=None):
        s = self.server
        blob = json.dumps(release).encode('utf-8')

        class FakeApiResp:
            status = 200

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def read(self):
                return blob

        def fake_asset(url, repo, max_bytes):
            if url.endswith('.sig'):
                data = sig_override if sig_override is not None else self.signature.encode('ascii')
                return self._FakeResp(data), url
            if url.endswith('.manifest.json'):
                return self._FakeResp(self.manifest), url
            raise AssertionError('unexpected asset request: ' + url)

        saved_updates = dict(s.verified_updates)
        s.verified_updates.clear()
        try:
            with patch.object(s.urllib.request, 'urlopen', return_value=FakeApiResp()), \
                 patch.object(s, '_open_github_asset', side_effect=fake_asset), \
                 patch.object(upd_sec, 'UPDATE_PUBLIC_KEY_B64', self.public_b64):
                info = s.fetch_update_info(self.repo)
            return info, dict(s.verified_updates)
        finally:
            s.verified_updates.clear()
            s.verified_updates.update(saved_updates)

    def test_valid_signed_release_is_registered(self):
        info, registered = self._run_fetch(self._release())
        self.assertTrue(info['has_update'])
        self.assertTrue(info['update_verified'])
        url = self.base + self.exe_name
        self.assertEqual(info['download_url'], url)
        self.assertEqual(info['asset_sha256'], __import__('hashlib').sha256(self.file_bytes).hexdigest())
        self.assertEqual(registered[url]['version'], self.tag)
        self.assertEqual(registered[url]['sha256'], info['asset_sha256'])

    def test_missing_manifest_is_not_installable(self):
        info, registered = self._run_fetch(self._release(with_manifest=False))
        self.assertTrue(info['has_update'])
        self.assertFalse(info['update_verified'])
        self.assertIsNone(info['download_url'])
        self.assertEqual(registered, {})

    def test_bad_signature_is_not_installable(self):
        bad_sig = base64.b64encode(b'\x00' * 64)
        info, registered = self._run_fetch(self._release(), sig_override=bad_sig)
        self.assertFalse(info['update_verified'])
        self.assertIsNone(info['download_url'])
        self.assertEqual(registered, {})

    def test_manifest_for_other_asset_is_rejected(self):
        info, registered = self._run_fetch(self._release(manifest_asset_name=self.exe_name + '.manifest.json'))
        self.assertTrue(info['update_verified'])
        # Manifest that claims a different asset name must be rejected
        release = self._release()
        other_manifest = json.dumps({
            'version': self.tag,
            'asset_name': 'Other.exe',
            'sha256': 'a' * 64,
            'size': 150_000,
        }, separators=(',', ':')).encode('utf-8')
        sig = base64.b64encode(self.private_key.sign(other_manifest)).decode('ascii')

        def fake_asset(url, repo, max_bytes):
            if url.endswith('.sig'):
                return self._FakeResp(sig.encode('ascii')), url
            return self._FakeResp(other_manifest), url

        s = self.server
        blob = json.dumps(release).encode('utf-8')

        class FakeApiResp:
            status = 200

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def read(self):
                return blob

        with patch.object(s.urllib.request, 'urlopen', return_value=FakeApiResp()), \
             patch.object(s, '_open_github_asset', side_effect=fake_asset), \
             patch.object(upd_sec, 'UPDATE_PUBLIC_KEY_B64', self.public_b64):
            info2 = s.fetch_update_info(self.repo)
        self.assertFalse(info2['update_verified'])
        self.assertIsNone(info2['download_url'])


class AutoUpdateTests(unittest.TestCase):
    """Background checks only publish an in-app notification; installation happens on click."""

    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        os.environ['MAJRA_DATA_DIR'] = cls.tmp.name
        import server
        cls.server = server
        cls.client = server.app.test_client()

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def setUp(self):
        s = self.server
        self._saved = (
            s.update_progress.copy(),
            dict(s.auto_update_failures),
            dict(s.verified_updates),
            s._pending_update_public(),
        )
        s.update_progress.update({'status': 'idle', 'percent': 0, 'error': '', 'new_version': ''})
        s.auto_update_failures.clear()
        s._set_pending_update(None)
        self.engine = s.engine
        self.engine.update_settings({'path': self.tmp.name, 'maxConcurrent': 2, 'speedLimit': 0, 'autoUpdate': True})

    def tearDown(self):
        s = self.server
        s.update_progress.clear()
        s.update_progress.update(self._saved[0])
        s.auto_update_failures.clear()
        s.auto_update_failures.update(self._saved[1])
        s.verified_updates.clear()
        s.verified_updates.update(self._saved[2])
        s._set_pending_update(self._saved[3])
        self.engine.update_settings({'path': self.tmp.name, 'maxConcurrent': 3, 'speedLimit': 0, 'autoUpdate': True})

    def _register(self, info, valid=True):
        s = self.server
        if valid:
            s.verified_updates[info['download_url']] = {
                'version': info['latest_version'],
                'asset_name': 'Majra.exe',
                'sha256': 'a' * 64,
                'size': 150_000,
                'repo': 'm7kor/Majra',
            }

    def _tick_with(self, info, frozen=True, register=True, valid=True):
        s = self.server
        self._register(info, valid=valid) if register else None
        started = threading.Event()

        def fake_run(url, ver):
            started.set()

        with patch.object(s.sys, 'frozen', frozen, create=True), \
             patch.object(s, 'fetch_update_info', return_value=info), \
             patch.object(s, '_run_download_update', side_effect=fake_run):
            s.auto_update_tick()
        return started.is_set()

    def test_detects_verified_release_and_shows_in_app_notification_without_silent_install(self):
        info = {
            'ok': True, 'has_update': True, 'update_verified': True, 'download_url': 'https://example.test/Majra.exe',
            'latest_version': 'v9.9.9', 'current_version': 'v3.9.2', 'title': 'Majra 9', 'asset_size': 150000,
            'install_supported': True,
        }
        started = self._tick_with(info)
        self.assertFalse(started)  # never downloads silently
        pending = self.server._pending_update_public()
        self.assertIsNotNone(pending)
        self.assertEqual(pending['latest_version'], 'v9.9.9')
        progress = self.client.get('/api/progress').json
        self.assertEqual(progress['update']['latest_version'], 'v9.9.9')
        self.assertEqual(self.client.get('/api/update/available').json['update']['latest_version'], 'v9.9.9')

    def test_unverified_release_is_not_announced(self):
        info = {'ok': True, 'has_update': True, 'update_verified': False, 'download_url': None, 'latest_version': 'v9.9.9'}
        self.assertFalse(self._tick_with(info, register=False))
        self.assertIsNone(self.server._pending_update_public())
        info2 = {'ok': True, 'has_update': True, 'update_verified': True, 'download_url': 'https://example.test/Majra2.exe', 'latest_version': 'v9.9.8'}
        self.assertFalse(self._tick_with(info2, valid=False))
        self.assertIsNone(self.server._pending_update_public())

    def test_notification_skipped_when_disabled_or_running_from_source(self):
        info = {'ok': True, 'has_update': True, 'update_verified': True, 'download_url': 'https://example.test/Majra.exe', 'latest_version': 'v9.9.9'}
        self.engine.update_settings({'path': self.tmp.name, 'maxConcurrent': 2, 'speedLimit': 0, 'autoUpdate': False})
        self._tick_with(info)
        self.assertIsNone(self.server._pending_update_public())
        self.engine.update_settings({'path': self.tmp.name, 'maxConcurrent': 2, 'speedLimit': 0, 'autoUpdate': True})
        self._tick_with(info, frozen=False)
        self.assertIsNone(self.server._pending_update_public())

    def test_install_endpoint_starts_download_when_user_clicks_update(self):
        s = self.server
        info = {'ok': True, 'has_update': True, 'update_verified': True, 'download_url': 'https://example.test/Majra.exe', 'latest_version': 'v9.9.9'}
        self._register(info)
        s._set_pending_update(dict(info, install_supported=True))
        started = threading.Event()

        def fake_run(url, ver):
            started.set()

        token = {'X-Majra-Token': s.SESSION_TOKEN}
        with patch.object(s.sys, 'frozen', True, create=True), \
             patch.object(s, '_run_download_update', side_effect=fake_run):
            res = self.client.post('/api/update/install', json={
                'download_url': info['download_url'], 'version': info['latest_version']
            }, headers=token)
            self.assertEqual(res.status_code, 200)
            self.assertTrue(res.json['ok'])
            self.assertTrue(started.wait(2))
        # missing session token is rejected
        with patch.object(s.sys, 'frozen', True, create=True):
            self.assertEqual(self.client.post('/api/update/install', json={
                'download_url': info['download_url'], 'version': info['latest_version']
            }).status_code, 403)

    def test_download_update_rejects_unregistered_url(self):
        s = self.server
        s.update_progress['status'] = 'idle'
        s._run_download_update('https://evil.test/Majra.exe', 'v9.9.9')
        self.assertEqual(s.update_progress['status'], 'error')


if __name__ == '__main__':
    unittest.main()
