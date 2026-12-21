package com.nexus.mobile.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.RailSwitch;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * CTOS, ouvert depuis la case au renard de la carte des agents. Deux zones, au rail du bas :
 * NET (un domaine à pirater, puis ses appareils) et CITY (la carte autour de soi, TRAFFIC et
 * BLACKOUT). Tout est factice et reste sur le téléphone.
 */
public class CtosActivity extends CtosBase {

    static final String EXTRA_CITY = "city";
    private static final int LOCATION_REQUEST = 7;
    private static final long FIX_TIMEOUT_MS = 15_000;
    /** Une position plus vieille que ça est redemandée (mais sert si rien ne vient). */
    private static final long FRESH_MS = 10 * 60_000;
    private static final int SIDE_DP = 20;
    private static final int ADDRESS_TOP_DP = 60;
    private static final int BOTTOM_PAD_DP = 6;
    private static final int BOTTOM_ROW_DP = 46;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private CtosPage net;
    private EditText domain;
    private FrameLayout cityPage;
    private CtosCityView city;
    private TextView citySub;
    private TextView cityTitle;
    private TextView cityCounter;
    private TextView cityTag;
    private LinearLayout addressBox;
    private EditText address;
    private RailSwitch netZone;
    private RailSwitch cityZone;
    private LocationListener waiting;
    /** Un chargement tourne : on n'en relance pas un autre. */
    private boolean busy;
    private double lastLat = Double.NaN;
    private double lastLon = Double.NaN;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout page = new FrameLayout(this);

        // NET : la page du domaine
        net = new CtosPage(this, "CTOS", "phone only · no PC", "server");
        net.counter.setText("NET");
        net.tag.setText(CtosPage.path("CTOS", "NET"));
        domain = net.field("Domain · kept until you change it", "domain", Ctos.DEFAULT_DOMAIN);
        domain.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        net.rail("Firewall", "FIREWALL", "WEAK", "HARDENED", "hardened");
        net.ready("\\\\READY", "tap to breach");
        net.onTap(this::breach);
        netZone = net.zone(false);
        netZone.setListener(this::showCity);
        page.addView(net.root);

