package pl.marecki.panelnazywo.car;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.car.app.AppManager;
import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.SurfaceCallback;
import androidx.car.app.SurfaceContainer;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.CarColor;
import androidx.car.app.model.CarIcon;
import androidx.core.graphics.drawable.IconCompat;
import androidx.car.app.model.DateTimeWithZone;
import androidx.car.app.model.Distance;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.MessageTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.car.app.navigation.NavigationManager;
import androidx.car.app.navigation.NavigationManagerCallback;
import androidx.car.app.navigation.model.Destination;
import androidx.car.app.navigation.model.Maneuver;
import androidx.car.app.navigation.model.NavigationTemplate;
import androidx.car.app.navigation.model.RoutingInfo;
import androidx.car.app.navigation.model.Step;
import androidx.car.app.navigation.model.TravelEstimate;
import androidx.car.app.navigation.model.Trip;
import androidx.car.app.model.SearchTemplate;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import pl.marecki.panelnazywo.NavEngine;
import pl.marecki.panelnazywo.R;

/** Ekrany Android Auto: indeks dzialow, wyszukiwanie celu, trasa, nawigacja. */
public final class CarScreens {

    private CarScreens() { }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static boolean hasLocation(CarContext ctx) {
        return ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    static Location lastLocation(CarContext ctx) {
        if (!hasLocation(ctx)) return null;
        try {
            LocationManager lm = (LocationManager)
                    ctx.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location best = null;
            for (String p : new String[]{LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                try {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (Exception ignored) { }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    static String httpGet(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(12000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "RadarMareckiego/7.14 (+https://muse.ai)");
            if (c.getResponseCode() != 200) { c.disconnect(); return null; }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            c.disconnect();
            return out.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    /** Opcje unikania z ustawien programu (telefon). */
    static NavEngine.Options navOptions(CarContext ctx) {
        NavEngine.Options o = new NavEngine.Options();
        try {
            android.content.SharedPreferences p =
                    ctx.getSharedPreferences("panel", Context.MODE_PRIVATE);
            o.avoidTolls = p.getBoolean("set_nav_tolls", true);
            o.avoidFerries = p.getBoolean("set_nav_ferries", false);
            o.avoidUnpaved = p.getBoolean("set_nav_unpaved", false);
        } catch (Exception ignored) { }
        return o;
    }

    // Ikona taktyczna (bursztynowa, liniowa) dla wierszy i akcji w aucie:
    // ten sam zestaw drawable co na telefonie (ic_*.xml).
    static CarIcon carIcon(Context ctx, int resId) {
        return new CarIcon.Builder(IconCompat.createWithResource(ctx, resId))
                .setTint(CarColor.createCustom(0xFFE8A33D, 0xFFE8A33D))
                .build();
    }

    static String shortName(String name) {
        int comma = name.indexOf(',');
        return comma > 0 ? name.substring(0, comma) : name;
    }

    // ================= EKRAN GLOWNY (indeks dzialow) =================
    public static class HomeScreen extends Screen {
        public HomeScreen(@NonNull CarContext ctx) { super(ctx); }

        @NonNull
        @Override
        public Template onGetTemplate() {
            ItemList.Builder list = new ItemList.Builder();
            list.addItem(row(R.drawable.ic_scooter, "Nawigacja motorowerowa",
                    "Trasa 50 ccm, maks. 45 km/h, bez autostrad i ekspresowek",
                    () -> getScreenManager().push(new SearchScreen(getCarContext()))));
            list.addItem(row(R.drawable.ic_star, "Ulubione i ostatnie cele",
                    "Szybki wybor celu bez wpisywania",
                    () -> getScreenManager().push(new PlacesScreen(getCarContext()))));
            list.addItem(row(R.drawable.ic_map, "MAPA",
                    "Mapa z Twoja pozycja (samoloty, statki i kamery na telefonie)",
                    () -> getScreenManager().push(new MapScreen(getCarContext()))));
            list.addItem(row(R.drawable.ic_video, "Kamery",
                    "Wyszukiwarka 1395 kamer w Polsce — na telefonie",
                    () -> info("Kamery", "Wyszukiwarka 1395 kamer z podgladem dziala "
                            + "w zakladce KAMERY na telefonie. Android Auto nie pokazuje "
                            + "stron WWW ani podgladu kamer.")));
            list.addItem(row(R.drawable.ic_shield, "PERUN",
                    "Drony i zagrozenia przy wschodniej granicy — na telefonie",
                    () -> info("PERUN", "PERUN to projekt obywatelski — nie zastepuje "
                            + "alertow RCB. Mapa PERUN-a otwiera sie w zakladce PERUN "
                            + "na telefonie; Android Auto nie pokazuje stron WWW.")));
            list.addItem(row(R.drawable.ic_plane, "ADS-B",
                    "Samoloty na zywo, takze wojskowe — na telefonie",
                    () -> info("ADS-B", "Samoloty na zywo zobaczysz w zakladce MAPA "
                            + "(warstwa Samoloty) albo ADS-B na telefonie.")));
            list.addItem(row(R.drawable.ic_car, "GDDKIA",
                    "Kamery i utrudnienia na drogach krajowych — na telefonie",
                    () -> info("GDDKIA", "Kamery drogowe i utrudnienia: zakladka GDDKIA "
                            + "na telefonie.")));
            list.addItem(row(R.drawable.ic_globe, "OSIRIS",
                    "Globalna mapa OSINT — na telefonie",
                    () -> info("OSIRIS", "Globalna mapa OSINT otwiera sie w zakladce "
                            + "OSIRIS na telefonie.")));
            list.addItem(row(R.drawable.ic_gear, "Ustawienia",
                    "Ekran startowy, warstwy, zegar — na telefonie",
                    () -> info("Ustawienia", "Ustawienia programu zmienisz na telefonie "
                            + "(menu, potem Ustawienia). Tam tez jest instrukcja "
                            + "Android Auto.")));
            return new ListTemplate.Builder()
                    .setTitle("Radar Mareckiego")
                    .setHeaderAction(Action.APP_ICON)
                    .setSingleList(list.build())
                    .build();
        }

        private Row row(int iconRes, String title, String text, Runnable onClick) {
            return new Row.Builder()
                    .setImage(carIcon(getCarContext(), iconRes))
                    .setTitle(title)
                    .addText(text)
                    .setBrowsable(true)
                    .setOnClickListener(onClick::run)
                    .build();
        }

        private void info(String title, String msg) {
            getScreenManager().push(new MessageScreen(getCarContext(), title, msg));
        }
    }

    public static class MessageScreen extends Screen {
        private final String title;
        private final String msg;

        public MessageScreen(@NonNull CarContext ctx, String title, String msg) {
            super(ctx);
            this.title = title;
            this.msg = msg;
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            return new MessageTemplate.Builder(msg)
                    .setTitle(title)
                    .setHeaderAction(Action.BACK)
                    .build();
        }
    }


    // ================= ULUBIONE I OSTATNIE CELE =================
    public static class PlacesScreen extends Screen {
        public PlacesScreen(@NonNull CarContext ctx) { super(ctx); }

        @NonNull
        @Override
        public Template onGetTemplate() {
            ItemList.Builder list = new ItemList.Builder();
            boolean any = false;
            try {
                String raw = getCarContext()
                        .getSharedPreferences("panel", Context.MODE_PRIVATE)
                        .getString("nav_places", "{\"fav\":[],\"recent\":[]}");
                JSONObject o = new JSONObject(raw);
                any |= addPlaces(list, o.optJSONArray("fav"), R.drawable.ic_star);
                any |= addPlaces(list, o.optJSONArray("recent"), R.drawable.ic_clock);
            } catch (Exception ignored) { }
            if (!any) {
                list.addItem(new Row.Builder()
                        .setTitle("Brak zapisanych celow")
                        .addText("Ulubione zapiszesz gwiazdka w nawigacji na telefonie; "
                                + "ostatnie cele pojawia sie po pierwszej trasie.")
                        .build());
            }
            return new ListTemplate.Builder()
                    .setTitle("Ulubione i ostatnie cele")
                    .setHeaderAction(Action.BACK)
                    .setSingleList(list.build())
                    .build();
        }

        private boolean addPlaces(ItemList.Builder list, JSONArray arr, int iconRes) {
            if (arr == null) return false;
            boolean any = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.optJSONObject(i);
                if (p == null) continue;
                final String name = p.optString("name", "Cel");
                final double lat = p.optDouble("lat", 0);
                final double lon = p.optDouble("lon", 0);
                list.addItem(new Row.Builder()
                        .setImage(carIcon(getCarContext(), iconRes))
                        .setTitle(shortName(name))
                        .addText(name)
                        .setBrowsable(true)
                        .setOnClickListener(() -> getScreenManager().push(
                                new RouteScreen(getCarContext(),
                                        new ArrayList<>(), name, lat, lon)))
                        .build());
                any = true;
            }
            return any;
        }
    }

    // ================= WYSZUKIWANIE CELU / PRZYSTANKU =================
    public static class SearchScreen extends Screen {
        // stops: przystanki {nazwa, lat, lon}; dest != null -> szukamy przystanku
        private final List<String[]> stops;
        private final String[] dest;

        public SearchScreen(@NonNull CarContext ctx) {
            this(ctx, new ArrayList<>(), null);
        }

        public SearchScreen(@NonNull CarContext ctx, List<String[]> stops,
                            String[] dest) {
            super(ctx);
            this.stops = stops;
            this.dest = dest;
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            return new SearchTemplate.Builder(new SearchTemplate.SearchCallback() {
                @Override
                public void onSearchTextChanged(@NonNull String text) { }

                @Override
                public void onSearchSubmitted(@NonNull String text) {
                    if (text.trim().isEmpty()) return;
                    getScreenManager().push(new ResultsScreen(
                            getCarContext(), text.trim(), stops, dest));
                }
            })
                    .setHeaderAction(Action.BACK)
                    .setSearchHint(dest == null ? "Dokad jedziesz? np. Zywiec" : "Przystanek po drodze, np. Zywiec")
                    .build();
        }
    }

    public static class ResultsScreen extends Screen {
        private final String query;
        private final List<String[]> stops;
        private final String[] dest;
        private List<String[]> results; // {nazwa, lat, lon}
        private boolean loading = true;

        public ResultsScreen(@NonNull CarContext ctx, String query,
                             List<String[]> stops, String[] dest) {
            super(ctx);
            this.query = query;
            this.stops = stops;
            this.dest = dest;
            new Thread(() -> {
                List<String[]> found = new ArrayList<>();
                try {
                    String url = "https://nominatim.openstreetmap.org/search?format=jsonv2"
                            + "&limit=6&accept-language=pl&countrycodes=pl&q="
                            + URLEncoder.encode(query, "UTF-8");
                    String body = httpGet(url);
                    if (body != null) {
                        JSONArray arr = new JSONArray(body);
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            found.add(new String[]{o.optString("display_name", query),
                                    o.optString("lat", "0"), o.optString("lon", "0")});
                        }
                    }
                } catch (Exception ignored) { }
                MAIN.post(() -> {
                    results = found;
                    loading = false;
                    invalidate();
                });
            }).start();
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            ListTemplate.Builder b = new ListTemplate.Builder()
                    .setTitle((dest == null ? "Cel: " : "Przystanek: ") + query)
                    .setHeaderAction(Action.BACK);
            if (loading) {
                b.setLoading(true);
                return b.build();
            }
            ItemList.Builder list = new ItemList.Builder();
            if (results == null || results.isEmpty()) {
                list.addItem(new Row.Builder()
                        .setTitle("Nic nie znaleziono")
                        .addText("Sprobuj innej nazwy miejscowosci lub ulicy.")
                        .build());
            } else {
                for (String[] r : results) {
                    final String name = r[0];
                    final double lat = Double.parseDouble(r[1]);
                    final double lon = Double.parseDouble(r[2]);
                    list.addItem(new Row.Builder()
                            .setImage(carIcon(getCarContext(), R.drawable.ic_pin))
                            .setTitle(shortName(name))
                            .addText(name)
                            .setBrowsable(true)
                            .setOnClickListener(() -> {
                                if (dest == null) {
                                    getScreenManager().push(new RouteScreen(
                                            getCarContext(), stops, name, lat, lon));
                                } else {
                                    List<String[]> ns = new ArrayList<>(stops);
                                    ns.add(new String[]{name,
                                            String.valueOf(lat), String.valueOf(lon)});
                                    getScreenManager().push(new RouteScreen(
                                            getCarContext(), ns, dest[0],
                                            Double.parseDouble(dest[1]),
                                            Double.parseDouble(dest[2])));
                                }
                            })
                            .build());
                }
            }
            return b.setSingleList(list.build()).build();
        }

    }

    // ================= PODSUMOWANIE TRASY =================
    public static class RouteScreen extends Screen {
        private final List<String[]> stops;
        private final String destName;
        private final double destLat, destLon;
        private NavEngine.Route route;
        private boolean loading = true;
        private String error;

        public RouteScreen(@NonNull CarContext ctx, List<String[]> stops,
                           String destName, double destLat, double destLon) {
            super(ctx);
            this.stops = stops;
            this.destName = destName;
            this.destLat = destLat;
            this.destLon = destLon;
            Location from = lastLocation(ctx);
            if (from == null) {
                loading = false;
                error = "Brak pozycji GPS. Wlacz lokalizacje i zezwol programowi "
                        + "na dostep do niej na telefonie.";
                return;
            }
            new Thread(() -> {
                List<double[]> pts = new ArrayList<>();
                List<String> names = new ArrayList<>();
                pts.add(new double[]{from.getLatitude(), from.getLongitude()});
                for (String[] st : stops) {
                    pts.add(new double[]{Double.parseDouble(st[1]),
                            Double.parseDouble(st[2])});
                    names.add(st[0]);
                }
                pts.add(new double[]{destLat, destLon});
                names.add(destName);
                List<NavEngine.Route> rs = NavEngine.routeMulti(pts, names,
                        navOptions(ctx), false, null);
                NavEngine.Route r = rs.isEmpty() ? null : rs.get(0);
                MAIN.post(() -> {
                    route = r;
                    loading = false;
                    if (r == null) error = NavEngine.lastError.isEmpty()
                            ? "Nie udalo sie wyznaczyc trasy — sprobuj ponownie."
                            : NavEngine.lastError;
                    invalidate();
                });
            }).start();
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            if (loading) {
                return new MessageTemplate.Builder(
                        "Wyznaczam trase motorowerowa (bez autostrad i ekspresowek)…")
                        .setTitle("Trasa")
                        .setHeaderAction(Action.BACK)
                        .setLoading(true)
                        .build();
            }
            if (error != null) {
                return new MessageTemplate.Builder(error)
                        .setTitle("Trasa")
                        .setHeaderAction(Action.BACK)
                        .build();
            }
            double sec = NavEngine.mopedSec(route);
            long eta = System.currentTimeMillis() + (long) (sec * 1000);
            String etaStr = new java.text.SimpleDateFormat("HH:mm",
                    java.util.Locale.forLanguageTag("pl")).format(new Date(eta));
            StringBuilder msg = new StringBuilder();
            msg.append("Cel: ").append(destName).append("\n");
            if (!stops.isEmpty()) {
                msg.append("Przystanki: ");
                for (int i = 0; i < stops.size(); i++) {
                    if (i > 0) msg.append(" → ");
                    msg.append(shortName(stops.get(i)[0]));
                }
                msg.append("\n");
                for (int i = 0; i < route.legKm.length; i++) {
                    msg.append(i + 1).append(". → ")
                            .append(shortName(route.stopNames.get(i))).append(": ")
                            .append(NavEngine.fmtDist(route.legKm[i] * 1000))
                            .append("\n");
                }
            }
            double fuelPer100 = 2.5, tank = 5;
            try {
                android.content.SharedPreferences p = getCarContext()
                        .getSharedPreferences("panel", Context.MODE_PRIVATE);
                fuelPer100 = Double.parseDouble(p.getString("set_nav_fuel", "2.5"));
                tank = Double.parseDouble(p.getString("set_nav_tank", "5"));
            } catch (Exception ignored) { }
            double liters = route.totalKm * fuelPer100 / 100.0;
            long refuels = Math.max(0, (long) Math.ceil(liters / tank) - 1);
            msg.append("Dystans: ").append(NavEngine.fmtDist(route.totalM())).append("\n")
                    .append("Czas motorowerem (maks. 45 km/h): ")
                    .append(NavEngine.fmtTime(sec)).append("\n")
                    .append("Przyjazd ok. ").append(etaStr).append("\n")
                    .append("Paliwo: ok. ")
                    .append(String.format(java.util.Locale.forLanguageTag("pl"),
                            "%.1f", liters).replace('.', ','))
                    .append(" l")
                    .append(refuels > 0 ? " — tankowan po drodze: " + refuels : "")
                    .append("\n")
                    .append(route.hasHighway
                            ? "Uwaga: router nie znalazl trasy calkiem bez drog szybkiego ruchu."
                            : "Bez autostrad i drog ekspresowych.");
            return new MessageTemplate.Builder(msg.toString())
                    .setTitle("Trasa motorowerowa")
                    .setHeaderAction(Action.BACK)
                    .addAction(new Action.Builder()
                            .setTitle("Start nawigacji")
                            .setIcon(carIcon(getCarContext(), R.drawable.ic_play))
                            .setBackgroundColor(CarColor.GREEN)
                            .setOnClickListener(() -> getScreenManager().push(
                                    new NavScreen(getCarContext(), route, stops,
                                            destName, destLat, destLon)))
                            .build())
                    .addAction(new Action.Builder()
                            .setTitle("Przystanek")
                            .setIcon(carIcon(getCarContext(), R.drawable.ic_plus))
                            .setOnClickListener(() -> getScreenManager().push(
                                    new SearchScreen(getCarContext(), stops,
                                            new String[]{destName,
                                                    String.valueOf(destLat),
                                                    String.valueOf(destLon)})))
                            .build())
                    .build();
        }
    }

    // ================= NAWIGACJA (NavigationTemplate + mapa) =================
    public static class NavScreen extends Screen implements DefaultLifecycleObserver {
        private NavEngine.Route route;
        private List<String[]> targets; // przystanki + cel {nazwa, lat, lon}
        private final double destLat, destLon;
        private final MapSurface map;
        private LocationManager lm;
        private LocationListener listener;
        private Location lastLoc;
        private int routeIdx = 0;
        private boolean arrived = false;
        private long lastReroute = 0;
        private NavigationManager navManager;

        public NavScreen(@NonNull CarContext ctx, NavEngine.Route route,
                         List<String[]> stops, String destName,
                         double destLat, double destLon) {
            super(ctx);
            this.route = route;
            this.targets = new ArrayList<>(stops);
            this.targets.add(new String[]{destName,
                    String.valueOf(destLat), String.valueOf(destLon)});
            this.destLat = destLat;
            this.destLon = destLon;
            this.map = new MapSurface(ctx);
            getLifecycle().addObserver(this);
        }

        @Override
        public void onCreate(@NonNull LifecycleOwner owner) {
            map.attach();
            map.route = route;
            try {
                navManager = getCarContext().getCarService(NavigationManager.class);
                navManager.setNavigationManagerCallback(new NavigationManagerCallback() {
                    @Override public void onStopNavigation() { endNav(); }
                    @Override public void onAutoDriveEnabled() { }
                });
                navManager.navigationStarted();
            } catch (Exception ignored) { }
            startLocation();
        }

        @Override
        public void onDestroy(@NonNull LifecycleOwner owner) {
            stopLocation();
            map.detach();
            try {
                if (navManager != null) navManager.navigationEnded();
            } catch (Exception ignored) { }
        }

        private void endNav() {
            getScreenManager().pop();
        }

        private void startLocation() {
            if (!hasLocation(getCarContext())) return;
            try {
                lm = (LocationManager) getCarContext()
                        .getSystemService(Context.LOCATION_SERVICE);
                if (lm == null) return;
                listener = new LocationListener() {
                    @Override public void onLocationChanged(@NonNull Location loc) {
                        onLoc(loc);
                    }
                    @Override public void onStatusChanged(String p, int s, Bundle e) { }
                    @Override public void onProviderEnabled(String p) { }
                    @Override public void onProviderDisabled(String p) { }
                };
                for (String p : new String[]{LocationManager.GPS_PROVIDER,
                        LocationManager.NETWORK_PROVIDER}) {
                    try {
                        if (lm.isProviderEnabled(p))
                            lm.requestLocationUpdates(p, 1000L, 2f, listener);
                    } catch (Exception ignored) { }
                }
                Location l = lastLocation(getCarContext());
                if (l != null) onLoc(l);
            } catch (Exception ignored) { }
        }

        private void stopLocation() {
            try {
                if (lm != null && listener != null) lm.removeUpdates(listener);
            } catch (Exception ignored) { }
        }

        private void onLoc(Location loc) {
            lastLoc = loc;
            map.myLat = loc.getLatitude();
            map.myLon = loc.getLongitude();
            map.bearing = loc.hasBearing() ? loc.getBearing() : map.bearing;
            double[] prog = route.progress(loc.getLatitude(), loc.getLongitude());
            routeIdx = (int) prog[0];
            double offM = prog[1];
            if (route.remainingM(routeIdx) < 40 && offM < 60) arrived = true;
            // zjechanie z trasy: przelicz (najczesciej co 20 s)
            if (offM > 60 && !arrived
                    && System.currentTimeMillis() - lastReroute > 20000) {
                lastReroute = System.currentTimeMillis();
                final double la = loc.getLatitude(), lo = loc.getLongitude();
                int leg = 0;
                while (leg < route.legEndIdx.length - 1
                        && routeIdx > route.legEndIdx[leg]) leg++;
                final List<String[]> remaining =
                        new ArrayList<>(targets.subList(leg, targets.size()));
                new Thread(() -> {
                    List<double[]> pts = new ArrayList<>();
                    List<String> names = new ArrayList<>();
                    pts.add(new double[]{la, lo});
                    for (String[] t : remaining) {
                        pts.add(new double[]{Double.parseDouble(t[1]),
                                Double.parseDouble(t[2])});
                        names.add(t[0]);
                    }
                    List<NavEngine.Route> rs = NavEngine.routeMulti(pts, names,
                            navOptions(getCarContext()), false, null);
                    NavEngine.Route r = rs.isEmpty() ? null : rs.get(0);
                    if (r != null) MAIN.post(() -> {
                        route = r;
                        targets = remaining;
                        map.route = r;
                        routeIdx = 0;
                        CarToast.makeText(getCarContext(),
                                "Przeliczono trase", CarToast.LENGTH_SHORT).show();
                        invalidate();
                    });
                }).start();
            }
            updateTrip();
            map.draw();
            invalidate();
        }

        private TravelEstimate estimate(double meters, double sec) {
            Distance d = meters < 1000
                    ? Distance.create(Math.max(0, meters), Distance.UNIT_METERS)
                    : Distance.create(Math.max(0, meters) / 1000.0, Distance.UNIT_KILOMETERS);
            long eta = System.currentTimeMillis() + (long) (sec * 1000);
            return new TravelEstimate.Builder(d,
                    DateTimeWithZone.create(eta, TimeZone.getDefault()))
                    .setRemainingTimeSeconds((long) Math.max(0, sec))
                    .build();
        }

        private void updateTrip() {
            if (navManager == null) return;
            try {
                NavEngine.Maneuver m = route.nextManeuver(routeIdx);
                double remM = route.remainingM(routeIdx);
                double remS = route.remainingSec(routeIdx);
                Trip.Builder trip = new Trip.Builder();
                if (m != null) {
                    Step step = new Step.Builder(
                            m.instruction.isEmpty() ? "Jedz dalej" : m.instruction)
                            .setManeuver(toCarManeuver(m.type, m.instruction))
                            .build();
                    trip.addStep(step, estimate(route.distToManeuverM(m, routeIdx),
                            remS));
                }
                trip.addDestination(
                        new Destination.Builder()
                                .setName(route.destName.isEmpty() ? "Cel" : route.destName)
                                .build(),
                        estimate(remM, remS));
                navManager.updateTrip(trip.build());
            } catch (Exception ignored) { }
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            double remM = route.remainingM(routeIdx);
            double remS = route.remainingSec(routeIdx);
            NavEngine.Maneuver m = route.nextManeuver(routeIdx);
            String instruction;
            double toManeuver;
            int type;
            if (arrived) {
                instruction = "Jestes u celu";
                toManeuver = 0;
                type = -4; // cel
            } else if (m != null) {
                instruction = m.instruction.isEmpty() ? "Jedz dalej" : m.instruction;
                toManeuver = route.distToManeuverM(m, routeIdx);
                type = m.type;
            } else {
                instruction = "Jedz do celu";
                toManeuver = remM;
                type = Maneuver.TYPE_STRAIGHT;
            }
            double speedKmh = lastLoc != null && lastLoc.hasSpeed()
                    ? lastLoc.getSpeed() * 3.6 : 0;
            double warnKmh = NavEngine.MAX_SPEED_KMH;
            try {
                warnKmh = Double.parseDouble(getCarContext()
                        .getSharedPreferences("panel", Context.MODE_PRIVATE)
                        .getString("set_nav_speed_warn", "45"));
            } catch (Exception ignored) { }
            if (speedKmh > warnKmh && !arrived) {
                instruction = "Uwaga: " + Math.round(speedKmh)
                        + " km/h — powyzej " + Math.round(warnKmh)
                        + " km/h! " + instruction;
            }
            Step step = new Step.Builder(instruction)
                    .setManeuver(toCarManeuver(type, instruction))
                    .build();
            RoutingInfo info = new RoutingInfo.Builder()
                    .setCurrentStep(step, toManeuver < 1000
                            ? Distance.create(Math.max(0, toManeuver), Distance.UNIT_METERS)
                            : Distance.create(toManeuver / 1000.0, Distance.UNIT_KILOMETERS))
                    .build();
            ActionStrip strip = new ActionStrip.Builder()
                    .addAction(new Action.Builder()
                            .setTitle("Zakoncz")
                            .setIcon(carIcon(getCarContext(), R.drawable.ic_close))
                            .setOnClickListener(this::endNav)
                            .build())
                    .build();
            return new NavigationTemplate.Builder()
                    .setNavigationInfo(info)
                    .setDestinationTravelEstimate(estimate(remM, remS))
                    .setActionStrip(strip)
                    .build();
        }
    }

    /** Typ manewru Valhalli -> typ manewru Car App Library. */
    static Maneuver toCarManeuver(int valhallaType, String instruction) {
        int t;
        switch (valhallaType) {
            case 1: case 2: case 3: t = Maneuver.TYPE_DEPART; break;
            case 4: case -4: t = Maneuver.TYPE_DESTINATION_STRAIGHT; break;
            case 5: t = Maneuver.TYPE_DESTINATION_RIGHT; break;
            case 6: t = Maneuver.TYPE_DESTINATION_LEFT; break;
            case 9: t = Maneuver.TYPE_TURN_SLIGHT_RIGHT; break;
            case 10: case 18: case 20: t = Maneuver.TYPE_TURN_NORMAL_RIGHT; break;
            case 11: t = Maneuver.TYPE_TURN_SHARP_RIGHT; break;
            case 12: t = Maneuver.TYPE_U_TURN_RIGHT; break;
            case 13: t = Maneuver.TYPE_U_TURN_LEFT; break;
            case 14: t = Maneuver.TYPE_TURN_SHARP_LEFT; break;
            case 15: case 19: case 21: t = Maneuver.TYPE_TURN_NORMAL_LEFT; break;
            case 16: t = Maneuver.TYPE_TURN_SLIGHT_LEFT; break;
            case 22: t = Maneuver.TYPE_STRAIGHT; break;
            case 23: t = Maneuver.TYPE_KEEP_RIGHT; break;
            case 24: t = Maneuver.TYPE_KEEP_LEFT; break;
            case 25: t = Maneuver.TYPE_MERGE_RIGHT; break;
            case 26: case 27: t = Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW; break;
            case 28: case 29: t = Maneuver.TYPE_FERRY_BOAT; break;
            default: t = Maneuver.TYPE_STRAIGHT; break;
        }
        // instrukcja idzie w Step (cue), Maneuver niesie tylko typ/ikone
        return new Maneuver.Builder(t).build();
    }

    // ================= MAPA w aucie (powierzchnia + pozycja) =================
    public static class MapScreen extends Screen implements DefaultLifecycleObserver {
        private final MapSurface map;
        private LocationManager lm;
        private LocationListener listener;

        public MapScreen(@NonNull CarContext ctx) {
            super(ctx);
            this.map = new MapSurface(ctx);
            getLifecycle().addObserver(this);
        }

        @Override
        public void onCreate(@NonNull LifecycleOwner owner) {
            map.attach();
            Location l = lastLocation(getCarContext());
            if (l != null) { map.myLat = l.getLatitude(); map.myLon = l.getLongitude(); }
            if (!hasLocation(getCarContext())) return;
            try {
                lm = (LocationManager) getCarContext()
                        .getSystemService(Context.LOCATION_SERVICE);
                listener = new LocationListener() {
                    @Override public void onLocationChanged(@NonNull Location loc) {
                        map.myLat = loc.getLatitude();
                        map.myLon = loc.getLongitude();
                        if (loc.hasBearing()) map.bearing = loc.getBearing();
                        map.draw();
                    }
                    @Override public void onStatusChanged(String p, int s, Bundle e) { }
                    @Override public void onProviderEnabled(String p) { }
                    @Override public void onProviderDisabled(String p) { }
                };
                if (lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,
                            2000L, 5f, listener);
            } catch (Exception ignored) { }
        }

        @Override
        public void onDestroy(@NonNull LifecycleOwner owner) {
            try {
                if (lm != null && listener != null) lm.removeUpdates(listener);
            } catch (Exception ignored) { }
            map.detach();
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            // NavigationTemplate jako nosnik mapy (bez aktywnej trasy)
            RoutingInfo info = new RoutingInfo.Builder()
                    .setCurrentStep(new Step.Builder(
                            "MAPA — Twoja pozycja. Samoloty, "
                                    + "statki i kamery: na telefonie.")
                            .setManeuver(new Maneuver.Builder(Maneuver.TYPE_STRAIGHT).build())
                            .build(), Distance.create(0, Distance.UNIT_METERS))
                    .build();
            return new NavigationTemplate.Builder()
                    .setNavigationInfo(info)
                    .setActionStrip(new ActionStrip.Builder()
                            .addAction(Action.BACK)
                            .build())
                    .build();
        }
    }

    /**
     * Rysowanie mapy na powierzchni Android Auto: kafelki OpenStreetMap
     * z ciemnym filtrem, linia trasy i pozycja. Zoom 15, srodek na
     * pozycji przesunietej do przodu w kierunku jazdy.
     */
    static final class MapSurface implements SurfaceCallback {
        private final CarContext ctx;
        private Surface surface;
        private int width, height;
        private Rect visibleArea;
        volatile double myLat = 52.10, myLon = 19.40;
        volatile float bearing = 0f;
        volatile NavEngine.Route route;
        private final Map<String, Bitmap> tiles = new LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
                return size() > 96;
            }
        };
        private final java.util.Set<String> fetching =
                java.util.Collections.synchronizedSet(new java.util.HashSet<>());

        MapSurface(CarContext ctx) { this.ctx = ctx; }

        void attach() {
            try {
                ctx.getCarService(AppManager.class).setSurfaceCallback(this);
            } catch (Exception ignored) { }
        }

        void detach() {
            try {
                ctx.getCarService(AppManager.class).setSurfaceCallback(null);
            } catch (Exception ignored) { }
            surface = null;
        }

        @Override
        public void onSurfaceAvailable(@NonNull SurfaceContainer container) {
            surface = container.getSurface();
            width = container.getWidth();
            height = container.getHeight();
            draw();
        }

        @Override
        public void onVisibleAreaChanged(@NonNull Rect visibleArea) {
            this.visibleArea = visibleArea;
            draw();
        }

        @Override
        public void onStableAreaChanged(@NonNull Rect stableArea) { }

        @Override
        public void onSurfaceDestroyed(@NonNull SurfaceContainer container) {
            surface = null;
        }

        private static double lonToX(double lon, int z) {
            return (lon + 180.0) / 360.0 * (1 << z) * 256.0;
        }

        private static double latToY(double lat, int z) {
            double rad = Math.toRadians(lat);
            return (1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / Math.PI)
                    / 2.0 * (1 << z) * 256.0;
        }

        synchronized void draw() {
            Surface s = surface;
            if (s == null || !s.isValid() || width <= 0 || height <= 0) return;
            Canvas canvas;
            try {
                canvas = s.lockCanvas(null);
            } catch (Exception e) {
                return;
            }
            if (canvas == null) return;
            try {
                canvas.drawColor(0xFF0B0F14);
                int z = 15;
                double cx = lonToX(myLon, z);
                double cy = latToY(myLat, z);
                // srodek widoku przesuniety do tylu, zeby pozycja byla nizej
                double originX = cx - width / 2.0;
                double originY = cy - height * 0.68;
                int tx0 = (int) Math.floor(originX / 256.0);
                int ty0 = (int) Math.floor(originY / 256.0);
                int tx1 = (int) Math.floor((originX + width) / 256.0);
                int ty1 = (int) Math.floor((originY + height) / 256.0);
                Paint tilePaint = new Paint();
                ColorMatrix cm = new ColorMatrix(new float[]{
                        -0.9f, 0, 0, 0, 255,
                        0, -0.9f, 0, 0, 255,
                        0, 0, -0.9f, 0, 255,
                        0, 0, 0, 1, 0});
                tilePaint.setColorFilter(new ColorMatrixColorFilter(cm));
                for (int tx = tx0; tx <= tx1; tx++) {
                    for (int ty = ty0; ty <= ty1; ty++) {
                        Bitmap bmp = tile(z, tx, ty);
                        if (bmp != null) {
                            canvas.drawBitmap(bmp,
                                    (float) (tx * 256.0 - originX),
                                    (float) (ty * 256.0 - originY), tilePaint);
                        }
                    }
                }
                // linia trasy
                NavEngine.Route r = route;
                if (r != null && r.points.size() > 1) {
                    Paint casing = new Paint(Paint.ANTI_ALIAS_FLAG);
                    casing.setColor(0xFF0B0F14);
                    casing.setStrokeWidth(16f);
                    casing.setStyle(Paint.Style.STROKE);
                    casing.setStrokeJoin(Paint.Join.ROUND);
                    Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
                    line.setColor(0xFF38BDF8);
                    line.setStrokeWidth(10f);
                    line.setStyle(Paint.Style.STROKE);
                    line.setStrokeJoin(Paint.Join.ROUND);
                    android.graphics.Path path = new android.graphics.Path();
                    for (int i = 0; i < r.points.size(); i++) {
                        float px = (float) (lonToX(r.points.get(i)[1], z) - originX);
                        float py = (float) (latToY(r.points.get(i)[0], z) - originY);
                        if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
                    }
                    canvas.drawPath(path, casing);
                    canvas.drawPath(path, line);
                    // cel
                    double[] last = r.points.get(r.points.size() - 1);
                    float dx = (float) (lonToX(last[1], z) - originX);
                    float dy = (float) (latToY(last[0], z) - originY);
                    Paint dest = new Paint(Paint.ANTI_ALIAS_FLAG);
                    dest.setColor(0xFFEF4444);
                    canvas.drawCircle(dx, dy, 14f, dest);
                    dest.setColor(Color.WHITE);
                    canvas.drawCircle(dx, dy, 6f, dest);
                }
                // pozycja: strzalka w kierunku jazdy
                float px = width / 2f;
                float py = height * 0.68f;
                canvas.save();
                canvas.translate(px, py);
                canvas.rotate(bearing);
                Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
                arrow.setColor(0xFF2563EB);
                android.graphics.Path tri = new android.graphics.Path();
                tri.moveTo(0, -26);
                tri.lineTo(17, 20);
                tri.lineTo(0, 10);
                tri.lineTo(-17, 20);
                tri.close();
                Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
                outline.setColor(Color.WHITE);
                outline.setStyle(Paint.Style.STROKE);
                outline.setStrokeWidth(5f);
                outline.setStrokeJoin(Paint.Join.ROUND);
                canvas.drawPath(tri, arrow);
                canvas.drawPath(tri, outline);
                canvas.restore();
                // atrybucja
                Paint attr = new Paint(Paint.ANTI_ALIAS_FLAG);
                attr.setColor(0xFFCBD5E1);
                attr.setTextSize(22f);
                canvas.drawText("© OpenStreetMap", 12f, height - 12f, attr);
            } catch (Exception ignored) {
            } finally {
                try { s.unlockCanvasAndPost(canvas); } catch (Exception ignored) { }
            }
        }

        private Bitmap tile(int z, int x, int y) {
            int n = 1 << z;
            int tx = ((x % n) + n) % n;
            if (y < 0 || y >= n) return null;
            String key = z + "/" + tx + "/" + y;
            synchronized (tiles) {
                Bitmap b = tiles.get(key);
                if (b != null) return b;
            }
            if (fetching.add(key)) {
                new Thread(() -> {
                    try {
                        HttpURLConnection c = (HttpURLConnection) new URL(
                                "https://tile.openstreetmap.org/" + key + ".png")
                                .openConnection();
                        c.setConnectTimeout(8000);
                        c.setReadTimeout(12000);
                        c.setRequestProperty("User-Agent",
                                "RadarMareckiego/7.14 (+https://muse.ai)");
                        if (c.getResponseCode() == 200) {
                            try (InputStream in = c.getInputStream()) {
                                Bitmap bmp = BitmapFactory.decodeStream(in);
                                if (bmp != null) {
                                    synchronized (tiles) { tiles.put(key, bmp); }
                                    MAIN.post(this::draw);
                                }
                            }
                        }
                        c.disconnect();
                    } catch (Exception ignored) {
                    } finally {
                        fetching.remove(key);
                    }
                }).start();
            }
            return null;
        }
    }
}
