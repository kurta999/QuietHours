package com.kurta999.quietsim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class CallActions extends BroadcastReceiver {
    static final String ANSWER = "answer";
    static final String DECLINE = "decline";
    static final String HANG_UP = "hang_up";
    static final String CALL_ID = "call_id";
    static final String SHOW_KEYPAD = "show_keypad";

    @Override public void onReceive(Context context, Intent intent) {
        QuietInCallService service = QuietInCallService.current();
        if (service != null) {
            service.perform(intent.getIntExtra(CALL_ID, -1), intent.getAction());
        }
    }
}
