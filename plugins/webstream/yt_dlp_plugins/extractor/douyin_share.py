"""Resolve public Douyin videos from the mobile share page, locally."""
import json
import re
from urllib.parse import parse_qs, urlsplit, urlunsplit

from yt_dlp.extractor.tiktok import DouyinIE
from yt_dlp.utils import ExtractorError, int_or_none, url_or_none
from ._playback import prefer_playback_formats

__all__ = ['DouyinShareIE']


class DouyinShareIE(DouyinIE):
    IE_NAME = 'douyin:share'
    # Accept the complete copied share text as well as bare links. Do not claim
    # unrelated websites whose query strings happen to contain a Douyin URL.
    _VALID_URL = r'''(?x)
        (?:(?!https?://)[\s\S])*?https?://(?:
            (?:www\.)?douyin\.com/(?:video/(?P<id>\d+)|[^\s\#]*[?&]modal_id=\d+)
            |v\.douyin\.com/[\w-]+
            |(?:www\.)?(?:iesdouyin|amemv)\.com/share/video/\d+
        )
    '''
    _MOBILE_UA = (
        'Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) '
        'AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 '
        'Mobile/15E148 Safari/604.1'
    )
    _LINK = re.compile(r'https?://[^\s<>"\'，。；：！？、（）【】《》“”‘’]+', re.I)

    @staticmethod
    def video_id(url):
        parsed = urlsplit(url)
        if parsed.hostname not in (
            'douyin.com', 'www.douyin.com', 'v.douyin.com',
            'iesdouyin.com', 'www.iesdouyin.com', 'amemv.com', 'www.amemv.com',
        ):
            return None
        match = re.search(r'/(?:share/)?video/(\d+)(?:/|$)', parsed.path)
        if match:
            return match.group(1)
        modal_id = parse_qs(parsed.query).get('modal_id', [''])[0]
        return modal_id if re.fullmatch(r'\d+', modal_id) else None

    def _guest_cookie(self, video_id):
        if self._get_cookies('https://www.iesdouyin.com/').get('ttwid'):
            return
        token = self._get_cookies('https://ttwid.bytedance.com/').get('ttwid')
        if not token:
            self._download_json(
                'https://ttwid.bytedance.com/ttwid/union/register/', video_id,
                note='Preparing Douyin guest session', fatal=False,
                headers={'Content-Type': 'application/json', 'User-Agent': self._MOBILE_UA},
                data=json.dumps({
                    'region': 'cn', 'aid': 1768, 'needFid': False,
                    'service': 'www.ixigua.com', 'union': True, 'cbUrlProtocol': 'https',
                    'migrate_info': {'ticket': '', 'source': 'node'},
                }).encode(),
            )
            token = self._get_cookies('https://ttwid.bytedance.com/').get('ttwid')
        if token:
            self._set_cookie('.iesdouyin.com', 'ttwid', token.value)

    def _share_item(self, webpage, video_id):
        data = self._search_json(
            r'(?:window\.)?_ROUTER_DATA\s*=', webpage, 'Douyin share data',
            video_id, default={}, fatal=False,
        )
        for route in (data.get('loaderData') or {}).values():
            if not isinstance(route, dict):
                continue
            for item in (route.get('videoInfoRes') or {}).get('item_list') or []:
                # A page may include recommendations. Never download a different item.
                if isinstance(item, dict) and str(item.get('aweme_id')) == video_id:
                    return item
        return None

    @staticmethod
    def _playback_url(url):
        parts = urlsplit(url)
        # These Douyin endpoints expose a playback rendition of the same video.
        # Leave CDN paths, signed queries and other websites untouched.
        if (parts.hostname in ('aweme.snssdk.com', 'aweme-hl.snssdk.com')
                and parts.path.rstrip('/') == '/aweme/v1/playwm'):
            return urlunsplit(parts._replace(path='/aweme/v1/play/'))
        return url

    def _video_info(self, item, video_id, share_url):
        video = item.get('video') or {}
        if item.get('images') and not video.get('play_addr'):
            raise ExtractorError('抖音图文分享不是视频，暂不支持下载图集。', expected=True)
        formats, seen = [], set()
        sources = [(key, video.get(key), None) for key in (
            'play_addr', 'play_addr_h264', 'play_addr_265',
        )]
        sources.extend(
            ('bitrate-%s' % index, rate.get('play_addr'), rate.get('bit_rate'))
            for index, rate in enumerate(video.get('bit_rate') or []) if isinstance(rate, dict)
        )
        for name, address, bitrate in sources:
            if not isinstance(address, dict):
                continue
            for index, media_url in enumerate(address.get('url_list') or []):
                if not url_or_none(media_url):
                    continue
                playback_url = self._playback_url(media_url)
                converted = playback_url != media_url
                media_url = playback_url
                if media_url in seen:
                    continue
                seen.add(media_url)
                width = int_or_none(address.get('width') or video.get('width'))
                height = int_or_none(address.get('height') or video.get('height'))
                ratio = parse_qs(urlsplit(media_url).query).get('ratio', [''])[0]
                resolution = re.fullmatch(r'(\d+)p', ratio)
                # Share metadata describes the original, while playback may serve
                # a smaller rendition. Report the resolution requested by the URL.
                if resolution and width and height:
                    scale = int(resolution.group(1)) / min(width, height)
                    width, height = round(width * scale), round(height * scale)
                formats.append({
                    'url': media_url, 'ext': 'mp4', 'format_id': '%s-%s' % (name, index),
                    'width': width, 'height': height,
                    'tbr': int_or_none(bitrate, scale=1000),
                    'filesize': None if converted else int_or_none(address.get('data_size')),
                    'format_note': '无平台水印播放源' if converted else None,
                    'source_preference': -index,
                })
        if not formats:
            return None
        author, statistics = item.get('author') or {}, item.get('statistics') or {}
        cover = video.get('cover') or video.get('origin_cover') or {}
        return {
            'id': video_id, 'title': item.get('desc') or '抖音视频 ' + video_id,
            'description': item.get('desc'), 'formats': formats,
            'uploader': author.get('nickname'), 'uploader_id': str(author.get('uid') or ''),
            'thumbnail': next((u for u in cover.get('url_list') or [] if url_or_none(u)), None),
            'duration': int_or_none(video.get('duration'), scale=1000),
            'timestamp': int_or_none(item.get('create_time')),
            'like_count': int_or_none(statistics.get('digg_count')),
            'webpage_url': 'https://www.douyin.com/video/' + video_id,
            'http_headers': {'User-Agent': self._MOBILE_UA, 'Referer': share_url},
        }

    def _real_extract(self, url):
        link = self._LINK.search(url).group().rstrip('.,;:!?)]}')
        video_id = self.video_id(link)
        if not video_id:
            response = self._request_webpage(
                link, 'share', note='Resolving Douyin share link',
                headers={'User-Agent': self._MOBILE_UA},
            )
            try:
                video_id = self.video_id(response.url)
            finally:
                response.close()
        if not video_id:
            raise ExtractorError('抖音分享链接未指向视频，请重新复制该视频的分享链接。', expected=True)
        share_url = 'https://www.iesdouyin.com/share/video/%s/' % video_id
        self._guest_cookie(video_id)
        webpage = self._download_webpage(
            share_url, video_id, note='Reading Douyin mobile share page', fatal=False,
            headers={'User-Agent': self._MOBILE_UA},
        )
        item = self._share_item(webpage, video_id) if webpage else None
        info = self._video_info(item, video_id, share_url) if item else None
        if info:
            return info
        self.to_screen('Share page has no public video; trying native Douyin extractor')
        try:
            result = super()._real_extract('https://www.douyin.com/video/' + video_id)
        except ExtractorError as error:
            raise ExtractorError(
                '抖音分享页未提供可下载的视频。视频可能已删除、需要登录，或本次访问被限制；'
                '请确认可公开播放后重新分享并重试。', expected=True, cause=error,
            ) from error
        result = prefer_playback_formats(result)
        if result.get('watermark_notice'):
            self.report_warning('YTD_WATERMARK_NOTICE: ' + result['watermark_notice'])
        return result
