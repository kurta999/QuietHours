package com.kurta999.quietsim;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;
import android.telecom.Call;

final class IncomingRinger {
    private static final AudioAttributes ATTRIBUTES = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();

    private final Context context;
    private Call ringingCall;
    private Ringtone ringtone;
    private Vibrator vibrator;

    IncomingRinger(Context context) {
        this.context = context;
    }

    void update(Call call) {
        if (call == ringingCall) {
            return;
        }
        stop();
        if (call == null || !canRing(call)) {
            return;
        }
        ringingCall = call;
        int mode = context.getSystemService(AudioManager.class).getRingerMode();
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            Uri sound = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE);
            if (sound != null) {
                ringtone = RingtoneManager.getRingtone(context, sound);
                if (ringtone != null) {
                    ringtone.setAudioAttributes(ATTRIBUTES);
                    ringtone.setLooping(true);
                    ringtone.play();
                }
            }
        }
        boolean vibrateWhenRinging = Settings.System.getInt(context.getContentResolver(),
                Settings.System.VIBRATE_WHEN_RINGING, 0) != 0;
        if (mode == AudioManager.RINGER_MODE_VIBRATE
                || (mode == AudioManager.RINGER_MODE_NORMAL && vibrateWhenRinging)) {
            vibrator = defaultVibrator();
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 500, 1000}, 0),
                        ATTRIBUTES);
            }
        }
    }

    private boolean canRing(Call call) {
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        int filter = notifications.getCurrentInterruptionFilter();
        if (filter == NotificationManager.INTERRUPTION_FILTER_ALL
                || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
            return true;
        }
        Uri handle = call.getDetails().getHandle();
        if (Build.VERSION.SDK_INT >= 33 && handle != null && "tel".equals(handle.getScheme())) {
            try {
                return notifications.matchesCallFilter(handle);
            } catch (SecurityException ignored) {
                // Honor Do Not Disturb when contact matching is unavailable.
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private Vibrator defaultVibrator() {
        if (Build.VERSION.SDK_INT >= 31) {
            return context.getSystemService(VibratorManager.class).getDefaultVibrator();
        }
        return context.getSystemService(Vibrator.class);
    }

    private void stop() {
        if (ringtone != null) {
            ringtone.stop();
            ringtone = null;
        }
        if (vibrator != null) {
            vibrator.cancel();
            vibrator = null;
        }
        ringingCall = null;
    }
}
