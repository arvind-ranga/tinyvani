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
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Whisperian-style floating toolbar: a cream pill an AccessibilityService
 * draws over any app while a text field is focused.
 *
 * Top row: profile chips (tap to switch mode). Below: live preview, then
 * controls — record (tap to toggle, hold to talk), pause/resume, cancel,
 * paste-last, keyboard switch, snooze. Drag the handle to move, the corner
 * grip to resize, long-press the handle for appearance; appearance itself
 * (height/width/opacity/direction, always-show, lock screen) lives in
 * ToolbarSettingsActivity. Text is inserted at the cursor
 * (ACTION_SET_TEXT, with paste/clipboard fallbacks) via TextInjector.
 */
public class FloatingToolbarService extends AccessibilityService {

    private static final long SNOOZE_MS = 30 * 60 * 1000L;
    private static final long HOLD_MS = 350;

    private static final int INK = Color.rgb(43, 40, 37);
    private static final int PAPER = Color.rgb(255, 251, 244);
    private static final int MUTED = Color.rgb(122, 114, 104);
    private static final int LINE = Color.rgb(226, 216, 196);

    private WindowManager windows;
    private LinearLayout bar;
    private LinearLayout chipsRow;
    private TextView preview;
    private Button micButton;
    private Button pauseButton;
    private Button cancelButton;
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
        AppSettings settings = new AppSettings(this);
        if (System.currentTimeMillis() < prefs().getLong("snoozed_until", 0)) {
            hide();
            return;
        }
        if (settings.toolbarAlwaysShow()) {
            show();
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
        applyAppearance();
        try {
            windows.addView(bar, layout);
            showing = true;
            rebuildChips();
            rebuildControls();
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

    /** Width/height/opacity/direction from settings, applied on every show. */
    private void applyAppearance() {
        AppSettings settings = new AppSettings(this);
        layout.width = dp(settings.toolbarWidthDp());
        bar.setAlpha(settings.toolbarAlpha() / 100f);
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (settings.toolbarLockScreen()) {
            flags |= WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
        }
        layout.flags = flags;
        if (!prefs().getBoolean("dragged", false)) {
            int screenW = getResources().getDisplayMetrics().widthPixels;
            layout.x = settings.toolbarFromRight()
                    ? Math.max(0, screenW - layout.width - dp(12))
                    : dp(12);
        }
    }

    // --- the bar -------------------------------------------------------------

    private void buildBar() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PAPER);
        bg.setCornerRadius(dp(26));
        bg.setStroke(1, LINE);

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(bg);
        int pad = dp(10);
        bar.setPadding(pad, pad, pad, pad);

        TextView handle = new TextView(this);
        handle.setText("⠿ TinyVani");
        handle.setTextColor(MUTED);
        handle.setTextSize(11);
        handle.setGravity(Gravity.CENTER);
        bar.addView(handle, new LinearLayout.LayoutParams(dp(290), dp(22)));
        attachDrag(handle, false);

        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsScroll.addView(chipsRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        bar.addView(chipsScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        preview = new TextView(this);
        preview.setTextColor(INK);
        preview.setTextSize(14);
        preview.setMaxLines(3);
        preview.setMinHeight(dp(20));
        preview.setPadding(dp(6), dp(4), dp(6), 0);
        bar.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, 0);
        bar.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        micButton = circleButton("🎙");
        micButton.setOnTouchListener((v, e) -> onMicTouch(e));
        row.addView(micButton, new LinearLayout.LayoutParams(
                dp(56), dp(new AppSettings(this).toolbarHeightDp())));

        pauseButton = chipButton("⏸");
        pauseButton.setOnClickListener(v -> {
            DictationController c = DictationController.get(this);
            if (c.isPaused()) {
                c.resume();
            } else {
                c.pause();
            }
            rebuildControls();
        });
        row.addView(pauseButton, chipParams());

        cancelButton = chipButton("✕");
        cancelButton.setOnClickListener(v -> {
            DictationController.get(this).cancel();
            setStatus("Cancelled");
            rebuildControls();
        });
        row.addView(cancelButton, chipParams());

        Button paste = chipButton("⧉");
        paste.setTag("paste");
        paste.setOnClickListener(v -> {
            String last = new HistoryStore(this).lastText();
            if (last.isEmpty()) {
                last = new Prefs(this).lastText();
            }
            if (!last.isEmpty()) {
                setStatus(TextInjector.insert(this, last));
            }
        });
        row.addView(paste, chipParams());

        Button keys = chipButton("⌨");
        keys.setTag("keys");
        keys.setOnClickListener(v -> {
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showInputMethodPicker();
            }
        });
        row.addView(keys, chipParams());

        Button snooze = chipButton("🌙");
        snooze.setTag("snooze");
        snooze.setOnClickListener(v -> {
            prefs().edit().putLong("snoozed_until",
                    System.currentTimeMillis() + SNOOZE_MS).apply();
            hide();
            Toast.makeText(this, "Toolbar snoozed for 30 minutes", Toast.LENGTH_SHORT).show();
        });
        row.addView(snooze, chipParams());

        TextView resize = new TextView(this);
        resize.setText("⤡");
        resize.setTextColor(MUTED);
        resize.setGravity(Gravity.END);
        bar.addView(resize, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(18)));
        attachDrag(resize, true);

