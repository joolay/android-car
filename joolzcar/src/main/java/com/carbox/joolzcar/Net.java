package com.carbox.joolzcar;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One background thread pool for network/IO work. */
final class Net {
    private static final ExecutorService pool = Executors.newCachedThreadPool();

    private Net() {
    }

    static void bg(Runnable r) {
        pool.execute(r);
    }
}
