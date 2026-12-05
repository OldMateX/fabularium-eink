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

package com.luxlunae.glk.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * NEW: autosave / restore. GLKActivity types the game's own SAVE or RESTORE command, and
 * when the interpreter then asks for a file name, promptPath() answers it so no dialog
 * appears. This class tracks where that exchange has got to.
 *
 * A save is written to a temporary file and only renamed over auto.glksave once it is
 * complete, so being killed half way leaves the old one intact. The autosave left by the
 * previous session is kept as auto-previous.glksave.
 *
 * Used from both the UI thread and the interpreter thread, hence synchronized.
 * Plain Java (no Android classes), so it can be tested on a PC.
 */
public final class AutoSave {

    public static final String FILE = "auto.glksave";
    public static final String PREVIOUS_FILE = "auto-previous.glksave";
    private static final String TEMP_FILE = "auto-tmp.glksave";
    /** Stop trying after this many failures in a row (the game has no usable SAVE). */
    private static final int MAX_FAILURES = 2;

    private enum Op { NONE, SAVE, RESTORE }

    public enum Failure { NONE, SAVE, RESTORE }

    @Nullable
    private File mDir;
    private Op mOp = Op.NONE;
    private boolean mDelivered;     // the interpreter has received our command
    private boolean mPrompted;      // ... and has asked for the file name
    private boolean mDirty;         // the player has done something since the last save
    private boolean mRotated;       // the previous session's autosave has been set aside
    private boolean mRestoreDecided;
    private int mFailures;
    private Failure mFailure = Failure.NONE;

    public synchronized void setDirectory(@Nullable String dir) {
        mDir = (dir == null) ? null : new File(dir);
    }

    public synchronized boolean hasSave() {
        return mDir != null && new File(mDir, FILE).length() > 0;
    }

    public synchronized long saveTime() {
        return (mDir == null) ? 0 : new File(mDir, FILE).lastModified();
    }

    /** The player chose "Clear" on the restore pop-up. The older auto-previous file is left alone. */
    public synchronized boolean deleteSave() {
        if (mDir == null) {
            return false;
        }
        File save = new File(mDir, FILE);
        return !save.exists() || save.delete();
    }

    /** True until the player has been asked (or there was nothing to ask about). */
    public synchronized boolean restoreUndecided() {
        if (!mRestoreDecided && !hasSave()) {
            mRestoreDecided = true;
        }
        return !mRestoreDecided;
    }

    public synchronized void setRestoreDecided() {
        mRestoreDecided = true;
    }

    public synchronized boolean wantsSave() {
        return mDir != null && mOp == Op.NONE && mDirty && mFailures < MAX_FAILURES
                && !restoreUndecided();
    }

    /** Call just before typing SAVE. */
    public synchronized void beginSave() {
        if (mDir != null) {
            //noinspection ResultOfMethodCallIgnored
            new File(mDir, TEMP_FILE).delete();   // so no game asks "overwrite?"
            begin(Op.SAVE);
        }
    }

    /** Call just before typing RESTORE. */
    public synchronized void beginRestore() {
        if (mDir != null) {
            begin(Op.RESTORE);
        }
    }

    private void begin(@NonNull Op op) {
        mOp = op;
        mDelivered = false;
        mPrompted = false;
    }

    /** True while a SAVE or RESTORE we typed hasn't finished. */
    public synchronized boolean isBusy() {
        return mOp != Op.NONE;
    }

    /** The command could not be sent after all. */
    public synchronized void cancel() {
        mOp = Op.NONE;
    }

    /** The interpreter received input. isLine: a completed command line. */
    public synchronized void onInput(boolean isLine) {
        if (mOp != Op.NONE && !mDelivered && isLine) {
            mDelivered = true;    // that was our command
        } else if (mOp == Op.NONE) {
            mDirty = true;
        }
    }

    /**
     * The interpreter is asking for a saved game file.
     *
     * @return the path to use, or null to show the player the usual dialog.
     */
    @Nullable
    public synchronized String promptPath() {
        if (mDir == null || mOp == Op.NONE || !mDelivered || mPrompted) {
            return null;
        }
        mPrompted = true;
        return new File(mDir, mOp == Op.SAVE ? TEMP_FILE : FILE).getAbsolutePath();
    }

    /** The interpreter wants more input, so whatever we asked of it is finished. */
    public synchronized void onInputRequested() {
        if (mOp == Op.NONE || !mDelivered) {
            return;
        }
        if (mOp == Op.SAVE) {
            if (mPrompted && keepNewSave()) {
                mDirty = false;
                mFailures = 0;
            } else {
                mFailures++;
                mFailure = Failure.SAVE;
            }
        } else if (mPrompted) {
            mDirty = false;
        } else {
            mFailure = Failure.RESTORE;
        }
        mOp = Op.NONE;
    }

    private boolean keepNewSave() {
        File tmp = new File(mDir, TEMP_FILE);
        File save = new File(mDir, FILE);
        if (tmp.length() == 0) {
            return false;
        }
        if (!mRotated && save.exists()) {
            File previous = new File(mDir, PREVIOUS_FILE);
            //noinspection ResultOfMethodCallIgnored
            previous.delete();
            if (!save.renameTo(previous)) {
                return false;
            }
        }
        mRotated = true;
        return tmp.renameTo(save);   // replaces an existing file on Android
    }

    /** What last went wrong, if anything (then forgets it). */
    @NonNull
    public synchronized Failure takeFailure() {
        Failure f = mFailure;
        mFailure = Failure.NONE;
        return f;
    }
}
