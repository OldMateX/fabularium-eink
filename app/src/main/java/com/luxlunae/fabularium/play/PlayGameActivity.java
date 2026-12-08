package com.luxlunae.fabularium.play;

import android.app.Activity;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.widget.Toast;

import com.luxlunae.fabularium.MainActivity;
import com.luxlunae.fabularium.PreferencesActivity;
import com.luxlunae.fabularium.R;
import com.luxlunae.glk.GLKActivity;

import java.io.File;

/**
 * Starts a game straight away, for other apps (e.g. an e-ink launcher's bookshelf): send an intent to this
 * activity with the string extra {@link #EXTRA_IFID} (the game's IFID, as written in GameData/&lt;game&gt;/info.ini
 * under [game]). It has no screen of its own: it looks the game up in the library, starts the game screen the
 * same way tapping the game in the library does, and finishes. If the game can't be found the normal library opens.
 */
public class PlayGameActivity extends Activity {
    public static final String EXTRA_IFID = "io.github.oldmatex.fabularium.eink.IFID";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!play(getIntent().getStringExtra(EXTRA_IFID))) {
            startActivity(new Intent(this, MainActivity.class));
        }
        finish();
    }

    private boolean play(String ifid) {
        if (ifid == null || ifid.trim().isEmpty()) {
            return false;
        }
        IFictionRecord ifr;
        SQLiteDatabase db = new IFictionDbHelper(this).getReadableDatabase();
        try {
            ifr = IFictionDbHelper.get(ifid.trim(), db);
        } finally {
            db.close();
        }
        if (ifr == null || ifr.file_path == null || ifr.ifids == null || ifr.ifids.length == 0) {
            return false;
        }
        if (!new File(ifr.file_path).exists()) {
            Toast.makeText(this, getString(R.string.msg_library_cannot_load_game_file_doesnt_exist, ifr.file_path),
                    Toast.LENGTH_LONG).show();
            return false;
        }
        Intent intent = new Intent(this, GLKActivity.class);
        intent.putExtra(MainActivity.GAME_PATH, ifr.file_path);
        intent.putExtra(MainActivity.GAME_FORMAT, ifr.format);
        intent.putExtra(MainActivity.GAME_IFID, ifr.ifids[0]);
        intent.putExtra(MainActivity.USER_PREFS, PreferencesActivity.getReadOnlyPrefs(this));
        startActivity(intent);
        return true;
    }
}
