# Nation Nums Android and browser push-notification payloads

The admin push composer stores the exact uploaded image URL with each message and forwards that same URL through the delivery pipeline. The Android and browser channels use slightly different FCM message shapes so each platform can render notifications correctly in every app state.

## Android: notification + data message

The Android sender intentionally includes both a top-level FCM `notification` block and a `data` block:

- When Nation Nums is foregrounded, Firebase calls the native `FirebaseMessagingService`; the app uses the data/image values to render a BigPictureStyle notification, or BigTextStyle when no image is attached.
- When the app is backgrounded or terminated, Firebase/Android displays the notification block itself. The Android channel, image, sticky setting and tag are supplied in `android.notification`.
- The data block carries the safe in-app destination and presentation flags. When the user taps the system-rendered notification, Android passes these data values to the launch intent and the app opens the matching Nation Nums page.

Example (all `data` values are strings):

```json
{
  "message": {
    "token": "<registered-android-device-token>",
    "notification": {
      "title": "Nation Nums",
      "body": "Your order update is ready.",
      "image": "https://<admin-upload-storage-host>/<exact-uploaded-image>"
    },
    "android": {
      "priority": "HIGH",
      "ttl": "86400s",
      "notification": {
        "channel_id": "nation_nums_updates_v2",
        "tag": "nation-nums",
        "image": "https://<admin-upload-storage-host>/<exact-uploaded-image>",
        "notification_priority": "PRIORITY_MAX",
        "sticky": true
      }
    },
    "data": {
      "title": "Nation Nums",
      "body": "Your order update is ready.",
      "type": "order",
      "url": "https://nation-nums.base44.app/orders/123",
      "tag": "nation-nums",
      "style": "big_picture",
      "banner": "1",
      "sticky": "1",
      "ongoing": "1",
      "image": "https://<admin-upload-storage-host>/<exact-uploaded-image>"
    }
  }
}
```

The actual sender chooses `android.notification.channel_id` based on the admin's Banner peek setting:

- Banner peek on: `nation_nums_updates_v2` (high importance).
- Banner peek off: `nation_nums_updates_normal_v1` (default importance).

The Android app creates both channels at startup, before a background/closed-app FCM message can arrive. Android users can still lower or disable channel importance in system settings.

The same exact uploaded image URL is passed in `notification.image`, `android.notification.image`, and `data.image`. Supported fallback data keys are `image_url`, `banner_image`, and `notification_image`. The native app accepts HTTPS images only, caps downloads at 5 MB, samples large images before decoding, and falls back to text if an image cannot be downloaded or decoded.

## Persistent / non-swipeable Android notices

The admin's Keep on screen option sets both:

- `android.notification.sticky: true` for Firebase's system-rendered background/terminated notification.
- `data.sticky: "1"` and `data.ongoing: "1"` so the native foreground renderer sets the notification as ongoing.

Leave this off for ordinary messages. Android's OS, notification settings, or the user may still control or remove notifications; no app can promise an absolutely permanent alert.

## Browser push

Browser push uses a data-only FCM message so the Nation Nums service worker, rather than Firebase's automatic notification display, renders the image/title/body and handles the tap destination. The website also has a foreground listener so browser alerts are displayed while the site is open. Browser persistence is subject to browser and operating-system notification controls.

## Tap destination and permissions

- Android `data.url` accepts an absolute HTTPS URL on `nation-nums.base44.app` or a same-site relative path. External hosts are rejected.
- Android 13+ requires the user to grant notification permission. If permission is denied or the app/channel is disabled, Android will not display the alert.
- High-importance channels support heads-up banners, but users can change channel importance in Android settings.
- The app keeps the existing package ID `com.base44.nationnums`, Firebase project/token registration, and production release signing configuration.
