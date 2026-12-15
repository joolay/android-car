package com.carbox.joolzcar;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.StreetViewPanoramaView;
import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.libraries.navigation.NavigationApi;
import com.google.android.libraries.navigation.NavigationView;
import com.google.android.libraries.navigation.Navigator;
import com.google.android.libraries.navigation.Waypoint;
import com.google.android.libraries.places.api.Places;
import com.google.android.libraries.places.api.model.AutocompletePrediction;
import com.google.android.libraries.places.api.model.Place;
import com.google.android.libraries.places.api.net.FetchPlaceRequest;
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest;
import com.google.android.libraries.places.api.net.PlacesClient;

import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * The Map tab: a real Google map with turn-by-turn navigation built in (Navigation SDK, free up to 1,000
 * destinations a month — more than this one car will ever use), place search, and a Street View popup on
 * long-press. v0.1: the five-button side columns from the design notes exist for Home/Work/Where to?/Recentre/
 * Zoom/Heading; Nearby, Save spot and Traffic are simplified for now (see comments below).
 */
final class MapTab {
    static final int REQ_LOCATION = 4101; // requestPermissions code MainActivity uses for the location prompt

    private final MainActivity activity;
    private final NavigationView navView;
    private FrameLayout root; // for the Where to? two-card overlay, which isn't a Panels popup
    private GoogleMap map;
    private Navigator navigator;
    private PlacesClient places;
    private FusedLocationProviderClient fused;
    private boolean headingUp = true;
    private boolean navigating = false;
    private LatLng lastKnown;
    private float lastBearing = 0f;
    private LocationCallback locationCallback;

    private MapTab(MainActivity a) {
        this.activity = a;
        this.navView = new NavigationView(a);
    }

