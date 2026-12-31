package dev.tinyvani.app;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.Switch;

/**
 * Floating-toolbar settings: visibility, appearance (height/width/opacity,
 * direction) and which controls the bar shows. Mirrors the Whisperian
 * "Floating toolbar" settings screen; changes apply on next show.
 */
public class ToolbarSettingsActivity extends Activity {

    private AppSettings settings;
    private Button dirRight;
    private Button dirLeft;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_toolbar_settings);
        settings = new AppSettings(this);

        Switch alwaysShow = findViewById(R.id.alwaysShow);
        Switch lockScreen = findViewById(R.id.lockScreen);
        SeekBar height = findViewById(R.id.heightSeek);
        SeekBar width = findViewById(R.id.widthSeek);
        SeekBar opacity = findViewById(R.id.opacitySeek);
        dirRight = findViewById(R.id.dirRight);
        dirLeft = findViewById(R.id.dirLeft);
        Switch ctlProfiles = findViewById(R.id.ctlProfiles);
        Switch ctlPaste = findViewById(R.id.ctlPaste);
        Switch ctlPause = findViewById(R.id.ctlPause);
        Switch ctlCancel = findViewById(R.id.ctlCancel);
        Switch ctlKeyboard = findViewById(R.id.ctlKeyboard);
        Switch ctlSnooze = findViewById(R.id.ctlSnooze);

        alwaysShow.setChecked(settings.toolbarAlwaysShow());
        lockScreen.setChecked(settings.toolbarLockScreen());
        height.setProgress(settings.toolbarHeightDp());
        width.setProgress(settings.toolbarWidthDp());
        opacity.setProgress(settings.toolbarAlpha());
        ctlProfiles.setChecked(settings.toolbarCtlProfiles());
        ctlPaste.setChecked(settings.toolbarCtlPaste());
        ctlPause.setChecked(settings.toolbarCtlPause());
        ctlCancel.setChecked(settings.toolbarCtlCancel());
        ctlKeyboard.setChecked(settings.toolbarCtlKeyboard());
        ctlSnooze.setChecked(settings.toolbarCtlSnooze());
        paintDirection();

        alwaysShow.setOnCheckedChangeListener((b, on) -> settings.setToolbarAlwaysShow(on));
        lockScreen.setOnCheckedChangeListener((b, on) -> settings.setToolbarLockScreen(on));
        height.setOnSeekBarChangeListener(seek(v -> settings.setToolbarHeightDp(v)));
        width.setOnSeekBarChangeListener(seek(v -> settings.setToolbarWidthDp(v)));
        opacity.setOnSeekBarChangeListener(seek(v -> settings.setToolbarAlpha(v)));
        ctlProfiles.setOnCheckedChangeListener((b, on) -> settings.setToolbarCtlProfiles(on));
        ctlPaste.setOnCheckedChangeListener((b, on) -> settings.setToolbarCtlPaste(on));
        ctlPause.setOnCheckedChangeListener((b, on) -> settings.setToolbarCtlPause(on));
        ctlCancel.setOnCheckedChangeListener((b, on) -> settings.setToolbarCtlCancel(on));
        ctlKeyboard.setOnCheckedChangeListener((b, on) -> settings.setToolbarCtlKeyboard(on));
        ctlSnooze.setOnCheckedChangeListener((b, on) -> settings.setToolbarCtlSnooze(on));

        dirRight.setOnClickListener(v -> {
            settings.setToolbarFromRight(true);
            paintDirection();
        });
        dirLeft.setOnClickListener(v -> {
            settings.setToolbarFromRight(false);
            paintDirection();
        });
    }

    private void paintDirection() {
        boolean right = settings.toolbarFromRight();
        paintSegment(dirRight, right);
        paintSegment(dirLeft, !right);
    }

    private void paintSegment(Button b, boolean selected) {
        b.setBackgroundResource(selected ? R.drawable.bg_primary : R.drawable.bg_secondary);
        b.setTextColor(selected ? Color.WHITE : 0xFF2B2825);
    }

    private interface IntSink {
        void put(int v);
    }

    private SeekBar.OnSeekBarChangeListener seek(IntSink sink) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int v, boolean fromUser) {
                if (fromUser) {
                    sink.put(v);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                sink.put(sb.getProgress());
            }
        };
    }
}
