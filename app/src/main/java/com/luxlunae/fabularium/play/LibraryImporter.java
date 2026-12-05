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

package com.luxlunae.fabularium.play;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Environment;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.fabularium.FabLogger;
import com.luxlunae.glk.GLKConstants;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * "Import Fabularium Data": copies the games and game data of the original Fabularium
 * app (its "Fabularium" folder) into this app's folder and adds the games to the library.
 *
 * The original app keeps each game's data in GameData/&lt;IFID&gt;/; here it is
 * GameData/&lt;game file name, lower case&gt;/ (as in Gargoyle). Data already using the
 * file name is copied too.
 *
 * Nothing in the old folder is changed, and nothing already in the new folder is
 * overwritten, so the import can safely be run more than once.
 *
 * run() does file and database work: call it on a background thread.
 */
public final class LibraryImporter {

    /** The original app's default folder. Paths changed in its settings can't be read from here. */
    private static final String OLD_FOLDER = "Fabularium";

    public static final class Result {
        /** There was no old Games or GameData folder. */
        public boolean noOldData;
        /** This app's folders are set to somewhere inside the old folder, so nothing was done. */
        public boolean sameFolder;
        /** This app's folders couldn't be opened. */
        public boolean noAccess;
        public int gameFilesCopied;
        public int gamesWithData;
        /** Old GameData folders that matched no game. */
        public int unmatched;
        public int failed;
    }

    public interface Progress {
        void onProgress(int done, int total);
    }

    private final Context mContext;

    /** Old GameData folders, keyed by lower-case folder name. */
    private final Map<String, File> mOldData = new HashMap<>();
    private final Set<File> mUsed = new HashSet<>();
    private final Set<String> mGamesWithData = new HashSet<>();
    private File mNewData;
    private final Result mResult = new Result();

    public LibraryImporter(@NonNull Context c) {
        mContext = c.getApplicationContext();
    }

    @NonNull
    public Result run(@NonNull Progress progress) {
        File oldRoot = new File(Environment.getExternalStorageDirectory(), OLD_FOLDER);
        File oldGames = new File(oldRoot, "Games");
        File oldData = new File(oldRoot, "GameData");
        if (!oldGames.isDirectory() && !oldData.isDirectory()) {
            mResult.noOldData = true;
            return mResult;
        }

        File newGames;
        try {
            newGames = new File(GLKConstants.getDir(mContext, GLKConstants.SUBDIR.GAME));
            mNewData = new File(GLKConstants.getDir(mContext, GLKConstants.SUBDIR.GAMEDATA));
            if (isInside(newGames, oldRoot) || isInside(mNewData, oldRoot)) {
                mResult.sameFolder = true;
                return mResult;
            }
        } catch (IOException | SecurityException e) {
            FabLogger.error("Import: cannot access this app's folders: " + e.getMessage());
            mResult.noAccess = true;
            return mResult;
        }

        File[] dataDirs = oldData.listFiles();
        if (dataDirs != null) {
            for (File d : dataDirs) {
                if (d.isDirectory()) {
                    mOldData.put(d.getName().toLowerCase(Locale.ROOT), d);
                }
            }
        }

        // 1. Copy the game files
        mResult.gameFilesCopied = copyTree(oldGames, newGames);

        // 2. Add each game to the library. Its old data is copied first, so that its saved
        //    cover and info.ini are found rather than new ones being made.
        List<File> games = new ArrayList<>();
        listFiles(newGames, games);
        IFictionDbHelper dbHelper = new IFictionDbHelper(mContext);
        ByteBuffer buffer = ByteBuffer.allocateDirect(2000000);
        int done = 0;
        for (File game : games) {
            try {
                IFictionDbHelper.addGameMetaData(mContext, game, dbHelper, buffer, null,
                        ifr -> copyGameData(ifr.ifids, game.getName()));
            } catch (RuntimeException e) {
                IFictionRecord.stopOps();
                mResult.failed++;
                FabLogger.error("Import: could not add " + game.getPath() + ": " + e.getMessage());
            }
            progress.onProgress(++done, games.size());
        }

        // 3. Games already in the library from other folders (added by hand)
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.query(IFictionDbHelper.IFictionEntry.TABLE_NAME,
                new String[]{IFictionDbHelper.IFictionEntry.COLUMN_NAME_ENTRY_ID,
                        IFictionDbHelper.IFictionEntry.COLUMN_NAME_GAME_PATH},
                null, null, null, null, null);
        while (cursor.moveToNext()) {
            String path = cursor.getString(1);
            if (path != null) {
                copyGameData(new String[]{cursor.getString(0)}, new File(path).getName());
            }
        }
        cursor.close();
        dbHelper.close();

        mResult.gamesWithData = mGamesWithData.size();
        mResult.unmatched = mOldData.size() - mUsed.size();
        return mResult;
    }

    /** Copies a game's old data folder(s) into GameData/&lt;file name&gt;/. */
    private void copyGameData(@Nullable String[] ifids, @NonNull String fileName) {
        String name = fileName.toLowerCase();   // same rule as the rest of the app
        File dst = new File(mNewData, name);
        List<String> keys = new ArrayList<>();
        keys.add(name);   // first: already named after the file, so the newer of the two
        if (ifids != null) {
            for (String ifid : ifids) {
                if (ifid != null) {
                    keys.add(ifid);
                }
            }
        }
        for (String key : keys) {
            File src = mOldData.get(key.toLowerCase(Locale.ROOT));
            if (src != null) {
                mUsed.add(src);
                mGamesWithData.add(name);
                copyTree(src, dst);
            }
        }
    }

    /** Copies src into dst, never overwriting. Returns the number of files copied. */
    private int copyTree(@NonNull File src, @NonNull File dst) {
        if (src.isDirectory()) {
            int n = 0;
            File[] children = src.listFiles();
            if (children != null) {
                for (File child : children) {
                    n += copyTree(child, new File(dst, child.getName()));
                }
            }
            return n;
        }
        if (!src.isFile() || dst.exists()) {
            return 0;
        }
        File parent = dst.getParentFile();
        // copy under a temporary name, so a half-copied file is never left looking complete
        File part = new File(dst.getPath() + ".part");
        try {
            if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) {
                throw new IOException("cannot create folder");
            }
            try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                }
            }
            if (!part.renameTo(dst)) {
                throw new IOException("cannot rename temporary file");
            }
            return 1;
        } catch (IOException | SecurityException e) {
            part.delete();
            mResult.failed++;
            FabLogger.error("Import: could not copy " + src.getPath() + ": " + e.getMessage());
            return 0;
        }
    }

    private static void listFiles(@NonNull File dir, @NonNull List<File> out) {
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory()) {
                    listFiles(child, out);
                } else {
                    out.add(child);
                }
            }
        }
    }

    private static boolean isInside(@NonNull File f, @NonNull File folder) throws IOException {
        return (f.getCanonicalPath() + "/").toLowerCase(Locale.ROOT)
                .startsWith((folder.getCanonicalPath() + "/").toLowerCase(Locale.ROOT));
    }
}
