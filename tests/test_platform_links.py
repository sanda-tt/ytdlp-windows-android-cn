"""Routing and embedded-data regression checks against the bundled yt-dlp."""
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock, patch

ROOT = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(ROOT / 'android/app/src/main/assets/ytdlp/yt-dlp'), str(ROOT / 'plugins/webstream')]

from yt_dlp import YoutubeDL
from yt_dlp.utils import ExtractorError
from yt_dlp_plugins.extractor.platform_links import PlatformLinkIE
from yt_dlp_plugins.extractor.kuaishou_share import KuaishouShareIE
from yt_dlp_plugins.extractor.share_text import ShareTextIE


class PlatformLinksTests(unittest.TestCase):
    def test_mobile_links_keep_video_selection_and_signed_query(self):
        for source, expected in (
            ('https://m.bilibili.com/video/BV1xx411c7mD?p=2', 'https://www.bilibili.com/video/BV1xx411c7mD?p=2'),
            ('https://m.xiaohongshu.com/discovery/item/abcd?xsec_token=a%2Bb%3D&xsec_source=pc_share',
             'https://www.xiaohongshu.com/explore/abcd?xsec_token=a%2Bb%3D&xsec_source=pc_share'),
            ('https://www.xiaohongshu.com/user/profile/123/abcd?xsec_token=secret',
             'https://www.xiaohongshu.com/explore/abcd?xsec_token=secret'),
            ('https://m.v.qq.com/play/play.html?vid=z123&cid=series', 'https://v.qq.com/x/page/z123.html'),
            ('https://v.qq.com/txp/iframe/player.html?vid=z123', 'https://v.qq.com/x/page/z123.html'),
        ):
            with self.subTest(source=source):
                self.assertTrue(PlatformLinkIE.suitable(source))
                self.assertEqual(PlatformLinkIE.canonical_url(source), expected)
                self.assertFalse(PlatformLinkIE.suitable(expected))

    def test_short_links_delegate_to_native_extractor_without_looping(self):
        ie = PlatformLinkIE(YoutubeDL({'quiet': True}))
        for source, resolved in (
            ('https://b23.tv/abc', 'https://www.bilibili.com/video/BV1xx411c7mD'),
            ('https://xhslink.com/a/abc', 'https://www.xiaohongshu.com/explore/abcd?xsec_token=a%2Bb'),
            ('https://t.cn/abc', 'https://weibo.com/123/abc'),
            ('https://v.ixigua.com/abc/', 'https://www.ixigua.com/1234567890/'),
        ):
            response = Mock(url=resolved)
            with patch.object(ie, '_request_webpage', return_value=response):
                self.assertEqual(ie._real_extract(source)['url'], resolved)
                response.close.assert_called_once()
        with patch.object(ie, '_request_webpage', return_value=Mock(url='https://b23.tv/abc')):
            with self.assertRaises(ExtractorError):
                ie._real_extract('https://b23.tv/abc')

    def test_does_not_override_native_or_unrelated_urls(self):
        for url in ('https://www.youtube.com/watch?v=123', 'https://www.bilibili.com/video/BV123',
                    'https://www.xiaohongshu.com/explore/abcd', 'https://v.qq.com/x/page/z123.html',
                    'https://m.bilibili.com.evil.example/video/BV123'):
            self.assertFalse(PlatformLinkIE.suitable(url))

    def test_windows_share_caption(self):
        ie = ShareTextIE(YoutubeDL({'quiet': True}))
        text = '分享一个视频 https://xhslink.com/a/abc。复制打开小红书'
        self.assertTrue(ie.suitable(text))
        self.assertEqual(ie._real_extract(text)['url'], 'https://xhslink.com/a/abc')
        self.assertFalse(ie.suitable('https://example.com/?url=https://b23.tv/abc'))

    def test_kuaishou_selects_requested_photo_and_real_formats(self):
        ie = KuaishouShareIE(YoutubeDL({'quiet': True}))
        photo = {'id': 'abc123', 'caption': '测试视频', 'duration': 12000,
                 'photoUrl': 'https://media.example/low.mp4', 'width': 720, 'height': 1280,
                 'manifest': {'adaptationSet': [{'representation': [{
                     'url': 'https://media.example/high.mp4', 'width': 1080, 'height': 1920,
                     'avgBitrate': 2000000, 'qualityType': 'HD'}]}]}}
        state = {'recommend': {'id': 'other', 'photoUrl': 'https://wrong.example/video.mp4'},
                 'detail': {'photo': photo}}
        page = '<script>window.__APOLLO_STATE__ = ' + json.dumps(state) + ';</script>'
        response = Mock(url='https://www.kuaishou.com/short-video/abc123')
        with patch.object(ie, '_download_webpage_handle', return_value=(page, response)):
            info = ie._real_extract('https://v.kuaishou.com/short')
        self.assertEqual(info['id'], 'abc123')
        self.assertEqual(info['duration'], 12)
        self.assertEqual([f['height'] for f in info['formats']], [1280, 1920])
        self.assertIsNone(ie.find_photo(state, 'missing'))


if __name__ == '__main__':
    unittest.main()
