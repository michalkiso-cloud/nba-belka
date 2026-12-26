package pl.nbaclutch.belka;

import android.app.Activity;
import android.content.ComponentName;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;

public class MainActivity extends Activity {
    private TextView status;
    private Button bEnabled, bMode, bSize, bSpeed, bPos, bSplit, bFeedPos, bAlign, bLive, bOffset, bAnchor, bPts, bSkip, bTWeight, bTSize, bBoard, bMiss, bBright, bRec, bAnim, bStyle, bMirror, bMAlpha;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); handler.postDelayed(this, 1500); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uniforms.refresh(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(Color.rgb(11, 17, 30));
        root.setPadding(dp(48), dp(20), dp(48), dp(16));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("NBA Belka");
        title.setTextColor(Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        left.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText("Składy na belce podczas meczu w League Pass – bez wyników");
        subtitle.setTextColor(0xFF8FA8C8);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setPadding(0, 0, 0, dp(6));
        left.addView(subtitle);

        bEnabled = button(v -> {
            boolean now = !Prefs.enabled(this);
            Prefs.setEnabled(this, now);
            if (!now) Belka.get(this).disable(); else BelkaService.resend();
            refresh();
        });
        bMode = button(v -> { Prefs.cycle(this, "mode", Prefs.MODE_LABELS.length); refresh(); });
        bSize = button(v -> { Prefs.cycle(this, "size", 3); Belka.get(this).refreshStyle(); refresh(); });
        bSpeed = button(v -> { Prefs.cycle(this, "speed", Prefs.SPEED_MS.length); Belka.get(this).refreshStyle(); refresh(); });
        bSplit = button(v -> { Prefs.setSplit(this, !Prefs.split(this)); Belka.get(this).refreshStyle(); refresh(); });
        bFeedPos = button(v -> {
            String f = Belka.get(this).feed();
            if (f != null) { Prefs.cycleFeedPos(this, f); Belka.get(this).refreshStyle(); }
            refresh();
        });
        bAlign = button(v -> { Prefs.cycle(this, "align", Prefs.ALIGN_LABELS.length); Belka.get(this).refreshStyle(); refresh(); });
        bPos = button(v -> { Prefs.cycle(this, "pos", Prefs.POS_LABELS.length); Belka.get(this).refreshStyle(); refresh(); });
        bLive = button(v -> { Prefs.setLive(this, !Prefs.live(this)); refresh(); });
        bOffset = button(v -> { Prefs.cycle(this, "offset2", Prefs.OFFSET_S.length); refresh(); });
        bAnchor = button(v -> { Prefs.cycle(this, "anchorN", Prefs.ANCHOR_N.length); refresh(); });
        bPts = button(v -> { Prefs.setAnchorPtsOnly(this, !Prefs.anchorPtsOnly(this)); refresh(); });
        bBright = button(v -> { Prefs.cycle(this, "uniBright", Prefs.UNI_BRIGHT.length); Belka.get(this).refreshUniforms(); refresh(); });
        bMiss = button(v -> { Prefs.setShowMisses(this, !Prefs.showMisses(this)); refresh(); });
        bBoard = button(v -> { Prefs.setBreakStats(this, !Prefs.breakStats(this)); refresh(); });
        bTSize = button(v -> { Prefs.cycle(this, "tSize2", Prefs.TSIZE_LABELS.length); refresh(); });
        bTWeight = button(v -> { Prefs.cycle(this, "tWeight", Prefs.TWEIGHT_LABELS.length); refresh(); });
        bAnim = button(v -> { Prefs.cycle(this, "anim", Prefs.ANIM_LABELS.length); Belka.get(this).refreshStyle(); refresh(); });
        bStyle = button(v -> { Prefs.cycle(this, "style", Prefs.STYLE_LABELS.length); Belka.get(this).refreshStyle(); refresh(); });
        bMirror = button(v -> { Prefs.cycle(this, "mirror", Prefs.MIRROR_LABELS.length); Belka.get(this).refreshStyle(); refresh(); });
        bMAlpha = button(v -> { Prefs.cycle(this, "mAlpha", Prefs.MALPHA.length); Belka.get(this).refreshStyle(); refresh(); });
        bSkip = button(v -> { Prefs.setSkipStudio(this, !Prefs.skipStudio(this)); refresh(); });
        bRec = button(v -> { Prefs.setRecord(this, !Prefs.record(this)); if (!Prefs.record(this)) Recorder.stop(); refresh(); });
        Button keyTest = button(v -> Keys.press(this, 19));
        keyTest.setText("Test Termux (zaznaczenie skoczy w górę)");
        Button preview = button(v -> Belka.get(this).openPicker(LocalDate.now(), true));
        preview.setText("Podgląd belki / wybierz mecz…");
        Button uniNow = button(v -> { Uniforms.refresh(this, true); refresh(); });
        uniNow.setText("Pobierz stroje teraz");
        for (View v : new View[]{bEnabled, bLive, bBright, bMiss, bBoard, bTSize, bTWeight, bAnim, bStyle, bMAlpha, bMirror, bOffset, bAnchor, bPts, bSkip, bRec, keyTest, bMode, bPos, bFeedPos, bAlign, bSplit, bSize, bSpeed, preview, uniNow}) left.addView(v);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(true);
        left.setPadding(0, 0, 0, dp(12));
        sv.addView(left);
        root.addView(sv, new LinearLayout.LayoutParams(dp(400), LinearLayout.LayoutParams.MATCH_PARENT));

        status = new TextView(this);
        status.setTextColor(0xFFDDE6F0);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        status.setLineSpacing(0, 1.25f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        slp.leftMargin = dp(32);
        android.widget.ScrollView ss = new android.widget.ScrollView(this);
        ss.setFocusable(false);
        ss.addView(status);
        root.addView(ss, slp);

        setContentView(root);
        bEnabled.requestFocus();
    }

    @Override protected void onResume() { super.onResume(); A11yFix.ensure(this); handler.post(tick); }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }

    private void refresh() {
        bEnabled.setText("Belka: " + (Prefs.enabled(this) ? "WŁĄCZONA" : "wyłączona"));
        bLive.setText("Tryb na żywo: " + (Prefs.live(this) ? "WŁĄCZONY" : "wyłączony"));
        int o = Prefs.OFFSET_S[Prefs.offset(this)];
        bOffset.setText("Opóźnienie na żywo: " + (o > 0 ? "+" : "") + o + " s" + (o > 0 ? " (później)" : o < 0 ? " (wcześniej)" : ""));
        bPts.setText("Synchronizacja na: " + (Prefs.anchorPtsOnly(this) ? "tylko punkty (bez rzutów wolnych)" : "punkty, zbiórki, asysty, faule"));
        bBright.setText("Intensywność kolorów strojów: " + Prefs.UNI_BRIGHT_LABELS[Prefs.uniBright(this)]);
        bMiss.setText("Pasek przy niecelnych rzutach: " + (Prefs.showMisses(this) ? "tak" : "nie"));
        bBoard.setText("Statystyki zespołów na przerwie: " + (Prefs.breakStats(this) ? "tak" : "nie"));
        bTSize.setText("Pasek punktów – rozmiar: " + Prefs.TSIZE_LABELS[Prefs.tSize(this)]);
        bTWeight.setText("Pasek punktów – czcionka: " + Prefs.TWEIGHT_LABELS[Prefs.tWeight(this)]);
        bAnim.setText("Animacja: " + Prefs.ANIM_LABELS[Prefs.anim(this)]);
        bStyle.setText("Styl: " + Prefs.STYLE_LABELS[Prefs.style(this)]);
        bMAlpha.setText("Material – krycie tła: " + Prefs.MALPHA[Prefs.mAlpha(this)] + "%");
        bMirror.setText("Lustro na plakietkach: " + Prefs.MIRROR_LABELS[Prefs.mirror(this)]);
        bRec.setText("Zapisuj przebieg (nagrania do analizy): " + (Prefs.record(this) ? "tak" : "nie"));
        bSkip.setText("Szukaj rzutu sędziowskiego na starcie: " + (Prefs.skipStudio(this) ? "tak" : "nie"));
        bAnchor.setText("Synchronizacja po: " + Prefs.ANCHOR_N[Prefs.anchorN(this)] + ". akcji");
        bMode.setText("Pokazuj: " + Prefs.MODE_LABELS[Prefs.mode(this)]);
        bSize.setText("Rozmiar: " + Prefs.SIZE_LABELS[Prefs.size(this)]);
        bAlign.setText("Wyrównanie: " + Prefs.ALIGN_LABELS[Prefs.align(this)]);
        bSplit.setText("Rozdzielaj rezerwowych: " + (Prefs.split(this) ? "tak" : "nie"));
        bPos.setText("Położenie domyślne: " + Prefs.POS_LABELS[Prefs.pos(this)]);
        String f = Belka.get(this).feed();
        if (f == null) {
            bFeedPos.setText("Dla transmisji: (jeszcze żadnej)");
        } else {
            int fp = Prefs.feedPos(this, f);
            bFeedPos.setText("Dla „" + f + "”: " + (fp == -1 ? "jak domyślne" : Prefs.POS_LABELS[fp]));
        }
        bSpeed.setText("Zmiana ławki co: " + Prefs.SPEED_LABELS[Prefs.speed(this)]);

        boolean listener = hasListener();
        boolean overlay = Settings.canDrawOverlays(this);
        StringBuilder sb = new StringBuilder();
        sb.append("Dostęp do powiadomień: ").append(listener ? "TAK" : "NIE").append('\n');
        sb.append("Wyświetlanie nad innymi: ").append(overlay ? "TAK" : "NIE").append('\n');
        sb.append("Usługa: ").append(BelkaService.connected ? "działa" : "nie działa").append("\n\n");
        sb.append("Stan: ").append(Belka.get(this).status()).append("\n");
        sb.append("Ułatwienia dostępu (panel statystyk): ").append(PanelA11y.instance != null ? "TAK" : "NIE").append('\n');
        sb.append("Przycisk Guide: ").append(GuideKeys.connected ? "TAK" : "NIE");
        if (!Live.get(this).guideStatus().isEmpty()) sb.append(" – ").append(Live.get(this).guideStatus());
        sb.append('\n');
        sb.append("Na żywo: ").append(Live.get(this).status());
        if (Prefs.record(this)) sb.append("\nNagranie: ").append(Recorder.active() ? Recorder.fileName() : "zacznie się przy meczu");
        if (Keys.lastError != null) sb.append("\nTermux: ").append(Keys.lastError);
        sb.append("\n").append(Uniforms.summary(this));
        sb.append("\n\n");
        if (!listener || !overlay) {
            sb.append("Brakuje zgód – wydaj komendy ADB z instrukcji.\n\n");
        }
        sb.append("Jak działa: włącz mecz w League Pass – belka pojawi się sama.\n")
          .append("Gdy tytuł nie wskaże meczu, pojawi się lista meczów do wyboru.\n")
          .append("„Pokazuj” = cały czas albo przez chwilę po starcie i po każdej pauzie.\n")
          .append("„Dla …” = położenie zapamiętane dla ostatnio oglądanej transmisji (np. NBA TV, Jazz).");
        status.setText(sb.toString());
    }

    private boolean hasListener() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        String me = new ComponentName(this, BelkaService.class).flattenToString();
        if (s == null) return false;
        for (String p : s.split(":")) if (p.equals(me)) return true;
        return false;
    }

    private Button button(View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(16), 0, dp(16), 0);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, round(0xFFC8102E));
        s.addState(new int[]{}, round(0xFF22304E));
        b.setBackground(s);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30));
        lp.topMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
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
