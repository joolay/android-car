package com.carbox.joolzcar;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Installed launchable apps, for the Apps tab (design notes, 14/12/2026). Ported and trimmed from Car
 * Launcher's own Apps.java — just enough to list, categorise and launch; no usage-stats recents or
 * dock/pin concepts here, since JoolzCar's Apps tab doesn't have those.
 */
final class AppCatalog {
    static final class App {
        final ComponentName cn;
        final String key, pkg, label;
        final Drawable icon;

        App(ComponentName cn, String label, Drawable icon) {
            this.cn = cn;
            this.key = cn.flattenToString();
            this.pkg = cn.getPackageName();
            this.label = label;
            this.icon = icon;
        }
    }

    /** Fixed category list (his layout, 14/12/2026). "All apps" is synthetic — never stored, always everyone. */
    static final String[] CATEGORIES = {"Favourites", "Driving", "Media", "Chat", "Home", "Tools", "All apps"};
    static final String ALL_APPS = "All apps";

    private static List<App> cache;

    private AppCatalog() {
    }

    static List<App> all(Context c) {
        if (cache != null) return cache;
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(main, 0);
        List<App> out = new ArrayList<>();
        for (ResolveInfo ri : infos) {
            ActivityInfo ai = ri.activityInfo;
            if (ai == null || c.getPackageName().equals(ai.packageName)) continue;
            CharSequence label = ri.loadLabel(pm);
            out.add(new App(new ComponentName(ai.packageName, ai.name), label == null ? ai.packageName : label.toString(), ri.loadIcon(pm)));
        }
        Collections.sort(out, (a, b) -> a.label.compareToIgnoreCase(b.label));
        cache = out;
        return out;
    }

    /** Re-reads the installed-app list next time all() is called — call after install/uninstall if ever wired to one. */
    static void invalidate() {
        cache = null;
    }

    private static String prefKey(String category) {
        return "apps_cat_" + category;
    }

    /** Apps in a category, in catalog order. "All apps" returns everyone, always. */
    static List<App> in(Context c, String category) {
        List<App> everyone = all(c);
        if (ALL_APPS.equals(category)) return everyone;
        Set<String> keys = members(category);
        List<App> out = new ArrayList<>();
        for (App a : everyone) if (keys.contains(a.key)) out.add(a);
        return out;
    }

    static Set<String> members(String category) {
        String stored = Prefs.str(prefKey(category), "");
        Set<String> keys = new LinkedHashSet<>();
        if (!stored.isEmpty()) Collections.addAll(keys, stored.split(","));
        return keys;
    }

    static boolean isIn(String category, App a) {
        return members(category).contains(a.key);
    }

    /** Ignored for "All apps" — every app is always in it, nothing to toggle. */
    static void setIn(String category, App a, boolean on) {
        if (ALL_APPS.equals(category)) return;
        Set<String> keys = members(category);
        if (on) keys.add(a.key);
        else keys.remove(a.key);
        Prefs.put(prefKey(category), String.join(",", keys));
    }

    static boolean launch(Context c, App a) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            c.startActivity(i);
            return true;
        } catch (Exception e) {
            Toast.makeText(c, "Couldn't open " + a.label, Toast.LENGTH_SHORT).show();
            return false;
        }
    }
}