    /** Builds the map (and starts Navigation SDK init); call lifecycle() from MainActivity's own callbacks. */
    static MapTab create(MainActivity a, FrameLayout root) {
        MapTab t = new MapTab(a);
        t.root = root;
        root.addView(t.navView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        Trace.checkpoint("MapTab: NavigationView added to root");
        t.navView.onCreate(null);
        Trace.checkpoint("MapTab: navView.onCreate done");
        t.navView.getMapAsync(map -> {
            Trace.checkpoint("MapTab: getMapAsync callback fired");
            t.map = map;
            map.getUiSettings().setZoomControlsEnabled(false);
            map.getUiSettings().setCompassEnabled(false);
            map.getUiSettings().setMyLocationButtonEnabled(false);
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(-26.2041, 28.0473), 14)); // Johannesburg, until GPS reports in
            map.setOnMapLongClickListener(t::onLongPress);
            t.enableMyLocation();
            Trace.checkpoint("MapTab: getMapAsync callback done");
        });
        Trace.checkpoint("MapTab: getMapAsync called (async)");
        t.navView.setNavigationUiEnabled(false); // plain map until guidance actually starts
        Trace.checkpoint("MapTab: before Places.initialize");
        if (!Places.isInitialized()) Places.initialize(a.getApplicationContext(), BuildConfig.MAPS_API_KEY);
        Trace.checkpoint("MapTab: after Places.initialize");
        t.places = Places.createClient(a);
        Trace.checkpoint("MapTab: Places client created");
        t.fused = LocationServices.getFusedLocationProviderClient(a);
        t.fused.getLastLocation().addOnSuccessListener(loc -> {
            if (loc != null) t.lastKnown = new LatLng(loc.getLatitude(), loc.getLongitude());
        });
        Trace.checkpoint("MapTab: fused location requested");
        t.initNavigator();
        Trace.checkpoint("MapTab: initNavigator() returned");
        return t;
    }

    private void initNavigator() {
        if (activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Trace.checkpoint("MapTab: initNavigator skipped, no location permission yet");
            return; // retried once permission is granted, see onPermissionResult()
        }
        Trace.checkpoint("MapTab: calling NavigationApi.getNavigator");
        NavigationApi.getNavigator(activity, new NavigationApi.NavigatorListener() {
            @Override
            public void onNavigatorReady(Navigator navigator) {
                MapTab.this.navigator = navigator;
                navigator.setAudioGuidance(Navigator.AudioGuidance.VOICE_ALERTS_AND_GUIDANCE);
                Trace.checkpoint("Navigator ready");
                Prefs.put("jc_boot_complete", true); // reached a stable point - last run's log won't show next time
            }

            @Override
            public void onError(int errorCode) {
                Trace.checkpoint("Navigator not ready, code " + errorCode);
                Prefs.put("jc_boot_complete", true); // a clean error callback, not a crash - also stable
                // NOT_AUTHORIZED / NETWORK_ERROR / LOCATION_PERMISSION_MISSING / TERMS_NOT_ACCEPTED: the owner
                // can retry from Diagnostics once online, signed in and with location on.
            }
        });
        Trace.checkpoint("MapTab: NavigationApi.getNavigator call returned (async)");
    }

    /** Call from MainActivity.onRequestPermissionsResult once location is granted, to (re)start everything that needed it. */
    void onLocationGranted() {
        enableMyLocation();
        if (navigator == null) initNavigator();
        startLocationUpdates();
    }

    @SuppressWarnings("MissingPermission") // guarded by the checkSelfPermission call above
    private void enableMyLocation() {
        if (map == null) return;
        if (activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            map.setMyLocationEnabled(true);
        }
    }

    private void onLongPress(LatLng point) {
        Panels.show(() -> {
            Activity a = activity;
            LinearLayout b = Ui.col(a);
            b.addView(Ui.text(a, "This spot", 15, Ui.text(a), true));
            b.addView(Ui.button(a, "Navigate here", true, () -> {
                Panels.close();
                navigateTo(point, "Dropped pin");
            }), Ui.top(a, 10));
            b.addView(Ui.button(a, "Street View", false, () -> {
                Panels.close();
                showStreetView(point);
            }), Ui.top(a, 6));
            b.addView(Ui.button(a, "Save Location", false, () -> {
                Panels.close();
                promptSaveSpot(point);
            }), Ui.top(a, 6));
            return Panels.panel("Map", b, 360, 0);
        });
    }

    // ---- turn-by-turn ----

    void navigateTo(LatLng dest, String title) {
        if (navigator == null) {
            Toast.makeText(activity, "Navigation isn't ready yet — try again in a moment", Toast.LENGTH_SHORT).show();
            return;
        }
        Waypoint waypoint;
        try {
            waypoint = Waypoint.builder().setLatLng(dest.latitude, dest.longitude).setTitle(title).build();
        } catch (Exception e) {
            Toast.makeText(activity, "Couldn't set that destination", Toast.LENGTH_SHORT).show();
            return;
        }
        navigator.setDestination(waypoint).setOnResultListener(code -> {
            if (code == Navigator.RouteStatus.OK) {
                navigator.startGuidance();
                navigating = true;
                navView.setNavigationUiEnabled(true);
                activity.onGuidanceStarted();
                addRecent(title, dest);
            } else {
                Toast.makeText(activity, "Couldn't find a route (" + code + ")", Toast.LENGTH_SHORT).show();
            }
        });
    }

    void stopNavigating() {
        if (navigator != null) navigator.stopGuidance();
        navigating = false;
        navView.setNavigationUiEnabled(false);
    }

    boolean isNavigating() {
        return navigating;
    }

    // ---- map tool buttons ----

    void recentre() {
        if (map == null) return;
        LatLng p = lastKnown != null ? lastKnown : map.getCameraPosition().target;
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(p, 16));
    }

    void zoomIn() {
        if (map != null) map.animateCamera(CameraUpdateFactory.zoomIn());
    }

    void zoomOut() {
        if (map != null) map.animateCamera(CameraUpdateFactory.zoomOut());
    }

    void toggleHeadingUp() {
        headingUp = !headingUp;
        Toast.makeText(activity, headingUp ? "Heading up" : "North up", Toast.LENGTH_SHORT).show();
        if (map == null) return;
        float bearing = headingUp ? lastBearing : 0f;
        map.animateCamera(CameraUpdateFactory.newCameraPosition(
                new CameraPosition.Builder(map.getCameraPosition()).bearing(bearing).build()));
    }

    @SuppressWarnings("MissingPermission") // guarded by the checkSelfPermission call below
    private void startLocationUpdates() {
        if (fused == null || activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        if (locationCallback != null) return; // already running
        LocationRequest req = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000).build();
        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(LocationResult result) {
                android.location.Location loc = result.getLastLocation();
                if (loc == null) return;
                lastKnown = new LatLng(loc.getLatitude(), loc.getLongitude());
                // Only trust the bearing once actually moving — a parked car's GPS bearing jitters pointlessly.
                if (loc.hasBearing() && loc.getSpeed() > 1.0f) lastBearing = loc.getBearing();
                if (headingUp && map != null && !navigating) {
                    map.animateCamera(CameraUpdateFactory.newCameraPosition(
                            new CameraPosition.Builder(map.getCameraPosition()).target(lastKnown).bearing(lastBearing).build()));
                }
            }
        };
        fused.requestLocationUpdates(req, locationCallback, activity.getMainLooper());
    }

    private void stopLocationUpdates() {
        if (fused != null && locationCallback != null) fused.removeLocationUpdates(locationCallback);
        locationCallback = null;
    }

    private boolean trafficOn = false;

    void toggleTraffic() {
        trafficOn = !trafficOn;
        if (map != null) map.setTrafficEnabled(trafficOn);
    }

    void goHome() {
        goSaved("home_lat", "home_lng", "Home");
    }

    void goWork() {
        goSaved("work_lat", "work_lng", "Work");
    }

    private void goSaved(String latKey, String lngKey, String label) {
        String lat = Prefs.str(latKey, ""), lng = Prefs.str(lngKey, "");
        if (lat.isEmpty() || lng.isEmpty()) {
            Toast.makeText(activity, label + " isn't set yet — long-press a spot on the map to set it", Toast.LENGTH_LONG).show();
            return;
        }
        navigateTo(new LatLng(Double.parseDouble(lat), Double.parseDouble(lng)), label);
    }

    // ---- saved spots: save (named) and browse/recall ----

    /** Entry point for the 📍 button: save the current view, or open the saved list. */
    void spotsMenu() {
        Panels.show(() -> {
            Activity a = activity;
            LinearLayout b = Ui.col(a);
            b.addView(Ui.button(a, "Save Location", true, () -> {
                if (map != null) promptSaveSpot(map.getCameraPosition().target);
            }));
            b.addView(Ui.button(a, "Saved spots", false, this::whereTo), Ui.top(a, 8));
            return Panels.panel("Spots", b, 300, 0);
        });
    }

    private void promptSaveSpot(LatLng p) {
        Panels.show(() -> {
            Activity a = activity;
            LinearLayout b = Ui.col(a);
            EditText name = new EditText(a);
            name.setHint("Name this spot");
            name.setTextColor(Ui.text(a));
            name.setHintTextColor(Ui.sub(a));
            b.addView(name);
            b.addView(Ui.button(a, "Save", true, () -> {
                String label = name.getText().toString().trim();
                if (label.isEmpty()) label = "Spot";
                addSavedSpot(label, p);
                Panels.close();
                Toast.makeText(activity, "Saved", Toast.LENGTH_SHORT).show();
            }), Ui.top(a, 10));
            return Panels.panel("Save Location", b, 320, 0);
        });
    }

    private void addSavedSpot(String label, LatLng p) {
        String safe = label.replace("|", "").replace(";", "");
        String list = Prefs.str("saved_spots", "");
        String entry = safe + "|" + p.latitude + "," + p.longitude;
        Prefs.put("saved_spots", list.isEmpty() ? entry : list + ";" + entry);
    }

    private List<String[]> savedSpotEntries() {
        List<String[]> out = new java.util.ArrayList<>();
        String list = Prefs.str("saved_spots", "");
        if (list.isEmpty()) return out;
        for (String entry : list.split(";")) {
            int bar = entry.indexOf('|');
            if (bar < 0) continue;
            String label = entry.substring(0, bar);
            String[] latLng = entry.substring(bar + 1).split(",");
            if (latLng.length != 2) continue;
            out.add(new String[]{label, latLng[0], latLng[1]});
        }
        return out;
    }

    private void removeSavedSpot(int index) {
        List<String[]> spots = savedSpotEntries();
        if (index < 0 || index >= spots.size()) return;
        spots.remove(index);
        StringBuilder sb = new StringBuilder();
        for (String[] s : spots) {
            if (sb.length() > 0) sb.append(';');
            sb.append(s[0]).append('|').append(s[1]).append(',').append(s[2]);
        }
        Prefs.put("saved_spots", sb.toString());
    }

    // ---- "Where to?" — two-card screen (left: recent/results + Voice/Cancel, right: Saved, Type swaps it to the keyboard)

    void whereTo() {
        openWhereTo("Where to?", this::navigateTo);
    }

    /** Long-press H: search and set Home, instead of a Settings address field. */
    void setHomeViaSearch() {
        openWhereTo("Set Home", (latLng, name) -> {
            Prefs.put("home_lat", String.valueOf(latLng.latitude));
            Prefs.put("home_lng", String.valueOf(latLng.longitude));
            Toast.makeText(activity, "Home set to " + name, Toast.LENGTH_SHORT).show();
        });
    }

    /** Long-press W: search and set Work. */
    void setWorkViaSearch() {
        openWhereTo("Set Work", (latLng, name) -> {
            Prefs.put("work_lat", String.valueOf(latLng.latitude));
            Prefs.put("work_lng", String.valueOf(latLng.longitude));
            Toast.makeText(activity, "Work set to " + name, Toast.LENGTH_SHORT).show();
        });
    }

    /** Nearby categories from the design notes — no EV charging, by the owner's earlier call. */
    private static final String[][] NEARBY_CATEGORIES = {
            {"Petrol", "petrol station"},
            {"Masjid", "masjid"},
            {"Halal food", "halal restaurant"},
            {"Parking", "parking"},
            {"Pharmacy", "pharmacy"},
            {"Hospital", "hospital"},
            {"ATM", "atm"},
            {"Car wash", "car wash"},
            {"Tyres", "tyre shop"},
    };

    /** Entry point for the ⛽ button: pick a category, then auto-navigate to the single closest match. */
    void nearbyPicker() {
        Panels.show(() -> {
            Activity a = activity;
            LinearLayout b = Ui.col(a);
            for (String[] cat : NEARBY_CATEGORIES) {
                String query = cat[1];
                b.addView(Ui.button(a, cat[0], false, () -> {
                    Panels.close();
                    nearbyClosest(query);
                }), Ui.top(a, 6));
            }
            return Panels.panel("Nearby", b, 300, 0);
        });
    }

    /** One tap shows the closest: takes the top Places result for the category and navigates straight to it. */
    private void nearbyClosest(String query) {
        if (places == null) return;
        FindAutocompletePredictionsRequest.Builder req = FindAutocompletePredictionsRequest.builder().setQuery(query);
        if (lastKnown != null) req.setOrigin(lastKnown);
        places.findAutocompletePredictions(req.build())
                .addOnSuccessListener(resp -> {
                    List<AutocompletePrediction> preds = resp.getAutocompletePredictions();
                    if (preds.isEmpty()) {
                        Toast.makeText(activity, "Nothing nearby found", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    AutocompletePrediction top = preds.get(0);
                    fetchAndGo(top.getPlaceId(), top.getPrimaryText(null).toString(), this::navigateTo);
                })
                .addOnFailureListener(e -> Trace.event("Nearby search failed: " + e.getMessage()));
    }

    private android.os.Handler debounce = Ui.ui;
    private Runnable pendingSearch;

    // ---- the two-card screen itself ----

    private View whereToOverlay;
    private LinearLayout leftList, rightCard;
    private boolean keyboardMode = false, numericMode = false, voiceResultsMode = false;
    private final StringBuilder typedQuery = new StringBuilder();
    private BiConsumer<LatLng, String> whereToOnPicked;
    private List<AutocompletePrediction> voiceResults;

    /** onPicked runs once a result is chosen — navigateTo for "Where to?", a Prefs save for Set Home/Work. */
    private void openWhereTo(String title, BiConsumer<LatLng, String> onPicked) {
        closeWhereTo();
        whereToOnPicked = onPicked;
        keyboardMode = false;
        numericMode = false;
        voiceResultsMode = false;
        voiceResults = null;
        typedQuery.setLength(0);
        Activity a = activity;

        FrameLayout overlay = new FrameLayout(a);
        whereToOverlay = overlay;

        LinearLayout left = Ui.col(a);
        left.setBackground(Ui.card(a, Ui.panel(a), 14, true));
        left.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 14));
        left.addView(Ui.text(a, title, 16, Ui.text(a), true));
        leftList = Ui.col(a);
        android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.addView(leftList, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        left.addView(scroll, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1) {{ topMargin = Ui.dp(a, 10); }});
        LinearLayout footer = Ui.row(a);
        footer.addView(Ui.button(a, "Voice", false, this::startVoiceSearch), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        View gap = new View(a);
        footer.addView(gap, new LinearLayout.LayoutParams(Ui.dp(a, 8), 0));
        footer.addView(Ui.button(a, "Cancel", false, this::closeWhereTo), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        left.addView(footer, Ui.top(a, 10));
        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(Ui.dp(a, 220), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START);
        leftLp.topMargin = leftLp.bottomMargin = leftLp.leftMargin = Ui.dp(a, 10);
        overlay.addView(left, leftLp);

        rightCard = Ui.col(a);
        FrameLayout.LayoutParams rightLp = new FrameLayout.LayoutParams(Ui.dp(a, 220), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END);
        rightLp.topMargin = rightLp.bottomMargin = rightLp.rightMargin = Ui.dp(a, 10);
        overlay.addView(rightCard, rightLp);
        renderRightCard();
        renderLeftResults("");

        root.addView(overlay, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    /** Package-private: MainActivity calls this too, to fold the overlay into the shared tab auto-close/switch logic. */
    void closeWhereTo() {
        if (root != null && whereToOverlay != null) root.removeView(whereToOverlay);
        whereToOverlay = null;
        whereToOnPicked = null;
        leftList = null;
        rightCard = null;
    }

    /** Right card: Saved spots (with a Type button) by default, or the keyboard once Type (or a letter) is tapped. */
    private void renderRightCard() {
        if (rightCard == null) return;
        Activity a = activity;
        rightCard.removeAllViews();
        rightCard.setBackground(Ui.card(a, Ui.panel(a), 14, true));
        rightCard.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 14));

        if (voiceResultsMode) {
            LinearLayout head = Ui.row(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(Ui.text(a, "Results", 15, Ui.text(a), true), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            TextView back = Ui.text(a, "✕", 15, Ui.sub(a), false);
            back.setPadding(Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
            back.setOnClickListener(v -> {
                voiceResultsMode = false;
                voiceResults = null;
                renderRightCard();
            });
            head.addView(back);
            rightCard.addView(head);

            android.widget.ScrollView scroll = new android.widget.ScrollView(a);
            LinearLayout list = Ui.col(a);
            scroll.addView(list, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            rightCard.addView(scroll, Ui.top(a, 10));

            if (voiceResults == null || voiceResults.isEmpty()) {
                list.addView(Ui.text(a, "No matches found", 13, Ui.sub(a), false));
            } else {
                int shown = 0;
                for (AutocompletePrediction p : voiceResults) {
                    if (shown++ >= 6) break;
                    TextView row = Ui.text(a, p.getFullText(null).toString(), 14, Ui.text(a), false);
                    row.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10));
                    String placeId = p.getPlaceId();
                    String label = p.getPrimaryText(null).toString();
                    row.setOnClickListener(v -> fetchAndGo(placeId, label, this::pick));
                    list.addView(row);
                    View div = new View(a);
                    div.setBackgroundColor(Ui.border(a));
                    list.addView(div, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(a, 1)));
                }
            }
            return;
        }

        if (!keyboardMode) {
            LinearLayout head = Ui.row(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(Ui.text(a, "Saved", 15, Ui.text(a), true), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            TextView type = Ui.text(a, "Type", 13, Ui.accent(a), false);
            type.setPadding(Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
            type.setOnClickListener(v -> {
                keyboardMode = true;
                voiceResultsMode = false;
                renderRightCard();
                renderLeftResults(typedQuery.toString());
            });
            head.addView(type);
            rightCard.addView(head);

            android.widget.ScrollView scroll = new android.widget.ScrollView(a);
            LinearLayout list = Ui.col(a);
            scroll.addView(list, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            rightCard.addView(scroll, Ui.top(a, 10));

            List<String[]> spots = savedSpotEntries();
            if (spots.isEmpty()) list.addView(Ui.text(a, "No saved spots yet", 13, Ui.sub(a), false));
            for (int i = 0; i < spots.size(); i++) {
                String[] s = spots.get(i);
                int idx = i;
                LinearLayout row = Ui.row(a);
                TextView label = Ui.text(a, s[0], 14, Ui.text(a), false);
                label.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10));
                label.setOnClickListener(v -> pick(new LatLng(Double.parseDouble(s[1]), Double.parseDouble(s[2])), s[0]));
                row.addView(label, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
                TextView del = Ui.text(a, "✕", 14, Ui.sub(a), false);
                del.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10));
                del.setOnClickListener(v -> {
                    removeSavedSpot(idx);
                    renderRightCard();
                });
                row.addView(del);
                list.addView(row);
                View div = new View(a);
                div.setBackgroundColor(Ui.border(a));
                list.addView(div, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(a, 1)));
            }
            return;
        }

        // keyboard: the typed field, then an A–Z grid (123 toggles a digit grid) — matches the drawn mockup
        TextView field = Ui.text(a, typedQuery.toString().toUpperCase(java.util.Locale.ROOT) + "▏", 20, Ui.text(a), true);
        field.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
        field.setBackground(Ui.card(a, Ui.panel2(a), 10, true));
        rightCard.addView(field, Ui.top(a, 0));

        LinearLayout grid = Ui.col(a);
        rightCard.addView(grid, Ui.top(a, 10));

        if (numericMode) {
            String[] digits = "1234567890".split("");
            for (int r = 0; r < 2; r++) {
                LinearLayout row = Ui.row(a);
                for (int c = 0; c < 5; c++) {
                    String d = digits[r * 5 + c];
                    row.addView(keyButton(a, d, () -> typeChar(d)), new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
                }
                grid.addView(row, Ui.top(a, 4));
            }
            LinearLayout last = Ui.row(a);
            last.addView(keyButton(a, "ABC", () -> {
                numericMode = false;
                renderRightCard();
            }), new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
            last.addView(keyButton(a, "Space", () -> typeChar(" ")), new LinearLayout.LayoutParams(0, Ui.MATCH, 2));
            last.addView(keyButton(a, "⌫", this::backspaceQuery), new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
            grid.addView(last, Ui.top(a, 4));
        } else {
            String letters = "ABCDEFGHIJKLMNOPQRSTUVWXY"; // 25 — Z gets its own slot on the last row
            for (int r = 0; r < 5; r++) {
                LinearLayout row = Ui.row(a);
                for (int c = 0; c < 5; c++) {
                    String ch = String.valueOf(letters.charAt(r * 5 + c));
                    row.addView(keyButton(a, ch, () -> typeChar(ch)), new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
                }
                grid.addView(row, Ui.top(a, 4));
            }
            LinearLayout last = Ui.row(a);
            last.addView(keyButton(a, "Z", () -> typeChar("Z")), new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
            last.addView(keyButton(a, "Space", () -> typeChar(" ")), new LinearLayout.LayoutParams(0, Ui.MATCH, 2));
            last.addView(keyButton(a, "123", () -> {
                numericMode = true;
                renderRightCard();
            }), new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
            last.addView(keyButton(a, "⌫", this::backspaceQuery), new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
            grid.addView(last, Ui.top(a, 4));
        }
    }

    private View keyButton(Activity a, String label, Runnable click) {
        TextView t = Ui.text(a, label, label.length() > 1 ? 12 : 16, Ui.text(a), false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.card(a, Ui.panel2(a), 8, false));
        t.setOnClickListener(v -> click.run());
        return t;
    }

    private void typeChar(String s) {
        typedQuery.append(s);
        afterQueryChanged();
    }

    private void backspaceQuery() {
        if (typedQuery.length() > 0) typedQuery.setLength(typedQuery.length() - 1);
        afterQueryChanged();
    }

    private void afterQueryChanged() {
        renderRightCard(); // updates the typed field
        if (pendingSearch != null) debounce.removeCallbacks(pendingSearch);
        pendingSearch = () -> renderLeftResults(typedQuery.toString());
        debounce.postDelayed(pendingSearch, 350);
    }

    /** Left card: recent destinations before typing, live Places predictions once there's a query. */
    private void renderLeftResults(String query) {
        if (leftList == null) return;
        if (query == null || query.trim().length() < 2) {
            renderRecents();
            return;
        }
        if (places == null) return;
        FindAutocompletePredictionsRequest.Builder req = FindAutocompletePredictionsRequest.builder().setQuery(query);
        if (lastKnown != null) req.setOrigin(lastKnown);
        places.findAutocompletePredictions(req.build())
                .addOnSuccessListener(this::renderPredictions)
                .addOnFailureListener(e -> Trace.event("Places search failed: " + e.getMessage()));
    }

    private void renderRecents() {
        if (leftList == null) return;
        Activity a = activity;
        leftList.removeAllViews();
        List<String[]> recents = recentEntries();
        if (recents.isEmpty()) {
            leftList.addView(Ui.text(a, "No recent destinations", 13, Ui.sub(a), false));
            return;
        }
        for (String[] r : recents) {
            LatLng dest = new LatLng(Double.parseDouble(r[1]), Double.parseDouble(r[2]));
            LinearLayout col = Ui.col(a);
            col.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
            col.setBackground(Ui.card(a, Ui.panel2(a), 10, false));
            col.addView(Ui.text(a, r[0], 15, Ui.text(a), true));
            String sub = lastKnown != null ? String.format(java.util.Locale.ROOT, "%.1f km · %d min", distanceKm(lastKnown, dest), Math.round(distanceKm(lastKnown, dest) / 35.0 * 60)) : "";
            if (!sub.isEmpty()) col.addView(Ui.text(a, sub, 12, Ui.sub(a), false));
            col.setOnClickListener(v -> pick(dest, r[0]));
            leftList.addView(col, Ui.top(a, 8));
        }
    }

    private void renderPredictions(com.google.android.libraries.places.api.net.FindAutocompletePredictionsResponse resp) {
        if (leftList == null) return;
        Activity a = activity;
        leftList.removeAllViews();
        int shown = 0;
        for (AutocompletePrediction p : resp.getAutocompletePredictions()) {
            if (shown++ >= 6) break;
            TextView row = Ui.text(a, p.getFullText(null).toString(), 14, Ui.text(a), false);
            row.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10));
            String placeId = p.getPlaceId();
            String label = p.getPrimaryText(null).toString();
            row.setOnClickListener(v -> fetchAndGo(placeId, label, this::pick));
            leftList.addView(row);
            View div = new View(a);
            div.setBackgroundColor(Ui.border(a));
            leftList.addView(div, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(a, 1)));
        }
    }

    private void pick(LatLng dest, String label) {
        BiConsumer<LatLng, String> onPicked = whereToOnPicked;
        closeWhereTo();
        if (onPicked != null) onPicked.accept(dest, label);
    }

    private void fetchAndGo(String placeId, String label, BiConsumer<LatLng, String> onPicked) {
        FetchPlaceRequest req = FetchPlaceRequest.newInstance(placeId, Arrays.asList(Place.Field.LAT_LNG, Place.Field.NAME));
        places.fetchPlace(req).addOnSuccessListener(resp -> {
            Place place = resp.getPlace();
            if (place.getLatLng() != null) onPicked.accept(place.getLatLng(), place.getName() != null ? place.getName() : label);
        }).addOnFailureListener(e -> Toast.makeText(activity, "Couldn't look up that place", Toast.LENGTH_SHORT).show());
    }

    // ---- voice search (left card's Voice button) ----

    static final int REQ_VOICE = 4103;

    private void startVoiceSearch() {
        android.content.Intent i = new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Where to?");
        try {
            activity.startActivityForResult(i, REQ_VOICE);
        } catch (Exception e) {
            Toast.makeText(activity, "Voice search isn't available on this box", Toast.LENGTH_SHORT).show();
        }
    }

    /** MainActivity forwards its onActivityResult here for REQ_VOICE. Results land in the right card; the left card stays on Recent. */
    void onVoiceResult(android.content.Intent data) {
        if (whereToOverlay == null || data == null || places == null) return;
        java.util.ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        if (r == null || r.isEmpty()) return;
        String query = r.get(0);
        FindAutocompletePredictionsRequest.Builder req = FindAutocompletePredictionsRequest.builder().setQuery(query);
        if (lastKnown != null) req.setOrigin(lastKnown);
        places.findAutocompletePredictions(req.build())
                .addOnSuccessListener(resp -> {
                    voiceResults = resp.getAutocompletePredictions();
                    voiceResultsMode = true;
                    keyboardMode = false;
                    renderRightCard();
                })
                .addOnFailureListener(e -> Trace.event("Voice search failed: " + e.getMessage()));
    }

    // ---- recent destinations (left card) ----

    private void addRecent(String label, LatLng p) {
        String safe = label.replace("|", "").replace(";", "");
        List<String[]> list = new java.util.ArrayList<>(recentEntries());
        for (java.util.Iterator<String[]> it = list.iterator(); it.hasNext(); ) {
            if (it.next()[0].equals(safe)) it.remove(); // move an existing entry to the front instead of duplicating
        }
        list.add(0, new String[]{safe, String.valueOf(p.latitude), String.valueOf(p.longitude)});
        while (list.size() > 6) list.remove(list.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (String[] e : list) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e[0]).append('|').append(e[1]).append(',').append(e[2]);
        }
        Prefs.put("recent_spots", sb.toString());
    }

    private List<String[]> recentEntries() {
        List<String[]> out = new java.util.ArrayList<>();
        String list = Prefs.str("recent_spots", "");
        if (list.isEmpty()) return out;
        for (String entry : list.split(";")) {
            int bar = entry.indexOf('|');
            if (bar < 0) continue;
            String label = entry.substring(0, bar);
            String[] latLng = entry.substring(bar + 1).split(",");
            if (latLng.length != 2) continue;
            out.add(new String[]{label, latLng[0], latLng[1]});
        }
        return out;
    }

    /** Straight-line distance — a stand-in for a real route distance, which would need a Directions/Routes call per row. */
    private static double distanceKm(LatLng a, LatLng b) {
        double R = 6371;
        double dLat = Math.toRadians(b.latitude - a.latitude), dLon = Math.toRadians(b.longitude - a.longitude);
        double la1 = Math.toRadians(a.latitude), la2 = Math.toRadians(b.latitude);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(la1) * Math.cos(la2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * R * Math.asin(Math.sqrt(h));
    }

    // ---- Street View ----

    private void showStreetView(LatLng point) {
        Panels.show(() -> {
            Activity a = activity;
            StreetViewPanoramaView sv = new StreetViewPanoramaView(a);
            sv.onCreate(null);
            sv.getStreetViewPanoramaAsync(pano -> pano.setPosition(point));
            FrameLayout wrap = new FrameLayout(a);
            wrap.addView(sv, new FrameLayout.LayoutParams(Ui.dp(a, 480), Ui.dp(a, 320)));
            return Panels.panel("Street View", wrap, 480, 320);
        });
    }

    // ---- lifecycle, forwarded from MainActivity ----

    void onStart() {
        navView.onStart();
    }

    void onResume() {
        navView.onResume();
        startLocationUpdates();
    }

    void onPause() {
        stopLocationUpdates();
        navView.onPause();
    }

    void onStop() {
        navView.onStop();
    }

    void onDestroy() {
        navView.onDestroy();
    }
}
