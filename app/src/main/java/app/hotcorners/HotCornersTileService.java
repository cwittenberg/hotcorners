package app.hotcorners;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** A user-controlled pause switch available without opening the settings app. */
public final class HotCornersTileService extends TileService {
    @Override public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override public void onClick() {
        super.onClick();
        if (isLocked()) unlockAndRun(this::toggle);
        else toggle();
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private void toggle() {
        SettingsStore settings = new SettingsStore(this);
        if (!HotCornersService.isRunning() || !settings.hasDisclosureConsent()) {
            Intent intent = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            } else {
                // The PendingIntent overload exists only on API 34+; this path runs on 26–33.
                startActivityAndCollapse(intent);
            }
            return;
        }
        settings.setEnabled(!settings.isEnabled());
        updateTile();
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        SettingsStore settings = new SettingsStore(this);
        boolean running = HotCornersService.isRunning();
        tile.setLabel(AppLocale.getString(this, R.string.app_name));
        tile.setState(running && settings.isEnabled() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(AppLocale.getString(this, !running ? R.string.common_setup
                : settings.isEnabled() ? R.string.common_on : R.string.common_paused));
        tile.updateTile();
    }
}
