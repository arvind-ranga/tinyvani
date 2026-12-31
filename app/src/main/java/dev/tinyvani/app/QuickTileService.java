package dev.tinyvani.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings tile: tap to start/stop dictation from anywhere.
 * The result goes to the clipboard + history (see {@link DictationService}).
 */
public class QuickTileService extends TileService {

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        updateTile();
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        DictationService.toggle(this);
        // Give the controller a moment, then repaint the tile state.
        updateTile();
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        boolean active = DictationController.get(this).isActive();
        tile.setLabel("TinyVani");
        if (Build.VERSION.SDK_INT >= 29) {
            tile.setSubtitle(active ? "Listening…" : "Tap to dictate");
        }
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_tinyasr));
        tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    /** Asks the system to rebind the tile so its state refreshes after dictation. */
    public static void requestUpdate(Context context) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                TileService.requestListeningState(context,
                        new ComponentName(context, QuickTileService.class));
            } catch (Throwable ignored) {
            }
        }
        // Older versions repaint on the next onStartListening (tile pull-down).
        Intent ignored = new Intent(context, QuickTileService.class);
    }
}
