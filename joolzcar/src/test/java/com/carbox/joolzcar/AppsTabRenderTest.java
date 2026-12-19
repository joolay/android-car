package com.carbox.joolzcar;

import static android.view.View.MeasureSpec.EXACTLY;
import static android.view.View.MeasureSpec.makeMeasureSpec;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Renders AppsTab.build() directly — bypassing MainActivity/MapTab entirely, since this part of the view
 * tree has no Maps-SDK dependency — to check what the 0.9 "blank card" bug on the real box could be. Not a
 * full proof (Robolectric's PackageManager has no launchable activities registered, unlike a real device),
 * but it rules out the view hierarchy itself silently producing zero content. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class AppsTabRenderTest {
    private Activity activity;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).create().start().resume().get();
        Prefs.init(activity);
        AppCatalog.invalidate();
    }

    @Test
    public void rendersSomeContentEvenWithNoInstalledApps() {
        View row = AppsTab.build(activity, () -> {
        }, () -> {
        });
        row.measure(makeMeasureSpec(760, EXACTLY), makeMeasureSpec(380, EXACTLY));
        row.layout(0, 0, 760, 380);

        List<TextView> texts = new ArrayList<>();
        collectTextViews(row, texts);
        // Categories (7) + at least the "No apps…" message (since Robolectric's PackageManager has no
        // launchable activities) must be present — if this were ever just 0 or 1, that's the bug.
        assertTrue("expected category list + body text, got only " + texts.size() + " TextViews", texts.size() >= AppCatalog.CATEGORIES.length + 1);

        boolean sawBodyMessage = false;
        for (TextView t : texts) {
            CharSequence s = t.getText();
            if (s != null && s.toString().contains("No apps in")) sawBodyMessage = true;
        }
        assertTrue("expected the empty-category message somewhere in the right card", sawBodyMessage);
    }

    private static void collectTextViews(View v, List<TextView> out) {
        if (v instanceof TextView) out.add((TextView) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTextViews(g.getChildAt(i), out);
        }
    }
}
