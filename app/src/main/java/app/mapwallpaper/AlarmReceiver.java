package app.mapwallpaper;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The half-hourly alarm. */
public final class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        // Android can drop a wallpaper without telling it, for example when the app is updated.
        if (!MapWallpaper.isSet(context)) return;
        Updater.schedule(context);
        PendingResult result = goAsync();
        Updater.update(context, result::finish);
    }
}
