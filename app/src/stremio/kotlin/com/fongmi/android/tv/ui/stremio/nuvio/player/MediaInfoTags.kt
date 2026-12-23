package com.fongmi.android.tv.ui.stremio.nuvio.player

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import com.fongmi.android.tv.player.PlayerManager
import java.util.Locale

/**
 * 控制栏顶部的媒体信息胶囊：主标题 + 可选副标题。
 * 例如 H.265/HEVC、1080P/FHD、HLS、AAC、25fps、硬解。
 */
data class MediaInfoTag(val primary: String, val secondary: String = "")

/** 从当前播放轨道提取媒体信息标签，能拿到的才返回，取不到的项自动省略。 */
object MediaInfoTags {

    // Media3 C.COLOR_TRANSFER_*: PQ/ST2084=6, HLG=7。用数值避免常量版本差异。
    private const val COLOR_TRANSFER_ST2084 = 6
    private const val COLOR_TRANSFER_HLG = 7

    fun extract(manager: PlayerManager, url: String?): List<MediaInfoTag> {
        val tags = mutableListOf<MediaInfoTag>()
        val video = selectedFormat(manager, C.TRACK_TYPE_VIDEO)
        val audio = selectedFormat(manager, C.TRACK_TYPE_AUDIO)

        video?.let { fmt ->
            codecTag(videoCodecName(fmt))?.let { tags.add(it) }
            if (fmt.width > 0 && fmt.height > 0) tags.add(resolutionTag(fmt.width, fmt.height))
            if (fmt.frameRate > 0) tags.add(MediaInfoTag("%.0ffps".format(Locale.ROOT, fmt.frameRate)))
            dynamicRangeTag(fmt)?.let { tags.add(it) }
        }
        audio?.let { fmt -> audioCodecName(fmt)?.let { tags.add(MediaInfoTag(it)) } }
        containerTag(url)?.let { tags.add(it) }
        decoderTag(manager)?.let { tags.add(it) }
        return tags
    }

    private fun selectedFormat(manager: PlayerManager, type: Int): Format? = runCatching {
        val tracks: Tracks = manager.getCurrentTracks()
        for (group in tracks.groups) {
            if (group.type != type) continue
            for (i in 0 until group.length) {
                if (group.isTrackSelected(i)) return group.getTrackFormat(i)
            }
        }
        null
    }.getOrNull()

    private fun videoCodecName(fmt: Format): String {
        fmt.codecs?.lowercase(Locale.ROOT)?.let { c ->
            if (c.contains("hvc") || c.contains("hev")) return "H.265"
            if (c.contains("avc") || c.startsWith("h264")) return "H.264"
            if (c.contains("vp9")) return "VP9"
            if (c.contains("av01")) return "AV1"
            if (c.contains("mpeg4") || c.contains("mp4v")) return "MPEG-4"
        }
        return when (val mime = fmt.sampleMimeType?.lowercase(Locale.ROOT)) {
            "video/hevc", "video/h265" -> "H.265"
            "video/avc", "video/h264" -> "H.264"
            "video/x-vnd.on2.vp9", "video/vp9" -> "VP9"
            "video/av01" -> "AV1"
            else -> ""
        }
    }

    private fun codecTag(name: String): MediaInfoTag? = when (name) {
        "H.265" -> MediaInfoTag("H.265", "HEVC")
        "H.264" -> MediaInfoTag("H.264", "AVC")
        "AV1" -> MediaInfoTag("AV1")
        "VP9" -> MediaInfoTag("VP9")
        "MPEG-4" -> MediaInfoTag("MPEG-4")
        else -> null
    }

    private fun resolutionTag(width: Int, height: Int): MediaInfoTag {
        // 按长边判档（行业常规）：宽银幕片如 1280x640 高度虽只有 640，宽度 1280 属 720P，
        // 若只看高度会被误报成 480P。竖屏片则取高度作为长边，同样按宽档位映射。
        val long = maxOf(width, height)
        val short = minOf(width, height)
        val h = when {
            long >= 3840 -> "4K"
            long >= 2560 -> "2K"
            long >= 1920 -> "1080P"
            long >= 1280 -> "720P"
            long >= 854 -> "480P"
            else -> "${short}P"
        }
        val quality = when {
            long >= 3840 -> "UHD"
            long >= 2560 -> "QHD"
            long >= 1920 -> "FHD"
            long >= 1280 -> "HD"
            else -> "SD"
        }
        return MediaInfoTag(h, quality)
    }

    private fun dynamicRangeTag(fmt: Format): MediaInfoTag? {
        val color = fmt.colorInfo ?: return MediaInfoTag("SDR")
        return when (color.colorTransfer) {
            COLOR_TRANSFER_HLG -> MediaInfoTag("HLG")
            COLOR_TRANSFER_ST2084 -> MediaInfoTag("HDR10")
            else -> MediaInfoTag("SDR")
        }
    }

    private fun audioCodecName(fmt: Format): String? {
        fmt.codecs?.lowercase(Locale.ROOT)?.let { c ->
            if (c.contains("mp4a")) return "AAC"
            if (c.contains("ec-3")) return "E-AC-3"
            if (c.contains("ac-3")) return "AC-3"
            if (c.contains("dts")) return "DTS"
            if (c.contains("opus")) return "Opus"
            if (c.contains("mp3")) return "MP3"
            if (c.contains("flac")) return "FLAC"
        }
        return when (val mime = fmt.sampleMimeType?.lowercase(Locale.ROOT)) {
            "audio/mp4a-latm" -> "AAC"
            "audio/ac3" -> "AC-3"
            "audio/eac3" -> "E-AC-3"
            "audio/vnd.dts", "audio/dts" -> "DTS"
            "audio/opus" -> "Opus"
            "audio/mpeg" -> "MP3"
            else -> null
        }
    }

    private fun containerTag(url: String?): MediaInfoTag? {
        val lower = url?.lowercase(Locale.ROOT) ?: return null
        return when {
            lower.contains(".m3u8") || lower.contains("hls") -> MediaInfoTag("HLS")
            lower.contains(".mpd") || lower.contains("dash") -> MediaInfoTag("DASH")
            lower.contains(".ism") -> MediaInfoTag("Smooth")
            else -> null
        }
    }

    private fun decoderTag(manager: PlayerManager): MediaInfoTag? {
        val mode = runCatching { manager.getDecoderMode(C.TRACK_TYPE_VIDEO) }.getOrNull() ?: return null
        val name = mode.name.lowercase(Locale.ROOT)
        val label = when {
            name.contains("hardware") -> NuvioStrings.get(R.string.player_hw)
            name.contains("software") -> NuvioStrings.get(R.string.player_sw)
            name.contains("android") || name.contains("media") -> NuvioStrings.get(R.string.player_hw)
            name.contains("ffmpeg") -> NuvioStrings.get(R.string.player_sw)
            else -> return null
        }
        return MediaInfoTag(label)
    }
}
