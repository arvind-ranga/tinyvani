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
 * Voice keyboard (InputMethodService), Whisperian-style: a cream panel with
 * a preview card, a big dark circular mic button (tap to toggle, hold to
 * talk), the active profile chip, paste-last, edit (delete previous word),
 * keyboard switcher and hide. Auto-start recording on open is a setting.
 *
 * Finished text goes through the active profile, then into the editor with
 * InputConnection.commitText(); if the connection is gone it lands on the
 * clipboard so nothing is lost.
 */
public class VoiceKeyboardService extends android.inputmethodservice.InputMethodService {

    private static final long HOLD_MS = 350;
    private static final int INK = Color.rgb(43, 40, 37);
    private static final int PAPER = Color.rgb(250, 246, 240);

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
        root.setBackgroundColor(PAPER);
        int pad = dp(12);
        root.setPadding(pad, pad, pad, pad);

        preview = new TextView(this);
        preview.setTextColor(INK);
        preview.setTextSize(16);
        preview.setMinHeight(dp(48));
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setPadding(dp(14), dp(8), dp(14), dp(8));
        preview.setBackgroundResource(R.drawable.bg_secondary);
        preview.setText("TinyVani voice keyboard");
        root.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, 0);
        root.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        micButton = new Button(this);
        micButton.setText("🎙");
        micButton.setAllCaps(false);
        micButton.setTextColor(Color.WHITE);
        micButton.setTextSize(22);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(INK);
        micButton.setBackground(oval);
        micButton.setOnTouchListener((v, e) -> onMicTouch(e));
        LinearLayout.LayoutParams micLp = new LinearLayout.LayoutParams(dp(68), dp(68));
        micLp.setMargins(0, 0, dp(10), 0);
        row.addView(micButton, micLp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        row.addView(buttons, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        profileButton = keyButton(shortProfile());
        profileButton.setOnClickListener(v -> {
            Profiles.Profile p = new Profiles(this).cycle();
            profileButton.setText(shortProfile());
            preview.setText("Mode: " + p.name);
        });
        buttons.addView(profileButton, fullRow());

        LinearLayout smallRow = new LinearLayout(this);
        smallRow.setOrientation(LinearLayout.HORIZONTAL);
        buttons.addView(smallRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Button paste = keyButton("⧉ Paste last");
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
        smallRow.addView(paste, weighted(1));

        Button edit = keyButton("⌫ Word");
        edit.setOnClickListener(v -> deletePreviousWord());
        smallRow.addView(edit, weighted(1));

        Button keys = keyButton("⌨");
        keys.setOnClickListener(v -> switchKeyboard());
        smallRow.addView(keys, weighted(0.6f));

        Button hide = keyButton("⌄");
        hide.setOnClickListener(v -> {
            DictationController.get(this).stop();
            hideWindow();
        });
        smallRow.addView(hide, weighted(0.6f));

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
                            micButton.setText("⏹");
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
                } else if (held < HOLD_MS) {
                    if (controller.isActive()) {
                        controller.stop();
                    } else {
                        controller.start(listener);
                    }
                }
                micHolding = false;
                if (micButton != null && !controller.isActive()) {
                    micButton.setText("🎙");
                }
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
            if (micButton != null) {
                micButton.setText("⏹");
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
        public void onPausedChange(boolean paused) {
            if (micButton != null) {
                micButton.setText(paused ? "▶" : "⏹");
            }
            if (preview != null) {
                preview.setText(paused ? "Paused — tap 🎙 to resume" : "Listening…");
            }
        }

        @Override
        public void onFinal(String text, Profiles.Profile profile) {
            if (micButton != null) {
                micButton.setText("🎙");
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
                micButton.setText("🎙");
            }
            if (preview != null) {
                preview.setText(message);
            }
        }
    };

    // --- insertion / editing ---------------------------------------------------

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

    /** The ⌫ Word button: deletes the word before the cursor. */
    private void deletePreviousWord() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            return;
        }
        CharSequence before = ic.getTextBeforeCursor(64, 0);
        if (before == null || before.length() == 0) {
            return;
        }
        String s = before.toString();
        int end = s.length();
        while (end > 0 && Character.isWhitespace(s.charAt(end - 1))) {
            end--;
        }
        int start = end;
        while (start > 0 && !Character.isWhitespace(s.charAt(start - 1))) {
            start--;
        }
        ic.deleteSurroundingText(s.length() - start, 0);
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
        b.setTextColor(INK);
        b.setTextSize(14);
        b.setBackgroundResource(R.drawable.bg_chip);
        return b;
    }

    private LinearLayout.LayoutParams fullRow() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        lp.setMargins(0, 0, 0, dp(8));
        return lp;
    }

    private LinearLayout.LayoutParams weighted(float w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), w);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private String shortProfile() {
        String name = new Profiles(this).active().name;
        return name.length() > 22 ? name.substring(0, 22) + "…" : name;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
