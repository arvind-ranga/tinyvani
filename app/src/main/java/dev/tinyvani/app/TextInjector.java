package dev.tinyvani.app;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Puts dictated text into the focused field of another app.
 *
 * Modes (Whisperian-style):
 *  - direct:     ACTION_SET_TEXT on the focused editable node, splicing the
 *                new text in at the cursor instead of replacing the field;
 *  - prime:      copy to the clipboard, then ACTION_PASTE on the node;
 *  - clipboard:  clipboard only — the user pastes with the keyboard.
 * Direct is tried first in prime mode's fallback order; every path returns
 * a short status string for the toolbar/IME preview line.
 */
public final class TextInjector {

    public static final String OK_DIRECT = "inserted";
    public static final String OK_PASTE = "pasted";
    public static final String OK_CLIPBOARD = "copied to clipboard";

    private TextInjector() {
    }

    public static String insert(AccessibilityService service, String text) {
        String mode = new AppSettings(service).insertMode();
        if (AppSettings.INSERT_CLIPBOARD.equals(mode)) {
            copyToClipboard(service, text);
            return OK_CLIPBOARD;
        }
        AccessibilityNodeInfo node = focusedEditable(service);
        if (node == null) {
            copyToClipboard(service, text);
            return OK_CLIPBOARD;
        }
        try {
            if (AppSettings.INSERT_PRIME.equals(mode)) {
                copyToClipboard(service, text);
                if (node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                    return OK_PASTE;
                }
                // fall through to direct insertion
            }
            if (insertDirect(node, text)) {
                return OK_DIRECT;
            }
            copyToClipboard(service, text);
            if (node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                return OK_PASTE;
            }
            return OK_CLIPBOARD;
        } finally {
            node.recycle();
        }
    }

    public static void copyToClipboard(Context context, String text) {
        ClipboardManager cm = (ClipboardManager) context
                .getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("TinyVani dictation", text));
        }
    }

    /** The focused editable node, or the first editable descendant of the root. */
    public static AccessibilityNodeInfo focusedEditable(AccessibilityService service) {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) {
            return null;
        }
        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focused != null && focused.isEditable()) {
            return focused;
        }
        if (focused != null) {
            focused.recycle();
        }
        AccessibilityNodeInfo found = firstEditable(root);
        root.recycle(); // firstEditable() returns an obtained copy when it hits
        return found;
    }

    private static AccessibilityNodeInfo firstEditable(AccessibilityNodeInfo node) {
        if (node.isEditable()) {
            return AccessibilityNodeInfo.obtain(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) {
                continue;
            }
            AccessibilityNodeInfo hit = firstEditable(child);
            child.recycle();
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private static boolean insertDirect(AccessibilityNodeInfo node, String text) {
        CharSequence current = node.getText();
        String existing = current == null ? "" : current.toString();
        int start = existing.length();
        int end = existing.length();
        if (Build.VERSION.SDK_INT >= 26) {
            int s = node.getTextSelectionStart();
            int e = node.getTextSelectionEnd();
            if (s >= 0 && e >= s && e <= existing.length()) {
                start = s;
                end = e;
            }
        }
        String combined = existing.substring(0, start) + text + existing.substring(end);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, combined);
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }
}
