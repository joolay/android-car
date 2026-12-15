package com.carbox.joolzcar;

import android.util.Log;

import java.util.ArrayDeque;
import java.util.Deque;

/** Small rolling event log for Diagnostics; also goes to logcat. */
final class Trace {
    private static final int MAX = 300;
    private static final Deque<String> log = new ArrayDeque<>();

    private Trace() {
    }

    static synchronized void event(String s) {
        String line = java.text.DateFormat.getTimeInstance().format(new java.util.Date()) + "  " + s;
        log.addLast(line);
        while (log.size() > MAX) log.removeFirst();
        Log.i("JoolzCar", s);
    }

    static synchronized String recent() {
        return String.join("\n", log);
    }
}
