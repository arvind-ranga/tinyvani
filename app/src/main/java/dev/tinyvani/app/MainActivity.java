package dev.tinyvani.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.media.projection.MediaProjectionManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.widget.Switch;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends Activity {

    private static final String TAG = "tinyvani";

    private static final int REQ_PICK = 1001;
    private static final int REQ_MIC = 1002;
    private static final int REQ_MIC_LIVE = 1005;
    private static final int REQ_IMPORT = 1003;
    private static final int REQ_SAVE = 1004;
    private static final int REQ_PROJECTION = 1006;
    private static final int REQ_OVERLAY = 1007;

    /** "Auto": let the engine pick among the pack's languages. */
    private static final String AUTO = "auto (detect)";
    private static final String AUTO_CODE = "auto";

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final WavRecorder recorder = new WavRecorder();
    private final MicCapture mic = new MicCapture();
    private final List<File> packFiles = new ArrayList<>();

    private Spinner packView;
    private Spinner langView;
    private Button pickView;
    private Button recView;
    private Button liveView;
    private Button importView;
    private Button saveView;
    private Button shareView;
    private Button copyView;
    private Button sttView;
    private Button removeView;
    private Button logView;
    private Button enableView;
    private Button telegramView;
    private Button subtitlesView;
    private Button toolbarView;
    private Button keyboardView;
    private Button historyView;
    private Button profileEditView;
    private Button tileView;
    private Button modelView;
    private Button toolbarSettingsView;
    private Button diagView;
    private LinearLayout modesListView;
    private LinearLayout recentListView;
    private Switch vibrationSwitch;
    private Switch autoStartSwitch;
    private Spinner insertModeView;
    private Spinner historyKeepView;
    private ProgressBar progress;
    private TextView statusView;
    private TextView outView;
    private TextView partialView;
    private TextView metaView;
    private TextView hintView;

    private volatile boolean live;
    private volatile long liveSession;
    private final StringBuilder liveCommitted = new StringBuilder();
    private final AtomicInteger liveQueued = new AtomicInteger();

    private Prefs prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = new Prefs(this);

        packView = findViewById(R.id.pack);
        langView = findViewById(R.id.lang);
        pickView = findViewById(R.id.pick);
        recView = findViewById(R.id.rec);
        liveView = findViewById(R.id.live);
        importView = findViewById(R.id.importBtn);
        saveView = findViewById(R.id.saveBtn);
        shareView = findViewById(R.id.shareBtn);
        copyView = findViewById(R.id.copy);
        sttView = findViewById(R.id.sttBtn);
        removeView = findViewById(R.id.removeBtn);
        logView = findViewById(R.id.logBtn);
        enableView = findViewById(R.id.enableBtn);
        telegramView = findViewById(R.id.telegramBtn);
        subtitlesView = findViewById(R.id.subtitlesBtn);
        toolbarView = findViewById(R.id.toolbarBtn);
        keyboardView = findViewById(R.id.keyboardBtn);
        historyView = findViewById(R.id.historyBtn);
        profileEditView = findViewById(R.id.profileEditBtn);
        tileView = findViewById(R.id.tileBtn);
        modelView = findViewById(R.id.modelBtn);
        toolbarSettingsView = findViewById(R.id.toolbarSettingsBtn);
        diagView = findViewById(R.id.diagBtn);
        modesListView = findViewById(R.id.modesList);
        recentListView = findViewById(R.id.recentList);
        vibrationSwitch = findViewById(R.id.settingsVibration);
        autoStartSwitch = findViewById(R.id.settingsAutoStart);
        insertModeView = findViewById(R.id.insertMode);
        historyKeepView = findViewById(R.id.historyKeep);
        progress = findViewById(R.id.prog);
        statusView = findViewById(R.id.status);
        outView = findViewById(R.id.out);
        partialView = findViewById(R.id.partial);
        metaView = findViewById(R.id.meta);
        hintView = findViewById(R.id.hint);
        requireViews();

        if (prefs.lastText().isEmpty()) {
            outView.setText(getString(R.string.empty_state));
        } else {
            outView.setText(prefs.lastText());
        }
        metaView.setText(prefs.lastMeta());

        // A native crash cannot be caught in-process. The marker is written with
        // commit() right before entering the engine and cleared right after, so
        // one still being there means the previous process died inside it.
        String inflight = prefs.takeInflight();
        if (inflight != null) {
            int crashes = prefs.bumpCrash(inflight);
            prefs.setSafeMode(crashes >= 2);
            ModelStore.log(this, "previous run died during: " + inflight);
        }

        pickView.setOnClickListener(v -> pickAudio());
        recView.setOnClickListener(v -> toggleRecording());
        liveView.setOnClickListener(v -> toggleLive());
        importView.setOnClickListener(v -> importModels());
        saveView.setOnClickListener(v -> saveText());
        shareView.setOnClickListener(v -> shareText());
        copyView.setOnClickListener(v -> copyResult());
        logView.setOnClickListener(v -> copyLog());
        removeView.setOnClickListener(v -> confirmRemoveModels());
        enableView.setOnClickListener(v -> enableModels());
        sttView.setOnClickListener(v -> openSttSettings());
        telegramView.setOnClickListener(v -> shareToTelegram());
        subtitlesView.setOnClickListener(v -> startLiveSubtitles());
        toolbarView.setOnClickListener(v -> openAccessibilitySettings());
        keyboardView.setOnClickListener(v -> openImeSettings());
        historyView.setOnClickListener(v ->
                startActivity(new Intent(this, HistoryActivity.class)));
        profileEditView.setOnClickListener(v -> showProfileEditor(null));
        modelView.setOnClickListener(v -> showModelSheet());
        tileView.setOnClickListener(v -> requestAddTile());
        toolbarSettingsView.setOnClickListener(v ->
                startActivity(new Intent(this, ToolbarSettingsActivity.class)));
        diagView.setOnClickListener(v -> showDiagnostics());
        initSettingsWidgets();

        packView.setOnItemSelectedListener(new SimpleItemSelected() {
            @Override
            public void onItemSelected(int position) {
                if (position >= 0 && position < packFiles.size()) {
                    File chosen = packFiles.get(position);
                    prefs.setSelectedPack(chosen.getName());
                    showLanguagesFor(chosen);
                }
            }
        });

        hintView.setMovementMethod(LinkMovementMethod.getInstance());

        if (prefs.safeMode()) {
            statusView.setText(R.string.safe_mode_status);
            enableView.setVisibility(View.VISIBLE);
        } else if (prefs.lastCrash() != null) {
            statusView.setText(getString(R.string.crashed_before, prefs.lastCrash()));
        }

        refreshProfiles();
        refreshRecent();
        maybeOnboard();
        updateButtons();
        offerRecovery();
        io.execute(() -> {
            try {
                ModelStore.installBundled(this);
            } catch (Throwable t) {
                Log.e(TAG, "bundled model install failed", t);
            }
            ui.post(this::refreshModels);
        });
        handleShareIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShareIntent(intent);
    }

    // --- model management ----------------------------------------------------

    /** UI thread: rebuild the pack list. Never touches the engine. */
    private void refreshModels() {
        List<File> packs = ModelStore.packs(this);
        packFiles.clear();
        packFiles.addAll(packs);

        List<String> labels = new ArrayList<>();
        for (File f : packs) {
            labels.add(f.getName() + "  (" + String.format(Locale.US, "%.1f MB", f.length() / 1048576.0) + ")");
        }
        packView.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, labels));

        if (packs.isEmpty()) {
            langView.setAdapter(new ArrayAdapter<>(this,
                    android.R.layout.simple_spinner_dropdown_item, new String[0]));
            statusView.setText(ModelStore.hasVad(this)
                    ? R.string.status_no_packs
                    : R.string.status_no_models);
            updateButtons();
            return;
        }
        if (!ModelStore.hasVad(this)) {
            statusView.setText(R.string.status_no_vad);
            updateButtons();
            return;
        }
        statusView.setText(ModelStore.describe(this));
        showLanguagesFor(packs.get(Math.max(0, packView.getSelectedItemPosition())));
        updateButtons();
    }

    /**
     * Language list without loading the pack: cached from a previous run,
     * otherwise guessed from the file name (en-ru-uk.tzf -> en,ru,uk). A fixed
     * language comes first and is the default: with several languages the
     * engine runs a pass in each and readily settles on "en".
     */
    private void showLanguagesFor(File pack) {
        if (pack == null) {
            return;
        }
        List<String> codes = new ArrayList<>();
        String cached = prefs.langsFor(pack);
        if (!cached.isEmpty()) {
            for (String c : cached.split(",")) {
                if (!c.isEmpty() && !codes.contains(c)) {
                    codes.add(c);
                }
            }
        }
        if (codes.isEmpty()) {
            String stem = pack.getName();
            int dot = stem.lastIndexOf('.');
            if (dot > 0) {
                stem = stem.substring(0, dot);
            }
            for (String token : stem.split("[-_,]")) {
                String t = token.trim().toLowerCase(Locale.ROOT);
                if (t.length() >= 2 && t.length() <= 3 && !codes.contains(t)) {
                    codes.add(t);
                }
            }
        }
        if (codes.isEmpty()) {
            codes.add("en");
        }
        codes.add(0, AUTO);
        langView.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, codes));

        String cachedLang = prefs.choiceFor(pack);
        if (cachedLang != null) {
            for (int i = 0; i < codes.size(); i++) {
                if (codes.get(i).equalsIgnoreCase(cachedLang)) {
                    langView.setSelection(i);
                    return;
                }
            }
        }
        if (codes.size() > 1) {
            langView.setSelection(1);
        }
    }

    private void confirmRemoveModels() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.remove_models)
                .setMessage(R.string.remove_models_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.remove, (d, w) -> {
                    Engine.get().unload(null);
                    ModelStore.clear(this);
                    prefs.clearCrashState();
                    enableView.setVisibility(View.GONE);
                    refreshModels();
                    toast(R.string.models_removed);
                })
                .show();
    }

    private void enableModels() {
        prefs.clearCrashState();
        enableView.setVisibility(View.GONE);
        statusView.setText(R.string.models_enabled);
        updateButtons();
    }

    private void importModels() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, REQ_IMPORT);
    }

    // --- audio in ------------------------------------------------------------

    private void pickAudio() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        startActivityForResult(intent, REQ_PICK);
    }

    private void toggleRecording() {
        if (recorder.isRecording()) {
            File wav = recorder.stop();
            updateButtons();
            if (wav != null && wav.length() > 44) {
                transcribe(wav);
            } else {
                setBusy(false, getString(R.string.recording_empty));
            }
            return;
        }
        if (!hasMic(this)) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        startRecording();
    }

    private void startRecording() {
        try {
            recorder.start(new File(getCacheDir(), "rec.wav"));
            outView.setText("");
            partialView.setText("");
            metaView.setText("");
            statusView.setText(R.string.recording);
            updateButtons();
        } catch (Throwable t) {
            Log.e(TAG, "record failed", t);
            fail(messageOf(t));
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults.length > 0
                && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (requestCode == REQ_MIC_LIVE) {
            if (granted) {
                startLive();
            } else {
                fail(getString(R.string.mic_denied));
            }
            return;
        }
        if (requestCode == REQ_MIC) {
            if (granted) {
                startRecording();
            } else {
                fail(getString(R.string.mic_denied));
            }
        }
    }

    // --- live streaming ------------------------------------------------------

    private void toggleLive() {
        if (live) {
            stopLive();
            return;
        }
        if (!hasMic(this)) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC_LIVE);
            return;
        }
        startLive();
    }

    private void startLive() {
        final File pack = selectedPack();
        if (pack == null || prefs.safeMode()) {
            fail(getString(prefs.safeMode() ? R.string.err_safe_mode : R.string.err_no_pack));
            return;
        }
        outView.setText("");
        partialView.setText("");
        liveCommitted.setLength(0);
        live = true;
        setBusy(true, getString(R.string.live_starting));
        final String wanted = selectedLang();

        Engine.get().submit(pack.getAbsolutePath(), h -> {
            final String langs = recognizeLangs(wanted, h.langs());
            persistLang(pack, wanted, h.langs());
            TinyAsr.nativePinFast();
            liveSession = TinyAsr.nativeSessionNew(h.models(), langs,
                    AUTO_CODE.equals(wanted) ? null : wanted, 0);
            if (liveSession == 0) {
                live = false;
                liveSession = 0;
                throw new IllegalStateException(getString(R.string.err_session));
            }
            ui.post(() -> {
                if (!live) {
                    return;
                }
                statusView.setText(getString(R.string.live_running,
                        AUTO_CODE.equals(wanted) ? getString(R.string.live_detecting) : wanted));
                updateLiveText();
                try {
                    mic.start(this::onLiveChunk);
                } catch (Throwable t) {
                    Log.e(TAG, "mic failed", t);
                    fail(messageOf(t));
                    stopLive();
                }
                updateButtons();
            });
        }, error -> {
            if (!live) {
                return;
            }
            if (error != null) {
                live = false;
                liveSession = 0;
                ui.post(() -> {
                    fail(error);
                    updateButtons();
                });
            }
        });
        updateButtons();
    }

    /** Called on the mic thread; the engine calls are queued and may drop. */
    private void onLiveChunk(byte[] pcm, int length, float level) {
        final long session = liveSession;
        if (!live || session == 0) {
            return;
        }
        // Drop the chunk instead of queueing without bound: if the recognizer
        // falls behind real time, old audio is worth less than staying live.
        if (liveQueued.get() > 8) {
            return;
        }
        liveQueued.incrementAndGet();
        final float[] f = Engine.pcm16ToFloat(pcm, length);
        Engine.get().submit(null, h -> {
            if (!live || liveSession != session) {
                return;
            }
            try {
                String json = TinyAsr.nativeSessionPush(session, f, f.length);
                if (json != null && json.length() > 2) {
                    handleEvents(json);
                }
            } finally {
                liveQueued.decrementAndGet();
            }
        }, null);
    }

    private void stopLive() {
        final long session = liveSession;
        live = false;
        mic.stop();
        if (session != 0) {
            Engine.get().submit(null, h -> {
                String json = TinyAsr.nativeSessionFinish(session);
                if (json != null && json.length() > 2) {
                    handleEvents(json);
                }
                TinyAsr.nativeSessionFree(session);
            }, error -> {
                liveSession = 0;
                ui.post(() -> {
                    partialView.setText("");
                    onResult(liveCommitted.toString().trim(), getString(R.string.meta_live));
                });
            });
        } else {
            partialView.setText("");
            onResult(liveCommitted.toString().trim(), getString(R.string.meta_live));
        }
        updateButtons();
    }

    /** Applies one JSON event array. Called on the engine thread. */
    private void handleEvents(String json) {
        try {
            final String[] partial = {null};
            final boolean[] changed = {false};
            Transcript.dispatch(json, new Transcript.Sink() {
                @Override
                public void commit(String text) {
                    if (liveCommitted.length() > 0) {
                        liveCommitted.append(' ');
                    }
                    liveCommitted.append(text);
                    changed[0] = true;
                }

                @Override
                public void partial(String text) {
                    partial[0] = text;
                }

                @Override
                public void language(String lang) {
                }
            });
            final String committed = liveCommitted.toString();
            final String tail = partial[0];
            if (changed[0] || tail != null) {
                ui.post(() -> {
                    // Painted even after Stop: the last commits and finish
                    // arrive while the session is winding down.
                    outView.setText(committed.isEmpty() ? getString(R.string.empty_state) : committed);
                    partialView.setText(tail == null ? "" : tail);
                });
            }
        } catch (Exception e) {
            Log.w(TAG, "bad events: " + json, e);
        }
    }

    private void updateLiveText() {
        outView.setText(liveCommitted.length() == 0
                ? getString(R.string.empty_state) : liveCommitted.toString());
        if (liveCommitted.length() == 0) {
            statusView.setText(R.string.live_silent);
        }
    }

    // --- transcription -------------------------------------------------------

    private File selectedPack() {
        if (packFiles.isEmpty()) {
            return null;
        }
        int pos = Math.max(0, Math.min(packFiles.size() - 1, packView.getSelectedItemPosition()));
        return packFiles.get(pos);
    }

    private String selectedLang() {
        Object item = langView.getSelectedItem();
        String s = item == null ? "en" : String.valueOf(item);
        return AUTO.equals(s) ? AUTO_CODE : s;
    }

    /**
     * Which language(s) to hand the engine. A fixed code pins the pack to that
     * language (one pass, the words asked for); "auto" passes every language,
     * so the engine runs a pass in each and keeps the surest — much slower, and
     * for short or unclear audio it readily settles on "en".
     */
    private String recognizeLangs(String wanted, String[] langs) {
        if (AUTO_CODE.equals(wanted)) {
            List<String> all = new ArrayList<>();
            if (langs != null) {
                for (String c : langs) {
                    if (c != null && !c.isEmpty()) {
                        all.add(c);
                    }
                }
            }
            return all.isEmpty() ? AUTO_CODE : TextUtils.join(",", all);
        }
        return wanted;
    }

    private void transcribe(File audio) {
        if (prefs.safeMode()) {
            fail(getString(R.string.err_safe_mode));
            return;
        }
        final File pack = selectedPack();
        if (pack == null) {
            fail(getString(R.string.err_no_pack));
            return;
        }
        final String wanted = selectedLang();
        setBusy(true, getString(R.string.loading_pack, pack.getName()));
        Engine.get().submit(pack.getAbsolutePath(), h -> {
            final String langs = recognizeLangs(wanted, h.langs());
            persistLang(pack, wanted, h.langs());
            ui.post(() -> setBusy(true, getString(R.string.transcribing)));
            markInflight("transcribe " + audio.getName());
            try {
                Transcriber.Result r = Transcriber.transcribe(h.models(), audio, langs);
                String shown = AUTO_CODE.equals(wanted) && r.detectedLang != null ? r.detectedLang : wanted;
                ui.post(() -> onResult(r.text, getString(R.string.meta_file,
                        shown, r.decodeMs, r.runMs)));
            } finally {
                clearInflight();
            }
        }, error -> ui.post(() -> {
            if (error != null) {
                ModelStore.log(this, "transcribe failed: " + error);
                fail(error);
            } else {
                setBusy(false, null);
            }
        }));
    }

    private void persistLang(File pack, String wanted, String[] langs) {
        prefs.setChoice(pack, wanted);
        if (langs != null) {
            prefs.setLangs(pack, TextUtils.join(",", langs));
        }
    }

    private void onResult(String text, String meta) {
        boolean empty = text == null || text.trim().isEmpty();
        outView.setText(empty ? getString(R.string.empty_state) : text);
        partialView.setText("");
        metaView.setText(meta);
        statusView.setText(empty ? R.string.status_nothing : R.string.status_done);
        prefs.setLastResult(outView.getText().toString(), meta);
        if (!empty) {
            new HistoryStore(this).add(text.trim(), meta, "");
        }
        prefs.clearCrashState();
        setBusy(false, null);
        if (!empty) {
            refreshRecent();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (modesListView != null) {
            refreshProfiles();
            refreshRecent();
        }
    }

    // --- share / view intake -------------------------------------------------

    private void handleShareIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (!Intent.ACTION_SEND.equals(action) && !Intent.ACTION_VIEW.equals(action)) {
            return;
        }
        Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri == null) {
            uri = intent.getData();
        }
        if (uri == null) {
            return;
        }
        final Uri target = uri;
        setBusy(true, getString(R.string.copying_audio));
        io.execute(() -> {
            File local = null;
            try {
                local = copyToCache(target, "shared.dat");
                final File audio = local;
                ui.post(() -> transcribe(audio));
            } catch (Throwable t) {
                Log.e(TAG, "shared audio failed", t);
                ui.post(() -> fail(messageOf(t)));
            }
        });
    }

    // --- results -------------------------------------------------------------

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
                LiveSubtitlesService.start(this, data);
                toast(R.string.subtitles_started);
            }
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            return;
        }

        if (requestCode == REQ_PICK && data.getData() != null) {
            final Uri uri = data.getData();
            setBusy(true, getString(R.string.copying_audio));
            io.execute(() -> {
                try {
                    File local = copyToCache(uri, "input.dat");
                    ui.post(() -> transcribe(local));
                } catch (Throwable t) {
                    Log.e(TAG, "audio import failed", t);
                    ui.post(() -> fail(messageOf(t)));
                }
            });
            return;
        }

        if (requestCode == REQ_IMPORT) {
            final List<Uri> uris = new ArrayList<>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    uris.add(clip.getItemAt(i).getUri());
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (uris.isEmpty()) {
                return;
            }
            setBusy(true, getString(R.string.importing, uris.size()));
            io.execute(() -> {
                int ok = 0;
                String error = null;
                for (Uri uri : uris) {
                    try {
                        File f = ModelStore.importUri(this, uri);
                        ModelStore.log(this, "imported " + f.getName() + " " + f.length());
                        ok++;
                    } catch (Throwable t) {
                        Log.e(TAG, "import failed: " + uri, t);
                        error = messageOf(t);
                    }
                }
                final int imported = ok;
                final String err = error;
                ui.post(() -> {
                    setBusy(false, getString(R.string.imported, imported)
                            + (err != null ? " · " + err : ""));
                    refreshModels();
                });
            });
            return;
        }

        if (requestCode == REQ_SAVE && data.getData() != null) {
            final Uri uri = data.getData();
            final String text = outView.getText().toString();
            io.execute(() -> {
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os == null) {
                        throw new IOException("cannot write " + uri);
                    }
                    os.write(text.getBytes(StandardCharsets.UTF_8));
                    ui.post(() -> toast(R.string.saved));
                } catch (Throwable t) {
                    Log.e(TAG, "save failed", t);
                    ui.post(() -> fail(messageOf(t)));
                }
            });
        }
    }

    private void saveText() {
        if (hasNoResult()) {
            toast(R.string.nothing_to_save);
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, "transcript.txt");
        startActivityForResult(intent, REQ_SAVE);
    }

    /** Writes the transcript to shared storage and hands it to any app. */
    private void shareText() {
        if (hasNoResult()) {
            toast(R.string.nothing_to_share);
            return;
        }
        final String text = outView.getText().toString();
        io.execute(() -> {
            try {
                File f = ShareFiles.newTranscript(this, text);
                final Uri uri = ShareFiles.shareUri(this, f);
                ui.post(() -> {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_TEXT, text);
                    if (uri != null) {
                        send.putExtra(Intent.EXTRA_STREAM, uri);
                        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    }
                    startActivity(Intent.createChooser(send, getString(R.string.share_transcript)));
                });
            } catch (Throwable t) {
                Log.e(TAG, "share failed", t);
                ui.post(() -> fail(messageOf(t)));
            }
        });
    }

    private void copyResult() {
        CharSequence text = outView.getText();
        if (hasNoResult()) {
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("transcript", text));
        toast(R.string.copied);
    }

    private void copyLog() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        String log = ModelStore.readLog(this);
        cm.setPrimaryClip(ClipData.newPlainText("tinyasr log", log.isEmpty() ? "(empty)" : log));
        toast(R.string.log_copied);
    }

    /** Opens the system speech-recognition picker, where this app can be chosen. */
    private void openSttSettings() {
        Intent intent = new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS);
        try {
            startActivity(intent);
            toast(R.string.stt_hint);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
                toast(R.string.stt_hint);
            } catch (Throwable t2) {
                fail(getString(R.string.stt_manual));
            }
        }
    }

    // --- helpers -------------------------------------------------------------

    /**
     * A missing view id is a build-time mistake, but the symptom is a shrug of
     * a NullPointerException on the first tap. Name it here instead, right at
     * startup, and put it in the log so "Copy log" can show it.
     */
    private void requireViews() {
        List<String> missing = new ArrayList<>();
        check(missing, packView, "pack");
        check(missing, langView, "lang");
        check(missing, pickView, "pick");
        check(missing, recView, "rec");
        check(missing, liveView, "live");
        check(missing, importView, "importBtn");
        check(missing, saveView, "saveBtn");
        check(missing, shareView, "shareBtn");
        check(missing, copyView, "copy");
        check(missing, sttView, "sttBtn");
        check(missing, removeView, "removeBtn");
        check(missing, logView, "logBtn");
        check(missing, enableView, "enableBtn");
        check(missing, progress, "prog");
        check(missing, statusView, "status");
        check(missing, outView, "out");
        check(missing, partialView, "partial");
        check(missing, metaView, "meta");
        check(missing, hintView, "hint");
        check(missing, telegramView, "telegramBtn");
        check(missing, subtitlesView, "subtitlesBtn");
        check(missing, toolbarView, "toolbarBtn");
        check(missing, keyboardView, "keyboardBtn");
        check(missing, historyView, "historyBtn");
        check(missing, profileEditView, "profileEditBtn");
        check(missing, modesListView, "modesList");
        check(missing, recentListView, "recentList");
        check(missing, tileView, "tileBtn");
        check(missing, modelView, "modelBtn");
        check(missing, vibrationSwitch, "settingsVibration");
        check(missing, autoStartSwitch, "settingsAutoStart");
        check(missing, insertModeView, "insertMode");
        check(missing, historyKeepView, "historyKeep");
        check(missing, toolbarSettingsView, "toolbarSettingsBtn");
        check(missing, diagView, "diagBtn");
        if (!missing.isEmpty()) {
            String what = "layout is missing views: " + TextUtils.join(", ", missing);
            ModelStore.log(this, what);
            throw new IllegalStateException(what);
        }
    }

    private static void check(List<String> missing, View view, String id) {
        if (view == null) {
            missing.add(id);
        }
    }

    private boolean hasNoResult() {
        String s = outView.getText().toString().trim();
        return s.isEmpty() || s.equals(getString(R.string.empty_state));
    }

    private File copyToCache(Uri uri, String name) throws IOException {
        File local = new File(getCacheDir(), name);
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream os = new FileOutputStream(local)) {
            if (in == null) {
                throw new IOException("cannot open " + uri);
            }
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
            }
        }
        return local;
    }

    private static String messageOf(Throwable t) {
        String m = t.getMessage();
        return m == null || m.isEmpty() ? t.getClass().getSimpleName() : m;
    }

    private static boolean hasMic(Context context) {
        return context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void setBusy(boolean isBusy, String status) {
        progress.setVisibility(isBusy ? View.VISIBLE : View.GONE);
        importView.setEnabled(!isBusy);
        boolean enabled = !isBusy && !hasNoResult();
        saveView.setEnabled(enabled);
        shareView.setEnabled(enabled);
        if (telegramView != null) {
            telegramView.setEnabled(enabled);
        }
        copyView.setEnabled(enabled);
        removeView.setEnabled(!isBusy);
        logView.setEnabled(!isBusy);
        sttView.setEnabled(!isBusy);
        if (status != null) {
            statusView.setText(status);
        }
        updateButtons();
    }

    private void updateButtons() {
        boolean canStart = !prefs.safeMode() && !packFiles.isEmpty()
                && ModelStore.hasVad(this) && !recorder.isRecording() && !live;
        pickView.setEnabled(canStart && progress.getVisibility() != View.VISIBLE);
        recView.setEnabled(canStart || recorder.isRecording());
        recView.setText(recorder.isRecording() ? R.string.stop_recording : R.string.record);
        liveView.setEnabled(live || canStart);
        liveView.setText(live ? R.string.stop_live : R.string.live);
        enableView.setVisibility(prefs.safeMode() ? View.VISIBLE : View.GONE);
    }

    private void fail(String message) {
        setBusy(false, getString(R.string.error_prefix, message == null ? "" : message));
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void toast(int res) {
        Toast.makeText(this, res, Toast.LENGTH_SHORT).show();
    }

    private void markInflight(String what) {
        prefs.markInflight(what);
    }

    private void clearInflight() {
        prefs.clearInflight();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (recorder.isRecording()) {
            recorder.stop();
        }
        if (live) {
            stopLive();
        }
        Engine.get().unload(null);
        io.shutdownNow();
    }


    // --- TinyVani everywhere surfaces ----------------------------------------

    private void shareToTelegram() {
        if (hasNoResult()) {
            toast(R.string.nothing_to_share);
            return;
        }
        String text = outView.getText().toString();
        if (TelegramShare.isTelegramInstalled(this)) {
            TelegramShare.shareText(this, text);
        } else {
            TelegramShare.shareText(this, text); // chooser fallback inside
        }
    }

    private void startLiveSubtitles() {
        if (Build.VERSION.SDK_INT < 29) {
            fail(getString(R.string.subtitles_needs_android10));
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            try {
                startActivityForResult(intent, REQ_OVERLAY);
                toast(R.string.subtitles_needs_overlay);
            } catch (ActivityNotFoundException e) {
                fail(getString(R.string.subtitles_needs_overlay));
            }
            return;
        }
        MediaProjectionManager pm = (MediaProjectionManager)
                getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (pm == null) {
            fail("Screen capture is unavailable on this device.");
            return;
        }
        try {
            startActivityForResult(pm.createScreenCaptureIntent(), REQ_PROJECTION);
        } catch (Throwable t) {
            fail(messageOf(t));
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            toast(R.string.toolbar_hint);
        } catch (Throwable t) {
            fail(messageOf(t));
        }
    }

    private void openImeSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
            toast(R.string.keyboard_hint);
        } catch (Throwable t) {
            fail(messageOf(t));
        }
    }

    /** Builds the Whisperian-style mode cards (tap to activate, copy, edit). */
    private void refreshProfiles() {
        if (modesListView == null) {
            return;
        }
        modesListView.removeAllViews();
        Profiles profiles = new Profiles(this);
        java.util.List<Profiles.Profile> all = profiles.all();
        String activeId = profiles.active().id;
        int pad = dp(16);
        for (Profiles.Profile profile : all) {
            boolean isActive = profile.id.equals(activeId);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setBackgroundResource(R.drawable.bg_card);
            card.setPadding(pad, pad, pad, pad);
            card.setGravity(android.view.Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins(0, dp(4), 0, dp(4));
            card.setLayoutParams(cardLp);
            if (isActive) {
                card.setBackgroundResource(R.drawable.bg_secondary);
            }
            card.setOnClickListener(v -> {
                profiles.setActive(profile);
                refreshProfiles();
                Toast.makeText(this, profile.name + " active", Toast.LENGTH_SHORT).show();
            });

            TextView grip = new TextView(this);
            grip.setText("⋮⋮");
            grip.setTextColor(0xFF7A7268);
            grip.setPadding(0, 0, dp(10), 0);
            card.addView(grip, LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            card.addView(texts, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView name = new TextView(this);
            name.setText(profile.name + (isActive ? "  ·  Active" : ""));
            name.setTextSize(16);
            name.setTypeface(null, android.graphics.Typeface.BOLD);
            name.setTextColor(0xFF2B2825);
            texts.addView(name, LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);

            TextView engine = new TextView(this);
            String packLabel = profile.packName == null || profile.packName.isEmpty()
                    ? "tinyasr pack" : profile.packName;
            engine.setText("🎙 " + packLabel + " · " + profile.lang);
            engine.setTextSize(13);
            engine.setTextColor(0xFF2B2825);
            texts.addView(engine, LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);

            TextView post = new TextView(this);
            post.setText("✨ " + postLabel(profile));
            post.setTextSize(13);
            post.setTextColor(0xFF7A7268);
            texts.addView(post, LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);

            Button duplicate = new Button(this);
            duplicate.setText("⧉");
            duplicate.setAllCaps(false);
            duplicate.setBackgroundResource(R.drawable.bg_chip);
            duplicate.setTextColor(0xFF2B2825);
            duplicate.setOnClickListener(v -> {
                Profiles.Profile copy = cloneProfile(profile);
                profiles.upsert(copy);
                refreshProfiles();
                Toast.makeText(this, "Copied mode", Toast.LENGTH_SHORT).show();
            });
            card.addView(duplicate, new LinearLayout.LayoutParams(dp(44), dp(44)));

            Button edit = new Button(this);
            edit.setText("✎");
            edit.setAllCaps(false);
            edit.setTextColor(0xFFFFFFFF);
            edit.setBackgroundResource(R.drawable.bg_primary);
            LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(dp(48), dp(44));
            editLp.setMargins(dp(8), 0, 0, 0);
            edit.setOnClickListener(v -> showProfileEditor(profile));
            card.addView(edit, editLp);

            modesListView.addView(card);
        }
    }

    private static String postLabel(Profiles.Profile p) {
        if (Profiles.POST_NONE.equals(p.postMode)) {
            return "Off";
        }
        if (Profiles.POST_REGEX.equals(p.postMode) || !p.usesNetwork()) {
            return "Local cleanup";
        }
        String model = p.model == null || p.model.isEmpty() ? "AI" : p.model;
        return model;
    }

    private static Profiles.Profile cloneProfile(Profiles.Profile src) {
        Profiles.Profile copy = new Profiles.Profile();
        copy.name = src.name + " copy";
        copy.packName = src.packName;
        copy.lang = src.lang;
        copy.postMode = src.postMode;
        copy.endpoint = src.endpoint;
        copy.model = src.model;
        copy.apiKey = src.apiKey;
        copy.prompt = src.prompt;
        copy.trailingSpace = src.trailingSpace;
        copy.autoSend = src.autoSend;
        copy.replacements = src.replacements;
        return copy;
    }

    private void refreshRecent() {
        if (recentListView == null) {
            return;
        }
        recentListView.removeAllViews();
        java.util.List<HistoryStore.Entry> entries = new HistoryStore(this).list();
        int shown = 0;
        for (HistoryStore.Entry e : entries) {
            if (shown++ >= 5) {
                break;
            }
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card);
            int pad = dp(14);
            card.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(3), 0, dp(3));
            card.setLayoutParams(lp);
            TextView text = new TextView(this);
            text.setText(e.text);
            text.setTextSize(14);
            text.setTextColor(0xFF2B2825);
            text.setMaxLines(2);
            card.addView(text, LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            TextView meta = new TextView(this);
            meta.setText((e.profile.isEmpty() ? "TinyVani" : e.profile)
                    + " · " + new java.text.SimpleDateFormat("hh:mm a", Locale.US).format(new java.util.Date(e.at)));
            meta.setTextSize(11);
            meta.setTextColor(0xFF7A7268);
            card.addView(meta, LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            final String fullText = e.text;
            card.setOnClickListener(v -> {
                outView.setText(fullText);
                prefs.setLastResult(fullText, "history");
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("TinyVani transcription", fullText));
                toast(R.string.copied);
            });
            recentListView.addView(card);
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText(R.string.history_empty);
            empty.setTextColor(0xFF7A7268);
            empty.setTextSize(13);
            recentListView.addView(empty, LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
        }
    }

    private void initSettingsWidgets() {
        AppSettings settings = new AppSettings(this);
        vibrationSwitch.setChecked(settings.vibration());
        vibrationSwitch.setOnCheckedChangeListener((b, on) -> settings.setVibration(on));
        autoStartSwitch.setChecked(settings.imeAutoStart());
        autoStartSwitch.setOnCheckedChangeListener((b, on) -> settings.setImeAutoStart(on));

        String[] insertLabels = {"Direct — insert at cursor (ACTION_SET_TEXT)",
                "Prime — clipboard + paste", "Clipboard only"};
        String[] insertValues = {AppSettings.INSERT_DIRECT, AppSettings.INSERT_PRIME,
                AppSettings.INSERT_CLIPBOARD};
        insertModeView.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, insertLabels));
        int pos = 0;
        for (int i = 0; i < insertValues.length; i++) {
            if (insertValues[i].equals(settings.insertMode())) {
                pos = i;
            }
        }
        insertModeView.setSelection(pos);
        insertModeView.setOnItemSelectedListener(new SimpleItemSelected() {
            @Override
            public void onItemSelected(int position) {
                if (position >= 0 && position < insertValues.length) {
                    settings.setInsertMode(insertValues[position]);
                }
            }
        });

        String[] keepLabels = {"50", "200", "500", "1000"};
        int[] keepValues = {50, 200, 500, 1000};
        historyKeepView.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, keepLabels));
        int keepPos = 1;
        for (int i = 0; i < keepValues.length; i++) {
            if (keepValues[i] == settings.historyKeep()) {
                keepPos = i;
            }
        }
        historyKeepView.setSelection(keepPos);
        historyKeepView.setOnItemSelectedListener(new SimpleItemSelected() {
            @Override
            public void onItemSelected(int position) {
                if (position >= 0 && position < keepValues.length) {
                    settings.setHistoryKeep(keepValues[position]);
                }
            }
        });
    }

    private void maybeOnboard() {
        AppSettings settings = new AppSettings(this);
        if (settings.onboarded()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.onboarding_title)
                .setMessage("TinyVani can type for you in three ways:\n\n"
                        + "• Floating toolbar — a bubble over any text field (Accessibility)\n"
                        + "• Voice keyboard — speak instead of typing (IME)\n"
                        + "• Quick Settings tile — dictate from anywhere\n\n"
                        + "All transcription runs on-device with the TinyASR engine.")
                .setPositiveButton(R.string.floating_toolbar, (d, w) -> {
                    settings.setOnboarded();
                    openAccessibilitySettings();
                })
                .setNeutralButton(R.string.voice_keyboard, (d, w) -> {
                    settings.setOnboarded();
                    openImeSettings();
                })
                .setNegativeButton(android.R.string.cancel, (d, w) -> settings.setOnboarded())
                .show();
    }

    private void showModelSheet() {
        java.util.List<File> packs = ModelStore.packs(this);
        if (packs.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.transcription_model)
                    .setMessage(R.string.status_no_models)
                    .setPositiveButton(R.string.import_models, (d, w) -> importModels())
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        String remembered = prefs.selectedPack();
        java.util.List<String> labels = new ArrayList<>();
        for (File f : packs) {
            String check = remembered != null && remembered.equals(f.getName()) ? "  ✓" : "";
            labels.add(f.getName() + "  (" + String.format(Locale.US, "%.1f MB", f.length() / 1048576.0) + ")" + check);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.transcription_model)
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    packView.setSelection(which);
                    prefs.setSelectedPack(packs.get(which).getName());
                    Toast.makeText(this, packs.get(which).getName(), Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton(R.string.import_models, (d, w) -> importModels())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void requestAddTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                android.app.StatusBarManager sbm = (android.app.StatusBarManager)
                        getSystemService(Context.STATUS_BAR_SERVICE);
                if (sbm != null) {
                    sbm.requestAddTileService(
                            new android.content.ComponentName(this, QuickTileService.class),
                            getString(R.string.tile_label),
                            android.graphics.drawable.Icon.createWithResource(
                                    this, R.drawable.ic_tinyasr),
                            getMainExecutor(),
                            result -> toast(R.string.tile_hint));
                    return;
                }
            } catch (Throwable ignored) {
                // fall through to the hint
            }
        }
        toast(R.string.tile_hint);
    }

    private void showDiagnostics() {
        StringBuilder sb = new StringBuilder();
        sb.append("Transcription model: ").append(ModelStore.describe(this)).append("\n\n");
        sb.append("Microphone: ")
                .append(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED ? "granted" : "DENIED")
                .append("\n");
        String a11y = "";
        try {
            a11y = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        } catch (Throwable ignored) {
        }
        sb.append("Floating toolbar (Accessibility): ")
                .append(a11y != null && a11y.contains(getPackageName()) ? "enabled ✓" : "not enabled")
                .append("\n");
        String ime = "";
        try {
            ime = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.DEFAULT_INPUT_METHOD);
        } catch (Throwable ignored) {
        }
        sb.append("Voice keyboard: ")
                .append(ime != null && ime.contains(getPackageName()) ? "selected ✓" : "not selected")
                .append("\n");
        sb.append("Overlay (subtitles): ")
                .append(Settings.canDrawOverlays(this) ? "allowed ✓" : "not allowed")
                .append("\n");
        sb.append("Speech engine: ")
                .append(isDefaultSpeechEngine() ? "TinyVani ✓" : "another engine")
                .append("\n");
        sb.append("Quick Settings tile: add via “Edit tiles”").append("\n");
        sb.append("Insert mode: ").append(new AppSettings(this).insertMode()).append("\n");
        sb.append("Active mode: ").append(new Profiles(this).active().name);
        new AlertDialog.Builder(this)
                .setTitle(R.string.diagnostics)
                .setMessage(sb.toString())
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private boolean isDefaultSpeechEngine() {
        try {
            Intent intent = new Intent(android.speech.RecognitionService.SERVICE_INTERFACE);
            android.content.pm.ResolveInfo ri = getPackageManager().resolveService(intent, 0);
            return ri != null && ri.serviceInfo != null
                    && getPackageName().equals(ri.serviceInfo.packageName);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void showProfileEditor(Profiles.Profile target) {
        Profiles profiles = new Profiles(this);
        Profiles.Profile current = target == null ? profiles.active() : target;
        android.widget.LinearLayout form = new android.widget.LinearLayout(this);
        form.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad, pad, pad);
        android.widget.EditText name = field(form, "Name", current.name);
        android.widget.EditText lang = field(form, "Language (en, hi, auto…)", current.lang);
        android.widget.EditText pack = field(form, "Pack file (blank = remembered)", current.packName);
        android.widget.EditText endpoint = field(form, "AI endpoint URL (blank = offline)", current.endpoint);
        android.widget.EditText model = field(form, "AI model", current.model);
        android.widget.EditText key = field(form, "API key (optional, on-device only)", current.apiKey);
        android.widget.EditText prompt = field(form, "Post-processing prompt", current.prompt);
        android.widget.EditText replacements = field(form, "Text replacements (find => replace)", current.replacements);
        replacements.setSingleLine(false);
        replacements.setMinLines(2);
        android.widget.CheckBox trailing = new android.widget.CheckBox(this);
        trailing.setText("Add a trailing space after dictation");
        trailing.setChecked(current.trailingSpace);
        form.addView(trailing);
        android.widget.CheckBox autoSend = new android.widget.CheckBox(this);
        autoSend.setText("Send (Enter) after inserting in the keyboard");
        autoSend.setChecked(current.autoSend);
        form.addView(autoSend);
        android.widget.CheckBox aiOn = new android.widget.CheckBox(this);
        aiOn.setText("Use AI endpoint when a key is present (otherwise local cleanup)");
        aiOn.setChecked(Profiles.POST_OPENAI.equals(current.postMode)
                || Profiles.POST_GEMINI.equals(current.postMode));
        form.addView(aiOn);
        LinearLayout pickRow = new LinearLayout(this);
        pickRow.setOrientation(LinearLayout.HORIZONTAL);
        form.addView(pickRow);
        Button promptLib = new Button(this);
        promptLib.setText(R.string.prompt_library);
        promptLib.setOnClickListener(v -> showPromptLibrary(prompt));
        pickRow.addView(promptLib, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button providers = new Button(this);
        providers.setText(R.string.providers);
        providers.setOnClickListener(v -> showProviders(endpoint, model, aiOn));
        pickRow.addView(providers, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this)
                .setTitle("Edit profile: " + current.name)
                .setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save_text, (d, w) -> {
                    current.name = textOf(name, current.name);
                    current.lang = textOf(lang, "auto");
                    current.packName = textOf(pack, "");
                    current.endpoint = textOf(endpoint, "");
                    current.model = textOf(model, "");
                    current.apiKey = textOf(key, "");
                    current.prompt = textOf(prompt, "");
                    current.replacements = replacements.getText().toString().trim();
                    current.trailingSpace = trailing.isChecked();
                    current.autoSend = autoSend.isChecked();
                    if (!aiOn.isChecked()) {
                        current.postMode = Profiles.POST_REGEX;
                    } else if (current.endpoint.contains("generativelanguage")
                            || current.model.startsWith("gemini")) {
                        current.postMode = Profiles.POST_GEMINI;
                    } else {
                        current.postMode = Profiles.POST_OPENAI;
                    }
                    profiles.upsert(current);
                    profiles.setActive(current);
                    refreshProfiles();
                })
                .setNeutralButton(R.string.add_ai_profile, (d, w) -> {
                    Profiles.Profile tpl = Profiles.templateGroq();
                    profiles.upsert(tpl);
                    profiles.setActive(tpl);
                    refreshProfiles();
                    showProfileEditor(tpl);
                })
                .show();
    }

    private android.widget.EditText field(android.view.ViewGroup parent, String hint, String value) {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setSingleLine(hint.length() < 40);
        parent.addView(e);
        return e;
    }

    private static String textOf(android.widget.EditText e, String fallback) {
        String s = e.getText().toString().trim();
        return s.isEmpty() ? fallback : s;
    }

    private void showPromptLibrary(android.widget.EditText promptField) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.prompt_library)
                .setItems(Profiles.PROMPT_LIBRARY, (d, which) -> {
                    promptField.setText(Profiles.PROMPT_LIBRARY[which]);
                    promptField.setSelection(promptField.getText().length());
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showProviders(android.widget.EditText endpointField,
                               android.widget.EditText modelField,
                               android.widget.CheckBox aiOn) {
        String[] names = new String[Profiles.PROVIDERS.length];
        for (int i = 0; i < Profiles.PROVIDERS.length; i++) {
            names[i] = Profiles.PROVIDERS[i].name + "  ·  " + Profiles.PROVIDERS[i].tag;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.providers)
                .setItems(names, (d, which) -> {
                    Profiles.Provider p = Profiles.PROVIDERS[which];
                    endpointField.setText(p.endpoint);
                    modelField.setText(p.model);
                    aiOn.setChecked(true);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void offerRecovery() {
        java.util.List<File> leftovers = new RecoveryAudio(this).findRecoverable();
        if (leftovers.isEmpty()) {
            return;
        }
        final File wav = leftovers.get(0);
        new AlertDialog.Builder(this)
                .setTitle(R.string.recovery_title)
                .setMessage(getString(R.string.recovery_message, wav.getName()))
                .setPositiveButton(R.string.recovery_transcribe, (d, w) -> {
                    setBusy(true, getString(R.string.transcribing));
                    DictationController.get(this).recover(wav, new DictationController.Listener() {
                        @Override
                        public void onStarted(Profiles.Profile profile) {
                        }

                        @Override
                        public void onPartial(String committed, String partial) {
                        }

                        @Override
                        public void onFinal(String text, Profiles.Profile profile) {
                            onResult(text, "recovered recording");
                        }

                        @Override
                        public void onError(String message) {
                            fail(message);
                        }
                    });
                })
                .setNegativeButton(R.string.recovery_discard, (d, w) -> wav.delete())
                .show();
    }

    /** AdapterView.OnItemSelectedListener with the boilerplate removed. */
    private abstract static class SimpleItemSelected implements android.widget.AdapterView.OnItemSelectedListener {
        @Override
        public void onNothingSelected(android.widget.AdapterView<?> parent) {
        }

        @Override
        public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
            onItemSelected(position);
        }

        public abstract void onItemSelected(int position);
    }
}
