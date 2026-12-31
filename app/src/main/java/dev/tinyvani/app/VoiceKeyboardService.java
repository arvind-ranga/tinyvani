package dev.tinyvani.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Voice keyboard (InputMethodService): a compact dictation panel that slides
 * up instead of a letter keyboard. Big mic button (tap to toggle, hold to
 * talk), profile button, paste-last, keyboard switcher and hide.
 *
 * Finished text goes through the active profile, then into the editor with
 * InputConnection.commitText(); if the connection is gone it lands on the
 * clipboard so nothing is lost.
 */
public class VoiceKeyboardService extends android.inputmethodservice.InputMethodService {

    private static final long HOLD_MS = 350;

    private TextView preview;
    private Button micButton;
    private Button profileButton;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private long micDownAt;
    private boolean micHolding;
    private InputConnection lastConnection;

    @Override
    public View onCreateInputView() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(24, 28, 38));
        root.setBackground(bg);
        int pad = dp(10);
        root.setPadding(pad, pad, pad, pad);

        preview = new TextView(this);
        preview.setTextColor(Color.WHITE);
        preview.setTextSize(15);
        preview.setMinHeight(dp(24));
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setText("TinyVani voice keyboard");
        root.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        micButton = keyButton("🎙  Speak");
        micButton.setOnTouchListener((v, e) -> onMicTouch(e));
        row.addView(micButton, weighted(1.4f));

        profileButton = keyButton(shortProfile());
        profileButton.setOnClickListener(v -> {
            Profiles.Profile p = new Profiles(this).cycle();
            profileButton.setText(shortProfile());
            preview.setText("Profile: " + p.name);
        });
        row.addView(profileButton, weighted(1));

        Button paste = keyButton("Paste last");
        paste.setOnClickListener(v -> {
            String last = new HistoryStore(this).lastText();
            if (last.isEmpty()) {
                last = new Prefs(this).lastText();
            }
            if (!last.isEmpty()) {
                insertText(last);
                preview.setText("Pasted last transcription");
            }
        });
        row.addView(paste, weighted(1));

        Button keys = keyButton("⌨");
        keys.setOnClickListener(v -> switchKeyboard());
        row.addView(keys, weighted(0.6f));

        Button hide = keyButton("⌄");
        hide.setOnClickListener(v -> {
            DictationController.get(this).stop();
            hideWindow();
        });
        row.addView(hide, weighted(0.6f));

        return root;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        lastConnection = getCurrentInputConnection();
        if (profileButton != null) {
            profileButton.setText(shortProfile());
        }
        if (preview != null) {
            preview.setText("Tap 🎙 or hold to talk");
        }
        if (new AppSettings(this).imeAutoStart()) {
            DictationController.get(this).start(listener);
        }
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        if (DictationController.get(this).isActive()) {
            if (!finishingInput) {
                DictationController.get(this).stop();
            } else {
                DictationController.get(this).cancel();
            }
        }
    }

    @Override
    public void onWindowHidden() {
        super.onWindowHidden();
        if (DictationController.get(this).isActive()) {
            DictationController.get(this).stop();
        }
    }

    // --- mic -----------------------------------------------------------------

    private boolean onMicTouch(MotionEvent e) {
        DictationController controller = DictationController.get(this);
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                lastConnection = getCurrentInputConnection();
                micDownAt = System.currentTimeMillis();
                micHolding = false;
                ui.postDelayed(() -> {
                    if (micDownAt > 0 && !micHolding && controller.start(listener)) {
                        micHolding = true;
                        if (micButton != null) {
                            micButton.setText("⏹  Release to stop");
                        }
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
                    if (micButton != null) {
                        micButton.setText("🎙  Speak");
                    }
                } else if (held < HOLD_MS) {
                    if (controller.isActive()) {
                        controller.stop();
                    } else if (controller.start(listener)) {
                        if (micButton != null) {
                            micButton.setText("⏹  Listening…");
                        }
                    }
                }
                micHolding = false;
                return true;
            default:
                return false;
        }
    }

    private final DictationController.Listener listener = new DictationController.Listener() {
        @Override
        public void onStarted(Profiles.Profile profile) {
            if (preview != null) {
                preview.setText("Listening — " + profile.name);
            }
            if (micButton != null && !micHolding) {
                micButton.setText("⏹  Listening…");
            }
        }

        @Override
        public void onPartial(String committed, String partial) {
            if (preview == null) {
                return;
            }
            String shown = committed.isEmpty() ? partial
                    : (partial.isEmpty() ? committed : committed + " " + partial);
            preview.setText(shown);
        }

        @Override
        public void onFinal(String text, Profiles.Profile profile) {
            if (micButton != null) {
                micButton.setText("🎙  Speak");
            }
            if (text == null || text.isEmpty()) {
                if (preview != null) {
                    preview.setText("Nothing recognized");
                }
                return;
            }
            String add = profile != null && profile.trailingSpace ? text + " " : text;
            insertText(add);
            if (profile != null && profile.autoSend) {
                sendEnter();
            }
            if (preview != null) {
                preview.setText(text);
            }
        }

        @Override
        public void onError(String message) {
            if (micButton != null) {
                micButton.setText("🎙  Speak");
            }
            if (preview != null) {
                preview.setText(message);
            }
        }
    };

    // --- insertion -----------------------------------------------------------

    private void insertText(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            ic = lastConnection;
        }
        boolean ok = false;
        if (ic != null) {
            try {
                ok = ic.commitText(text, 1);
            } catch (Throwable ignored) {
            }
        }
        if (!ok) {
            TextInjector.copyToClipboard(this, text);
            if (preview != null) {
                preview.setText("Editor gone — copied to clipboard");
            }
        }
    }

    private void sendEnter() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0));
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0));
    }

    private void switchKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showInputMethodPicker();
        }
        if (!switchToPreviousInputMethod()) {
            hideWindow();
        }
    }

    // --- views ---------------------------------------------------------------

    private Button keyButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(52, 60, 86));
        bg.setCornerRadius(dp(10));
        b.setBackground(bg);
        return b;
    }

    private LinearLayout.LayoutParams weighted(float w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), w);
        lp.setMargins(dp(3), dp(6), dp(3), 0);
        return lp;
    }

    private String shortProfile() {
        String name = new Profiles(this).active().name;
        return name.length() > 14 ? name.substring(0, 14) + "…" : name;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
