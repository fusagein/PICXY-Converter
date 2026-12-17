package com.picxy.converter

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.picxy.converter.ui.theme.PicxyColors
import com.picxy.converter.ui.theme.PicxyConverterTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.Locale

data class PickedMedia(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val bitrate: Int,
    val isVideo: Boolean,
    val mime: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            PicxyConverterTheme {
                ConverterApp()
            }
        }
    }
}

private fun querySize(resolver: ContentResolver, uri: Uri): Long {
    resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val idx = c.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && !c.isNull(idx)) return c.getLong(idx)
        }
    }
    return 0L
}

private fun readInfo(context: Context, uri: Uri): PickedMedia? = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(context, uri)
    val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    val width = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
    val height = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
    val bitrate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
    val mime = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: ""
    r.release()
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else "media"
    } ?: "media"
    PickedMedia(
        uri = uri,
        name = name,
        sizeBytes = querySize(context.contentResolver, uri),
        durationMs = duration,
        width = width,
        height = height,
        bitrate = bitrate,
        isVideo = mime.startsWith("video"),
        mime = mime
    )
} catch (e: Exception) {
    null
}

private fun publish(context: Context, file: File, displayName: String, mime: String, isVideo: Boolean): String {
    return if (Build.VERSION.SDK_INT >= 29) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                if (isVideo) "Movies/PICXY" else "Music/PICXY"
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val out = context.contentResolver.insert(base, values) ?: return file.absolutePath
        context.contentResolver.openOutputStream(out)?.use { os ->
            FileInputStream(file).use { it.copyTo(os) }
        }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        context.contentResolver.update(out, values, null, null)
        out.toString()
    } else {
        val dir = context.getExternalFilesDir(if (isVideo) "Movies" else "Music") ?: context.filesDir
        val dest = File(dir, displayName)
        file.copyTo(dest, overwrite = true)
        dest.absolutePath
    }
}

