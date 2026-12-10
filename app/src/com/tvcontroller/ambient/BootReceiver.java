package com.tvcontroller.ambient;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a full power-up, start the watcher and open the ambient screen. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        WatchService.start(c, true);
    }
}
