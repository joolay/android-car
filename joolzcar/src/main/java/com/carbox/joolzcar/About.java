package com.carbox.joolzcar;

import android.content.Context;
import android.content.pm.PackageInfo;

final class About {
    private About() {
    }

    static String version(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName;
        } catch (Exception e) {
            return "?";
        }
    }
}
