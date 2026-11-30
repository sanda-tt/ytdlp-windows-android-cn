"""Normalize mobile/share URLs, preserving native extractors and signed queries."""
import re
from urllib.parse import parse_qs, urlsplit, urlunsplit

from yt_dlp.extractor.common import InfoExtractor
from yt_dlp.utils import ExtractorError

__all__ = ['PlatformLinkIE']


class PlatformLinkIE(InfoExtractor):
    IE_NAME = 'platform:share'
    _VALID_URL = r'''(?x)https?://(?:
        (?:b23\.tv|bili2233\.cn|(?:www\.)?xhslink\.(?:com|cn)|t\.cn|v\.ixigua\.com)/[^\s]+|
        m\.bilibili\.com/(?:video|bangumi/play)/[^\s]+|
        (?:(?:m\.)?xiaohongshu\.com/(?:explore|discovery/item)/|(?:www\.)?xiaohongshu\.com/user/profile/)[^\s]+|
        m\.v\.qq\.com/[^\s]+|v\.qq\.com/(?:txp/iframe/player\.html|play/play\.html)\?[^\s]+
    )'''

    @staticmethod
    def canonical_url(url):
        parts = urlsplit(url)
        host = parts.hostname
        if host == 'm.bilibili.com':
            return urlunsplit(parts._replace(netloc='www.bilibili.com'))
        if host in ('xiaohongshu.com', 'm.xiaohongshu.com', 'www.xiaohongshu.com'):
            match = re.fullmatch(r'/(?:explore|discovery/item|user/profile/[\da-f]+)/([\da-f]+)/?', parts.path)
            if match:
                # xsec_token is necessary for many shared notes. Keep it byte-for-byte.
                return urlunsplit(parts._replace(netloc='www.xiaohongshu.com', path='/explore/' + match[1]))
        if host in ('m.v.qq.com', 'v.qq.com'):
            video_id = parse_qs(parts.query).get('vid', [''])[0]
            if re.fullmatch(r'[A-Za-z0-9]+', video_id):
                return 'https://v.qq.com/x/page/' + video_id + '.html'
            match = re.fullmatch(r'/x/(?:page|cover/\w+)/(\w+)\.html', parts.path)
            if match:
                return urlunsplit(parts._replace(netloc='v.qq.com'))
        return url

    def _real_extract(self, url):
        normalized = self.canonical_url(url)
        if normalized == url:
            response = self._request_webpage(url, 'share', note='Resolving platform share link')
            try:
                normalized = self.canonical_url(response.url)
            finally:
                response.close()
        if normalized == url or self.suitable(normalized):
            raise ExtractorError('分享链接未跳转到可识别的视频页，请复制该视频的完整网页地址。', expected=True)
        return self.url_result(normalized)
