package dev.tinyvani.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Transcription history, Whisperian-style: search box, "Failed only" filter,
 * entries grouped by day, each with Copy / Reprocess / Delete. Reprocess
 * opens the details view where the active profile's post-processing can be
 * run again over the raw text.
 */
public class HistoryActivity extends Activity {

    private LinearLayout listView;
    private EditText searchView;
    private Button failedOnlyView;
    private boolean failedOnly;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<HistoryStore.Entry> all = new ArrayList<>();
    private final List<Integer> visibleIndex = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);
        listView = findViewById(R.id.historyList);
        searchView = findViewById(R.id.search);
        failedOnlyView = findViewById(R.id.failedOnly);
        Button clear = findViewById(R.id.clearHistory);

        failedOnlyView.setOnClickListener(v -> {
            failedOnly = !failedOnly;
            failedOnlyView.setBackgroundResource(failedOnly
                    ? R.drawable.bg_primary : R.drawable.bg_secondary);
            failedOnlyView.setTextColor(failedOnly ? 0xFFFFFFFF : 0xFF2B2825);
            render();
        });
        searchView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                render();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.clear_history)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.remove, (d, w) -> {
                    new HistoryStore(this).clear();
                    reload();
                })
                .show());
        reload();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }

    private void reload() {
        all.clear();
        all.addAll(new HistoryStore(this).list());
        render();
    }

    private void render() {
        if (listView == null) {
            return;
        }
        listView.removeAllViews();
        visibleIndex.clear();
        String query = searchView == null ? "" : searchView.getText().toString().trim().toLowerCase(Locale.ROOT);
        int section = -1; // 0 today, 1 earlier
        for (int i = 0; i < all.size(); i++) {
            HistoryStore.Entry e = all.get(i);
            if (failedOnly && !e.failed()) {
                continue;
            }
            if (!query.isEmpty() && !e.text.toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            int s = isToday(e.at) ? 0 : 1;
            if (s != section) {
                section = s;
                TextView head = new TextView(this);
                head.setText(s == 0 ? R.string.history_today : R.string.history_earlier);
                head.setTextSize(13);
                head.setTextColor(0xFF7A7268);
                head.setPadding(0, dp(14), 0, dp(6));
                listView.addView(head, matchWrap());
            }
            visibleIndex.add(i);
            listView.addView(card(e, i), cardParams());
        }
        if (visibleIndex.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.history_empty);
            empty.setTextColor(0xFF7A7268);
            empty.setPadding(0, dp(20), 0, 0);
            listView.addView(empty, matchWrap());
        }
    }

    private View card(HistoryStore.Entry e, int indexInAll) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad);
        card.setOnClickListener(v -> showDetails(e));

        TextView text = new TextView(this);
        text.setText(e.text);
        text.setTextSize(15);
        text.setTextColor(0xFF2B2825);
        text.setMaxLines(3);
        card.addView(text, matchWrap());

        TextView meta = new TextView(this);
        String who = e.profile.isEmpty() ? "TinyVani" : e.profile;
        meta.setText(who + (e.failed() ? " · " + e.meta : "")
                + " · " + new SimpleDateFormat("hh:mm a", Locale.US).format(new Date(e.at)));
        meta.setTextSize(12);
        meta.setTextColor(0xFF7A7268);
        meta.setPadding(0, dp(6), 0, 0);
        card.addView(meta, matchWrap());

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, 0);
        card.addView(row, matchWrap());

        Button copy = smallButton(getString(R.string.action_copy));
        copy.setOnClickListener(v -> {
            copyToClipboard(e.text);
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        });
        row.addView(copy, weighted());

        Button reprocess = smallButton(getString(R.string.action_reprocess));
        reprocess.setOnClickListener(v -> showDetails(e));
        row.addView(reprocess, weighted());

        Button delete = smallButton(getString(R.string.action_delete));
        delete.setOnClickListener(v -> {
            new HistoryStore(this).delete(indexInAll);
            reload();
        });
        row.addView(delete, weighted());
        return card;
    }

    private void showDetails(HistoryStore.Entry e) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        form.setPadding(pad, pad, pad, pad);

        Button run = new Button(this);
        run.setText(R.string.run_postprocessing);
        run.setAllCaps(false);
        run.setTextColor(0xFFFFFFFF);
        run.setBackgroundResource(R.drawable.bg_primary);
        run.setMinHeight(dp(52));
        form.addView(run, matchWrap());

        TextView body = new TextView(this);
        body.setText(e.text);
        body.setTextSize(16);
        body.setTextColor(0xFF2B2825);
        body.setPadding(0, dp(16), 0, 0);
        form.addView(body, matchWrap());

        final Profiles.Profile profile = new Profiles(this).active();
        run.setOnClickListener(v -> {
            body.setText("Running " + profile.name + "…");
            io.execute(() -> {
                String out = PostProcessor.apply(profile, e.raw);
                new HistoryStore(this).add(out, e.raw, "reprocessed", profile.name);
                runOnUiThread(() -> {
                    body.setText(out);
                    run.setText(R.string.run_postprocessing);
                });
            });
        });

        new AlertDialog.Builder(this)
                .setTitle(R.string.details_title)
                .setView(form)
                .setPositiveButton(R.string.action_copy, (d, w) -> {
                    copyToClipboard(body.getText().toString());
                    Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void copyToClipboard(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("TinyVani transcription", text));
        }
    }

    private Button smallButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(0xFF2B2825);
        b.setBackgroundResource(R.drawable.bg_chip);
        b.setMinHeight(dp(42));
        return b;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        return lp;
    }

    private LinearLayout.LayoutParams weighted() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        lp.gravity = Gravity.CENTER_VERTICAL;
        return lp;
    }

    private boolean isToday(long at) {
        Calendar a = Calendar.getInstance();
        a.setTimeInMillis(at);
        Calendar b = Calendar.getInstance();
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