private fun copyTrim(context: Context, src: Uri, startMs: Long, endMs: Long, isVideo: Boolean, onProgress: (Float) -> Unit = {}, isCanceled: () -> Boolean = { false }): String {
    val ext = if (isVideo) "mp4" else "m4a"
    val mime = if (isVideo) "video/mp4" else "audio/mp4"
    val outFile = File(context.cacheDir, "trim_${System.currentTimeMillis()}.$ext")
    val extractor = MediaExtractor()
    extractor.setDataSource(context, src, null)
    val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    val trackMap = HashMap<Int, Int>()
    var format: MediaFormat? = null
    for (i in 0 until extractor.trackCount) {
        val f = extractor.getTrackFormat(i)
        val m = f.getString(MediaFormat.KEY_MIME) ?: continue
        if (isVideo && m.startsWith("video/") || !isVideo && m.startsWith("audio/")) {
            val ni = muxer.addTrack(f)
            trackMap[i] = ni
            if (format == null) format = f
            extractor.selectTrack(i)
        }
    }
    muxer.start()
    val maxBytes = 1024 * 1024
    val buffer = ByteBuffer.allocate(maxBytes)
    val info = MediaCodec.BufferInfo()
    extractor.seekTo(startMs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    var wasCanceled = false
    while (true) {
        if (isCanceled()) { wasCanceled = true; break }
        val sampleSize = extractor.readSampleData(buffer, 0)
        if (sampleSize < 0) break
        val sampleTime = extractor.sampleTime
        if (sampleTime > endMs * 1000) break
        onProgress(ConverterLogic.progressPercent(sampleTime, startMs, endMs) / 100f)
        if (sampleTime >= startMs * 1000) {
            val track = extractor.sampleTrackIndex
            trackMap[track]?.let { outTrack ->
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = sampleTime
                info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                muxer.writeSampleData(outTrack, buffer, info)
            }
        }
        extractor.advance()
    }
    muxer.stop()
    muxer.release()
    extractor.release()
    if (wasCanceled) throw CancellationException("canceled")
    return publish(context, outFile, ConverterLogic.outputFileName("Trim", System.currentTimeMillis(), ext), mime, isVideo)
}

private fun extractAudio(context: Context, src: Uri, durationMs: Long, onProgress: (Float) -> Unit = {}, isCanceled: () -> Boolean = { false }): String {
    val outFile = File(context.cacheDir, "audio_${System.currentTimeMillis()}.m4a")
    val extractor = MediaExtractor()
    extractor.setDataSource(context, src, null)
    val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var outTrack = -1
    for (i in 0 until extractor.trackCount) {
        val f = extractor.getTrackFormat(i)
        val m = f.getString(MediaFormat.KEY_MIME) ?: continue
        if (m.startsWith("audio/")) {
            outTrack = muxer.addTrack(f)
            extractor.selectTrack(i)
            break
        }
    }
    require(outTrack >= 0) { "No audio track" }
    muxer.start()
    val buffer = ByteBuffer.allocate(1024 * 1024)
    val info = MediaCodec.BufferInfo()
    var wasCanceled = false
    while (true) {
        if (isCanceled()) { wasCanceled = true; break }
        val size = extractor.readSampleData(buffer, 0)
        if (size < 0) break
        onProgress(ConverterLogic.progressPercentOfDuration(extractor.sampleTime, durationMs) / 100f)
        info.offset = 0
        info.size = size
        info.presentationTimeUs = extractor.sampleTime
        info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
        muxer.writeSampleData(outTrack, buffer, info)
        extractor.advance()
    }
    muxer.stop()
    muxer.release()
    extractor.release()
    if (wasCanceled) throw CancellationException("canceled")
    return publish(context, outFile, ConverterLogic.outputFileName("Audio", System.currentTimeMillis(), "m4a"), "audio/mp4", false)
}

private fun compressVideo(context: Context, src: Uri, isVideo: Boolean, durationMs: Long, maxWidth: Int, bitrate: Int, onProgress: (Float) -> Unit = {}, isCanceled: () -> Boolean = { false }): String {
    require(isVideo) { "Compress is for video files" }
    val outFile = File(context.cacheDir, "compress_${System.currentTimeMillis()}.mp4")
    val extractor = MediaExtractor()
    extractor.setDataSource(context, src, null)

    var videoTrack = -1
    var audioTrack = -1
    var inFormat: MediaFormat? = null
    for (i in 0 until extractor.trackCount) {
        val f = extractor.getTrackFormat(i)
        val m = f.getString(MediaFormat.KEY_MIME) ?: continue
        if (m.startsWith("video/") && videoTrack < 0) {
            videoTrack = i
            inFormat = f
        } else if (m.startsWith("audio/") && audioTrack < 0) {
            audioTrack = i
        }
    }
    require(videoTrack >= 0 && inFormat != null) { "No video track" }

    val width = inFormat.getInteger(MediaFormat.KEY_WIDTH)
    val height = inFormat.getInteger(MediaFormat.KEY_HEIGHT)
    val (outW, outH) = ConverterPresets.targetDimensions(width, height, maxWidth)

    val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    val encFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH.toInt()).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
        setInteger(MediaFormat.KEY_FRAME_RATE, 30)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }
    encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    val inputSurface = encoder.createInputSurface()
    encoder.start()

    val decoder = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!)
    decoder.configure(inFormat, inputSurface, null, 0)
    decoder.start()

    extractor.selectTrack(videoTrack)
    var muxerStarted = false
    var audioOutTrack = -1

    val dInfo = MediaCodec.BufferInfo()
    var inputDone = false
    var outputDone = false
    val encInfo = MediaCodec.BufferInfo()
    val audioBuf = ByteBuffer.allocate(1024 * 1024)
    val audioInfo = MediaCodec.BufferInfo()

    var wasCanceled = false
    while (!outputDone) {
        if (isCanceled()) { wasCanceled = true; break }
        if (!inputDone) {
            val inIndex = decoder.dequeueInputBuffer(10_000)
            if (inIndex >= 0) {
                val inBuf = decoder.getInputBuffer(inIndex)!!
                val size = extractor.readSampleData(inBuf, 0)
                if (size < 0) {
                    decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                    onProgress(ConverterLogic.progressPercentOfDuration(extractor.sampleTime, durationMs) * 0.9f / 100f)
                    extractor.advance()
                }
            }
        }
        val decOut = decoder.dequeueOutputBuffer(dInfo, 10_000)
        if (decOut >= 0) {
            val eos = dInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            decoder.releaseOutputBuffer(decOut, !eos)
            if (eos) encoder.signalEndOfInputStream()
        }
        var encOut = encoder.dequeueOutputBuffer(encInfo, 10_000)
        while (encOut >= 0) {
            val encBuf = encoder.getOutputBuffer(encOut)!!
            if (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) encInfo.size = 0
            if (encInfo.size > 0) {
                if (!muxerStarted) {
                    val track = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                    muxerStarted = true
                    if (audioTrack >= 0) audioOutTrack = muxer.addTrack(extractor.getTrackFormat(audioTrack))
                }
                encBuf.position(encInfo.offset)
                encBuf.limit(encInfo.offset + encInfo.size)
                muxer.writeSampleData(if (muxerStarted) lastVideoTrack(muxer) else 0, encBuf, encInfo)
            }
            encoder.releaseOutputBuffer(encOut, false)
            if (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            encOut = encoder.dequeueOutputBuffer(encInfo, 10_000)
        }
    }

    // copy audio samples (timestamps already aligned to the same timeline)
    if (!wasCanceled && audioTrack >= 0 && audioOutTrack >= 0 && muxerStarted) {
        onProgress(0.95f)
        extractor.selectTrack(audioTrack)
        extractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        while (true) {
            val size = extractor.readSampleData(audioBuf, 0)
            if (size < 0) break
            if (extractor.sampleTrackIndex == audioTrack) {
                audioInfo.offset = 0
                audioInfo.size = size
                audioInfo.presentationTimeUs = extractor.sampleTime
                audioInfo.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                muxer.writeSampleData(audioOutTrack, audioBuf, audioInfo)
            }
            extractor.advance()
        }
    }

    if (muxerStarted) muxer.stop()
    muxer.release()
    decoder.stop()
    decoder.release()
    encoder.stop()
    encoder.release()
    extractor.release()
    if (wasCanceled) throw CancellationException("canceled")
    return publish(context, outFile, ConverterLogic.outputFileName("Compressed", System.currentTimeMillis(), "mp4"), "video/mp4", true)
}

