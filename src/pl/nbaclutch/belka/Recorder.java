package pl.nbaclutch.belka;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * „Czarna skrzynka”: zapis przebiegu pracy trybu na żywo do pliku JSONL (jedna linia = jedno zdarzenie).
 * Bez obrazu i bez wyniku – pozycja nagrania, odczyty panelu, decyzje NBA Belki.
 * Pliki: /sdcard/Android/data/pl.nbaclutch.belka/files/nagrania/
 */
final class Recorder {
    private Recorder() {}

    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    private static volatile Writer out;
    private static volatile String gameId;
    private static volatile String fileName = "";

    static String fileName() { return fileName; }
    static boolean active() { return out != null; }

    /** Nowe nagranie dla meczu (zamyka poprzednie). */
    static void start(Context c, String gid, JSONObject header) {
        if (!Prefs.record(c)) { stop(); return; }
        if (gid.equals(gameId) && out != null) return;
        stop();
        try {
            File dir = new File(c.getExternalFilesDir(null), "nagrania");
            if (!dir.exists()) dir.mkdirs();
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
            File f = new File(dir, gid + "_" + stamp + ".jsonl");
            out = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
            gameId = gid;
            fileName = f.getName();
            header.put("type", "start");
            header.put("t", SystemClock.elapsedRealtime());
            header.put("wall", System.currentTimeMillis());
            write(header.toString());
        } catch (Exception e) {
            out = null;
            fileName = "błąd zapisu: " + e.getMessage();
        }
    }

    static void stop() {
        final Writer w = out;
        out = null;
        gameId = null;
        if (w != null) io.execute(() -> { try { w.flush(); w.close(); } catch (Exception ignored) { } });
    }

    /** Zdarzenie: typ + pary klucz/wartość. Pozycja nagrania dopisywana automatycznie. */
    static void log(String type, Object... kv) {
        if (out == null) return;
        try {
            JSONObject o = new JSONObject();
            o.put("t", SystemClock.elapsedRealtime());
            o.put("pos", BelkaService.positionMs());
            o.put("type", type);
            for (int i = 0; i + 1 < kv.length; i += 2) o.put(String.valueOf(kv[i]), kv[i + 1] == null ? JSONObject.NULL : kv[i + 1]);
            write(o.toString());
        } catch (Exception ignored) { }
    }

    private static long lastFlush;

    private static void write(String line) {
        final Writer w = out;
        if (w == null) return;
        io.execute(() -> {
            try {
                w.write(line);
                w.write('\n');
                long now = SystemClock.elapsedRealtime();
                if (now - lastFlush > 3000) { w.flush(); lastFlush = now; }
            } catch (Exception ignored) { }
        });
    }
}
