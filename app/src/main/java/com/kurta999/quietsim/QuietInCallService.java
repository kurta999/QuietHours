package com.kurta999.quietsim;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.telephony.SubscriptionInfo;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@SuppressWarnings("deprecation")
public final class QuietInCallService extends InCallService {
    private static final String INCOMING = "incoming_calls";
    private static final String QUIET = "quiet_calls";
    private static final String ONGOING = "ongoing_calls";
    private static int nextId = (int) (SystemClock.elapsedRealtime() % 1_000_000_000);
    private static QuietInCallService instance;
    private static Runnable uiListener;

    private final Map<Integer, Entry> calls = new LinkedHashMap<>();
    private IncomingRinger ringer;
    private NotificationManager notifications;

    static final class Entry {
        final int id = ++nextId;
        final Call call;
        final QuietHours schedule;
        final LocalTime arrival = LocalTime.now();
        int slot = -1;
        boolean quiet;
        boolean manuallySilenced;
        boolean replyQueued;
        String notificationChannel;
        String notificationTitle;
        int notificationState = -1;

        Entry(Call call, QuietHours schedule) {
            this.call = call;
            this.schedule = schedule;
        }

        String displayName() {
            Call.Details details = call.getDetails();
            if (details.hasProperty(Call.Details.PROPERTY_CONFERENCE)) {
                return "Conference call";
            }
            if (details.getHandlePresentation() != TelecomManager.PRESENTATION_ALLOWED) {
                return "Private or unknown caller";
            }
            String name = details.getContactDisplayName();
            if (name == null || name.trim().isEmpty()) {
                name = details.getCallerDisplayName();
            }
            if (name != null && !name.trim().isEmpty()) {
                return name;
            }
            Uri handle = details.getHandle();
            return handle == null ? "Unknown caller" : handle.getSchemeSpecificPart();
        }

        boolean isRinging() {
            return call.getState() == Call.STATE_RINGING || call.getState() == Call.STATE_SIMULATED_RINGING;
        }

        boolean available() {
            return call.getState() != Call.STATE_DISCONNECTED && call.getParent() == null;
        }
    }

