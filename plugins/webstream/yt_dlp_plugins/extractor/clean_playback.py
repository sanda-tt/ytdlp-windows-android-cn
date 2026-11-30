"""Prefer TikTok playback sources and notify when only a watermarked source exists."""
from yt_dlp.extractor.tiktok import TikTokIE

from ._playback import prefer_playback_formats

__all__ = []


class TikTokPlaybackIE(TikTokIE, plugin_name='clean_playback'):
    def _real_extract(self, url):
        result = prefer_playback_formats(super()._real_extract(url))
        if result.get('watermark_notice'):
            self.report_warning('YTD_WATERMARK_NOTICE: ' + result['watermark_notice'])
        return result
