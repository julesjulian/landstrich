package app.mapwallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewOutlineProvider;

/** A small phone screen with the map on it. Keeps one picture per palette stop, so that the light can change quickly. */
final class MapPreview extends View {
    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG), frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float border, corner;
    private final double shape;
    private Bitmap[] stops;
    private Palette palette;
    private Light light;

    /** Shape is width divided by height. */
    MapPreview(Context context, double shape) {
        super(context);
        this.shape = shape;
        float dp = getResources().getDisplayMetrics().density;
        border = 5 * dp;
        corner = 26 * dp;
        frame.setColor(0xff111416);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(2 * border);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner);
            }
        });
    }

    void setMap(Bitmap[] stops) {
        this.stops = stops;
        invalidate();
    }

    void setLight(Palette palette, Light light) {
        this.palette = palette;
        this.light = light;
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(Math.min(w, (int) (h * shape)), Math.min(h, (int) (w / shape)));
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (light != null) {
            if (stops == null) canvas.drawColor(palette.ground(light.shade));
            else light.blend(canvas, w, h, stop -> canvas.drawBitmap(stops[stop], null, new Rect(0, 0, w, h), smooth));
        }
        canvas.drawRoundRect(0, 0, w, h, corner, corner, frame);
    }
}
