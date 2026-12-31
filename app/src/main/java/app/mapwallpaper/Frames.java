package app.mapwallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/** The newest finished map picture. Saved, so that it is there right after a restart. */
final class Frames {
    interface Listener {
        /** Called on the main thread. Now means the person asked for this picture and expects to see it. */
        void onFrame(boolean now);
    }

    private static final Set<Listener> listeners = new CopyOnWriteArraySet<>();
    private static Bitmap latest;

    private Frames() {}

    static synchronized Bitmap latest(Context context) {
        if (latest == null) latest = BitmapFactory.decodeFile(file(context).getPath());
        return latest;
    }

    static void publish(Context context, Bitmap frame, boolean now) throws IOException {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        frame.compress(Bitmap.CompressFormat.PNG, 100, png);
        TileStore.write(file(context), png.toByteArray());
        synchronized (Frames.class) {
            latest = frame;
        }
        new Handler(Looper.getMainLooper()).post(() -> {
            for (Listener l : listeners) l.onFrame(now);
        });
    }

    static void listen(Listener l) {
        listeners.add(l);
    }

    static void unlisten(Listener l) {
        listeners.remove(l);
    }

    private static File file(Context context) {
        return new File(context.getFilesDir(), "map.png");
    }
}
