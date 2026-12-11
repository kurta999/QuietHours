package com.kurta999.quietsim;

import static com.kurta999.quietsim.PhoneUi.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings("deprecation")
public final class CallActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int selectedId = -1;
    private boolean showKeypad;
    private Call toneCall;
    private final Runnable stopTone = () -> {
        if (toneCall != null) {
            toneCall.stopDtmfTone();
            toneCall = null;
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        applyIntent(getIntent());
        if (state != null) {
            selectedId = state.getInt(CallActions.CALL_ID, selectedId);
            showKeypad = state.getBoolean(CallActions.SHOW_KEYPAD, showKeypad);
        }
    }

    @Override public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyIntent(intent);
        render();
    }

    private void applyIntent(Intent intent) {
        selectedId = intent.getIntExtra(CallActions.CALL_ID, -1);
        showKeypad = intent.getBooleanExtra(CallActions.SHOW_KEYPAD, false);
    }

    @Override public void onStart() {
        super.onStart();
        QuietInCallService.setUiListener(this::render);
        render();
    }

    @Override public void onStop() {
        QuietInCallService.setUiListener(null);
        handler.removeCallbacks(stopTone);
        stopTone.run();
        super.onStop();
    }

    @Override public void onSaveInstanceState(Bundle state) {
        state.putInt(CallActions.CALL_ID, selectedId);
        state.putBoolean(CallActions.SHOW_KEYPAD, showKeypad);
        super.onSaveInstanceState(state);
    }

    private void render() {
        QuietInCallService service = QuietInCallService.current();
        List<QuietInCallService.Entry> calls = service == null ? List.of() : service.availableCalls();
        if (calls.isEmpty()) {
            finish();
            return;
        }
        QuietInCallService.Entry entry = preferredCall(calls);
        LinearLayout body = scrollBody(root(this));
        item(body, label(this, QuietInCallService.status(entry), 18, MINT, true));
        item(body, label(this, entry.displayName(), 34, WHITE, true));
        if (entry.slot >= 0) {
            item(body, label(this, PhoneSettings.simLabel(entry.slot), 16, MUTED, false));
        }
        if (entry.isRinging()) {
            LinearLayout actions = row(this);
            cell(actions, button(this, "Answer", MINT, () -> service.perform(entry.id, CallActions.ANSWER)));
            cell(actions, button(this, "Decline", RED, () -> service.perform(entry.id, CallActions.DECLINE)));
            item(body, actions);
        } else {
            showCallControls(body, service, entry);
        }
        for (QuietInCallService.Entry other : calls) {
            if (other != entry) {
                item(body, button(this, QuietInCallService.status(other) + " · " + other.displayName(),
                        PANEL, () -> {
                            selectedId = other.id;
                            showKeypad = false;
                            render();
                        }));
            }
        }
    }

    private QuietInCallService.Entry preferredCall(List<QuietInCallService.Entry> calls) {
        for (QuietInCallService.Entry entry : calls) {
            if (entry.id == selectedId) {
                return entry;
            }
        }
        for (QuietInCallService.Entry entry : calls) {
            if (entry.isRinging() && !entry.quiet) {
                return entry;
            }
        }
        for (QuietInCallService.Entry entry : calls) {
            if (entry.call.getState() == Call.STATE_ACTIVE) {
                return entry;
            }
        }
        return calls.get(0);
    }

    private void showCallControls(LinearLayout body, QuietInCallService service, QuietInCallService.Entry entry) {
        Call call = entry.call;
        int state = call.getState();
        if (state == Call.STATE_SELECT_PHONE_ACCOUNT) {
            showPhoneAccounts(body, call);
        } else {
            CallAudioState audio = service.getCallAudioState();
            if (audio != null) {
                LinearLayout controls = row(this);
                cell(controls, button(this, audio.isMuted() ? "Unmute" : "Mute", PANEL,
                        () -> service.setMuted(!audio.isMuted())));
                cell(controls, button(this, "Audio output", PANEL, () -> chooseAudio(service, audio)));
                item(body, controls);
            }
            if (state == Call.STATE_ACTIVE || state == Call.STATE_HOLDING) {
                showActiveControls(body, entry);
            }
        }
        item(body, button(this, "Hang up", RED, () -> service.perform(entry.id, CallActions.HANG_UP)));
    }

    private void showActiveControls(LinearLayout body, QuietInCallService.Entry entry) {
        Call call = entry.call;
        boolean held = call.getState() == Call.STATE_HOLDING;
        LinearLayout controls = row(this);
        if (held || call.getDetails().can(Call.Details.CAPABILITY_HOLD)) {
            cell(controls, button(this, held ? "Resume" : "Hold", PANEL,
                    held ? call::unhold : call::hold));
        }
        if (!held) {
            cell(controls, button(this, showKeypad ? "Hide keypad" : "Keypad", PANEL, () -> {
                selectedId = entry.id;
                showKeypad = !showKeypad;
                render();
            }));
        }
        if (controls.getChildCount() > 0) {
            item(body, controls);
        }
        if (showKeypad && !held) {
            keypad(body, digit -> playTone(call, digit), null);
        }
        if (!call.getConferenceableCalls().isEmpty()) {
            item(body, button(this, "Merge calls", PANEL,
                    () -> call.conference(call.getConferenceableCalls().get(0))));
        } else if (call.getDetails().can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) {
            item(body, button(this, "Merge calls", PANEL, call::mergeConference));
        }
        if (call.getDetails().can(Call.Details.CAPABILITY_SWAP_CONFERENCE)) {
            item(body, button(this, "Swap calls", PANEL, call::swapConference));
        }
    }

    private void playTone(Call call, char digit) {
        handler.removeCallbacks(stopTone);
        stopTone.run();
        call.playDtmfTone(digit);
        toneCall = call;
        handler.postDelayed(stopTone, 150);
    }

    private void showPhoneAccounts(LinearLayout body, Call call) {
        TelecomManager telecom = getSystemService(TelecomManager.class);
        Bundle extras = call.getDetails().getExtras();
        List<PhoneAccountHandle> accounts = extras == null ? null
                : extras.getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS);
        if (accounts == null || accounts.isEmpty()) {
            try {
                accounts = telecom.getCallCapablePhoneAccounts();
            } catch (SecurityException ignored) {
                accounts = List.of();
            }
        }
        for (PhoneAccountHandle account : accounts) {
            PhoneAccount info = telecom.getPhoneAccount(account);
            int slot = PhoneSettings.simSlot(this, account);
            String name = slot >= 0 ? PhoneSettings.simLabel(slot) : "Phone account";
            if (info != null && info.getLabel() != null) {
                name += " · " + info.getLabel();
            }
            item(body, button(this, name, MINT, () -> call.phoneAccountSelected(account, false)));
        }
        if (accounts.isEmpty()) {
            item(body, label(this, "No SIM is available for this call.", 16, MUTED, false));
        }
    }

    private void chooseAudio(QuietInCallService service, CallAudioState audio) {
        List<String> names = new ArrayList<>();
        List<Integer> routes = new ArrayList<>();
        int[] supportedRoutes = {CallAudioState.ROUTE_EARPIECE, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_BLUETOOTH, CallAudioState.ROUTE_SPEAKER};
        String[] routeNames = {"Phone earpiece", "Wired headset", "Bluetooth", "Speaker"};
        for (int i = 0; i < supportedRoutes.length; i++) {
            if ((audio.getSupportedRouteMask() & supportedRoutes[i]) != 0) {
                names.add(routeNames[i]);
                routes.add(supportedRoutes[i]);
            }
        }
        new AlertDialog.Builder(this).setTitle("Audio output")
                .setSingleChoiceItems(names.toArray(new String[0]), routes.indexOf(audio.getRoute()),
                        (dialog, selected) -> {
                            service.setAudioRoute(routes.get(selected));
                            dialog.dismiss();
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
