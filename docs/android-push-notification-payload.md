# Nation Nums Android push-notification payload

The Android app now renders custom notifications from the Firebase Messaging service. To guarantee the same rendering while the app is open, in the background, or fully closed, the sender must send a **high-priority DATA-ONLY FCM message**. Do not include the top-level FCM `notification` object: Android/Firebase may display that automatically in the background without invoking the app's custom image/deep-link/persistence renderer.

## Required FCM shape

```json
{
  "message": {
    "token": "<registered-device-token>",
    "android": {
      "priority": "HIGH"
    },
    "data": {
      "title": "Nation Nums",
      "body": "Your order update is ready.",
      "image_url": "https://<your-admin-upload-storage-host>/<exact-uploaded-image>",
      "url": "https://nation-nums.base44.app/orders/123",
      "type": "order",
      "notification_id": "order-123-update-1"
    }
  }
}
```

All values in `data` must be strings. The image URL must point to the exact image selected/uploaded by the admin for that notification. Supported image keys, in precedence order, are `image_url`, `image`, `banner_image`, and `notification_image`. The app downloads HTTPS images only, accepts image content types, limits downloads to 5 MB, and safely falls back to a text notification if the image cannot be downloaded or decoded.

## Persistent / non-swipeable important notifications

Set one of the following data flags to the string `"true"` for notifications that should remain ongoing:

- `persistent`
- `ongoing`
- `sticky`

Alternatively set `dismissible` to `"false"`. Use this only for genuinely ongoing important notices; normal announcements remain dismissible. Android marks these notifications as ongoing, which prevents ordinary swipe dismissal on supported Android versions. The user, Android system, or notification settings may still remove or disable them; no app can guarantee an absolutely permanent notification.

## Deep links and fallback

- `url` (or `deep_link` / `link`) may be an absolute HTTPS URL on `nation-nums.base44.app` or a same-site relative path such as `/orders/123`.
- `type` (or `notification_type`) fallback routing: `sms` / `order` / `number` → orders; `wallet` / `deposit` / `payment` → wallet; `security` / `account` → profile; otherwise notifications.
- External hosts are rejected and never opened as in-app destinations.

## Platform limitations and setup

- Android 13+ requires the user to grant notification permission. If permission is denied or notifications are disabled for the app/channel, Android will not display the notification.
- The notification channel uses high importance to support heads-up banners, but the user can lower its importance or disable it in Android settings.
- Persistent notifications are ongoing rather than truly impossible to dismiss; Android retains system-level controls.
- High-priority data messages should be reserved for time-sensitive, user-visible updates and must comply with Firebase delivery/priority policy.
- The app retains the existing Firebase project, registration-token flow, application ID, and release signing configuration.
