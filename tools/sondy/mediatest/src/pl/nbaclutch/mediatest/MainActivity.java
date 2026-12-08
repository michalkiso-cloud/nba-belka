package pl.nbaclutch.mediatest;

import android.app.Activity;
import android.content.ComponentName;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public class MainActivity extends Activity {
    private TextView header, log;
    private ScrollView scroll;
    private boolean hideNotifications = false;
    private Button filterBtn;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable headerTick = new Runnable() {
        @Override public void run() { refreshHeader(); handler.postDelayed(this, 2000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(12, 16, 28));
        root.setPadding(dp(40), dp(20), dp(40), dp(16));

        TextView title = text(18, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setText("Media Test – co aplikacje zgłaszają jako „teraz odtwarzane”");
        root.addView(title);

        header = text(12, Color.rgb(170, 220, 255));
        header.setPadding(0, dp(6), 0, dp(6));
        root.addView(header);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.addView(button("Odśwież log", v -> refreshLog()));
        buttons.addView(button("Migawka sesji", v -> {
            MediaLogService s = MediaLogService.instance;
            if (s != null) s.snapshot();
            else EventLog.add(this, "MIGAWKA", "Usługa nie działa – brak dostępu do powiadomień?");
            refreshLog();
        }));
        filterBtn = button("Ukryj powiadomienia", v -> {
            hideNotifications = !hideNotifications;
            filterBtn.setText(hideNotifications ? "Pokaż powiadomienia" : "Ukryj powiadomienia");
            refreshLog();
        });
        buttons.addView(filterBtn);
        buttons.addView(button("Wyczyść log", v -> { EventLog.clear(this); refreshLog(); }));
        root.addView(buttons);

        scroll = new ScrollView(this);
        scroll.setFocusable(true);
        scroll.setBackground(focusBg(Color.rgb(20, 26, 42), Color.rgb(30, 40, 66)));
        scroll.setPadding(dp(10), dp(8), dp(10), dp(8));
        log = text(11, Color.rgb(230, 230, 230));
        log.setTypeface(Typeface.MONOSPACE);
        scroll.addView(log);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = dp(8);
        root.addView(scroll, lp);

        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        refreshLog();
        handler.post(headerTick);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(headerTick);
    }

    private void refreshHeader() {
        StringBuilder sb = new StringBuilder();
        boolean nl = Foreground.hasListenerAccess(this);
        boolean us = Foreground.hasUsageAccess(this);
        sb.append("Dostęp do powiadomień: ").append(nl ? "TAK" : "NIE")
          .append("   •   Dostęp do użycia aplikacji: ").append(us ? "TAK" : "NIE")
          .append("   •   Usługa: ").append(MediaLogService.instance != null ? "działa" : "nie działa").append('\n');
        String fg = us ? Foreground.current(this) : null;
        sb.append("Pierwszy plan: ").append(fg == null ? "?" : fg).append('\n');
        sb.append("Aktywne sesje mediów teraz:");
        if (nl) {
            try {
                MediaSessionManager msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
                List<MediaController> list = msm.getActiveSessions(new ComponentName(this, MediaLogService.class));
                if (list.isEmpty()) sb.append(" brak");
                for (MediaController c : list) sb.append("\n  • ").append(Describe.controllerShort(c));
            } catch (Throwable t) {
                sb.append(" błąd: ").append(t.getClass().getSimpleName());
            }
        } else {
            sb.append(" (brak dostępu)");
        }
        sb.append("\nPlik logu: ").append(EventLog.file(this).getAbsolutePath());
        header.setText(sb.toString());
    }

    private void refreshLog() {
        List<String> entries = EventLog.recent(this, 150);
        StringBuilder sb = new StringBuilder();
        for (String e : entries) {
            if (hideNotifications && e.contains("] POWIADOMIENIE")) continue;
            sb.append(e).append("\n────────────────────────────────────────\n");
        }
        log.setText(sb.length() == 0 ? "(log pusty – włącz coś w innej aplikacji i wróć)" : sb.toString());
        scroll.scrollTo(0, 0);
        refreshHeader();
    }

    private TextView text(int sp, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTextColor(Color.WHITE);
        b.setBackground(focusBg(Color.rgb(45, 55, 85), Color.rgb(200, 16, 46)));
        b.setPadding(dp(14), dp(6), dp(14), dp(6));
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private StateListDrawable focusBg(int normal, int focused) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, round(focused));
        s.addState(new int[]{}, round(normal));
        return s;
    }

    private GradientDrawable round(int c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(6));
        return g;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
