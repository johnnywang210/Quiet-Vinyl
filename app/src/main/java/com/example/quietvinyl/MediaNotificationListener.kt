package com.example.quietvinyl

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.net.Uri
import android.os.Build
import android.service.notification.NotificationListenerService
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.net.HttpURLConnection
import java.net.URL

/**
 * 同時保存安全軟體 Bitmap（給動態取色用）與預先轉換好的 ImageBitmap（給 Canvas 零延遲繪製用）
 */
data class CachedArt(
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap
)

class MediaNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        VinylWidgetProvider.syncFromSystem(this)
        TurntableWidgetProvider.syncFromSystem(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
    }
    private fun isMediaNotification(sbn: android.service.notification.StatusBarNotification?): Boolean {
        val n = sbn?.notification ?: return false
        if (n.category == Notification.CATEGORY_TRANSPORT) return true
        return n.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
    }

    override fun onNotificationPosted(sbn: android.service.notification.StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (!isMediaNotification(sbn)) return
        VinylWidgetProvider.syncFromSystem(this)
        TurntableWidgetProvider.syncFromSystem(this)
    }

    override fun onNotificationRemoved(sbn: android.service.notification.StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (!isMediaNotification(sbn)) return
        VinylWidgetProvider.syncFromSystem(this)
        TurntableWidgetProvider.syncFromSystem(this)
    }

    companion object {
        @Volatile
        var instance: MediaNotificationListener? = null
            private set

        fun getNotificationArt(
            context: Context,
            packageName: String?,
            expectedTitle: String
        ): Bitmap? {
            val service = instance ?: return null
            val active = try {
                service.activeNotifications
            } catch (_: Exception) {
                return null
            } ?: return null

            val candidates = active.filter { sbn ->
                (packageName == null || sbn.packageName == packageName) &&
                        sbn.notification.getLargeIcon() != null
            }
            if (candidates.isEmpty()) return null

            // 優先比對曲名相符的通知；若 YT Music 等 App 通知標題格式略有差異，則退回同 App 的媒體通知
            val matched = candidates.firstOrNull { sbn ->
                val notifTitle = sbn.notification.extras
                    .getCharSequence(Notification.EXTRA_TITLE)
                    ?.toString()
                    ?.trim()
                if (notifTitle.isNullOrEmpty() || expectedTitle.isBlank()) {
                    false
                } else {
                    notifTitle.equals(expectedTitle, ignoreCase = true) ||
                            notifTitle.contains(expectedTitle, ignoreCase = true) ||
                            expectedTitle.contains(notifTitle, ignoreCase = true)
                }
            } ?: candidates.firstOrNull { sbn ->
                sbn.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
                        sbn.notification.category == Notification.CATEGORY_TRANSPORT
            } ?: return null

            val icon = matched.notification.getLargeIcon() ?: return null
            val drawable = try {
                icon.loadDrawable(context)
            } catch (_: Exception) {
                null
            } ?: return null

            return AlbumArtLoader.drawableToBitmap(drawable)
        }
    }
}

/**
 * 四層備援封面抓取與獨立像素快取管理器（避免系統回收原始 Bitmap 造成畫面變黑）
 */
object AlbumArtLoader {

    private val memoryCache = object : LruCache<String, CachedArt>(32) {}

    fun get(trackKey: String): CachedArt? {
        val cached = memoryCache.get(trackKey)
        return if (cached != null && !cached.bitmap.isRecycled) cached else null
    }

    fun put(trackKey: String, rawBitmap: Bitmap?): CachedArt? {
        if (trackKey.isBlank()) return null
        val owned = toSafeOwnedBitmap(rawBitmap) ?: return null
        val entry = CachedArt(owned, owned.asImageBitmap())
        memoryCache.put(trackKey, entry)
        return entry
    }

    fun extractInlineBitmap(meta: MediaMetadata?): Bitmap? {
        if (meta == null) return null
        return meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    }

    fun extractArtUri(meta: MediaMetadata?): String? {
        if (meta == null) return null
        return meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)?.takeIf { it.isNotBlank() }
            ?: meta.getString(MediaMetadata.METADATA_KEY_ART_URI)?.takeIf { it.isNotBlank() }
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)?.takeIf { it.isNotBlank() }
    }

    fun resolve(
        context: Context,
        trackKey: String,
        expectedTitle: String,
        controller: MediaController?,
        artUri: String?,
        sourcePackage: String?
    ): CachedArt? {
        get(trackKey)?.let { return it }

        val freshMeta = try {
            controller?.metadata
        } catch (_: Exception) {
            null
        }

        extractInlineBitmap(freshMeta)?.let { raw ->
            put(trackKey, raw)?.let { return it }
        }

        MediaNotificationListener.getNotificationArt(context, sourcePackage, expectedTitle)?.let { raw ->
            put(trackKey, raw)?.let { return it }
        }

        val resolvedUri = artUri ?: extractArtUri(freshMeta)
        if (!resolvedUri.isNullOrBlank()) {
            loadFromUri(context, resolvedUri)?.let { raw ->
                put(trackKey, raw)?.let { return it }
            }
        }

        return null
    }

    private fun loadFromUri(context: Context, uriString: String): Bitmap? {
        return try {
            if (uriString.startsWith("http://", ignoreCase = true) ||
                uriString.startsWith("https://", ignoreCase = true)
            ) {
                val conn = (URL(uriString).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    instanceFollowRedirects = true
                    doInput = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    } else {
                        null
                    }
                } finally {
                    conn.disconnect()
                }
            } else {
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use {
                    BitmapFactory.decodeStream(it)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun drawableToBitmap(drawable: Drawable): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 512
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 512
        val maxSide = 720
        val scale = if (maxOf(w, h) > maxSide) maxSide.toFloat() / maxOf(w, h).toFloat() else 1f
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    /**
     * 確保產出獨立擁有、不可被外部回收的 ARGB_8888 軟體 Bitmap
     */
    private fun toSafeOwnedBitmap(src: Bitmap?): Bitmap? {
        if (src == null || src.isRecycled || src.width <= 0 || src.height <= 0) return null
        val software = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            src.config == Bitmap.Config.HARDWARE
        ) {
            src.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        } else {
            src
        }

        val maxSide = 720
        return if (software.width > maxSide || software.height > maxSide) {
            val ratio = maxSide.toFloat() / maxOf(software.width, software.height).toFloat()
            val targetW = (software.width * ratio).toInt().coerceAtLeast(1)
            val targetH = (software.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(software, targetW, targetH, true)
        } else if (software === src) {
            software.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            software
        }
    }
}