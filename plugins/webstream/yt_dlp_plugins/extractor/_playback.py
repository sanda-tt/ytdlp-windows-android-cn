"""Prefer playback renditions, retaining watermarked-only downloads with a notice."""
import re

def prefer_playback_formats(info):
    if not info.get('formats'):
        return info
    formats = []
    for fmt in info['formats']:
        note = (fmt.get('format_note') or '').lower()
        # yt-dlp's TikTok/Douyin extractors mark their download fallback this way.
        # Unknown renditions remain unknown: this is not pixel-level watermark detection.
        explicitly_clean = re.search(r'\b(?:unwatermarked|(?:no|without|non)[ -]+watermark(?:ed)?)\b', note)
        if re.search(r'\bwatermarked\b', note) and not explicitly_clean:
            continue
        formats.append(fmt)
    if len(formats) < len(info['formats']) and not any(fmt.get('vcodec') != 'none' for fmt in formats):
        return {**info, 'watermark_notice': '仅找到带平台水印的视频源，已继续下载。'}
    return {**info, 'formats': formats}
