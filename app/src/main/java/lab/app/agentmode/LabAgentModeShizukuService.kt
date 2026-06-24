package lab.app.agentmode

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import androidx.annotation.Keep
import androidx.core.content.getSystemService
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject

private const val VirtualDisplayFlagPublic = 1 shl 0
private const val VirtualDisplayFlagOwnContentOnly = 1 shl 3
private const val VirtualDisplayFlagSupportsTouch = 1 shl 6
private const val VirtualDisplayFlagDestroyContentOnRemoval = 1 shl 8
private const val VirtualDisplayFlagTrusted = 1 shl 10
private const val VirtualDisplayFlagTouchFeedbackDisabled = 1 shl 13
private const val VirtualDisplayFlagOwnFocus = 1 shl 14
private const val VirtualDisplayFlagStealTopFocusDisabled = 1 shl 16

private const val InjectInputEventModeWaitForFinish = 2
private const val TapDurationMillis = 60L
private const val KeyPressDurationMillis = 30L
private const val LongTapDurationMillis = 650L
private const val DoubleTapIntervalMillis = 90L
private const val ShellPackageName = "com.android.shell"
private const val SystemPackageName = "android"
private const val PreviewHeartbeatIntervalMillis = 500L
private val PreviewRedrawDelaysMillis = longArrayOf(0L, 80L, 180L, 360L)

private class AgentDisplayFrameCache(
    initialWidth: Int,
    initialHeight: Int,
) {
    var frameWidth: Int = initialWidth.coerceAtLeast(1)
    var frameHeight: Int = initialHeight.coerceAtLeast(1)
    var paddedWidth: Int = frameWidth
    var lastFrameMillis: Long = 0L
    var bitmap: Bitmap? = null

    fun obtainBitmap(
        width: Int,
        height: Int,
    ): Bitmap {
        val normalizedWidth = width.coerceAtLeast(1)
        val normalizedHeight = height.coerceAtLeast(1)
        bitmap?.takeIf {
            !it.isRecycled &&
                it.width == normalizedWidth &&
                it.height == normalizedHeight
        }?.let { return it }
        bitmap?.recycle()
        return Bitmap.createBitmap(
            normalizedWidth,
            normalizedHeight,
            Bitmap.Config.ARGB_8888,
        ).also { bitmap = it }
    }

    fun recycle() {
        bitmap?.recycle()
        bitmap = null
        lastFrameMillis = 0L
    }
}

