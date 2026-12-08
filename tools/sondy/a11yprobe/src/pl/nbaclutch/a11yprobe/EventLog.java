package pl.nbaclutch.a11yprobe;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Prosty log zdarzeń: plik tekstowy w katalogu aplikacji na /sdcard/Android/data/... */
final class EventLog {
    static final String SEP = "\u001E"; // separator wpisów w pliku
    private static final long MAX_BYTES = 2_000_000;

    private EventLog() {}

    static File file(Context ctx) {
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        return new File(dir, "log.txt");
    }

    static synchronized void add(Context ctx, String type, String body) {
        String ts = new SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(new Date());
        String entry = "[" + ts + "] " + type + "\n" + (body == null ? "" : body.trim()) + "\n" + SEP + "\n";
        try {
            File f = file(ctx);
            if (f.length() > MAX_BYTES) {
                // przytnij: zostaw drugą połowę
                byte[] all = readTail(f, MAX_BYTES / 2);
                try (FileOutputStream o = new FileOutputStream(f, false)) { o.write(all); }
            }
            try (FileOutputStream o = new FileOutputStream(f, true)) {
                o.write(entry.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) { }
    }

    static synchronized void clear(Context ctx) {
        //noinspection ResultOfMethodCallIgnored
        file(ctx).delete();
    }

    /** Ostatnie wpisy, najnowsze pierwsze. */
    static synchronized List<String> recent(Context ctx, int max) {
        List<String> out = new ArrayList<>();
        try {
            File f = file(ctx);
            if (!f.exists()) return out;
            String s = new String(readTail(f, 400_000), StandardCharsets.UTF_8);
            String[] parts = s.split(SEP + "\n");
            for (int i = parts.length - 1; i >= 0 && out.size() < max; i--) {
                String p = parts[i].trim();
                if (p.startsWith("[")) out.add(p);
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static byte[] readTail(File f, long n) throws Exception {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long len = r.length();
            long start = Math.max(0, len - n);
            byte[] b = new byte[(int) (len - start)];
            r.seek(start);
            r.readFully(b);
            return b;
        }
    }
}
