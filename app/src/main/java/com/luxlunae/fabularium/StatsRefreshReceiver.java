/*
 * Copyright (C) 2026 OldMateX (Fabularium e-ink fork).
 *
 * This file is part of Fabularium.
 *
 * Fabularium is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 */

package com.luxlunae.fabularium;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.luxlunae.glk.model.StatsDb;

/**
 * NEW: another app (a widget, a tracker) can ask Fabularium to bring statistics.sqlite3 up to date from every game's
 * info.ini by sending an explicit broadcast: Intent(StatsDb.ACTION_REFRESH_STATS).setPackage(<Fabularium's package>).
 * Does nothing else; harmless to repeat.
 */
public class StatsRefreshReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && StatsDb.ACTION_REFRESH_STATS.equals(intent.getAction())) {
            final PendingResult result = goAsync();
            final Context app = context.getApplicationContext();
            new Thread(() -> {
                try {
                    StatsDb.syncAll(app);
                } finally {
                    result.finish();
                }
            }, "StatsDb-refresh").start();
        }
    }
}
