package com.carbox.joolzcar;

import android.content.Context;
import android.content.SharedPreferences;

/** Thin wrapper over SharedPreferences. Call Prefs.init(ctx) once before use. */
final class Prefs {
    private static SharedPreferences p;

    private Prefs() {
    }

    static void init(Context c) {
        if (p == null) p = c.getApplicationContext().getSharedPreferences("joolzcar", Context.MODE_PRIVATE);
    }

    static String str(String k, String def) {
        return p.getString(k, def);
    }

    static boolean flag(String k, boolean def) {
        return p.getBoolean(k, def);
    }

    static long lng(String k, long def) {
        return p.getLong(k, def);
    }

    static void put(String k, String v) {
        p.edit().putString(k, v).apply();
    }

    static void put(String k, boolean v) {
        p.edit().putBoolean(k, v).apply();
    }

    static void put(String k, long v) {
        p.edit().putLong(k, v).apply();
    }

    /** Blocks until written to disk — only worth it right before the process might die (e.g. a crash handler). */
    static void putSync(String k, String v) {
        p.edit().putString(k, v).commit();
    }
}
