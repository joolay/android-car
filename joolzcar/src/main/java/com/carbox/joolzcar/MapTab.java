package com.carbox.joolzcar;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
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
        root.addView(t.navView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        t.navView.onCreate(null);
        t.navView.getMapAsync(map -> {
            t.map = map;
            map.getUiSettings().setZoomControlsEnabled(false);
            map.getUiSettings().setCompassEnabled(false);
            map.getUiSettings().setMyLocationButtonEnabled(false);
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(-26.2041, 28.0473), 14)); // Johannesburg, until GPS reports in
            map.setOnMapLongClickListener(t::onLongPress);
            t.enableMyLocation();
        });
        t.navView.setNavigationUiEnabled(false); // plain map until guidance actually starts
        if (!Places.isInitialized()) Places.initialize(a.getApplicationContext(), BuildConfig.MAPS_API_KEY);
        t.places = Places.createClient(a);
        t.fused = LocationServices.getFusedLocationProviderClient(a);
        t.fused.getLastLocation().addOnSuccessListener(loc -> {
            if (loc != null) t.lastKnown = new LatLng(loc.getLatitude(), loc.getLongitude());
        });
        t.initNavigator();
        return t;
    }

    private void initNavigator() {
        if (activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return; // retried once permission is granted, see onPermissionResult()
        }
        NavigationApi.getNavigator(activity, new NavigationApi.NavigatorListener() {
            @Override
            public void onNavigatorReady(Navigator navigator) {
                MapTab.this.navigator = navigator;
                navigator.setAudioGuidance(Navigator.AudioGuidance.VOICE_ALERTS_AND_GUIDANCE);
                Trace.event("Navigator ready");
            }

            @Override
            public void onError(int errorCode) {
                Trace.event("Navigator not ready, code " + errorCode);
                // NOT_AUTHORIZED / NETWORK_ERROR / LOCATION_PERMISSION_MISSING / TERMS_NOT_ACCEPTED: the owner
                // can retry from Diagnostics once online, signed in and with location on.
            }
        });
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

    // ---- search ("Where to?" and Nearby share the same Places Autocomplete lookup) ----

    void whereTo() {
        search(null, "Where to?", this::navigateTo);
    }

    /** Long-press H: search and set Home, instead of a Settings address field. */
    void setHomeViaSearch() {
        search(null, "Set Home", (latLng, name) -> {
            Prefs.put("home_lat", String.valueOf(latLng.latitude));
            Prefs.put("home_lng", String.valueOf(latLng.longitude));
            Toast.makeText(activity, "Home set to " + name, Toast.LENGTH_SHORT).show();
        });
    }

    /** Long-press W: search and set Work. */
    void setWorkViaSearch() {
        search(null, "Set Work", (latLng, name) -> {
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

    /** onPicked runs once a result is chosen and fetched — navigateTo for "Where to?", a Prefs save for Set Home/Work. */
    private void search(String presetQuery, String title, BiConsumer<LatLng, String> onPicked) {
        Panels.show(() -> {
            Activity a = activity;
            LinearLayout b = Ui.col(a);
            EditText box = new EditText(a);
            box.setHint("Search");
            box.setTextColor(Ui.text(a));
            box.setHintTextColor(Ui.sub(a));
            if (presetQuery != null) box.setText(presetQuery);
            b.addView(box);

            LinearLayout results = Ui.col(a);
            b.addView(results, Ui.top(a, 10));

            Runnable[] run = new Runnable[1];
            run[0] = () -> runSearch(a, box.getText().toString(), results, onPicked);
            box.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int i, int j, int k) {
                }

                public void onTextChanged(CharSequence s, int i, int j, int k) {
                }

                public void afterTextChanged(android.text.Editable s) {
                    if (pendingSearch != null) debounce.removeCallbacks(pendingSearch);
                    pendingSearch = run[0];
                    debounce.postDelayed(pendingSearch, 350);
                }
            });
            if (presetQuery != null) run[0].run();
            else renderFavorites(a, results, onPicked);
            return Panels.panel(title, b, 460, 0);
        });
    }

    /** Saved spots shown in the Where to? panel before typing (or once the query's cleared) — tap to pick, ✕ to delete. */
    private void renderFavorites(Activity a, LinearLayout results, BiConsumer<LatLng, String> onPicked) {
        results.removeAllViews();
        List<String[]> spots = savedSpotEntries();
        if (spots.isEmpty()) return;
        TextView header = Ui.text(a, "Saved", 12, Ui.sub(a), false);
        header.setPadding(Ui.dp(a, 4), 0, Ui.dp(a, 4), Ui.dp(a, 6));
        results.addView(header);
        for (int i = 0; i < spots.size(); i++) {
            String[] s = spots.get(i);
            int idx = i;
            LinearLayout row = Ui.row(a);
            TextView label = Ui.text(a, s[0], 14, Ui.text(a), false);
            label.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10));
            label.setOnClickListener(v -> {
                Panels.close();
                onPicked.accept(new LatLng(Double.parseDouble(s[1]), Double.parseDouble(s[2])), s[0]);
            });
            row.addView(label, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            TextView del = Ui.text(a, "✕", 14, Ui.sub(a), false);
            del.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10));
            del.setOnClickListener(v -> {
                removeSavedSpot(idx);
                renderFavorites(a, results, onPicked);
            });
            row.addView(del);
            results.addView(row);
            View div = new View(a);
            div.setBackgroundColor(Ui.border(a));
            results.addView(div, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(a, 1)));
        }
    }

    private void runSearch(Activity a, String query, LinearLayout results, BiConsumer<LatLng, String> onPicked) {
        if (query == null || query.trim().length() < 2) {
            renderFavorites(a, results, onPicked);
            return;
        }
        results.removeAllViews();
        if (places == null) return;
        FindAutocompletePredictionsRequest.Builder req = FindAutocompletePredictionsRequest.builder().setQuery(query);
        if (lastKnown != null) req.setOrigin(lastKnown);
        places.findAutocompletePredictions(req.build())
                .addOnSuccessListener(resp -> showPredictions(a, resp.getAutocompletePredictions(), results, onPicked))
                .addOnFailureListener(e -> Trace.event("Places search failed: " + e.getMessage()));
    }

    private void showPredictions(Activity a, List<AutocompletePrediction> preds, LinearLayout results, BiConsumer<LatLng, String> onPicked) {
        results.removeAllViews();
        int shown = 0;
        for (AutocompletePrediction p : preds) {
            if (shown++ >= 6) break;
            TextView row = Ui.text(a, p.getFullText(null).toString(), 14, Ui.text(a), false);
            row.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10));
            String placeId = p.getPlaceId();
            String label = p.getPrimaryText(null).toString();
            row.setOnClickListener(v -> fetchAndGo(placeId, label, onPicked));
            results.addView(row);
            View div = new View(a);
            div.setBackgroundColor(Ui.border(a));
            results.addView(div, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(a, 1)));
        }
    }

    private void fetchAndGo(String placeId, String label, BiConsumer<LatLng, String> onPicked) {
        FetchPlaceRequest req = FetchPlaceRequest.newInstance(placeId, Arrays.asList(Place.Field.LAT_LNG, Place.Field.NAME));
        places.fetchPlace(req).addOnSuccessListener(resp -> {
            Place place = resp.getPlace();
            if (place.getLatLng() != null) {
                Panels.close();
                onPicked.accept(place.getLatLng(), place.getName() != null ? place.getName() : label);
            }
        }).addOnFailureListener(e -> Toast.makeText(activity, "Couldn't look up that place", Toast.LENGTH_SHORT).show());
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
