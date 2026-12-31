package dev.tinyvani.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Whisperian-style floating toolbar: a small draggable, resizable bubble an
 * AccessibilityService draws over any app while a text field is focused.
 *
 * Buttons: record (tap to toggle, hold to talk), profile cycle, paste last,
 * switch keyboard, snooze. Live partials show in the bubble; the finished
 * text is inserted with {@link TextInjector} (ACTION_SET_TEXT at the cursor,
 * clipboard-paste and clipboard fallbacks).
 */
public class FloatingToolbarService extends AccessibilityService {

    private static final long SNOOZE_MS = 30 * 60 * 1000L;
    private static final long HOLD_MS = 350;

    private WindowManager windows;
    private LinearLayout bar;
    private TextView preview;
    private Button micButton;
    private Button profileButton;
    private WindowManager.LayoutParams layout;
    private boolean showing;
    private long micDownAt;
    private boolean micHolding;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final StringBuilder committedLive = new StringBuilder();

    private SharedPreferences prefs() {
        return getSharedPreferences("tinyvani_toolbar", Context.MODE_PRIVATE);
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        windows = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        buildBar();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || bar == null) {
            return;
        }
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_VIEW_FOCUSED
                || type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            ui.post(this::refreshVisibility);
        }
    }

    @Override
    public void onInterrupt() {
        hide();
    }

    @Override
    public void onDestroy() {
        DictationController.get(this).cancel();
        hide();
        super.onDestroy();
    }

    // --- visibility ----------------------------------------------------------

    private void refreshVisibility() {
        if (System.currentTimeMillis() < prefs().getLong("snoozed_until", 0)) {
            hide();
            return;
        }
        AccessibilityNodeInfo editable = TextInjector.focusedEditable(this);
        if (editable != null) {
            editable.recycle();
            show();
        } else {
            hide();
        }
    }

    private void show() {
        if (showing || bar == null) {
            return;
        }
        try {
            windows.addView(bar, layout);
            showing = true;
            profileButton.setText(shortProfile());
        } catch (Throwable t) {
            showing = false;
        }
    }

    private void hide() {
        if (!showing || bar == null) {
            return;
        }
        try {
            windows.removeView(bar);
        } catch (Throwable ignored) {
        }
        showing = false;
    }

    // --- the bar -------------------------------------------------------------

    private void buildBar() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(24, 28, 38));
        bg.setCornerRadius(dp(16));
        bg.setStroke(1, Color.rgb(90, 100, 130));

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(bg);
        int pad = dp(8);
        bar.setPadding(pad, pad, pad, pad);
        int alpha = new AppSettings(this).toolbarAlpha();
        bar.setAlpha(alpha / 100f);

        TextView handle = new TextView(this);
        handle.setText("⠿ TinyVani — drag · ⤡ corner resizes");
        handle.setTextColor(Color.rgb(170, 180, 210));
        handle.setTextSize(11);
        handle.setGravity(Gravity.CENTER);
        bar.addView(handle, new LinearLayout.LayoutParams(dp(260), dp(24)));
        attachDrag(handle, false);

        preview = new TextView(this);
        preview.setTextColor(Color.WHITE);
        preview.setTextSize(14);
        preview.setMaxLines(3);
        preview.setMinHeight(dp(20));
        bar.addView(preview, new LinearLayout.LayoutParams(dp(260), LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        bar.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        micButton = barButton("🎙");
        micButton.setOnTouchListener((v, e) -> onMicTouch(e));
        row.addView(micButton, weighted(1));

        profileButton = barButton("Raw");
        profileButton.setOnClickListener(v -> {
            Profiles.Profile p = new Profiles(this).cycle();
            profileButton.setText(shortProfile());
            setStatus(p.name);
        });
        row.addView(profileButton, weighted(1));

        Button paste = barButton("Paste last");
        paste.setOnClickListener(v -> {
            String last = new HistoryStore(this).lastText();
            if (last.isEmpty()) {
                last = new Prefs(this).lastText();
            }
            if (!last.isEmpty()) {
                setStatus(TextInjector.insert(this, last));
            }
        });
        row.addView(paste, weighted(1));

        Button keys = barButton("⌨");
        keys.setOnClickListener(v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showInputMethodPicker();
            }
        });
        row.addView(keys, weighted(0.7f));

        Button snooze = barButton("✕");
        snooze.setOnClickListener(v -> {
            prefs().edit().putLong("snoozed_until", System.currentTimeMillis() + SNOOZE_MS).apply();
            hide();
            Toast.makeText(this, "Toolbar snoozed for 30 minutes", Toast.LENGTH_SHORT).show();
        });
        row.addView(snooze, weighted(0.7f));

        TextView resize = new TextView(this);
        resize.setText("⤡");
        resize.setTextColor(Color.rgb(170, 180, 210));
        resize.setGravity(Gravity.END);
        bar.addView(resize, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(20)));
        attachDrag(resize, true);

        layout = new WindowManager.LayoutParams(
                dp(280), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        layout.gravity = Gravity.TOP | Gravity.START;
        layout.x = prefs().getInt("x", dp(16));
        layout.y = prefs().getInt("y", dp(220));
    }

    private Button barButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(52, 60, 86));
        bg.setCornerRadius(dp(10));
        b.setBackground(bg);
        return b;
    }

    private LinearLayout.LayoutParams weighted(float w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), w);
        lp.setMargins(dp(2), dp(4), dp(2), 0);
        return lp;
    }

    private void attachDrag(View view, boolean resize) {
        view.setOnTouchListener((v, e) -> {
            if (layout == null || !showing) {
                return false;
            }
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.setTag(new float[]{e.getRawX(), e.getRawY(), layout.x, layout.y, layout.width});
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float[] start = (float[]) v.getTag();
                    if (start == null) {
                        return true;
                    }
                    if (resize) {
                        int w = (int) (start[4] + (e.getRawX() - start[0]));
                        layout.width = Math.max(dp(180), Math.min(dp(420), w));
                    } else {
                        layout.x = (int) (start[2] + (e.getRawX() - start[0]));
                        layout.y = (int) (start[3] + (e.getRawY() - start[1]));
                    }
                    try {
                        windows.updateViewLayout(bar, layout);
                    } catch (Throwable ignored) {
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    prefs().edit()
                            .putInt("x", layout.x)
                            .putInt("y", layout.y)
                            .putInt("w", layout.width)
                            .apply();
                    return true;
                default:
                    return false;
            }
        });
    }

    // --- recording -----------------------------------------------------------

    private boolean onMicTouch(MotionEvent e) {
        DictationController controller = DictationController.get(this);
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                micDownAt = System.currentTimeMillis();
                micHolding = false;
                // Hold-to-talk arms after a short beat; a quick tap toggles on release.
                ui.postDelayed(() -> {
                    if (micDownAt > 0 && !micHolding && controller.start(controllerListener)) {
                        micHolding = true;
                        micButton.setText("⏹ hold…");
                    }
                }, HOLD_MS);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                long held = System.currentTimeMillis() - micDownAt;
                micDownAt = 0;
                if (micHolding) {
                    micHolding = false;
                    controller.stop();
                    micButton.setText("🎙");
                } else if (held < HOLD_MS) {
                    if (controller.isActive()) {
                        controller.stop();
                    } else if (!controller.start(controllerListener)) {
                        setStatus("No model pack — import one in TinyVani");
                    } else {
                        micButton.setText("⏹");
                    }
                }
                micHolding = false;
                return true;
            default:
                return false;
        }
    }

    private final DictationController.Listener controllerListener = new DictationController.Listener() {
        @Override
        public void onStarted(Profiles.Profile profile) {
            committedLive.setLength(0);
            micButton.setText("⏹");
            setStatus("Listening — " + profile.name);
        }

        @Override
        public void onPartial(String committed, String partial) {
            committedLive.setLength(0);
            committedLive.append(committed);
            String shown = committed.isEmpty() ? partial : (partial.isEmpty() ? committed : committed + " " + partial);
            if (preview != null) {
                preview.setText(shown);
            }
        }

        @Override
        public void onFinal(String text, Profiles.Profile profile) {
            micButton.setText("🎙");
            if (text != null && !text.isEmpty()) {
                String add = profile != null && profile.trailingSpace ? text + " " : text;
                String status = TextInjector.insert(FloatingToolbarService.this, add);
                setStatus(status + ": " + text);
            } else {
                setStatus("Nothing recognized");
            }
        }

        @Override
        public void onError(String message) {
            micButton.setText("🎙");
            setStatus(message);
        }
    };

    private String shortProfile() {
        String name = new Profiles(this).active().name;
        return name.length() > 12 ? name.substring(0, 12) + "…" : name;
    }

    private void setStatus(String s) {
        if (preview != null) {
            preview.setText(s == null ? "" : s);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
