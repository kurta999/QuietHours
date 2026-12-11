package com.kurta999.quietsim;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Consumer;

final class PhoneUi {
    static final int PAPER = Color.rgb(16, 22, 34);
    static final int PANEL = Color.rgb(27, 38, 55);
    static final int WHITE = Color.rgb(240, 245, 251);
    static final int MUTED = Color.rgb(177, 191, 210);
    static final int MINT = Color.rgb(165, 241, 207);
    static final int RED = Color.rgb(255, 180, 184);

    static LinearLayout root(Activity activity) {
        activity.getWindow().setDecorFitsSystemWindows(false);
        LinearLayout root = column(activity);
        root.setBackgroundColor(PAPER);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(safe.left + dp(activity, 20), safe.top + dp(activity, 16),
                    safe.right + dp(activity, 20), safe.bottom + dp(activity, 12));
            return insets;
        });
        activity.setContentView(root);
        return root;
    }

    static LinearLayout scrollBody(LinearLayout root) {
        Context context = root.getContext();
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = column(context);
        scroll.addView(body);
        return body;
    }

    static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    static LinearLayout row(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    static LinearLayout card(LinearLayout parent) {
        Context context = parent.getContext();
        LinearLayout card = column(context);
        int padding = dp(context, 16);
        card.setPadding(padding, padding, padding, padding);
        card.setBackground(surface(PANEL, dp(context, 18)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(context, 12);
        parent.addView(card, params);
        return card;
    }

    static TextView label(Context context, String label, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    static Button button(Context context, String label, int background, Runnable action) {
        Button button = new Button(context);
        button.setText(label);
        button.setTextSize(15);
        button.setTextColor(background == PANEL ? WHITE : PAPER);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumHeight(dp(context, 48));
        button.setPadding(dp(context, 8), dp(context, 6), dp(context, 8), dp(context, 6));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22888888),
                surface(background, dp(context, 12)), null));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    static void item(LinearLayout parent, View view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(parent.getContext(), 10);
        parent.addView(view, params);
    }

    static void cell(LinearLayout row, View view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) {
            params.leftMargin = dp(row.getContext(), 8);
        }
        row.addView(view, params);
    }

    static void keypad(LinearLayout parent, Consumer<Character> key, Runnable plus) {
        Context context = parent.getContext();
        String keys = "123456789*0#";
        for (int line = 0; line < 4; line++) {
            LinearLayout row = row(context);
            for (int column = 0; column < 3; column++) {
                char digit = keys.charAt(line * 3 + column);
                Button button = button(context, String.valueOf(digit), PANEL, () -> key.accept(digit));
                button.setTextSize(22);
                if (digit == '0' && plus != null) {
                    button.setOnLongClickListener(view -> {
                        plus.run();
                        return true;
                    });
                }
                cell(row, button);
            }
            item(parent, row);
        }
    }

    static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    private static GradientDrawable surface(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(radius);
        return background;
    }

    private PhoneUi() {}
}
