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
import android.database.sqlite.SQLiteDatabase;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.fabularium.AsyncProgressFragment;

/**
 * Reads and saves library records for a metadata download, on the download's background
 * thread. Has its own database helper, so closing it never affects the library screen.
 */
final class LibraryMetadataStore implements AsyncProgressFragment.MetadataStore {

    private final Context mContext;
    private final IFictionDbHelper mDbHelper;

    LibraryMetadataStore(@NonNull Context c) {
        mContext = c.getApplicationContext();
        mDbHelper = new IFictionDbHelper(mContext);
    }

    @Nullable
    @Override
    public IFictionRecord load(@NonNull String ifid) {
        SQLiteDatabase db = mDbHelper.getReadableDatabase();
        IFictionRecord ifr = IFictionDbHelper.get(ifid, db);
        if (ifr != null) {
            GameInfoSync.readBack(mContext, ifr);   // keep edits made in info.ini
        }
        return ifr;
    }

    @Override
    public void save(@NonNull IFictionRecord ifr) {
        IFictionDbHelper.put(ifr, mDbHelper.getWritableDatabase());
        GameInfoSync.write(mContext, ifr, true);   // downloaded metadata goes into info.ini too
    }

    @Override
    public void close() {
        mDbHelper.close();
    }
}