private var cachedVideoTrack = -1
private fun lastVideoTrack(muxer: MediaMuxer): Int {
    // muxer.addTrack for video is always the first track added in compressVideo
    if (cachedVideoTrack < 0) cachedVideoTrack = 0
    return cachedVideoTrack
}

@Composable
fun ConverterApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<PickedMedia?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var startSec by remember { mutableStateOf("0") }
    var endSec by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf<Float?>(null) }
    val canceled = remember { AtomicBoolean(false) }
    var presetIdx by remember { mutableStateOf(1) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            context.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            picked = readInfo(context, u)
            endSec = picked?.let { String.format(Locale.US, "%.1f", it.durationMs / 1000.0) } ?: ""
            status = ""
        }
    }

    fun runOp(label: String, op: ((Float) -> Unit) -> String) {
        if (busy) return
        busy = true
        canceled.set(false)
        progress = null
        status = "$label…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { op { value -> progress = value } }
            }
            busy = false
            progress = null
            status = when {
                result.isFailure && result.exceptionOrNull() is CancellationException ->
                    "⏹ $label canceled"
                result.isSuccess -> "✅ $label done → ${result.getOrNull()}"
                else -> "❌ $label failed: ${result.exceptionOrNull()?.message ?: "error"}"
            }
            if (result.isSuccess) {
                Toast.makeText(context, "$label saved", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(PicxyColors.PureBlack)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Text("PICXY CONVERTER", style = MaterialTheme.typography.labelMedium, color = PicxyColors.TextSecondary)
            Text("Cut · Compress · Extract", style = MaterialTheme.typography.headlineMedium, color = PicxyColors.PureWhite)
            Spacer(modifier = Modifier.height(16.dp))

            GlassButton(label = if (picked == null) "Pick video or audio" else "Pick another file", enabled = !busy) {
                picker.launch(arrayOf("video/*", "audio/*"))
            }
            Spacer(modifier = Modifier.height(14.dp))

            picked?.let { p ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(PicxyColors.SurfaceDark)
                        .padding(16.dp)
                ) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = PicxyColors.PureWhite, maxLines = 1)
                    Spacer(modifier = Modifier.height(6.dp))
                    val lines = buildList {
                        add("Duration: ${String.format(Locale.US, "%.1f s", p.durationMs / 1000.0)}")
                        if (p.isVideo) add("Resolution: ${p.width}×${p.height}")
                        if (p.bitrate > 0) add("Bitrate: ${p.bitrate / 1000} kbps")
                        add("Size: ${String.format(Locale.US, "%.2f MB", p.sizeBytes / 1024.0 / 1024.0)}")
                        add("Type: ${p.mime.ifEmpty { "unknown" }}")
                    }
                    lines.forEach {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = PicxyColors.TextSecondary)
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))

                if (p.isVideo) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumField("Start (s)", startSec, { startSec = it }, Modifier.weight(1f))
                        NumField("End (s)", endSec, { endSec = it }, Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                GlassButton(label = "✂ Cut (lossless trim)", enabled = !busy) {
                    val (s, e) = ConverterLogic.clampWindow(
                        ConverterLogic.parseSecondsToMs(startSec) ?: 0L,
                        ConverterLogic.parseSecondsToMs(endSec) ?: 0L,
                        p.durationMs
                    )
                    runOp("Cut") { prog -> copyTrim(context, p.uri, s, e, p.isVideo, prog) { canceled.get() } }
                }
                Spacer(modifier = Modifier.height(10.dp))

                if (p.isVideo) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QualityPreset.ALL.forEachIndexed { i, preset ->
                            val active = i == presetIdx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) PicxyColors.PureWhite else PicxyColors.SurfaceElevated)
                                    .clickable { presetIdx = i }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    preset.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) PicxyColors.PureBlack else PicxyColors.TextSecondary
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val preset = QualityPreset.ALL[presetIdx]
                    Text(
                        "Est. output \u2248 " + String.format(Locale.US, "%.1f MB", ConverterPresets.estimateSizeBytes(preset.bitrate, p.durationMs) / 1024.0 / 1024.0),
                        style = MaterialTheme.typography.labelSmall,
                        color = PicxyColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    GlassButton(label = "🗜 Compress (H.264 ${preset.label})", enabled = !busy) {
                        runOp("Compress") { prog -> compressVideo(context, p.uri, true, p.durationMs, preset.maxWidth, preset.bitrate, prog) { canceled.get() } }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassButton(label = "🎵 Extract audio → .m4a", enabled = !busy) {
                        runOp("Extract") { prog -> extractAudio(context, p.uri, p.durationMs, prog) { canceled.get() } }
                    }
                }
            }

            if (status.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(status, style = MaterialTheme.typography.bodySmall, color = PicxyColors.TextSecondary)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        if (busy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PicxyColors.PureBlack.copy(alpha = 0.7f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 40.dp)) {
                    Text("Working…", style = MaterialTheme.typography.titleLarge, color = PicxyColors.PureWhite)
                    Spacer(modifier = Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { progress ?: 0f },
                        modifier = Modifier.fillMaxWidth(),
                        color = PicxyColors.PureWhite,
                        trackColor = PicxyColors.SurfaceElevated
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(PicxyColors.SurfaceElevated)
                            .clickable { canceled.set(true) }
                            .padding(horizontal = 26.dp, vertical = 10.dp)
                    ) {
                        Text("Cancel", color = PicxyColors.PureWhite, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, color = PicxyColors.TextSecondary) },
        singleLine = true,
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = PicxyColors.PureWhite,
            unfocusedTextColor = PicxyColors.PureWhite,
            focusedBorderColor = PicxyColors.OffWhite,
            unfocusedBorderColor = PicxyColors.Hairline,
            cursorColor = PicxyColors.PureWhite,
            focusedLabelColor = PicxyColors.OffWhite,
            unfocusedLabelColor = PicxyColors.TextMuted
        )
    )
}

@Composable
private fun GlassButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) PicxyColors.SurfaceElevated else PicxyColors.SurfaceDark)
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (enabled) PicxyColors.PureWhite else PicxyColors.TextMuted)
    }
}
