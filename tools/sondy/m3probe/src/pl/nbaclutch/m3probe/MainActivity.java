package pl.nbaclutch.m3probe;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public class MainActivity extends Activity {
    private TextView log;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(12, 16, 28));
        root.setPadding(60, 30, 60, 20);
        LinearLayout row = new LinearLayout(this);
        Button connect = new Button(this);
        connect.setText("Połącz z League Pass");
        connect.setOnClickListener(v -> {
            ProbeService s = ProbeService.instance;
            if (s != null) s.scan(); else EventLog.add(this, "BŁĄD", "Usługa nie działa – brak dostępu do powiadomień");
            v.postDelayed(this::refresh, 1500);
        });
        Button refresh = new Button(this);
        refresh.setText("Odśwież");
        refresh.setOnClickListener(v -> refresh());
        Button clear = new Button(this);
        clear.setText("Wyczyść");
        clear.setOnClickListener(v -> { EventLog.clear(this); refresh(); });
        row.addView(connect); row.addView(refresh); row.addView(clear);
        root.addView(row);
        TextView info = new TextView(this);
        info.setTextColor(0xFF9FB3C8);
        info.setText("Plik: " + EventLog.file(this).getAbsolutePath());
        root.addView(info);
        ScrollView sv = new ScrollView(this);
        sv.setFocusable(true);
        log = new TextView(this);
        log.setTextColor(Color.WHITE);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        sv.addView(log);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override protected void onResume() { super.onResume(); refresh(); }

    private void refresh() {
        List<String> e = EventLog.recent(this, 40);
        StringBuilder sb = new StringBuilder();
        for (String s : e) sb.append(s).append("\n──────────\n");
        log.setText(sb.length() == 0 ? "(pusto)" : sb);
    }
}
