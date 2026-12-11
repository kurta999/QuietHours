package com.kurta999.quietsim;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.TelecomManager;
import android.telephony.PhoneNumberUtils;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

final class AutoReplySms {
    private static final ExecutorService SENDER = Executors.newSingleThreadExecutor();
    private static final DateTimeFormatter REPLY_TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final long COOLDOWN_MILLIS = TimeUnit.HOURS.toMillis(24);

    static String message(QuietHours schedule) {
        return "I'm not working right now. Call me between "
                + schedule.end().format(REPLY_TIME) + " and " + schedule.start().format(REPLY_TIME) + ".";
    }

    static boolean enqueue(Context context, SubscriptionInfo subscription, Call.Details details,
                           QuietHours schedule) {
        if (subscription == null || !PhoneSettings.autoReplyEnabled(context)
                || !PhoneSettings.hasPermission(context, Manifest.permission.SEND_SMS)
                || details.getCallDirection() != Call.Details.DIRECTION_INCOMING
                || details.getHandlePresentation() != TelecomManager.PRESENTATION_ALLOWED) {
            return false;
        }
        Uri handle = details.getHandle();
        if (handle == null || !"tel".equals(handle.getScheme())) {
            return false;
        }
        String number = recipientNumber(handle.getSchemeSpecificPart());
        int subscriptionId = subscription.getSubscriptionId();
        if (number == null || !SubscriptionManager.isValidSubscriptionId(subscriptionId)) {
            return false;
        }
        Context app = context.getApplicationContext();
        SENDER.execute(() -> send(app, subscriptionId, subscription.getCountryIso(), number, schedule));
        return true;
    }

    static String recipientNumber(String address) {
        if (address == null) {
            return null;
        }
        String number = address.replaceAll("[ ().-]", "");
        return number.matches("\\+?[0-9]{7,15}") ? number : null;
    }

    private static void send(Context context, int subscriptionId, String country, String number,
                             QuietHours schedule) {
        if (!PhoneSettings.autoReplyEnabled(context)
                || !PhoneSettings.hasPermission(context, Manifest.permission.SEND_SMS)
                || !PhoneSettings.isDefaultPhone(context)
                || !PhoneSettings.read(context).equals(schedule)
                || PhoneSettings.activeSubscriptions(context).stream().noneMatch(sim ->
                    sim.getSubscriptionId() == subscriptionId && sim.getSimSlotIndex() == schedule.simSlot())) {
            return;
        }
        String international = country == null || country.isEmpty() ? null
                : PhoneNumberUtils.formatNumberToE164(number, country.toUpperCase(Locale.ROOT));
        String key = cooldownKey(subscriptionId, international == null ? number : international);
        SharedPreferences recent = context.getSharedPreferences("auto_reply_cooldown", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long cutoff = now - COOLDOWN_MILLIS;
        if (recent.getLong(key, 0) > cutoff) {
            return;
        }
        SharedPreferences.Editor edit = recent.edit();
        for (Map.Entry<String, ?> record : recent.getAll().entrySet()) {
            if (record.getValue() instanceof Long timestamp && timestamp <= cutoff) {
                edit.remove(record.getKey());
            }
        }
        // Reserve before handing off to Android so process restarts cannot submit the same reply twice.
        if (!edit.putLong(key, now).commit()) {
            return;
        }
        try {
            manager(context, subscriptionId).sendTextMessage(number, null, message(schedule), null, null);
        } catch (SecurityException | IllegalArgumentException | UnsupportedOperationException error) {
            recent.edit().remove(key).apply();
            Log.w("QuietSimSms", "Unable to submit the quiet-hours SMS");
        }
    }

    @SuppressWarnings("deprecation")
    private static SmsManager manager(Context context, int subscriptionId) {
        if (Build.VERSION.SDK_INT >= 31) {
            SmsManager manager = context.getSystemService(SmsManager.class);
            if (manager == null) {
                throw new UnsupportedOperationException("SMS is unavailable");
            }
            return manager.createForSubscriptionId(subscriptionId);
        }
        return SmsManager.getSmsManagerForSubscriptionId(subscriptionId);
    }

    private static String cooldownKey(int subscriptionId, String number) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((subscriptionId + ":" + number).getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(digest, Base64.NO_WRAP);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 unavailable", error);
        }
    }

    private AutoReplySms() {}
}
