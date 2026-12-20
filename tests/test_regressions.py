import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from backend.downloader import MajraEngine, DownloadJob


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
            'https://www.reddit.com/r/videos/comments/abc/test/',
            'https://vimeo.com/123456',
            'https://www.twitch.tv/videos/123456',
            'https://soundcloud.com/artist/track',
        ]:
            self.assertEqual(self.engine.validate_url(url), url)
        for url in [
            'file:///etc/passwd',
            'https://localhost/a',
            'https://127.0.0.1/video',
            'https://192.168.1.1/video',
            'https://169.254.169.254/latest/meta-data/',
            'https://user@youtube.com/a',
            'https://intranet/video',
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

    def test_real_ffmpeg_trim_and_failure(self):
        path = str(Path(self.tmp.name) / 'sample.mp4')
        subprocess.run(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'color=c=blue:s=160x120:r=25:d=3', '-f', 'lavfi', '-i', 'sine=frequency=440:duration=3', '-c:v', 'libx264', '-c:a', 'aac', '-shortest', path], check=True)
        self.engine._apply_trim(path, 0.5, 1.5)
        result = json.loads(subprocess.check_output(['ffprobe', '-v', 'error', '-show_format', '-of', 'json', path]))
        self.assertAlmostEqual(float(result['format']['duration']), 1, delta=0.15)
        with self.assertRaises(RuntimeError):
            self.engine._apply_trim(str(Path(self.tmp.name) / 'missing.mp4'), 0, 1)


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

    def test_settings_validation_and_save(self):
        self.assertEqual(self.client.post('/api/settings', json={'maxConcurrent': 'bad'}).status_code, 400)
        self.assertEqual(self.client.post('/api/settings', json={'path': self.tmp.name, 'maxConcurrent': 2}).status_code, 200)
        self.assertEqual(self.client.get('/api/settings').json['maxConcurrent'], 2)

    def test_input_validation(self):
        for endpoint in ['/api/analyze', '/api/download', '/api/settings']:
            self.assertEqual(self.client.post(endpoint, json=['wrong']).status_code, 400)
        self.assertEqual(self.client.post('/api/analyze', json={'url': 'http://127.0.0.1/local'}).status_code, 400)
        self.assertEqual(self.client.post('/api/jobs/missing/cancel').status_code, 404)

    def test_history_clear_and_stats(self):
        job = DownloadJob('stats', {'url': 'https://youtu.be/x'})
        job.status, job.downloaded_bytes = 'done', 1234
        self.server.engine._record(job)
        self.assertEqual(self.client.get('/api/progress').json['stats']['session_bytes'], 1234)
        self.assertEqual(self.client.delete('/api/history').status_code, 200)
        self.assertEqual(self.client.get('/api/progress').json['history'], [])

    def test_cross_origin_and_source_update_rejected(self):
        self.assertEqual(self.client.post('/api/settings', json={}, headers={'Origin': 'https://evil.test'}).status_code, 403)
        self.assertEqual(self.client.post('/api/update/install', json={'download_url': 'https://evil.test/x.exe'}).status_code, 400)

    def test_settings_persist_auto_update_and_repo(self):
        self.assertEqual(self.client.post('/api/settings', json={'githubRepo': 'bad repo'}).status_code, 400)
        self.assertEqual(self.client.post('/api/settings', json={'autoUpdate': 'yes'}).status_code, 400)
        res = self.client.post('/api/settings', json={'githubRepo': 'B7BE1/Majra', 'autoUpdate': False})
        self.assertEqual(res.status_code, 200)
        self.assertFalse(self.client.get('/api/settings').json['autoUpdate'])
        self.client.post('/api/settings', json={'autoUpdate': True})


class AutoUpdateTests(unittest.TestCase):
    """The background loop must only install verified releases when it is safe to do so."""

    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        os.environ['MAJRA_DATA_DIR'] = cls.tmp.name
        import server
        cls.server = server

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def setUp(self):
        s = self.server
        self._saved = (s.update_progress.copy(), dict(s.auto_update_failures))
        s.update_progress.update({'status': 'idle', 'percent': 0, 'error': '', 'new_version': ''})
        s.auto_update_failures.clear()
        self.engine = s.engine
        self.engine.update_settings({'path': self.tmp.name, 'maxConcurrent': 2, 'speedLimit': 0, 'autoUpdate': True})

    def tearDown(self):
        s = self.server
        s.update_progress.clear()
        s.update_progress.update(self._saved[0])
        s.auto_update_failures.clear()
        s.auto_update_failures.update(self._saved[1])
        self.engine.update_settings({'path': self.tmp.name, 'maxConcurrent': 3, 'speedLimit': 0, 'autoUpdate': True})

    def _tick_with(self, info, frozen=True, active_job=False):
        import threading as th
        s = self.server
        started = th.Event()
        job = DownloadJob('busy', {'url': 'https://youtu.be/x'})
        job.status = 'downloading' if active_job else 'done'

        def fake_run(url, ver):
            started.set()

        with patch.object(s.sys, 'frozen', frozen, create=True), \
             patch.object(s, 'fetch_update_info', return_value=info), \
             patch.object(s, '_run_download_update', side_effect=fake_run):
            if active_job:
                s.engine.jobs['busy'] = job
            try:
                s.auto_update_tick()
                return started.wait(2)
            finally:
                s.engine.jobs.pop('busy', None)

    def test_auto_install_starts_for_new_release(self):
        info = {'has_update': True, 'download_url': 'https://example.test/Majra.exe', 'latest_version': 'v9.9.9'}
        self.assertTrue(self._tick_with(info))

    def test_auto_install_skipped_when_disabled_or_running_from_source(self):
        info = {'has_update': True, 'download_url': 'https://example.test/Majra.exe', 'latest_version': 'v9.9.9'}
        self.engine.update_settings({'path': self.tmp.name, 'maxConcurrent': 2, 'speedLimit': 0, 'autoUpdate': False})
        self.assertFalse(self._tick_with(info))
        self.engine.update_settings({'path': self.tmp.name, 'maxConcurrent': 2, 'speedLimit': 0, 'autoUpdate': True})
        self.assertFalse(self._tick_with(info, frozen=False))

    def test_auto_install_waits_for_active_downloads(self):
        info = {'has_update': True, 'download_url': 'https://example.test/Majra.exe', 'latest_version': 'v9.9.9'}
        self.assertFalse(self._tick_with(info, active_job=True))
        self.assertNotEqual(self.server.update_progress['status'], 'downloading')
        self.assertTrue(self._tick_with(info, active_job=False))

    def test_auto_install_gives_up_after_repeated_failures(self):
        info = {'has_update': True, 'download_url': 'https://example.test/Majra.exe', 'latest_version': 'v9.9.9'}
        self.server.update_progress['status'] = 'error'
        self.server.update_progress['new_version'] = 'v9.9.9'
        self.server.auto_update_failures['v9.9.9'] = self.server.AUTO_UPDATE_MAX_FAILURES
        self.assertFalse(self._tick_with(info))


if __name__ == '__main__':
    unittest.main()
