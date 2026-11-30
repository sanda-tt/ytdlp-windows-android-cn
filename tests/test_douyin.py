"""Focused checks using the yt-dlp payload shipped with the Android app."""
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock, patch

ROOT = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(ROOT / 'android/app/src/main/assets/ytdlp/yt-dlp'),
                str(ROOT / 'plugins/webstream')]

from yt_dlp import YoutubeDL
from yt_dlp.extractor.tiktok import DouyinIE
from yt_dlp.utils import ExtractorError
from yt_dlp_plugins.extractor.douyin_share import DouyinShareIE

VIDEO_ID = '7704466212453371235'
URL = 'https://www.douyin.com/video/' + VIDEO_ID
ITEM = {
    'aweme_id': VIDEO_ID, 'desc': '分享测试', 'author': {'nickname': '作者', 'uid': '123'},
    'video': {
        'width': 720, 'height': 1280, 'duration': 12345,
        'play_addr': {'url_list': ['https://media.example/playwm/?video_id=test']},
        'bit_rate': [{'bit_rate': 2000000, 'play_addr': {
            'width': 1080, 'height': 1920, 'url_list': ['https://media.example/high.mp4'],
        }}],
    },
}


def page(items):
    return '<script>window._ROUTER_DATA = ' + json.dumps({
        'loaderData': {'video_(id)/page': {'videoInfoRes': {'item_list': items}}},
    }) + ';</script>'


class DouyinTests(unittest.TestCase):
    def setUp(self):
        self.ie = DouyinShareIE(YoutubeDL({'quiet': True}))

    def test_routes_short_share_modal_and_copied_text(self):
        for link in (
            URL, 'https://v.douyin.com/qyEDNnBNMCc/',
            'https://www.iesdouyin.com/share/video/' + VIDEO_ID + '/',
            'https://www.amemv.com/share/video/' + VIDEO_ID + '/',
            'https://www.douyin.com/user/abc?foo=1&modal_id=' + VIDEO_ID,
            'https://www.douyin.com/?modal_id=' + VIDEO_ID,
            '7.26 复制打开抖音，看看【作者的作品】 https://v.douyin.com/abc/。 11/28',
        ):
            with self.subTest(link=link):
                self.assertTrue(DouyinShareIE.suitable(link))
        for link in ('https://example.com/?url=' + URL,
                     'https://douyin.com.evil.example/video/' + VIDEO_ID,
                     'https://www.douyin.com/user/abc', 'https://www.tiktok.com/video/1'):
            self.assertFalse(DouyinShareIE.suitable(link))

    def test_ids_validate_host_and_query(self):
        self.assertEqual(self.ie.video_id(URL), VIDEO_ID)
        self.assertEqual(self.ie.video_id('https://www.douyin.com/?modal_id=' + VIDEO_ID), VIDEO_ID)
        self.assertIsNone(self.ie.video_id('https://evil.example/video/' + VIDEO_ID))
        self.assertIsNone(self.ie.video_id('https://www.douyin.com/?modal_id=abc'))

    def test_selects_requested_item_and_preserves_real_formats(self):
        self.assertEqual(self.ie._share_item(page([{'aweme_id': 'wrong'}, ITEM]), VIDEO_ID), ITEM)
        self.assertIsNone(self.ie._share_item(page([{'aweme_id': 'wrong'}]), VIDEO_ID))
        info = self.ie._video_info(ITEM, VIDEO_ID, URL)
        self.assertEqual(info['duration'], 12)
        self.assertEqual(info['uploader'], '作者')
        self.assertEqual([f['height'] for f in info['formats']], [1280, 1920])
        self.assertEqual(info['formats'][0]['url'], ITEM['video']['play_addr']['url_list'][0])
        self.assertEqual(info['formats'][1]['tbr'], 2000)

    def test_short_link_runs_share_page_extraction(self):
        response = Mock(url=URL)
        with patch.object(self.ie, '_request_webpage', return_value=response), \
                patch.object(self.ie, '_guest_cookie'), \
                patch.object(self.ie, '_download_webpage', return_value=page([ITEM])), \
                patch.object(DouyinIE, '_real_extract') as native:
            info = self.ie._real_extract('复制打开抖音 https://v.douyin.com/abc/。看看视频')
        self.assertEqual(info['id'], VIDEO_ID)
        response.close.assert_called_once()
        native.assert_not_called()

    def test_share_rendition_does_not_claim_original_resolution(self):
        item = {'video': {'width': 1920, 'height': 1080, 'play_addr': {
            'url_list': ['https://media.example/playwm/?ratio=720p'],
        }}}
        fmt = self.ie._video_info(item, VIDEO_ID, URL)['formats'][0]
        self.assertEqual((fmt['width'], fmt['height']), (1280, 720))

    def test_uses_clean_playback_without_selecting_watermarked_download(self):
        query = '?video_id=test&ratio=720p&line=0'
        item = {'video': {
            'width': 1920, 'height': 1080,
            'play_addr': {'data_size': 9999, 'url_list': [
                'https://aweme.snssdk.com/aweme/v1/playwm/' + query,
                'https://aweme.snssdk.com/aweme/v1/play/' + query,
            ]},
            'download_addr': {'url_list': ['https://media.example/watermarked-1080p.mp4']},
        }}
        formats = self.ie._video_info(item, VIDEO_ID, URL)['formats']
        self.assertEqual(len(formats), 1)
        self.assertEqual(formats[0]['url'], 'https://aweme.snssdk.com/aweme/v1/play/' + query)
        self.assertEqual(formats[0]['format_note'], '无平台水印播放源')
        self.assertIsNone(formats[0]['filesize'])
        self.assertEqual((formats[0]['width'], formats[0]['height']), (1280, 720))
        # Do not rewrite paths or signed URLs on unrelated servers.
        other = 'https://media.example/aweme/v1/playwm/' + query
        self.assertEqual(self.ie._playback_url(other), other)

    def test_missing_share_data_uses_native_and_reports_access_failure(self):
        with patch.object(self.ie, '_guest_cookie'), \
                patch.object(self.ie, '_download_webpage', return_value='<html></html>'), \
                patch.object(DouyinIE, '_real_extract', return_value={'id': VIDEO_ID}) as native:
            self.assertEqual(self.ie._real_extract(URL), {'id': VIDEO_ID})
            native.assert_called_once_with(URL)
        with patch.object(self.ie, '_guest_cookie'), \
                patch.object(self.ie, '_download_webpage', return_value='<html></html>'), \
                patch.object(DouyinIE, '_real_extract', side_effect=ExtractorError('Fresh cookies')):
            with self.assertRaisesRegex(ExtractorError, '抖音分享页未提供'):
                self.ie._real_extract(URL)

    def test_photo_share_is_not_saved_as_a_video(self):
        with self.assertRaisesRegex(ExtractorError, '抖音图文'):
            self.ie._video_info({'images': [{'url_list': ['https://media.example/1.jpg']}]}, VIDEO_ID, URL)


if __name__ == '__main__':
    unittest.main()
