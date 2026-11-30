"""Prefer clean renditions; download marked-only sources with a visible notice."""
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(ROOT / 'android/app/src/main/assets/ytdlp/yt-dlp'), str(ROOT / 'plugins/webstream')]

from yt_dlp import YoutubeDL
from yt_dlp.extractor.tiktok import TikTokIE
from yt_dlp_plugins.extractor._playback import prefer_playback_formats
from yt_dlp_plugins.extractor.clean_playback import TikTokPlaybackIE


class CleanPlaybackTests(unittest.TestCase):
    def test_removes_higher_resolution_watermarked_fallback(self):
        info = {'id': 'video', 'formats': [
            {'format_id': 'play', 'height': 720},
            {'format_id': 'download', 'height': 1080, 'format_note': 'Download video, watermarked (API)'},
        ]}
        with patch.object(TikTokIE, '_real_extract', return_value=info):
            result = TikTokPlaybackIE(YoutubeDL({'quiet': True}))._real_extract('https://www.tiktok.com/@author/video/123')
        self.assertEqual([f['format_id'] for f in result['formats']], ['play'])
        self.assertEqual(len(info['formats']), 2)

    def test_only_watermarked_renditions_download_and_warn(self):
        info = {'formats': [{'format_note': 'watermarked'}, {'vcodec': 'none', 'ext': 'm4a'}]}
        ie = TikTokPlaybackIE(YoutubeDL({'quiet': True}))
        with patch.object(TikTokIE, '_real_extract', return_value=info), patch.object(ie, 'report_warning') as warn:
            result = ie._real_extract('https://www.tiktok.com/@author/video/123')
        self.assertEqual(result['formats'], info['formats'])
        self.assertIn('继续下载', result['watermark_notice'])
        self.assertIn('YTD_WATERMARK_NOTICE:', warn.call_args.args[0])

    def test_preserves_explicitly_clean_and_unknown_renditions(self):
        formats = [{'format_note': note} for note in ('unwatermarked', 'non-watermarked', 'no watermark', None)]
        self.assertEqual(prefer_playback_formats({'formats': formats})['formats'], formats)
        self.assertNotIn('watermark_notice', prefer_playback_formats({'formats': [{'vcodec': 'none'}]}))
        self.assertEqual(prefer_playback_formats({'_type': 'url', 'url': 'https://example.com'}),
                         {'_type': 'url', 'url': 'https://example.com'})


if __name__ == '__main__':
    unittest.main()
