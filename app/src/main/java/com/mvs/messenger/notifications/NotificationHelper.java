package com.mvs.messenger.notifications;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.mvs.messenger.R;
import com.mvs.messenger.ui.chat.ChatActivity;

/**
 * Local notifications for incoming messages.
 *
 * Deliberate choice: the notification names the sender but never shows the
 * message text, even though the app could decrypt it. A notification is rendered
 * by the system UI and visible on a locked screen, so putting plaintext there
 * would undo part of what the encryption is for. WhatsApp and Signal both offer
 * exactly this as a privacy setting; here it is simply the default.
 *
 * Known limitation: these notifications require the app process to be alive,
 * because the WebSocket lives inside it. Waking a killed app needs a push
 * service such as FCM, which would mean a Firebase project and a server-side
 * push integration.
 */
public class NotificationHelper {

    private static final String CHANNEL_ID = "mvs_messages";

    private final Context context;

    public NotificationHelper(Context context) {
        this.context = context.getApplicationContext();
    }

    public void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(context.getString(R.string.notification_channel_description));
        channel.enableVibration(true);

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }
    }

    public void showNewMessage(Long senderId, String senderName, boolean isImage) {
        if (senderId == null) {
            return;
        }

        String title = senderName != null && !senderName.isEmpty()
                ? senderName
                : context.getString(R.string.notification_unknown_sender);

        String body = context.getString(isImage
                ? R.string.notification_body_image
                : R.string.notification_body_text);

        Intent openChat = ChatActivity.intent(context, senderId, title);
        openChat.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                senderId.intValue(),          // unique per sender, so intents do not collide
                openChat,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build();

        try {
            // One notification per sender: a new message replaces the previous
            // one from the same person instead of stacking up
            NotificationManagerCompat.from(context).notify(senderId.intValue(), notification);
        } catch (SecurityException e) {
            // The user declined the notification permission. Nothing to do —
            // the in-app unread badge still conveys the same information.
        }
    }

    public void cancelFor(long senderId) {
        NotificationManagerCompat.from(context).cancel((int) senderId);
    }
}
