package com.kurta999.quietsim;

import static com.kurta999.quietsim.PhoneUi.*;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.telephony.SubscriptionInfo;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQUEST_AUTO_REPLY_SMS = 4;

    private enum Page { QUIET_HOURS, RECENTS, KEYPAD }

    private final ExecutorService historyLoader = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ContentObserver historyChanges = new ContentObserver(handler) {
        @Override public void onChange(boolean selfChange) {
            if (historyList != null) {
                loadHistory(historyList);
            }
        }
    };
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            updateStatus();
            handler.postDelayed(this, 1000L * (60 - LocalTime.now().getSecond()));
        }
    };
    private Page page = Page.QUIET_HOURS;
    private String dialNumber = "";
    private EditText numberField;
    private LinearLayout historyList;
    private boolean observingHistory;
    private TextView status;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            page = Page.valueOf(state.getString("page", Page.QUIET_HOURS.name()));
            dialNumber = state.getString("dial_number", "");
        } else {
            readDialIntent(getIntent());
        }
    }

    @Override public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        numberField = null;
        readDialIntent(intent);
        render();
    }

    @Override public void onResume() {
        super.onResume();
        render();
        if (PhoneSettings.hasPermission(this, Manifest.permission.READ_CALL_LOG)) {
            getContentResolver().registerContentObserver(CallLog.Calls.CONTENT_URI, true, historyChanges);
            observingHistory = true;
        }
        handler.post(clockTick);
    }

    @Override public void onPause() {
        handler.removeCallbacks(clockTick);
        if (observingHistory) {
            getContentResolver().unregisterContentObserver(historyChanges);
            observingHistory = false;
        }
        super.onPause();
    }

    @Override public void onDestroy() {
        historyLoader.shutdownNow();
        super.onDestroy();
    }

    @Override public void onSaveInstanceState(Bundle state) {
        saveDialNumber();
        state.putString("page", page.name());
        state.putString("dial_number", dialNumber);
        super.onSaveInstanceState(state);
    }

    @Override public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1 && resultCode == RESULT_OK) {
            requestPhonePermissions();
        }
        render();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQUEST_AUTO_REPLY_SMS) {
            boolean granted = results.length > 0
                    && PhoneSettings.hasPermission(this, Manifest.permission.SEND_SMS);
            PhoneSettings.setAutoReplyEnabled(this, granted);
            if (!granted) {
                Toast.makeText(this, "Automatic replies need SMS permission", Toast.LENGTH_SHORT).show();
            }
        }
        render();
    }

    private void readDialIntent(Intent intent) {
        if (MissedCalls.OPEN_RECENTS.equals(intent.getAction())) {
            page = Page.RECENTS;
        } else if (Intent.ACTION_DIAL.equals(intent.getAction())) {
            page = Page.KEYPAD;
            Uri number = intent.getData();
            dialNumber = number != null && "tel".equals(number.getScheme())
                    ? number.getSchemeSpecificPart() : "";
        }
    }

    private void saveDialNumber() {
        if (numberField != null) {
            dialNumber = numberField.getText().toString();
        }
    }

    private void showPage(Page next) {
        page = next;
        render();
    }

    private void render() {
        saveDialNumber();
        numberField = null;
        historyList = null;
        status = null;
        LinearLayout root = root(this);
        item(root, label(this, "Quiet SIM", 18, MINT, true));

        QuietInCallService service = QuietInCallService.current();
        if (service != null && !service.availableCalls().isEmpty()) {
            item(root, button(this, "Return to call", MINT,
                    () -> startActivity(service.callIntent(-1, false))));
        }

        LinearLayout body = scrollBody(root);
        String title = switch (page) {
            case QUIET_HOURS -> "Quiet hours";
            case RECENTS -> "Recent calls";
            case KEYPAD -> "Phone keypad";
        };
        item(body, label(this, title, 34, WHITE, true));
        switch (page) {
            case QUIET_HOURS -> showQuietHours(body);
            case RECENTS -> showRecents(body);
            case KEYPAD -> showDialer(body);
        }

        LinearLayout tabs = row(this);
        tab(tabs, "Quiet hours", Page.QUIET_HOURS);
        tab(tabs, "Recents", Page.RECENTS);
        tab(tabs, "Keypad", Page.KEYPAD);
        root.addView(tabs);
    }

    private void tab(LinearLayout tabs, String title, Page target) {
        Button tab = button(this, title, page == target ? MINT : PANEL, () -> showPage(target));
        tab.setSelected(page == target);
        cell(tabs, tab);
    }

    private void showQuietHours(LinearLayout body) {
        QuietHours hours = PhoneSettings.read(this);
        List<SubscriptionInfo> subscriptions = PhoneSettings.activeSubscriptions(this);
        LinearLayout schedule = card(body);
        Switch enabled = new Switch(this);
        enabled.setText("Silence calls on a schedule");
        enabled.setTextSize(17);
        enabled.setTextColor(WHITE);
        enabled.setMinHeight(dp(this, 48));
        enabled.setChecked(hours.enabled());
        enabled.setOnCheckedChangeListener((view, checked) -> {
            QuietHours current = PhoneSettings.read(this);
            PhoneSettings.save(this, new QuietHours(checked, current.simSlot(), current.start(), current.end()));
            updateStatus();
        });
        item(schedule, enabled);
        status = label(this, "", 15, MINT, true);
        item(schedule, status);
        updateStatus();

        item(schedule, label(this, "Silenced SIM", 14, MUTED, true));
        item(schedule, button(this, simName(hours.simSlot(), subscriptions), PANEL,
                () -> chooseSim(subscriptions)));

        LinearLayout labels = row(this);
        cell(labels, label(this, "From", 14, MUTED, true));
        cell(labels, label(this, "Until", 14, MUTED, true));
        schedule.addView(labels);
        LinearLayout times = row(this);
        cell(times, button(this, formatTime(hours.start()), PANEL, () -> chooseTime(true)));
        cell(times, button(this, formatTime(hours.end()), PANEL, () -> chooseTime(false)));
        item(schedule, times);
        item(schedule, label(this, "Repeats every day in your phone’s local time.", 14, MUTED, false));

        showSetup(body);
        showAutoReply(body, hours);
    }

    private void showAutoReply(LinearLayout body, QuietHours hours) {
        LinearLayout reply = card(body);
        boolean hasSmsPermission = PhoneSettings.hasPermission(this, Manifest.permission.SEND_SMS);
        CheckBox checkbox = new CheckBox(this);
        checkbox.setText(R.string.auto_reply_sms);
        checkbox.setTextColor(WHITE);
        checkbox.setTextSize(17);
        checkbox.setMinHeight(dp(this, 48));
        checkbox.setChecked(hasSmsPermission && PhoneSettings.autoReplyEnabled(this));
        checkbox.setEnabled(PhoneSettings.isDefaultPhone(this));
        checkbox.setOnCheckedChangeListener((view, checked) -> {
            if (!checked || PhoneSettings.hasPermission(this, Manifest.permission.SEND_SMS)) {
                PhoneSettings.setAutoReplyEnabled(this, checked);
                return;
            }
            checkbox.setChecked(false);
            if (getPreferences(MODE_PRIVATE).getBoolean("asked_sms", false)
                    && !shouldShowRequestPermissionRationale(Manifest.permission.SEND_SMS)) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)));
                return;
            }
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked_sms", true).apply();
            requestPermissions(new String[]{Manifest.permission.SEND_SMS}, REQUEST_AUTO_REPLY_SMS);
        });
        item(reply, checkbox);
        item(reply, label(this, "Replies from the silenced SIM. One SMS per caller in 24 hours.",
                14, MUTED, false));
        if (!hours.start().equals(hours.end())) {
            reply.addView(label(this, AutoReplySms.message(hours), 15, WHITE, false));
        }
    }

    private void updateStatus() {
        if (status == null) {
            return;
        }
        QuietHours hours = PhoneSettings.read(this);
        String message;
        if (!PhoneSettings.isDefaultPhone(this)) {
            message = "Set Quiet SIM as your default Phone app";
        } else if (!PhoneSettings.hasPermission(this, Manifest.permission.READ_PHONE_STATE)) {
            message = "Allow SIM access to silence a line";
        } else if (PhoneSettings.activeSubscriptions(this).stream()
                .noneMatch(sim -> sim.getSimSlotIndex() == hours.simSlot())) {
            message = PhoneSettings.simLabel(hours.simSlot()) + " is unavailable";
        } else if (!hours.enabled()) {
            message = "Schedule is off";
        } else if (hours.start().equals(hours.end())) {
            message = "Choose different start and end times";
        } else if (hours.includes(LocalTime.now())) {
            message = "Quiet hours active for " + PhoneSettings.simLabel(hours.simSlot());
        } else {
            message = "Starts at " + formatTime(hours.start());
        }
        status.setText(message);
    }

    private void showSetup(LinearLayout body) {
        RoleManager roles = getSystemService(RoleManager.class);
        if (!PhoneSettings.isDefaultPhone(this)) {
            LinearLayout setup = card(body);
            item(setup, label(this, "Phone app setup", 20, WHITE, true));
            item(setup, label(this, "Android gives the default Phone app access to the SIM used for each incoming call.", 15, MUTED, false));
            if (roles.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                item(setup, button(this, "Set as default Phone app", MINT,
                        () -> startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_DIALER), 1)));
            } else {
                item(setup, label(this, "This device does not offer a default Phone app role.", 15, MUTED, false));
            }
            return;
        }
        if (!PhoneSettings.hasPermission(this, Manifest.permission.READ_PHONE_STATE)) {
            item(body, button(this, "Allow SIM access", MINT, this::requestPhonePermissions));
        }
        NotificationManager notifications = getSystemService(NotificationManager.class);
        if (!notifications.areNotificationsEnabled()) {
            item(body, button(this, "Allow incoming call notifications", MINT, () -> {
                if (Build.VERSION.SDK_INT >= 33
                        && !PhoneSettings.hasPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        && (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                            || !getPreferences(MODE_PRIVATE).getBoolean("asked_notifications", false))) {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("asked_notifications", true).apply();
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3);
                } else {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                }
            }));
        }
        if (Build.VERSION.SDK_INT >= 34 && !notifications.canUseFullScreenIntent()) {
            item(body, button(this, "Allow incoming calls on the lock screen", PANEL,
                    () -> startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                            Uri.parse("package:" + getPackageName())))));
        }
    }

    private void requestPhonePermissions() {
        List<String> missing = new ArrayList<>();
        for (String permission : List.of(Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALL_LOG,
                Manifest.permission.READ_CONTACTS)) {
            if (!PhoneSettings.hasPermission(this, permission)) {
                missing.add(permission);
            }
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), 2);
        }
    }

    private void chooseSim(List<SubscriptionInfo> subscriptions) {
        List<Integer> slots = new ArrayList<>(List.of(0, 1));
        for (SubscriptionInfo subscription : subscriptions) {
            int slot = subscription.getSimSlotIndex();
            if (slot >= 0 && !slots.contains(slot)) {
                slots.add(slot);
            }
        }
        String[] names = slots.stream().map(slot -> simName(slot, subscriptions)).toArray(String[]::new);
        QuietHours hours = PhoneSettings.read(this);
        new AlertDialog.Builder(this).setTitle("Silenced SIM")
                .setSingleChoiceItems(names, slots.indexOf(hours.simSlot()), (dialog, selected) -> {
                    PhoneSettings.save(this, new QuietHours(hours.enabled(), slots.get(selected),
                            hours.start(), hours.end()));
                    dialog.dismiss();
                    render();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String simName(int slot, List<SubscriptionInfo> subscriptions) {
        for (SubscriptionInfo subscription : subscriptions) {
            if (subscription.getSimSlotIndex() == slot) {
                CharSequence name = subscription.getDisplayName();
                if (name != null && !name.toString().trim().isEmpty()) {
                    return PhoneSettings.simLabel(slot) + " · " + name;
                }
            }
        }
        return PhoneSettings.simLabel(slot);
    }

    private void chooseTime(boolean start) {
        QuietHours hours = PhoneSettings.read(this);
        LocalTime old = start ? hours.start() : hours.end();
        new TimePickerDialog(this, (view, hour, minute) -> {
            LocalTime chosen = LocalTime.of(hour, minute);
            PhoneSettings.save(this, new QuietHours(hours.enabled(), hours.simSlot(),
                    start ? chosen : hours.start(), start ? hours.end() : chosen));
            render();
        }, old.getHour(), old.getMinute(), DateFormat.is24HourFormat(this)).show();
    }

    private String formatTime(LocalTime time) {
        var locale = getResources().getConfiguration().getLocales().get(0);
        String skeleton = DateFormat.is24HourFormat(this) ? "Hm" : "hm";
        return time.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale));
    }

    private void showRecents(LinearLayout body) {
        if (!PhoneSettings.hasPermission(this, Manifest.permission.READ_CALL_LOG)) {
            item(body, label(this, "Allow call history access to see your phone’s recent calls.", 16, MUTED, false));
            item(body, button(this, "Allow call history access", MINT, () -> {
                if (PhoneSettings.isDefaultPhone(this)) {
                    requestPhonePermissions();
                } else {
                    showPage(Page.QUIET_HOURS);
                }
            }));
            return;
        }
        MissedCalls.clear(this);
        historyList = column(this);
        body.addView(historyList);
        item(historyList, label(this, "Loading recent calls…", 16, MUTED, false));
        loadHistory(historyList);
    }

    private void loadHistory(LinearLayout list) {
        historyLoader.execute(() -> {
            try {
                List<CallHistory.Row> calls = CallHistory.load(this);
                runOnUiThread(() -> {
                    if (list == historyList && !isDestroyed()) {
                        showHistoryRows(list, calls);
                    }
                });
            } catch (SecurityException | IllegalArgumentException error) {
                runOnUiThread(() -> {
                    if (list == historyList && !isDestroyed()) {
                        list.removeAllViews();
                        item(list, label(this, "Call history is unavailable.", 16, MUTED, false));
                    }
                });
            }
        });
    }

    private void showHistoryRows(LinearLayout list, List<CallHistory.Row> calls) {
        list.removeAllViews();
        if (calls.isEmpty()) {
            item(list, label(this, "No recent calls.", 16, MUTED, false));
        }
        for (CallHistory.Row call : calls) {
            LinearLayout entry = card(list);
            String title = call.name() == null || call.name().trim().isEmpty() ? call.number() : call.name();
            if (title == null || title.trim().isEmpty()) {
                title = "Private or unknown caller";
            }
            entry.addView(label(this, title, 18, WHITE, true));
            Date date = new Date(call.date());
            String detail = CallHistory.typeLabel(call.type());
            if (call.simSlot() >= 0) {
                detail += " · " + PhoneSettings.simLabel(call.simSlot());
            }
            detail += " · " + DateFormat.getDateFormat(this).format(date)
                    + " " + DateFormat.getTimeFormat(this).format(date);
            entry.addView(label(this, detail, 14, MUTED, false));
            if (call.number() != null && !call.number().trim().isEmpty()) {
                item(entry, button(this, "Open number in keypad", PANEL, () -> {
                    dialNumber = call.number();
                    showPage(Page.KEYPAD);
                }));
            }
        }
    }

    private void showDialer(LinearLayout body) {
        numberField = new EditText(this);
        numberField.setInputType(InputType.TYPE_CLASS_PHONE);
        numberField.setShowSoftInputOnFocus(false);
        numberField.setGravity(Gravity.CENTER);
        numberField.setHint("Phone number");
        numberField.setContentDescription("Phone number");
        numberField.setTextColor(WHITE);
        numberField.setHintTextColor(MUTED);
        numberField.setTextSize(26);
        numberField.setSingleLine(true);
        numberField.setText(dialNumber);
        numberField.setSelection(numberField.length());
        numberField.setBackgroundTintList(ColorStateList.valueOf(MUTED));
        item(body, numberField);
        keypad(body, digit -> insert(String.valueOf(digit)), () -> insert("+"));
        LinearLayout actions = row(this);
        cell(actions, button(this, "Call", MINT, this::placeCall));
        Button erase = button(this, "Backspace", PANEL, () -> {
            int from = Math.max(0, Math.min(numberField.getSelectionStart(), numberField.getSelectionEnd()));
            int to = Math.max(from, Math.max(numberField.getSelectionStart(), numberField.getSelectionEnd()));
            if (from != to || from > 0) {
                numberField.getText().delete(from == to ? from - 1 : from, to);
            }
        });
        erase.setOnLongClickListener(view -> {
            numberField.getText().clear();
            return true;
        });
        cell(actions, erase);
        item(body, actions);
    }

    private void insert(String digit) {
        int from = Math.max(0, Math.min(numberField.getSelectionStart(), numberField.getSelectionEnd()));
        int to = Math.max(from, Math.max(numberField.getSelectionStart(), numberField.getSelectionEnd()));
        numberField.getText().replace(from, to, digit);
    }

    private void placeCall() {
        saveDialNumber();
        if (dialNumber.trim().isEmpty()) {
            return;
        }
        if (!PhoneSettings.isDefaultPhone(this)) {
            showPage(Page.QUIET_HOURS);
            return;
        }
        if (!PhoneSettings.hasPermission(this, Manifest.permission.CALL_PHONE)) {
            requestPhonePermissions();
            return;
        }
        try {
            getSystemService(TelecomManager.class).placeCall(Uri.fromParts("tel", dialNumber, null), new Bundle());
        } catch (SecurityException | IllegalArgumentException error) {
            Toast.makeText(this, "Could not place the call", Toast.LENGTH_SHORT).show();
        }
    }
}