        layout = new WindowManager.LayoutParams(
                dp(290), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        layout.gravity = Gravity.TOP | Gravity.START;
        layout.x = prefs().getInt("x", dp(12));
        layout.y = prefs().getInt("y", dp(220));
    }

    private LinearLayout.LayoutParams chipParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private Button circleButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(17);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(INK);
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), dp(52));
        lp.setMargins(0, 0, dp(4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private Button chipButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(INK);
        b.setTextSize(14);
        b.setBackgroundResource(R.drawable.bg_chip);
        return b;
    }

    private void rebuildChips() {
        if (chipsRow == null) {
            return;
        }
        chipsRow.removeAllViews();
        AppSettings settings = new AppSettings(this);
        chipsRow.setVisibility(settings.toolbarCtlProfiles() ? View.VISIBLE : View.GONE);
        if (!settings.toolbarCtlProfiles()) {
            return;
        }
        Profiles profiles = new Profiles(this);
        Profiles.Profile active = profiles.active();
        List<Profiles.Profile> all = profiles.all();
        for (Profiles.Profile p : all) {
            Button chip = new Button(this);
            chip.setText(p.name);
            chip.setAllCaps(false);
            chip.setTextSize(12);
            boolean isActive = p.id.equals(active.id);
            chip.setBackgroundResource(isActive ? R.drawable.bg_primary : R.drawable.bg_chip);
            chip.setTextColor(isActive ? Color.WHITE : INK);
            chip.setOnClickListener(v -> {
                profiles.setActive(p);
                rebuildChips();
                setStatus(p.name);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(36));
            lp.setMargins(dp(2), dp(2), dp(2), dp(4));
            chipsRow.addView(chip, lp);
        }
    }

    private void rebuildControls() {
        AppSettings settings = new AppSettings(this);
        DictationController controller = DictationController.get(this);
        boolean active = controller.isActive();
        boolean paused = controller.isPaused();
        micButton.setText(active ? (paused ? "▶" : "⏹") : "🎙");
        pauseButton.setVisibility(settings.toolbarCtlPause() && active ? View.VISIBLE : View.GONE);
        pauseButton.setText(paused ? "▶" : "⏸");
        cancelButton.setVisibility(settings.toolbarCtlCancel() && active ? View.VISIBLE : View.GONE);
        LinearLayout row = (LinearLayout) bar.getChildAt(3);
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            Object tag = child.getTag();
            if ("paste".equals(tag)) {
                child.setVisibility(settings.toolbarCtlPaste() ? View.VISIBLE : View.GONE);
            } else if ("keys".equals(tag)) {
                child.setVisibility(settings.toolbarCtlKeyboard() ? View.VISIBLE : View.GONE);
            } else if ("snooze".equals(tag)) {
                child.setVisibility(settings.toolbarCtlSnooze() ? View.VISIBLE : View.GONE);
            }
        }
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
                        layout.width = Math.max(dp(200), Math.min(dp(420), w));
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
                            .putBoolean("dragged", true)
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
                ui.postDelayed(() -> {
                    if (micDownAt > 0 && !micHolding && controller.start(controllerListener)) {
                        micHolding = true;
                        rebuildControls();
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
                } else if (held < HOLD_MS) {
                    if (controller.isActive()) {
                        controller.stop();
                    } else if (!controller.start(controllerListener)) {
                        setStatus("No model pack — import one in TinyVani");
                    }
                }
                micHolding = false;
                rebuildControls();
                return true;
            default:
                return false;
        }
    }

    private final DictationController.Listener controllerListener = new DictationController.Listener() {
        @Override
        public void onStarted(Profiles.Profile profile) {
            committedLive.setLength(0);
            setStatus("Listening — " + profile.name);
            rebuildControls();
        }

        @Override
        public void onPartial(String committed, String partial) {
            committedLive.setLength(0);
            committedLive.append(committed);
            String shown = committed.isEmpty() ? partial
                    : (partial.isEmpty() ? committed : committed + " " + partial);
            if (preview != null) {
                preview.setText(shown);
            }
        }

        @Override
        public void onPausedChange(boolean paused) {
            setStatus(paused ? "Paused" : "Listening…");
            rebuildControls();
        }

        @Override
        public void onFinal(String text, Profiles.Profile profile) {
            if (text != null && !text.isEmpty()) {
                String add = profile != null && profile.trailingSpace ? text + " " : text;
                String status = TextInjector.insert(FloatingToolbarService.this, add);
                setStatus(status + ": " + text);
            } else {
                setStatus("Nothing recognized");
            }
            rebuildControls();
        }

        @Override
        public void onError(String message) {
            setStatus(message);
            rebuildControls();
        }
    };

    private void setStatus(String s) {
        if (preview != null) {
            preview.setText(s == null ? "" : s);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
