"""Read the requested public Kuaishou video's embedded page data."""
import re
from urllib.parse import parse_qs, urlsplit

from yt_dlp.extractor.common import InfoExtractor
from yt_dlp.utils import ExtractorError, int_or_none, js_to_json, url_or_none

__all__ = ['KuaishouShareIE']


class KuaishouShareIE(InfoExtractor):
    IE_NAME = 'kuaishou:share'
    _VALID_URL = r'https?://(?:v\.kuaishou\.com/[^\s]+|(?:www\.)?kuaishou\.com/short-video/[\w-]+|(?:www\.)?gifshow\.com/s/[^\s]+|(?:c\.m|v)\.kuaishou\.com/fw/photo/[^\s]+)'

    @staticmethod
    def video_id(url):
        parts = urlsplit(url)
        if parts.hostname not in ('www.kuaishou.com', 'kuaishou.com', 'v.kuaishou.com', 'c.m.kuaishou.com'):
            return None
        match = re.match(r'/(?:short-video|fw/photo)/([\w-]+)', parts.path)
        return match[1] if match else parse_qs(parts.query).get('photoId', [None])[0]

    @classmethod
    def find_photo(cls, data, video_id):
        if isinstance(data, dict):
            # Ignore recommendations even if they occur first in the document.
            if str(data.get('id') or data.get('photoId')) == video_id and any(
                    key in data for key in ('photoUrl', 'mainMvUrls', 'manifest')):
                return data
            for value in data.values():
                found = cls.find_photo(value, video_id)
                if found:
                    return found
        elif isinstance(data, list):
            for value in data:
                found = cls.find_photo(value, video_id)
                if found:
                    return found

    def photo_info(self, photo, video_id, url):
        formats, seen = [], set()

        def add(media, name, width=None, height=None, bitrate=None):
            if not url_or_none(media) or media in seen:
                return
            seen.add(media)
            formats.append({'url': media, 'format_id': name, 'ext': 'mp4',
                            'width': int_or_none(width), 'height': int_or_none(height),
                            'tbr': int_or_none(bitrate, scale=1000)})

        add(photo.get('photoUrl'), 'http', photo.get('width'), photo.get('height'))
        for index, item in enumerate(photo.get('mainMvUrls') or []):
            if isinstance(item, dict):
                add(item.get('url'), 'http-%s' % index, photo.get('width'), photo.get('height'))
        manifest = photo.get('manifest') or {}
        if isinstance(manifest, str):
            manifest = self._parse_json(manifest, video_id, fatal=False) or {}
        for adaptation in manifest.get('adaptationSet') or []:
            for index, item in enumerate(adaptation.get('representation') or []):
                add(item.get('url'), 'quality-%s-%s' % (item.get('qualityType', ''), index),
                    item.get('width'), item.get('height'), item.get('avgBitrate'))
        if not formats:
            raise ExtractorError('快手分享页没有公开的视频播放源，可能需要登录或已失效。', expected=True)
        return {'id': video_id, 'title': photo.get('caption') or '快手视频 ' + video_id,
                'formats': formats, 'thumbnail': url_or_none(photo.get('coverUrl')),
                'duration': int_or_none(photo.get('duration'), scale=1000),
                'webpage_url': url, 'http_headers': {'Referer': url}}

    def _real_extract(self, url):
        webpage, response = self._download_webpage_handle(url, 'share')
        resolved = response.url
        video_id = self.video_id(resolved) or self.video_id(url)
        if not video_id:
            raise ExtractorError('快手分享链接未指向公开视频，请重新复制视频链接。', expected=True)
        state = self._search_json(r'(?:window\.)?__(?:INITIAL_STATE|APOLLO_STATE)__\s*=',
                                  webpage, 'Kuaishou page data', video_id,
                                  transform_source=js_to_json, default={})
        photo = self.find_photo(state, video_id)
        if not photo:
            raise ExtractorError('快手未返回该视频的公开信息，可能需要登录、验证或稍后再试。', expected=True)
        return self.photo_info(photo, video_id, resolved)