    private final Call.Callback callback = new Call.Callback() {
        @Override public void onStateChanged(Call call, int state) { refresh(); }
        @Override public void onDetailsChanged(Call call, Call.Details details) { refresh(); }
        @Override public void onParentChanged(Call call, Call parent) { refresh(); }
        @Override public void onConferenceableCallsChanged(Call call, List<Call> conferenceable) {
            notifyUi();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        ringer = new IncomingRinger(this);
        notifications = getSystemService(NotificationManager.class);
        createChannel(INCOMING, "Incoming calls", NotificationManager.IMPORTANCE_HIGH);
        createChannel(QUIET, "Quiet-hours calls", NotificationManager.IMPORTANCE_LOW);
        createChannel(ONGOING, "Ongoing calls", NotificationManager.IMPORTANCE_LOW);
    }

    private void createChannel(String id, String label, int importance) {
        NotificationChannel channel = new NotificationChannel(id, label, importance);
        channel.setSound(null, null);
        channel.enableVibration(false);
        notifications.createNotificationChannel(channel);
    }

    @Override public void onCallAdded(Call call) {
        Entry entry = new Entry(call, PhoneSettings.read(this));
        calls.put(entry.id, entry);
        call.registerCallback(callback);
        refresh();
        if (call.getDetails().getCallDirection() == Call.Details.DIRECTION_OUTGOING) {
            openCallScreen(entry.id, false);
        }
    }

    @Override public void onCallRemoved(Call call) {
        call.unregisterCallback(callback);
        calls.values().removeIf(entry -> {
            if (entry.call != call) {
                return false;
            }
            notifications.cancel(entry.id);
            return true;
        });
        refresh();
    }

    @Override public void onBringToForeground(boolean showDialpad) {
        openCallScreen(-1, showDialpad);
    }

    @Override public void onSilenceRinger() {
        for (Entry entry : calls.values()) {
            if (entry.isRinging()) {
                entry.manuallySilenced = true;
            }
        }
        refresh();
    }

    @Override public void onCallAudioStateChanged(CallAudioState audioState) {
        notifyUi();
    }

    @Override public void onDestroy() {
        for (Entry entry : calls.values()) {
            entry.call.unregisterCallback(callback);
            notifications.cancel(entry.id);
        }
        calls.clear();
        ringer.update(null);
        instance = null;
        notifyUi();
        super.onDestroy();
    }

    private void refresh() {
        Call audible = null;
        for (Entry entry : calls.values()) {
            if (entry.available()) {
                Call.Details details = entry.call.getDetails();
                SubscriptionInfo subscription = PhoneSettings.subscriptionForAccount(this, details.getAccountHandle());
                entry.slot = subscription == null ? -1 : subscription.getSimSlotIndex();
                entry.quiet = entry.isRinging() && entry.schedule.silences(entry.slot, entry.arrival);
                if (entry.quiet && !entry.replyQueued) {
                    entry.replyQueued = AutoReplySms.enqueue(this, subscription, details, entry.schedule);
                }
                if (audible == null && entry.isRinging() && !entry.quiet && !entry.manuallySilenced) {
                    audible = entry.call;
                }
            }
            updateNotification(entry);
        }
        ringer.update(audible);
        notifyUi();
    }

    private void updateNotification(Entry entry) {
        if (!entry.available()) {
            notifications.cancel(entry.id);
            entry.notificationChannel = null;
            return;
        }
        String channel = entry.isRinging() ? (entry.quiet ? QUIET : INCOMING) : ONGOING;
        String title = entry.displayName();
        int state = entry.call.getState();
        boolean changedChannel = !channel.equals(entry.notificationChannel);
        if (!changedChannel && state == entry.notificationState
                && Objects.equals(title, entry.notificationTitle)) {
            return;
        }
        if (changedChannel && entry.notificationChannel != null) {
            notifications.cancel(entry.id);
        }
        entry.notificationChannel = channel;
        entry.notificationTitle = title;
        entry.notificationState = state;
        PendingIntent open = PendingIntent.getActivity(this, entry.id, callIntent(entry.id, false),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder = new Notification.Builder(this, channel)
                .setSmallIcon(R.drawable.ic_call)
                .setContentIntent(open)
                .setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentTitle(title)
                .setContentText(status(entry))
                .setOnlyAlertOnce(true)
                .setOngoing(true);

        if (entry.isRinging()) {
            PendingIntent answer = action(entry.id, CallActions.ANSWER);
            PendingIntent decline = action(entry.id, CallActions.DECLINE);
            if (Build.VERSION.SDK_INT >= 31 && !entry.quiet) {
                builder.setStyle(Notification.CallStyle.forIncomingCall(person(title), decline, answer));
            } else {
                builder.addAction(new Notification.Action.Builder(null, "Decline", decline).build())
                        .addAction(new Notification.Action.Builder(null, "Answer", answer).build());
            }
            if (!entry.quiet && changedChannel
                    && (Build.VERSION.SDK_INT < 34 || notifications.canUseFullScreenIntent())) {
                builder.setFullScreenIntent(open, true);
            }
        } else {
            PendingIntent hangUp = action(entry.id, CallActions.HANG_UP);
            if (Build.VERSION.SDK_INT >= 31) {
                builder.setStyle(Notification.CallStyle.forOngoingCall(person(title), hangUp));
            } else {
                builder.addAction(new Notification.Action.Builder(null, "Hang up", hangUp).build());
            }
        }
        notifications.notify(entry.id, builder.build());
    }

    private static Person person(String title) {
        return new Person.Builder().setName(title).setImportant(true).build();
    }

    private PendingIntent action(int id, String action) {
        Intent intent = new Intent(this, CallActions.class).setAction(action)
                .putExtra(CallActions.CALL_ID, id);
        return PendingIntent.getBroadcast(this, id, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    void perform(int id, String action) {
        Entry entry = calls.get(id);
        if (entry == null || !entry.available()) {
            return;
        }
        if (entry.isRinging() && CallActions.ANSWER.equals(action)) {
            entry.call.answer(VideoProfile.STATE_AUDIO_ONLY);
            openCallScreen(id, false);
        } else if (entry.isRinging() && CallActions.DECLINE.equals(action)) {
            entry.call.reject(false, null);
        } else if (!entry.isRinging() && CallActions.HANG_UP.equals(action)) {
            entry.call.disconnect();
        }
    }

    Intent callIntent(int id, boolean showDialpad) {
        return new Intent(this, CallActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(CallActions.CALL_ID, id)
                .putExtra(CallActions.SHOW_KEYPAD, showDialpad);
    }

    private void openCallScreen(int id, boolean showDialpad) {
        startActivity(callIntent(id, showDialpad));
    }

    List<Entry> availableCalls() {
        List<Entry> available = new ArrayList<>();
        for (Entry entry : calls.values()) {
            if (entry.available()) {
                available.add(entry);
            }
        }
        return available;
    }

    static String status(Entry entry) {
        return switch (entry.call.getState()) {
            case Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING ->
                    entry.quiet ? "Silenced by quiet hours" : "Incoming call";
            case Call.STATE_ACTIVE -> "Call in progress";
            case Call.STATE_HOLDING -> "On hold";
            case Call.STATE_SELECT_PHONE_ACCOUNT -> "Choose a SIM";
            case Call.STATE_DISCONNECTING -> "Ending call";
            default -> "Connecting";
        };
    }

    static QuietInCallService current() {
        return instance;
    }

    static void setUiListener(Runnable listener) {
        uiListener = listener;
    }

    private static void notifyUi() {
        if (uiListener != null) {
            uiListener.run();
        }
    }
}