        // CITY : la carte, et par-dessus l'en-tête, l'état et le rail
        cityPage = new FrameLayout(this);
        city = new CtosCityView(this, new CtosCityView.Listener() {
            @Override
            public void onProgram(int program) {
                paintCity();
            }

            @Override
            public void onRetry() {
                locate(true);
            }

            @Override
            public void onPressed(boolean down) {
                paintCityHeader(down);
            }
        });
        cityPage.addView(city, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout column = Ui.column(this);
        LinearLayout top = CtosPage.header(this, "CTOS", "city");
        citySub = (TextView) ((LinearLayout) top.getChildAt(0)).getChildAt(1);
        cityTitle = (TextView) ((LinearLayout) top.getChildAt(0)).getChildAt(0);
        cityCounter = (TextView) top.getChildAt(1);
        column.addView(top, Ui.fill());
        int side = Ui.dp(this, SIDE_DP);
        cityTag = CtosPage.tag(this);
        column.addView(cityTag, CtosPage.sided(Ui.margins(Ui.fill(), this, 4, 0), side));
        // Sans la position : une adresse tapée, sous l'étiquette
        addressBox = Ui.column(this);
        addressBox.setPadding(side, 0, side, 0);
        addressBox.addView(CtosPage.caption(this, "Address · location not allowed"), Ui.fill());
        address = Ui.field(this, "street, city", 0);
        address.setTypeface(Ui.bold(this));
        address.setSingleLine(true);
        address.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        address.setText(Ctos.text(this, "address", ""));
        address.setOnEditorActionListener((v, action, e) -> {
            net.hideKeyboard();
            lookUp(address.getText().toString().trim());
            return true;
        });
        addressBox.addView(address, Ui.fill());
        addressBox.setVisibility(View.GONE);
        column.addView(addressBox, Ui.margins(Ui.fill(), this, ADDRESS_TOP_DP, 0));
        column.addView(new View(this), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout bottom = Ui.row(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(side, 0, side, Ui.dp(this, BOTTOM_PAD_DP));
        bottom.setMinimumHeight(Ui.dp(this, BOTTOM_ROW_DP));
        cityZone = CtosPage.zoneRail(this);
        cityZone.setRight(true);
        cityZone.setListener(this::showCity);
        bottom.addView(cityZone, Ui.wrap());
        column.addView(bottom, Ui.fill());
        cityPage.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        cityPage.setVisibility(View.GONE);
        page.addView(cityPage);
        setPage(page);
        paintCity();
        if (getIntent().getBooleanExtra(EXTRA_CITY, false)) showCity(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        showCity(intent.getBooleanExtra(EXTRA_CITY, false));
    }

    @Override
    protected void onPause() {
        net.cancelHold();
        // Pas de saisie en cours perdue : le domaine est gardé dès qu'on quitte
        Ctos.setDomain(this, CtosPage.value(domain, Ctos.DEFAULT_DOMAIN));
        super.onPause();
    }

    // --- NET ---------------------------------------------------------------------------------

    private void breach() {
        String target = CtosPage.value(domain, Ctos.DEFAULT_DOMAIN).toLowerCase(Locale.ROOT);
        domain.setText(target);
        Ctos.setDomain(this, target);
        Ctos.breach(target, new Random());
        long duration = Ctos.flag(this, "hardened") ? Ctos.HARDENED_MS : Ctos.WEAK_MS;
        showFull(new CtosBreachView(this, target, duration, Ctos.devices.size() + 1, finished -> {
            closeFull();
            net.reset(false);
            if (finished) startActivity(new Intent(this, CtosDevicesActivity.class));
        }));
    }

    // --- CITY --------------------------------------------------------------------------------

    private void showCity(boolean on) {
        net.hideKeyboard();
        netZone.setRight(on);
        cityZone.setRight(on);
        net.root.setVisibility(on ? View.GONE : View.VISIBLE);
        cityPage.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on && !city.hasMap() && !busy) locate(false);
    }

    /** L'en-tête et le rail de CITY s'inversent avec la carte sous le doigt. */
    private void paintCityHeader(boolean inverted) {
        Tags.paint(cityTag, inverted);
        cityTitle.setTextColor(inverted ? com.nexus.mobile.widget.Palette.NOIR : com.nexus.mobile.widget.Palette.CRAIE);
        int soft = inverted ? com.nexus.mobile.widget.Palette.ENCRE_DOUCE : com.nexus.mobile.widget.Palette.BRUME;
        citySub.setTextColor(soft);
        cityCounter.setTextColor(soft);
        cityZone.setInverted(inverted);
    }

    private void paintCity() {
        int p = city.program();
        cityCounter.setText(String.format(Locale.ROOT, "%02d/02", p + 1));
        cityTag.setText(CtosPage.path("CITY", CtosCityView.NAMES[p]));
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** La position : demandée une fois ; refusée, on passe à l'adresse tapée. */
    private void locate(boolean retry) {
        if (allowed()) {
            addressBox.setVisibility(View.GONE);
            fix();
            return;
        }
        if (!Ctos.flag(this, "asked_location") || (retry && shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION))) {
            Ctos.setFlag(this, "asked_location", true);
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_REQUEST);
            return;
        }
        askAddress();
    }

    private void askAddress() {
        addressBox.setVisibility(View.VISIBLE);
        citySub.setText("city · location needed");
        String typed = address.getText().toString().trim();
        if (!typed.isEmpty()) lookUp(typed);
        else city.setProblem("\\\\NO LOCATION", "type an address above");
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code != LOCATION_REQUEST) {
            super.onRequestPermissionsResult(code, permissions, results);
            return;
        }
        if (allowed()) {
            addressBox.setVisibility(View.GONE);
            fix();
        } else {
            askAddress();
        }
    }

