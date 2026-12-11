package com.kurta999.quietsim;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CallLog;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class CallHistory {
    record Row(String name, String number, int type, long date, int simSlot) {}

    static List<Row> load(Context context) {
        Map<String, Integer> slotsByAccount = new HashMap<>();
        try {
            for (PhoneAccountHandle account : context.getSystemService(TelecomManager.class)
                    .getCallCapablePhoneAccounts()) {
                slotsByAccount.put(accountKey(account.getComponentName().flattenToString(), account.getId()),
                        PhoneSettings.simSlot(context, account));
            }
        } catch (SecurityException ignored) {
            // Call history can still be displayed without SIM labels.
        }

        Uri recent = CallLog.Calls.CONTENT_URI.buildUpon()
                .appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, "50").build();
        String[] columns = {CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE,
                CallLog.Calls.DATE, CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
                CallLog.Calls.PHONE_ACCOUNT_ID, CallLog.Calls.NUMBER_PRESENTATION};
        List<Row> result = new ArrayList<>();
        try (Cursor cursor = context.getContentResolver()
                .query(recent, columns, null, null, CallLog.Calls.DEFAULT_SORT_ORDER)) {
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    boolean visible = cursor.getInt(6) == CallLog.Calls.PRESENTATION_ALLOWED;
                    String account = accountKey(cursor.getString(4), cursor.getString(5));
                    result.add(new Row(visible ? cursor.getString(0) : null,
                            visible ? cursor.getString(1) : null, cursor.getInt(2), cursor.getLong(3),
                            slotsByAccount.getOrDefault(account, -1)));
                }
            }
        }
        return result;
    }

    private static String accountKey(String component, String id) {
        return component + ":" + id;
    }

    static String typeLabel(int type) {
        return switch (type) {
            case CallLog.Calls.INCOMING_TYPE -> "Incoming";
            case CallLog.Calls.OUTGOING_TYPE -> "Outgoing";
            case CallLog.Calls.MISSED_TYPE -> "Missed";
            case CallLog.Calls.REJECTED_TYPE -> "Declined";
            case CallLog.Calls.BLOCKED_TYPE -> "Blocked";
            case CallLog.Calls.VOICEMAIL_TYPE -> "Voicemail";
            default -> "Call";
        };
    }

    private CallHistory() {}
}
