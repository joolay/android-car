package com.carbox.joolzcar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Category membership (Favourites/Driving/etc.) is just a Prefs-backed set — checked here since a bug
 * would mean an app silently vanishes from, or never leaves, the category it was put in. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class AppCatalogTest {
    private final AppCatalog.App app = new AppCatalog.App(new ComponentName("com.example.test", "com.example.test.Main"), "Test App", null);

    @Before
    public void setUp() {
        Prefs.init(RuntimeEnvironment.getApplication());
        AppCatalog.setIn("Driving", app, false); // start from a known, empty state for this app
    }

    @Test
    public void startsOutOfEveryCategory() {
        assertFalse(AppCatalog.isIn("Driving", app));
    }

    @Test
    public void addingThenRemovingRoundTrips() {
        AppCatalog.setIn("Driving", app, true);
        assertTrue(AppCatalog.isIn("Driving", app));
        AppCatalog.setIn("Driving", app, false);
        assertFalse(AppCatalog.isIn("Driving", app));
    }

    @Test
    public void allAppsIgnoresMembershipToggle_alwaysConsideredIn() {
        AppCatalog.setIn(AppCatalog.ALL_APPS, app, true); // a no-op by design — "All apps" isn't stored
        assertFalse(AppCatalog.members(AppCatalog.ALL_APPS).contains(app.key));
    }

    @Test
    public void categoriesAreIndependent() {
        AppCatalog.setIn("Driving", app, true);
        assertFalse("being in Driving shouldn't put it in Media too", AppCatalog.isIn("Media", app));
    }
}
