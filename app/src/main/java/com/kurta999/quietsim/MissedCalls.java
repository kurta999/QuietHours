package com.kurta999.quietsim;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telecom.TelecomManager;

public final class MissedCalls extends BroadcastReceiver {
    static final String OPEN_RECENTS = "com.kurta999.quietsim.OPEN_RECENTS";
    private static final String CHANNEL = "missed_calls";
    private static final int ID = -1;

    @Override public void onReceive(Context context, Intent intent) {
        if (!TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION.equals(intent.getAction())
                || !PhoneSettings.isDefaultPhone(context)) {
            return;
        }
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        if (intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 1) == 0) {
            notifications.cancel(ID);
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Missed calls",
                NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        channel.enableVibration(false);
        notifications.createNotificationChannel(channel);
        Intent recents = new Intent(context, MainActivity.class).setAction(OPEN_RECENTS)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(context, 0, recents, PendingIntent.FLAG_IMMUTABLE);
        notifications.notify(ID, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_call)
                .setContentTitle("Missed call")
                .setContentText("View recent calls")
                .setContentIntent(open)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build());
    }

    static void clear(Context context) {
        context.getSystemService(NotificationManager.class).cancel(ID);
    }
}
