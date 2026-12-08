package pl.nbaclutch.belka;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/** Test przewijania wywoływany z ADB w trakcie oglądania meczu. */
public class SeekReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        long s = i.getLongExtra("s", i.getIntExtra("s", 60));
        String r = BelkaService.seekBy(s * 1000L);
        Toast.makeText(c, "NBA Belka: " + r, Toast.LENGTH_LONG).show();
    }
}
