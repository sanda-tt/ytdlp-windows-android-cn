"""Accept copied share captions on the Windows CLI, as Android already does."""
import re

from yt_dlp.extractor.common import InfoExtractor

__all__ = ['ShareTextIE']


class ShareTextIE(InfoExtractor):
    IE_NAME = 'share:text'
    _VALID_URL = r'(?is)(?!https?://)[\s\S]+?https?://[^\s<>]+'

    def _real_extract(self, url):
        link = re.search(r'''https?://[^\s<>"'，。；：！？、（）【】《》“”‘’]+''', url, re.I)[0]
        return self.url_result(link.rstrip('.,;:!?)]}'))
