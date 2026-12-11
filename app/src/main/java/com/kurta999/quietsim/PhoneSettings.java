package com.kurta999.quietsim;

import android.Manifest;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.telecom.PhoneAccountHandle;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import java.time.LocalTime;
import java.util.List;

final class PhoneSettings {
    static QuietHours read(Context context) {
        SharedPreferences prefs = preferences(context);
        return new QuietHours(
                prefs.getBoolean("enabled", false),
                prefs.getInt("sim_slot", 1),
                LocalTime.ofSecondOfDay(prefs.getInt("start_minute", 22 * 60) * 60L),
                LocalTime.ofSecondOfDay(prefs.getInt("end_minute", 7 * 60) * 60L));
    }

    static void save(Context context, QuietHours hours) {
        preferences(context).edit()
                .putBoolean("enabled", hours.enabled())
                .putInt("sim_slot", hours.simSlot())
                .putInt("start_minute", minuteOfDay(hours.start()))
                .putInt("end_minute", minuteOfDay(hours.end()))
                .apply();
    }

    static boolean autoReplyEnabled(Context context) {
        return preferences(context).getBoolean("auto_reply_sms", false);
    }

    static void setAutoReplyEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean("auto_reply_sms", enabled).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("quiet_hours", Context.MODE_PRIVATE);
    }

    private static int minuteOfDay(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
    }

    static boolean hasPermission(Context context, String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean isDefaultPhone(Context context) {
        return context.getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_DIALER);
    }

    static List<SubscriptionInfo> activeSubscriptions(Context context) {
        if (!hasPermission(context, Manifest.permission.READ_PHONE_STATE)) {
            return List.of();
        }
        try {
            List<SubscriptionInfo> subscriptions = context.getSystemService(SubscriptionManager.class)
                    .getActiveSubscriptionInfoList();
            return subscriptions == null ? List.of() : subscriptions;
        } catch (SecurityException | UnsupportedOperationException ignored) {
            return List.of();
        }
    }

    static int simSlot(Context context, PhoneAccountHandle account) {
        SubscriptionInfo subscription = subscriptionForAccount(context, account);
        return subscription == null ? SubscriptionManager.INVALID_SIM_SLOT_INDEX
                : subscription.getSimSlotIndex();
    }

    static SubscriptionInfo subscriptionForAccount(Context context, PhoneAccountHandle account) {
        if (account == null || !hasPermission(context, Manifest.permission.READ_PHONE_STATE)) {
            return null;
        }
        try {
            int subscriptionId = context.getSystemService(TelephonyManager.class)
                    .getSubscriptionId(account);
            for (SubscriptionInfo subscription : activeSubscriptions(context)) {
                if (subscription.getSubscriptionId() == subscriptionId) {
                    return subscription;
                }
            }
        } catch (SecurityException | UnsupportedOperationException ignored) {
            // Leave calls audible when Android cannot identify the receiving SIM.
        }
        return null;
    }

    static String simLabel(int slot) {
        return "SIM " + (slot + 1);
    }

    private PhoneSettings() {}
}
