package com.nationnums.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Displays Nation Nums FCM messages consistently across app states.
 * Foreground messages are rendered here with BigPictureStyle / BigTextStyle.
 * Background and terminated-app messages are rendered by Firebase/Android
 * from the matching notification + android.notification payload blocks.
 */
class NationNumsFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FCM_TOKEN, token)
            .apply()
        AndroidPushRegistration(applicationContext, Base44SessionStore(applicationContext)).register(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val title = message.notification?.title
            ?: data["title"]
            ?: data["notification_title"]
            ?: "Nation Nums"
        val body = message.notification?.body
            ?: data["body"]
            ?: data["message"]
            ?: data["notification_body"]
            ?: return

        // The image URL must be the exact image URL stored with the admin-created
        // notification. Do not substitute a generic app/banner image.
        val imageUrl = message.notification?.imageUrl?.toString()
            ?: data["image_url"]
            ?: data["image"]
            ?: data["banner_image"]
            ?: data["notification_image"]

        val bitmap = imageUrl?.let(::downloadNotificationImage)
        showNotification(title, body, data, bitmap)
    }

    private fun showNotification(
        title: String,
        body: String,
        data: Map<String, String>,
        image: Bitmap?
    ) {
        createNotificationChannels(this)
        val banner = isBanner(data)
        val channelId = if (banner) CHANNEL_ID else NORMAL_CHANNEL_ID

        val destination = NativeNotificationRoutes.destination(
            data["url"] ?: data["deep_link"] ?: data["link"],
            data["type"] ?: data["notification_type"]
        )
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, MainActivity::class.java)
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        launchIntent.putExtra("notification_destination", destination)

        val notificationId = data["notification_id"]?.hashCode()
            ?: data["id"]?.hashCode()
            ?: (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val persistent = isPersistent(data)
        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(
                if (image != null) {
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(image)
                        .setSummaryText(body)
                } else {
                    NotificationCompat.BigTextStyle().bigText(body)
                }
            )
            .setPriority(if (banner) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (persistent) NotificationCompat.CATEGORY_SERVICE else NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(!persistent)
            .setOngoing(persistent)
            .setOnlyAlertOnce(persistent)
            .setContentIntent(pendingIntent)

        if (image != null) builder.setLargeIcon(image)

        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return

        NotificationManagerCompat.from(this).notify(notificationId, builder.build())
    }

    /**
     * Supports explicit admin flags such as persistent=true, ongoing=true,
     * sticky=true, or dismissible=false. Ordinary announcements remain
     * dismissible. Android/system settings can still remove any notification.
     */
    private fun isBanner(data: Map<String, String>): Boolean =
        data["banner"]?.trim()?.lowercase()?.let {
            it in setOf("1", "true", "yes", "on")
        } ?: true

    private fun isPersistent(data: Map<String, String>): Boolean {
        fun enabled(key: String): Boolean =
            data[key]?.trim()?.lowercase() in setOf("true", "1", "yes", "on")
        return enabled("persistent") ||
            enabled("ongoing") ||
            enabled("sticky") ||
            (data["dismissible"]?.trim()?.lowercase()?.let { it in setOf("false", "0", "no", "off") } == true)
    }

    /**
     * Download only HTTPS images, cap the response size, and sample large
     * uploads before decoding so a high-resolution admin banner cannot exhaust
     * the app process memory.
     */
    private fun downloadNotificationImage(imageUrl: String): Bitmap? {
        val parsed = runCatching { URL(imageUrl) }.getOrNull() ?: return null
        if (!parsed.protocol.equals("https", ignoreCase = true)) return null

        val connection = runCatching { parsed.openConnection() as HttpURLConnection }.getOrNull()
            ?: return null
        return try {
            connection.instanceFollowRedirects = true
            connection.connectTimeout = IMAGE_CONNECT_TIMEOUT_MS
            connection.readTimeout = IMAGE_READ_TIMEOUT_MS
            connection.setRequestProperty("Accept", "image/*")
            connection.connect()

            if (!connection.url.protocol.equals("https", ignoreCase = true)) return null
            if (!connection.contentType.orEmpty().lowercase().startsWith("image/")) return null
            val declaredLength = connection.contentLength
            if (declaredLength > MAX_IMAGE_BYTES) return null

            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_IMAGE_BYTES) return null
                    output.write(buffer, 0, count)
                }
            }
            val bytes = output.toByteArray()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (bounds.outWidth / sample > MAX_IMAGE_DIMENSION ||
                bounds.outHeight / sample > MAX_IMAGE_DIMENSION
            ) sample *= 2

            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val PREFS = "nation_nums_push"
        const val KEY_FCM_TOKEN = "fcm_registration_token"
        const val CHANNEL_ID = "nation_nums_updates_v2"
        const val NORMAL_CHANNEL_ID = "nation_nums_updates_normal_v1"
        private const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        private const val MAX_IMAGE_DIMENSION = 1280
        private const val IMAGE_CONNECT_TIMEOUT_MS = 5_000
        private const val IMAGE_READ_TIMEOUT_MS = 8_000

        // Create both channels at app startup, before an FCM notification is
        // received while the app is backgrounded or terminated. FCM uses these
        // IDs directly and Android requires the channels to exist in advance.
        fun createNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val highChannel = NotificationChannel(
                CHANNEL_ID,
                "Nation Nums banner notifications",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Important Nation Nums alerts that may appear as heads-up banners"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
            val normalChannel = NotificationChannel(
                NORMAL_CHANNEL_ID,
                "Nation Nums standard notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Standard Nation Nums updates without a heads-up banner"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
            manager.createNotificationChannel(highChannel)
            manager.createNotificationChannel(normalChannel)
        }
    }
}