class LabAgentModeShizukuService @Keep constructor(
    private val context: Context,
) : ILabAgentModeService.Stub() {
    constructor() : this(resolveLegacyUserServiceContext())

    private val privilegedContext: Context by lazy { contextForCurrentProcess(context) }
    private val displayManager: DisplayManager by lazy {
        privilegedContext.getSystemService<DisplayManager>()!!
    }
    private val displays = ConcurrentHashMap<Int, VirtualDisplay>()
    private val imageReaders = ConcurrentHashMap<Int, ImageReader>()
    private val frameCaches = ConcurrentHashMap<Int, AgentDisplayFrameCache>()
    private val previewSurfaces = ConcurrentHashMap<Int, Surface>()
    private val previewHeartbeats = ConcurrentHashMap<Int, Runnable>()
    private val displayLocks = ConcurrentHashMap<Int, Any>()
    private val frameThread = HandlerThread("LabAgentModeFrameMirror").apply { start() }
    private val frameHandler = Handler(frameThread.looper)
    private val framePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val placeholderTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }
    private val placeholderCaptionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(178, 255, 255, 255)
        textAlign = Paint.Align.CENTER
    }

    override fun createDisplay(
        name: String,
        width: Int,
        height: Int,
        density: Int,
        surface: Surface,
    ): Int {
        val display = displayManager.createVirtualDisplay(
            name,
            width,
            height,
            density,
            surface,
            agentVirtualDisplayFlags(),
        )
        val displayId = display.display.displayId
        displays[displayId] = display
        displayLocks[displayId] = Any()
        return displayId
    }

    override fun createOwnedDisplay(
        name: String,
        width: Int,
        height: Int,
        density: Int,
    ): Int {
        val reader = ImageReader.newInstance(
            width,
            height,
            android.graphics.PixelFormat.RGBA_8888,
            3,
        )
        val display = displayManager.createVirtualDisplay(
            name,
            width,
            height,
            density,
            reader.surface,
            agentVirtualDisplayFlags(),
        )
        val displayId = display.display.displayId
        displays[displayId] = display
        imageReaders[displayId] = reader
        frameCaches[displayId] = AgentDisplayFrameCache(width, height)
        reader.setOnImageAvailableListener(
            { imageReader -> mirrorLatestFrame(displayId, imageReader) },
            frameHandler,
        )
        displayLocks[displayId] = Any()
        return displayId
    }

    override fun attachPreviewSurface(displayId: Int, surface: Surface) {
        displays[displayId]
            ?: error("Display $displayId is not managed by Lab GUI Control.")
        synchronized(displayLock(displayId)) {
            previewSurfaces[displayId] = surface
            drawCachedFrameToPreview(displayId)
            schedulePreviewRedraws(displayId)
            startPreviewHeartbeat(displayId)
        }
    }

    override fun detachPreviewSurface(displayId: Int) {
        displays[displayId]
            ?: error("Display $displayId is not managed by Lab GUI Control.")
        synchronized(displayLock(displayId)) {
            stopPreviewHeartbeat(displayId)
            previewSurfaces.remove(displayId)
        }
    }

    override fun releaseDisplay(displayId: Int) {
        synchronized(displayLock(displayId)) {
            stopPreviewHeartbeat(displayId)
            previewSurfaces.remove(displayId)
            displays.remove(displayId)?.release()
            imageReaders.remove(displayId)?.let { reader ->
                runCatching { reader.setOnImageAvailableListener(null, null) }
                reader.close()
            }
            frameCaches.remove(displayId)?.let { cache ->
                synchronized(cache) {
                    cache.recycle()
                }
            }
            displayLocks.remove(displayId)
        }
    }

    override fun destroy() {
        displays.keys.toList().forEach { displayId ->
            runCatching { releaseDisplay(displayId) }
        }
        previewSurfaces.clear()
        previewHeartbeats.values.forEach { heartbeat ->
            frameHandler.removeCallbacks(heartbeat)
        }
        previewHeartbeats.clear()
        imageReaders.clear()
        frameCaches.values.forEach { cache ->
            synchronized(cache) {
                cache.recycle()
            }
        }
        frameCaches.clear()
        displayLocks.clear()
        frameThread.quitSafely()
        System.exit(0)
    }

    override fun launchPackage(packageName: String, displayId: Int) {
        val intent = privilegedContext.packageManager.getLaunchIntentForPackage(packageName)
            ?: error("No launchable activity for $packageName.")
        val options = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            options.launchDisplayId = displayId
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)

        val targetDisplay = displayManager.getDisplay(displayId)
            ?: error("Display $displayId is not available.")
        val displayContext = privilegedContext.createDisplayContext(targetDisplay)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        PendingIntent.getActivity(
            displayContext,
            intent.hashCode(),
            intent,
            flags,
        ).send(
            privilegedContext,
            0,
            null,
            null,
            null,
            null,
            options.toBundle(),
        )
        schedulePreviewRedraws(displayId)
    }

    override fun tap(displayId: Int, x: Int, y: Int) {
        ensureManagedDisplay(displayId)
        val downTime = SystemClock.uptimeMillis()
        injectMotionEvent(displayId, downTime, downTime, MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat())
        SystemClock.sleep(TapDurationMillis)
        injectMotionEvent(
            displayId,
            downTime,
            SystemClock.uptimeMillis(),
            MotionEvent.ACTION_UP,
            x.toFloat(),
            y.toFloat(),
        )
        schedulePreviewRedraws(displayId)
    }

    override fun longTap(
        displayId: Int,
        x: Int,
        y: Int,
        durationMs: Int,
    ) {
        ensureManagedDisplay(displayId)
        val duration = durationMs.takeIf { it > 0 }?.coerceIn(300, 5_000) ?: LongTapDurationMillis.toInt()
        val downTime = SystemClock.uptimeMillis()
        injectMotionEvent(displayId, downTime, downTime, MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat())
        SystemClock.sleep(duration.toLong())
        injectMotionEvent(
            displayId,
            downTime,
            SystemClock.uptimeMillis(),
            MotionEvent.ACTION_UP,
            x.toFloat(),
            y.toFloat(),
        )
        schedulePreviewRedraws(displayId)
    }

    override fun doubleTap(
        displayId: Int,
        x: Int,
        y: Int,
        intervalMs: Int,
    ) {
        ensureManagedDisplay(displayId)
        val interval = intervalMs.takeIf { it > 0 }?.coerceIn(50, 500) ?: DoubleTapIntervalMillis.toInt()
        tap(displayId, x, y)
        SystemClock.sleep(interval.toLong())
        tap(displayId, x, y)
        schedulePreviewRedraws(displayId)
    }

    override fun swipe(
        displayId: Int,
        x1: Int,
        y1: Int,
        x2: Int,
        y2: Int,
        durationMs: Int,
    ) {
        ensureManagedDisplay(displayId)
        val duration = durationMs.coerceIn(50, 10_000)
        val downTime = SystemClock.uptimeMillis()
        injectMotionEvent(displayId, downTime, downTime, MotionEvent.ACTION_DOWN, x1.toFloat(), y1.toFloat())

        val steps = (duration / 16).coerceIn(3, 80)
        for (step in 1 until steps) {
            val progress = step.toFloat() / steps.toFloat()
            val x = x1 + ((x2 - x1) * progress)
            val y = y1 + ((y2 - y1) * progress)
            SystemClock.sleep((duration / steps).toLong().coerceAtLeast(1L))
            injectMotionEvent(
                displayId,
                downTime,
                SystemClock.uptimeMillis(),
                MotionEvent.ACTION_MOVE,
                x,
                y,
            )
        }

        SystemClock.sleep((duration / steps).toLong().coerceAtLeast(1L))
        injectMotionEvent(
            displayId,
            downTime,
            SystemClock.uptimeMillis(),
            MotionEvent.ACTION_UP,
            x2.toFloat(),
            y2.toFloat(),
        )
        schedulePreviewRedraws(displayId)
    }

    override fun key(displayId: Int, keyCode: String) {
        ensureManagedDisplay(displayId)
        val stroke = parseKeyStroke(keyCode)
        val downTime = SystemClock.uptimeMillis()
        injectKeyEvent(displayId, downTime, downTime, KeyEvent.ACTION_DOWN, stroke.keyCode, stroke.metaState)
        SystemClock.sleep(KeyPressDurationMillis)
        injectKeyEvent(displayId, downTime, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, stroke.keyCode, stroke.metaState)
        schedulePreviewRedraws(displayId)
    }

    override fun text(displayId: Int, text: String) {
        ensureManagedDisplay(displayId)
        if (text.isEmpty()) return
        val keyMap = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
        val events = keyMap.getEvents(text.toCharArray())
            ?: error("Unable to convert text to keyboard events for this display.")
        var downTime = SystemClock.uptimeMillis()
        events.forEach { sourceEvent ->
            val now = SystemClock.uptimeMillis()
            if (sourceEvent.action == KeyEvent.ACTION_DOWN) {
                downTime = now
            }
            injectKeyEvent(
                displayId = displayId,
                downTime = downTime,
                eventTime = now,
                action = sourceEvent.action,
                keyCode = sourceEvent.keyCode,
                metaState = sourceEvent.metaState,
                scanCode = sourceEvent.scanCode,
                flags = sourceEvent.flags or KeyEvent.FLAG_SOFT_KEYBOARD,
            )
            if (sourceEvent.action == KeyEvent.ACTION_UP) {
                SystemClock.sleep(4L)
            }
        }
        schedulePreviewRedraws(displayId)
    }

    override fun captureImageToFd(
        displayId: Int,
        output: ParcelFileDescriptor,
        maxEdge: Int,
        quality: Int,
    ) {
        displays[displayId]
            ?: error("Display $displayId is not managed by Lab GUI Control.")
        val reader = imageReaders[displayId]
            ?: error("Display $displayId does not have an internal capture surface.")
        val boundedMaxEdge = maxEdge.coerceIn(320, 4096)
        val boundedQuality = quality.coerceIn(40, 95)
        frameCaches[displayId]?.let { cache ->
            if (writeCachedFrameToFd(cache, output, boundedMaxEdge, boundedQuality)) {
                return
            }
        }
        captureLatestImageDirect(
            displayId = displayId,
            reader = reader,
            output = output,
            maxEdge = boundedMaxEdge,
            quality = boundedQuality,
        )
    }

    private fun displayLock(displayId: Int): Any =
        displayLocks.computeIfAbsent(displayId) { Any() }

    private fun awaitLatestImage(displayId: Int, reader: ImageReader): Image {
        val deadline = SystemClock.uptimeMillis() + 2_000L
        while (SystemClock.uptimeMillis() < deadline) {
            reader.acquireLatestImage()?.let { return it }
            SystemClock.sleep(16L)
        }
        error("Timed out while capturing display $displayId.")
    }

    private fun captureLatestImageDirect(
        displayId: Int,
        reader: ImageReader,
        output: ParcelFileDescriptor,
        maxEdge: Int,
        quality: Int,
    ) {
        runCatching { reader.setOnImageAvailableListener(null, null) }
        try {
            val image = awaitLatestImage(displayId, reader)
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(output).use { stream ->
                    imageToJpegStream(
                        image = image,
                        output = stream,
                        maxEdge = maxEdge,
                        quality = quality,
                    )
                }
            } finally {
                image.close()
            }
        } finally {
            if (imageReaders[displayId] === reader) {
                runCatching {
                    reader.setOnImageAvailableListener(
                        { imageReader -> mirrorLatestFrame(displayId, imageReader) },
                        frameHandler,
                    )
                }
            }
        }
    }

    private fun mirrorLatestFrame(displayId: Int, reader: ImageReader) {
        val image = reader.acquireLatestImage() ?: return
        try {
            updateCachedFrame(displayId, image)
        } finally {
            image.close()
        }
    }

    private fun updateCachedFrame(displayId: Int, image: Image) {
        val cache = frameCaches[displayId] ?: return
        val plane = image.planes.firstOrNull() ?: return
        val width = image.width.coerceAtLeast(1)
        val height = image.height.coerceAtLeast(1)
        val pixelStride = plane.pixelStride.coerceAtLeast(1)
        val rowStride = plane.rowStride.coerceAtLeast(width * pixelStride)
        val paddedWidth = (rowStride / pixelStride).coerceAtLeast(width)
        synchronized(cache) {
            val bitmap = cache.obtainBitmap(paddedWidth, height)
            plane.buffer.rewind()
            bitmap.copyPixelsFromBuffer(plane.buffer)
            cache.frameWidth = width
            cache.frameHeight = height
            cache.paddedWidth = paddedWidth
            cache.lastFrameMillis = SystemClock.uptimeMillis()
            drawCachedFrameToPreviewLocked(displayId, cache)
        }
    }

    private fun drawCachedFrameToPreview(displayId: Int) {
        val cache = frameCaches[displayId] ?: return
        synchronized(cache) {
            drawCachedFrameToPreviewLocked(displayId, cache)
        }
    }

    private fun drawCachedFrameToPreviewLocked(
        displayId: Int,
        cache: AgentDisplayFrameCache,
    ) {
        val surface = previewSurfaces[displayId]?.takeIf { it.isValid } ?: return
        val canvas = runCatching { surface.lockCanvas(null) }.getOrNull() ?: return
        try {
            val bitmap = cache.bitmap?.takeIf { !it.isRecycled && cache.lastFrameMillis > 0L }
            if (bitmap == null) {
                drawPreviewPlaceholder(canvas)
                return
            }
            canvas.drawColor(Color.BLACK)
            canvas.drawBitmap(
                bitmap,
                Rect(0, 0, cache.frameWidth, cache.frameHeight),
                previewDestinationRect(
                    canvasWidth = canvas.width,
                    canvasHeight = canvas.height,
                    sourceWidth = cache.frameWidth,
                    sourceHeight = cache.frameHeight,
                ),
                framePaint,
            )
        } finally {
            runCatching { surface.unlockCanvasAndPost(canvas) }
        }
    }

    private fun schedulePreviewRedraws(displayId: Int) {
        PreviewRedrawDelaysMillis.forEach { delayMillis ->
            frameHandler.postDelayed(
                { drawCachedFrameToPreview(displayId) },
                delayMillis,
            )
        }
    }

    private fun startPreviewHeartbeat(displayId: Int) {
        stopPreviewHeartbeat(displayId)
        val heartbeat = object : Runnable {
            override fun run() {
                if (previewHeartbeats[displayId] !== this) return
                if (!displays.containsKey(displayId)) {
                    stopPreviewHeartbeat(displayId)
                    return
                }
                if (previewSurfaces[displayId]?.isValid != true) {
                    stopPreviewHeartbeat(displayId)
                    return
                }
                drawCachedFrameToPreview(displayId)
                frameHandler.postDelayed(this, PreviewHeartbeatIntervalMillis)
            }
        }
        previewHeartbeats[displayId] = heartbeat
        frameHandler.post(heartbeat)
    }

    private fun stopPreviewHeartbeat(displayId: Int) {
        previewHeartbeats.remove(displayId)?.let { heartbeat ->
            frameHandler.removeCallbacks(heartbeat)
        }
    }

    private fun drawPreviewPlaceholder(canvas: Canvas) {
        canvas.drawColor(Color.rgb(11, 14, 21))
        val minEdge = minOf(canvas.width, canvas.height).coerceAtLeast(1).toFloat()
        placeholderTitlePaint.textSize = (minEdge * 0.13f).coerceIn(38f, 92f)
        placeholderCaptionPaint.textSize = (minEdge * 0.032f).coerceIn(12f, 20f)
        val centerX = canvas.width / 2f
        val centerY = canvas.height / 2f
        canvas.drawCircle(centerX, centerY - minEdge * 0.16f, minEdge * 0.052f, placeholderCaptionPaint)
        canvas.drawCircle(centerX - minEdge * 0.11f, centerY + minEdge * 0.16f, minEdge * 0.022f, placeholderCaptionPaint)
        canvas.drawCircle(centerX, centerY + minEdge * 0.16f, minEdge * 0.03f, placeholderCaptionPaint)
        canvas.drawCircle(centerX + minEdge * 0.11f, centerY + minEdge * 0.16f, minEdge * 0.022f, placeholderCaptionPaint)
        canvas.drawText("Lab", centerX, centerY + minEdge * 0.04f, placeholderTitlePaint)
    }

    private fun previewDestinationRect(
        canvasWidth: Int,
        canvasHeight: Int,
        sourceWidth: Int,
        sourceHeight: Int,
    ): RectF {
        val targetWidth = canvasWidth.coerceAtLeast(1).toFloat()
        val targetHeight = canvasHeight.coerceAtLeast(1).toFloat()
        val widthScale = targetWidth / sourceWidth.coerceAtLeast(1).toFloat()
        val heightScale = targetHeight / sourceHeight.coerceAtLeast(1).toFloat()
        val scale = minOf(widthScale, heightScale)
        val renderedWidth = sourceWidth * scale
        val renderedHeight = sourceHeight * scale
        val left = (targetWidth - renderedWidth) / 2f
        val top = (targetHeight - renderedHeight) / 2f
        return RectF(left, top, left + renderedWidth, top + renderedHeight)
    }

    private fun writeCachedFrameToFd(
        cache: AgentDisplayFrameCache,
        output: ParcelFileDescriptor,
        maxEdge: Int,
        quality: Int,
    ): Boolean {
        val deadline = SystemClock.uptimeMillis() + 2_000L
        while (SystemClock.uptimeMillis() < deadline) {
            val wrote = synchronized(cache) {
                val bitmap = cache.bitmap?.takeIf { !it.isRecycled && cache.lastFrameMillis > 0L }
                    ?: return@synchronized false
                ParcelFileDescriptor.AutoCloseOutputStream(output).use { stream ->
                    bitmapToJpegStreamLocked(
                        bitmap = bitmap,
                        frameWidth = cache.frameWidth,
                        frameHeight = cache.frameHeight,
                        paddedWidth = cache.paddedWidth,
                        output = stream,
                        maxEdge = maxEdge,
                        quality = quality,
                    )
                }
                true
            }
            if (wrote) return true
            SystemClock.sleep(16L)
        }
        return false
    }

    private fun bitmapToJpegStreamLocked(
        bitmap: Bitmap,
        frameWidth: Int,
        frameHeight: Int,
        paddedWidth: Int,
        output: OutputStream,
        maxEdge: Int,
        quality: Int,
    ) {
        val croppedBitmap = if (paddedWidth == frameWidth && bitmap.width == frameWidth) {
            bitmap
        } else {
            Bitmap.createBitmap(bitmap, 0, 0, frameWidth, frameHeight)
        }
        try {
            val scaledBitmap = scaleBitmapIfNeeded(croppedBitmap, maxEdge)
            try {
                if (!scaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                    error("Unable to encode GUI Control screenshot.")
                }
                output.flush()
            } finally {
                if (scaledBitmap !== croppedBitmap) scaledBitmap.recycle()
            }
        } finally {
            if (croppedBitmap !== bitmap) croppedBitmap.recycle()
        }
    }

    private fun imageToJpegStream(
        image: Image,
        output: OutputStream,
        maxEdge: Int,
        quality: Int,
    ) {
        val plane = image.planes.firstOrNull()
            ?: error("Captured display image had no pixel planes.")
        val width = image.width.coerceAtLeast(1)
        val height = image.height.coerceAtLeast(1)
        val pixelStride = plane.pixelStride.coerceAtLeast(1)
        val rowStride = plane.rowStride.coerceAtLeast(width * pixelStride)
        val paddedWidth = (rowStride / pixelStride).coerceAtLeast(width)
        val paddedBitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        plane.buffer.rewind()
        try {
            paddedBitmap.copyPixelsFromBuffer(plane.buffer)
            val bitmap = if (paddedWidth == width) {
                paddedBitmap
            } else {
                Bitmap.createBitmap(paddedBitmap, 0, 0, width, height)
            }
            try {
                val scaledBitmap = scaleBitmapIfNeeded(bitmap, maxEdge)
                try {
                    if (!scaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                        error("Unable to encode GUI Control screenshot.")
                    }
                    output.flush()
                } finally {
                    if (scaledBitmap !== bitmap) scaledBitmap.recycle()
                }
            } finally {
                if (bitmap !== paddedBitmap) bitmap.recycle()
            }
        } finally {
            paddedBitmap.recycle()
        }
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val largestEdge = maxOf(bitmap.width, bitmap.height)
        if (largestEdge <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / largestEdge.toFloat()
        val targetWidth = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val targetHeight = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }

    override fun listDisplaysJson(): String =
        JSONArray().apply {
            displayManager.displays.forEach { display ->
                val size = Point()
                @Suppress("DEPRECATION")
                display.getSize(size)
                put(
                    JSONObject().apply {
                        put("display_id", display.displayId)
                        put("name", display.name.orEmpty())
                        put("width", display.mode?.physicalWidth ?: size.x)
                        put("height", display.mode?.physicalHeight ?: size.y)
                        put("is_lab_display", displays.containsKey(display.displayId))
                    }
                )
            }
        }.toString()

    @Suppress("DEPRECATION")
    override fun listInstalledAppsJson(): String {
        val packageManager = privilegedContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchables = packageManager.queryIntentActivities(
            launcherIntent,
            PackageManager.MATCH_DISABLED_COMPONENTS,
        )
        val uniqueApps = linkedMapOf<String, JSONObject>()
        launchables
            .sortedWith(
                compareBy(
                    { it.loadLabel(packageManager).toString().lowercase() },
                    { it.activityInfo.packageName },
                )
            )
            .forEach { info ->
                val activityInfo = info.activityInfo ?: return@forEach
                val applicationInfo = activityInfo.applicationInfo ?: return@forEach
                val packageName = activityInfo.packageName.orEmpty()
                if (packageName.isBlank() || uniqueApps.containsKey(packageName)) return@forEach
                uniqueApps[packageName] = JSONObject().apply {
                    put("package_name", packageName)
                    put("app_name", info.loadLabel(packageManager).toString())
                    put("activity_name", activityInfo.name.orEmpty())
                    put("enabled", activityInfo.enabled && applicationInfo.enabled)
                    put("system", applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0)
                    put("launchable", true)
                }
            }
        return JSONArray(uniqueApps.values).toString()
    }

    private fun contextForCurrentProcess(baseContext: Context): Context {
        val packageName = packageNameForCurrentProcess(baseContext.packageName)
        if (packageName == baseContext.packageName) return baseContext
        return baseContext.createPackageContext(packageName, Context.CONTEXT_IGNORE_SECURITY)
    }

    private fun packageNameForCurrentProcess(defaultPackageName: String): String =
        when (Process.myUid()) {
            Process.SHELL_UID -> ShellPackageName
            Process.SYSTEM_UID -> SystemPackageName
            else -> defaultPackageName
        }

    private fun agentVirtualDisplayFlags(): Int =
        VirtualDisplayFlagPublic or
            VirtualDisplayFlagOwnContentOnly or
            VirtualDisplayFlagSupportsTouch or
            VirtualDisplayFlagDestroyContentOnRemoval or
            VirtualDisplayFlagTrusted or
            VirtualDisplayFlagTouchFeedbackDisabled or
            VirtualDisplayFlagOwnFocus or
            VirtualDisplayFlagStealTopFocusDisabled

    private fun ensureManagedDisplay(displayId: Int) {
        if (!displays.containsKey(displayId)) {
            error("Display $displayId is not managed by Lab GUI Control.")
        }
    }

    private fun injectMotionEvent(
        displayId: Int,
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float,
    ) {
        val event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        injectInputEventOnDisplay(displayId, event)
    }

    private fun injectKeyEvent(
        displayId: Int,
        downTime: Long,
        eventTime: Long,
        action: Int,
        keyCode: Int,
        metaState: Int,
        scanCode: Int = 0,
        flags: Int = 0,
    ) {
        val event = KeyEvent(
            downTime,
            eventTime,
            action,
            keyCode,
            0,
            metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            scanCode,
            flags,
            InputDevice.SOURCE_KEYBOARD,
        )
        injectInputEventOnDisplay(displayId, event)
    }

    private fun injectInputEventOnDisplay(displayId: Int, event: InputEvent) {
        try {
            setInputEventDisplayId(event, displayId)
            val inputManager = inputManagerInstance()
            val method = inputManager.javaClass.getMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType,
            )
            val injected = method.invoke(inputManager, event, InjectInputEventModeWaitForFinish) as Boolean
            if (!injected) {
                error("Input event was rejected by Android input manager for display $displayId.")
            }
        } finally {
            if (event is MotionEvent) {
                event.recycle()
            }
        }
    }

    @SuppressLint("BlockedPrivateApi")
    private fun setInputEventDisplayId(event: InputEvent, displayId: Int) {
        val method = InputEvent::class.java.getDeclaredMethod(
            "setDisplayId",
            Int::class.javaPrimitiveType,
        )
        method.isAccessible = true
        method.invoke(event, displayId)
    }

    private fun inputManagerInstance(): Any {
        val inputManagerClass = Class.forName("android.hardware.input.InputManager")
        val getInstance = inputManagerClass.getDeclaredMethod("getInstance")
        getInstance.isAccessible = true
        return getInstance.invoke(null)
            ?: error("Android input manager was not available.")
    }

    private fun parseKeyStroke(rawValue: String): ParsedKeyStroke {
        val parts = rawValue
            .trim()
            .split('+', '-')
            .map { it.trim() }
            .filter(String::isNotBlank)
        if (parts.size <= 1) return ParsedKeyStroke(parseKeyCode(rawValue), 0)
        var metaState = 0
        var keyName = ""
        parts.forEach { part ->
            when (part.lowercase(Locale.US)) {
                "ctrl", "control" -> metaState = metaState or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
                "shift" -> metaState = metaState or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
                "alt", "option" -> metaState = metaState or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
                "meta", "cmd", "command", "win", "super" -> metaState = metaState or KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
                else -> keyName = part
            }
        }
        if (keyName.isBlank()) {
            error("Key stroke '$rawValue' does not contain a non-modifier key.")
        }
        return ParsedKeyStroke(parseKeyCode(keyName), metaState)
    }

    private fun parseKeyCode(rawValue: String): Int {
        val normalized = rawValue.trim()
        normalized.toIntOrNull()?.let { return it }
        val direct = KeyEvent.keyCodeFromString(normalized)
        if (direct != KeyEvent.KEYCODE_UNKNOWN) return direct
        val prefixed = KeyEvent.keyCodeFromString("KEYCODE_${normalized.uppercase()}")
        if (prefixed != KeyEvent.KEYCODE_UNKNOWN) return prefixed
        error("Unsupported key code '$rawValue'.")
    }

    private data class ParsedKeyStroke(
        val keyCode: Int,
        val metaState: Int,
    )

    companion object {
        private fun resolveLegacyUserServiceContext(): Context {
            val activityThreadClass = Class.forName("android.app.ActivityThread")
            val currentActivityThread = activityThreadClass
                .getDeclaredMethod("currentActivityThread")
                .apply { isAccessible = true }
                .invoke(null)
            val currentApplication = activityThreadClass
                .getDeclaredMethod("currentApplication")
                .apply { isAccessible = true }
                .invoke(null) as? Context
            if (currentApplication != null) return currentApplication
            if (currentActivityThread != null) {
                val systemContext = activityThreadClass
                    .getDeclaredMethod("getSystemContext")
                    .apply { isAccessible = true }
                    .invoke(currentActivityThread) as? Context
                if (systemContext != null) return systemContext
            }
            error("Unable to create an Android context for Shizuku GUI Control service.")
        }
    }
}
