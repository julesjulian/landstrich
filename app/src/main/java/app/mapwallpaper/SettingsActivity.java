package app.mapwallpaper;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Point;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

/** Pick colors, glow and zoom, and see them on the map around you at any time of day. */
public final class SettingsActivity extends Activity {
    /** Shown until the phone's location is known. */
    private static final Zoom.Fix SAMPLE = new Zoom.Fix(0, 40.735, -73.99);
    private static final String[] DIRECTIONS = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
    private static final int STEP = 5, DAY = 24 * 60 / STEP;

    /** A preview map, with one picture per palette stop. */
    private record Loaded(String place, String shown, MapPainter map, Bitmap[] stops) {}

    private final ExecutorService painter = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable apply = () -> Updater.restyle(this, () -> {});
    private final List<TextView> texts = new ArrayList<>();
    private final List<RadioButton> choices = new ArrayList<>();
    private Options options;
    private Zoom.Fix here;
    private LinearLayout page;
    private MapPreview preview;
    private TextView time, sun, note;
    private SeekBar slider;
    private Button play, setup;
    private ValueAnimator day;
    private String shown = "";
    private volatile Loaded loaded;
    private volatile int job;
    private Boolean dark;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        options = Options.load(this);
        here = SAMPLE;
        build();
        if (getLastNonConfigurationInstance() instanceof Loaded before) {
            loaded = before;
            shown = before.shown;
            preview.setMap(before.stops);
        }
        slider.setProgress(saved != null ? saved.getInt("time") : now());
    }

    /** New wallpaper colors make Android restart this screen, so hand the map over instead of drawing it again. */
    @Override public Object onRetainNonConfigurationInstance() {
        return loaded != null && loaded.shown.equals(shown) ? loaded : null;
    }

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        barTone();                                                           // Android ignores it before this
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("time", slider.getProgress());
    }

    @Override protected void onResume() {
        super.onResume();
        List<Zoom.Fix> fixes = Updater.parse(Updater.state(this).getString("fixes", ""));
        here = fixes.isEmpty() ? SAMPLE : fixes.get(fixes.size() - 1);
        int left = SetupActivity.stepsLeft(this);
        setup.setText(left == 0 ? "Setup and status" : left == 1 ? "Finish setup: 1 step left" : "Finish setup: " + left + " steps left");
        // At the top while there is something left to do, otherwise at the bottom.
        page.removeView(setup);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(48));
        p.setMargins(dp(20), dp(left > 0 ? 8 : 28), dp(20), dp(left > 0 ? 8 : 0));
        page.addView(setup, left > 0 ? 0 : -1, p);
        light();
        drawMap();
    }

    @Override protected void onPause() {
        if (day != null) day.cancel();
        if (main.hasCallbacks(apply)) {
            main.removeCallbacks(apply);
            apply.run();
        }
        super.onPause();
    }

    @Override protected void onDestroy() {
        painter.shutdownNow();
        super.onDestroy();
    }

    // Layout: the preview stays at the top, everything else scrolls below it.

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Point screen = Updater.screen(this);
        preview = new MapPreview(this, screen.x / (double) screen.y);
        preview.setContentDescription("Preview of the map");
        FrameLayout top = new FrameLayout(this);
        top.addView(preview, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addView(top, new LinearLayout.LayoutParams(-1, 0, 11));
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setId(100_000);                                                // so Android remembers the position
        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 10));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            root.setPadding(bars.left, bars.top + dp(8), bars.right, 0);
            page.setPadding(0, dp(8), 0, bars.bottom + dp(24));
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        // Newer Android versions do this by themselves.
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        time = text("", 28, 4);
        sun = text("", 15, 0);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        play = button("Play");
        play.setOnClickListener(v -> togglePlay());
        row.addView(play, new LinearLayout.LayoutParams(dp(84), dp(48)));
        slider = new SeekBar(this);
        slider.setMax(DAY - 1);
        slider.setSplitTrack(false);
        slider.setContentDescription("Time of day");
        slider.setPadding(dp(20), dp(10), dp(20), dp(10));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean byPerson) {
                light();
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {
                if (day != null) day.cancel();
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        row.addView(slider, new LinearLayout.LayoutParams(0, dp(48), 1));
        add(row, 6);
        note = text("", 14, 0);
        note("");

        String[] names = new String[Palette.ALL.length];
        int current = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = Palette.ALL[i].name;
            if (Palette.ALL[i] == options.palette) current = i;
        }
        choice("Colors", names, current, true, i -> options.palette = Palette.ALL[i]);
        choice("Glow from the sun", Options.GLOW_NAMES, options.glow, false, i -> options.glow = i);
        choice("Zoom", Options.ZOOM_NAMES, options.zoom, false, i -> options.zoom = i);
        text("Automatic zooms out when you travel and back in when you stay put.", 14, 4);

        setup = button("");
        setup.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
    }

    private void choice(String title, String[] names, int current, boolean swatches, IntConsumer set) {
        text(title, 17, 20);
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setPadding(dp(20), 0, dp(12), 0);
        group.setContentDescription(title);
        for (int i = 0; i < names.length; i++) {
            RadioButton b = new RadioButton(this);
            b.setId(View.generateViewId());
            b.setSaveEnabled(false);
            b.setText(names[i]);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            b.setButtonDrawable(null);
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(dp(48));
            b.setPadding(dp(15), dp(8), dp(15), dp(8));
            if (swatches) {
                b.setCompoundDrawablesRelativeWithIntrinsicBounds(null, swatch(Palette.ALL[i]), null, null);
                b.setCompoundDrawablePadding(dp(6));
            }
            int index = i;
            b.setOnClickListener(v -> {
                set.accept(index);
                options.save(this);
                light();
                drawMap();
                main.removeCallbacks(apply);
                main.postDelayed(apply, 700);
            });
            RadioGroup.LayoutParams p = new RadioGroup.LayoutParams(-2, -2);
            p.setMarginEnd(dp(8));
            group.addView(b, p);
            choices.add(b);
            if (i == current) b.setChecked(true);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setId(100_000 + choices.size());
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(group);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(6);
        page.addView(scroll, p);
    }

    /** The palette's ground color from night to midday. */
    private GradientDrawable swatch(Palette palette) {
        int[] colors = new int[Palette.LAST + 1];
        for (int i = 0; i < colors.length; i++) colors[i] = palette.ground(i / (double) Palette.LAST);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors);
        d.setSize(dp(76), dp(32));
        d.setCornerRadius(dp(8));
        d.setStroke(dp(1), 0x40808080);
        return d;
    }

    private TextView text(String s, int sp, int above) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        texts.add(v);
        add(v, above);
        return v;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setStateListAnimator(null);
        b.setPadding(dp(18), 0, dp(18), 0);
        texts.add(b);
        return b;
    }

    private void add(View v, int above) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(20), dp(above), v instanceof TextView ? dp(20) : 0, 0);
        page.addView(v, p);
    }

    // Light and colors

    private int now() {
        java.time.LocalTime t = java.time.LocalTime.now();
        return (t.getHour() * 60 + t.getMinute()) / STEP;
    }

    private long millis(int step) {
        return LocalDate.now().atTime(step * STEP / 60, step * STEP % 60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private Light lightAt(int step) {
        return Light.at(millis(step), here.lat, here.lon, options.glowStrength());
    }

    /** Shows the chosen time of day in the preview, and tints the page to match. */
    private void light() {
        if (setup == null) return;                                           // still building
        int step = slider.getProgress();
        Light light = lightAt(step);
        preview.setLight(options.palette, light);
        int ground = options.palette.ground(light.shade);
        getWindow().getDecorView().setBackgroundColor(ground);
        time.setText(DateFormat.getTimeFormat(this).format(new Date(millis(step))));
        slider.setStateDescription(time.getText());
        double height = Sun.height(millis(step), here.lat, here.lon);
        long degrees = Math.round(Math.abs(height));
        sun.setText("Sun in the " + DIRECTIONS[(int) Math.round(light.azimuth / 45) % 8] + (degrees == 0 ? ", at the horizon"
                : ", " + degrees + "° " + (height < 0 ? "below" : "above") + " the horizon"));
        track();
        tone(Color.luminance(ground) < .2);
    }

    /** The slider's track is a strip of the whole day. */
    private void track() {
        String key = options.palette.id + here.lat + here.lon + LocalDate.now();
        if (key.equals(slider.getTag())) return;
        slider.setTag(key);
        int[] colors = new int[49];
        for (int i = 0; i < colors.length; i++) colors[i] = options.palette.ground(lightAt(Math.min(DAY - 1, i * DAY / 48)).shade);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors);
        d.setCornerRadius(dp(13));
        d.setStroke(dp(1), 0x90909090);
        d.setSize(-1, dp(26));
        LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{d});
        layers.setLayerHeight(0, dp(26));
        layers.setLayerGravity(0, Gravity.CENTER_VERTICAL | Gravity.FILL_HORIZONTAL);
        slider.setProgressDrawable(layers);
    }

    /** Light text on a dark page, or the other way round. */
    private void tone(boolean dark) {
        if (this.dark != null && this.dark == dark) return;
        this.dark = dark;
        int ink = dark ? 0xfff6f1ec : 0xff1d1917, paper = dark ? 0xff1b1c22 : 0xffffffff;
        for (TextView v : texts) v.setTextColor(ink);
        for (Button b : new Button[]{play, setup}) b.setBackground(pill(0, ink));
        for (RadioButton b : choices) {
            StateListDrawable back = new StateListDrawable();
            back.addState(new int[]{android.R.attr.state_checked}, pill(ink, ink));
            back.addState(new int[0], pill(0, ink & 0x80ffffff));
            b.setBackground(back);
            b.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{paper, ink}));
        }
        GradientDrawable thumb = pill(ink, paper);
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setSize(dp(32), dp(32));
        thumb.setStroke(dp(4), paper);
        slider.setThumb(thumb);
        slider.setThumbOffset(dp(16));
        barTone();
    }

    private void barTone() {
        if (dark == null) return;
        int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) c.setSystemBarsAppearance(dark ? 0 : bars, bars);
    }

    private GradientDrawable pill(int fill, int line) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(22));
        d.setStroke(dp(1.5f), line);
        return d;
    }

    private void togglePlay() {
        if (day != null) {
            day.cancel();
            return;
        }
        int start = slider.getProgress();
        day = ValueAnimator.ofInt(0, DAY);
        day.setDuration(14_000);
        day.setRepeatCount(ValueAnimator.INFINITE);
        day.setInterpolator(new LinearInterpolator());
        day.addUpdateListener(a -> slider.setProgress((start + (int) a.getAnimatedValue()) % DAY));
        day.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                day = null;
                play.setText("Play");
            }
        });
        play.setText("Pause");
        day.start();
    }

    // The map itself

    /** Draws the preview map in the background, if the place, zoom or colors changed. */
    private void drawMap() {
        List<Zoom.Fix> fixes = Updater.parse(Updater.state(this).getString("fixes", ""));
        double radius = options.radius(fixes.isEmpty() ? Zoom.NEAREST : Zoom.radius(fixes, here));
        String place = here.lat + " " + here.lon + " " + radius, key = place + " " + options.palette.id;
        String about = here == SAMPLE ? "Showing New York until your location is known." : "";
        if (key.equals(shown)) {
            if (loaded != null && loaded.shown.equals(key)) note(about);
            return;
        }
        boolean moved = !shown.startsWith(place + " ");
        shown = key;
        int mine = ++job;
        Zoom.Fix center = here;
        Palette palette = options.palette;
        Point screen = Updater.screen(this);
        int width = Math.min(720, screen.x), height = width * screen.y / screen.x;
        note(moved ? "Loading the map…" : about);
        painter.execute(() -> {
            if (mine != job) return;
            try {
                Loaded before = loaded;
                MapPainter map;
                if (before != null && before.place.equals(place)) {
                    map = before.map;
                } else {
                    MapView view = new MapView(center.lat, center.lon, radius, width, height);
                    List<MapView.Tile> tiles = view.tiles();
                    List<byte[]> data = new TileStore(new File(getCacheDir(), "tiles")).get(tiles, 30_000);
                    map = new MapPainter(view);
                    for (int i = 0; i < tiles.size(); i++) map.add(tiles.get(i), data.get(i));
                }
                Bitmap[] stops = new Bitmap[Palette.LAST + 1];
                for (int i = 0; i < stops.length; i++) {
                    if (mine != job) return;
                    stops[i] = map.paint(palette, new Light(i / (double) Palette.LAST, 0, 0));
                }
                loaded = new Loaded(place, key, map, stops);
                main.post(() -> {
                    if (mine != job) return;
                    preview.setMap(stops);
                    note(about);
                });
            } catch (Exception | OutOfMemoryError e) {
                Log.w("MapWallpaper", "Preview failed", e);
                main.post(() -> {
                    if (mine != job) return;
                    shown = "";
                    note("The preview map could not be loaded. Check your connection and open this screen again.");
                });
            }
        });
    }

    private void note(String s) {
        note.setText(s);
        note.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
