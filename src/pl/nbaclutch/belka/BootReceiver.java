package pl.nbaclutch.belka;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Po starcie TV włącza z powrotem usługę ułatwień dostępu. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        A11yFix.ensure(c);
    }
}
