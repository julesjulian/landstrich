package app.mapwallpaper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Map tiles from OpenFreeMap, kept on the phone so that familiar places need no network. */
final class TileStore {
    /** Describes the current weekly map release, including the address of its tiles. No key needed. */
    private static final String SOURCE = "https://tiles.openfreemap.org/planet";
    private static final String USER_AGENT = "MapWallpaper/1.0 (Android)";
    private static final long DAY = 86_400_000L, KEEP_FRESH = 60 * DAY, MAX_BYTES = 150_000_000L;

    private final File dir;
    private String template;

    TileStore(File dir) {
        this.dir = dir;
        dir.mkdirs();
    }

    /** All tiles in the order asked for, or an exception if any is missing by the deadline. */
    List<byte[]> get(List<MapView.Tile> tiles, long timeoutMillis) throws IOException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000;
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<byte[]>> jobs = new ArrayList<>();
            for (MapView.Tile t : tiles) jobs.add(pool.submit(() -> tile(t)));
            List<byte[]> out = new ArrayList<>();
            for (Future<byte[]> j : jobs) out.add(j.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS));
            trim();
            return out;
        } catch (ExecutionException e) {
            throw new IOException(e.getCause());
        } catch (TimeoutException | InterruptedException e) {
            throw new IOException("Map download took too long", e);
        } finally {
            pool.shutdownNow();
        }
    }

    private byte[] tile(MapView.Tile t) throws IOException {
        int x = Math.floorMod(t.x, 1 << t.z);
        File file = new File(dir, t.z + "_" + x + "_" + t.y);
        boolean have = file.exists();
        if (have && System.currentTimeMillis() - file.lastModified() < KEEP_FRESH) return Files.readAllBytes(file.toPath());
        try {
            String path = t.z + "/" + x + "/" + t.y;
            byte[] data = download(address(false, null).replace("{z}/{x}/{y}", path));
            if (data == null) {
                // Old releases are taken down, so look up the current one before believing a "not found".
                String old = address(false, null), now = address(true, old);
                if (!now.equals(old)) data = download(now.replace("{z}/{x}/{y}", path));
            }
            if (data == null) data = new byte[0];                            // open ocean
            write(file, data);
            return data;
        } catch (IOException e) {
            if (have) return Files.readAllBytes(file.toPath());
            throw e;
        }
    }

    /** The address pattern of the tiles. With renew, asks the server unless another thread already replaced old. */
    private synchronized String address(boolean renew, String old) throws IOException {
        if (renew && template != null && !template.equals(old)) return template;
        File file = new File(dir, "source");
        boolean fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < DAY;
        if (!renew && template != null && fresh) return template;
        if (!renew && fresh) return template = new String(Files.readAllBytes(file.toPath()));
        byte[] json = download(SOURCE);
        Matcher m = Pattern.compile("\"(https:[^\"]*\\{z\\}/\\{x\\}/\\{y\\}[^\"]*)\"")
                .matcher(json == null ? "" : new String(json).replace("\\/", "/"));
        if (!m.find()) throw new IOException("Map source not understood");
        template = m.group(1);
        write(file, template.getBytes());
        return template;
    }

    /** Null when the server says there is no such file. */
    private static byte[] download(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(10_000);
        c.setRequestProperty("User-Agent", USER_AGENT);
        c.setRequestProperty("Accept-Encoding", "gzip");
        try {
            int code = c.getResponseCode();
            if (code == 404) return null;
            if (code == 204) return new byte[0];
            if (code != 200) throw new IOException("Map server answered " + code);
            byte[] data;
            try (InputStream in = c.getInputStream()) {
                data = readAll(in);
            }
            boolean zipped = data.length > 2 && data[0] == 0x1f && (data[1] & 255) == 0x8b;
            return zipped ? readAll(new java.util.zip.GZIPInputStream(new ByteArrayInputStream(data))) : data;
        } finally {
            c.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    static void write(File file, byte[] data) throws IOException {
        File part = File.createTempFile("part", null, file.getParentFile());
        Files.write(part.toPath(), data);
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private void trim() {
        File[] files = dir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= MAX_BYTES) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (File f : files) {
            if (total <= MAX_BYTES * 3 / 4) break;
            total -= f.length();
            f.delete();
        }
    }
}