    /** Une position récente, sinon on en attend une (15 s au plus), sinon la vieille. */
    @SuppressWarnings({"MissingPermission", "deprecation"})
    private void fix() {
        LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (manager == null) {
            askAddress();
            return;
        }
        Location best = null;
        for (String provider : manager.getProviders(true)) {
            try {
                Location l = manager.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (SecurityException ignored) {
                // permission retirée entre-temps
            }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < FRESH_MS) {
            load(best.getLatitude(), best.getLongitude(), null);
            return;
        }
        final Location old = best;
        city.setProblem("\\\\LOCATING", "waiting for a position");
        busy = true;
        waiting = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                stopWaiting();
                load(location.getLatitude(), location.getLongitude(), null);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };
        boolean any = false;
        for (String provider : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER}) {
            try {
                if (manager.isProviderEnabled(provider)) {
                    manager.requestSingleUpdate(provider, waiting, Looper.getMainLooper());
                    any = true;
                }
            } catch (SecurityException | IllegalArgumentException ignored) {
                // fournisseur absent sur ce téléphone
            }
        }
        handler.postDelayed(() -> {
            if (waiting == null) return;
            stopWaiting();
            if (old != null) load(old.getLatitude(), old.getLongitude(), null);
            else {
                busy = false;
                city.setProblem("\\\\NO POSITION", "turn location on, then tap the hex");
            }
        }, any ? FIX_TIMEOUT_MS : 0);
    }

    private void stopWaiting() {
        if (waiting == null) return;
        LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (manager != null) manager.removeUpdates(waiting);
        waiting = null;
        handler.removeCallbacksAndMessages(null);
    }

    /** L'adresse tapée → une position, par le géocodeur d'Android (ou « 48.85, 2.35 » tel quel). */
    private void lookUp(final String typed) {
        if (typed.isEmpty()) return;
        Ctos.setText(this, "address", typed);
        double[] direct = latLon(typed);
        if (direct != null) {
            load(direct[0], direct[1], typed);
            return;
        }
        if (!Geocoder.isPresent()) {
            city.setProblem("\\\\NO ADDRESS LOOKUP", "type a position instead: 48.8566, 2.3522");
            return;
        }
        busy = true;
        city.setProblem("\\\\FINDING ADDRESS", typed);
        new Thread(() -> {
            double[] at = null;
            try {
                @SuppressWarnings("deprecation")
                List<Address> found = new Geocoder(this, Locale.getDefault()).getFromLocationName(typed, 1);
                if (found != null && !found.isEmpty()) at = new double[]{found.get(0).getLatitude(), found.get(0).getLongitude()};
            } catch (IOException | IllegalArgumentException ignored) {
                // pas de réseau, ou adresse illisible
            }
            final double[] result = at;
            runOnUiThread(() -> {
                busy = false;
                if (isFinishing()) return;
                if (result == null) city.setProblem("\\\\ADDRESS NOT FOUND", "try another address");
                else load(result[0], result[1], typed);
            });
        }, "ctos-geocode").start();
    }

    /** « 48.8566, 2.3522 » → {48.8566, 2.3522}, ou null. */
    static double[] latLon(String text) {
        String[] parts = text.split("[,; ]+");
        if (parts.length != 2) return null;
        try {
            double lat = Double.parseDouble(parts[0]);
            double lon = Double.parseDouble(parts[1]);
            return Math.abs(lat) <= 90 && Math.abs(lon) <= 180 ? new double[]{lat, lon} : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** La carte autour de (lat, lon) : gardée si on l'a, sinon chargée puis gardée. */
    private void load(final double lat, final double lon, final String place) {
        lastLat = lat;
        lastLon = lon;
        busy = true;
        name(lat, lon, place);
        CtosMap cached = CtosMap.cached(this, lat, lon, false);
        if (cached != null) {
            busy = false;
            city.setMap(cached);
            return;
        }
        city.setLoading("OPENSTREETMAP · CONNECTING");
        new Thread(() -> {
            CtosMap map;
            try {
                final long[] last = {0};
                map = CtosMap.fetch(lat, lon, (roads, signals, buildings) -> {
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - last[0] < 100) return;
                    last[0] = now;
                    final String legend = "ROADS " + roads + " · LIGHTS " + signals + " · BUILDINGS " + buildings;
                    runOnUiThread(() -> city.setLoading(legend));
                });
                map.save(this);
            } catch (IOException e) {
                // Pas de réseau : la zone gardée la plus proche, même loin
                map = CtosMap.cached(this, lat, lon, true);
            }
            final CtosMap result = map;
            runOnUiThread(() -> {
                busy = false;
                if (isFinishing()) return;
                if (result == null) {
                    city.setProblem("\\\\NO MAP · OFFLINE", "tap the hex to try again");
                    return;
                }
                city.setMap(result);
                if (result.away > 0) citySub.setText(String.format(Locale.ROOT, "city · saved area %.1f km away", result.away / 1000));
            });
        }, "ctos-map").start();
    }

    /** Le sous-titre : « city · Paris 1er · 500 m », par le géocodeur si possible. */
    private void name(final double lat, final double lon, String place) {
        final String fallback = String.format(Locale.ROOT, "city · %.4f, %.4f · %d m", lat, lon, CtosMap.RADIUS_M);
        citySub.setText(place != null ? "city · " + place + " · " + CtosMap.RADIUS_M + " m" : fallback);
        if (place != null || !Geocoder.isPresent()) return;
        new Thread(() -> {
            String where = null;
            try {
                @SuppressWarnings("deprecation")
                List<Address> found = new Geocoder(this, Locale.getDefault()).getFromLocation(lat, lon, 1);
                if (found != null && !found.isEmpty()) {
                    Address a = found.get(0);
                    where = a.getSubLocality() != null ? a.getLocality() + " · " + a.getSubLocality() : a.getLocality();
                }
            } catch (IOException | IllegalArgumentException ignored) {
                // pas de nom : les coordonnées restent
            }
            final String text = where;
            runOnUiThread(() -> {
                if (text != null && lat == lastLat && lon == lastLon) citySub.setText("city · " + text + " · " + CtosMap.RADIUS_M + " m");
            });
        }, "ctos-name").start();
    }

    @Override
    protected void onDestroy() {
        stopWaiting();
        handler.removeCallbacksAndMessages(null);
        net.destroy();
        super.onDestroy();
    }
}
