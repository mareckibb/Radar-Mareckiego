package pl.marecki.panelnazywo;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Locale;

/**
 * Widget ekranu glownego "Radar Mareckiego": zegar (czas warszawski),
 * biezaca miejscowosc telefonu i skroty do dzialow.
 * Cztery rozmiary do wyboru na liscie widgetow (osobne receivery):
 * 4x1 waski pasek (orzel, nazwa, miejscowosc, zegar), 4x2 pasek +
 * kafelki 2x2, 4x3 pasek + wieksze kafelki, 4x4 pasek + duze kafelki
 * z podtytulami dzialow. Kazdy skalowalny; uklad dopasowuje sie tez
 * do faktycznego rozmiaru po przeskalowaniu.
 *
 * Godzine pokazuje TextClock w ukladzie (system odswieza go co minute
 * bez budzenia aplikacji). Alarm co minute (niewybudzajacy) odswieza
 * miejscowosc z ostatniej znanej pozycji - bez ciaglego GPS.
 * Skroty oparte o id dzialow z jednej listy Sections.ALL; klikniecie
 * otwiera MainActivity z extra EXTRA_OPEN_SECTION (dzial albo "home").
 */
public class RadarWidgetProvider extends AppWidgetProvider {

    static final String EXTRA_OPEN_SECTION = "open_section";
    private static final String ACTION_TICK =
            "pl.marecki.panelnazywo.action.WIDGET_TICK";
    private static final String PREFS = "panel";
    // wspolne z MainActivity: ostatnia rozpoznana miejscowosc
    static final String KEY_PLACE = "place_name";
    static final String KEY_PLACE_LAT = "place_lat";
    static final String KEY_PLACE_LON = "place_lon";

    // graficzne kafelki widgetu: id dzialow z Sections.ALL
    // (tla kafelkow sa w ukladach, te same co na ekranie glownym)
    private static final String[] SHORTCUTS = {
            "nawigacja", "map", "pogoda", "perun"};
    private static final int[] BUTTON_IDS = {
            R.id.widget_btn_nawigacja, R.id.widget_btn_map,
            R.id.widget_btn_pogoda, R.id.widget_btn_perun};
    private static final int[] LABEL_IDS = {
            R.id.widget_btn_label_nawigacja, R.id.widget_btn_label_map,
            R.id.widget_btn_label_pogoda, R.id.widget_btn_label_perun};
    private static final int[] DESC_IDS = {
            R.id.widget_btn_desc_nawigacja, R.id.widget_btn_desc_map,
            R.id.widget_btn_desc_pogoda, R.id.widget_btn_desc_perun};

    // rozmiary widgetu: 1 = 4x1 (pasek), 2 = 4x2, 3 = 4x3, 4 = 4x4
    private static final Class<?>[] PROVIDERS = {
            RadarWidgetProvider4x1.class, RadarWidgetProvider.class,
            RadarWidgetProvider4x3.class, RadarWidgetProvider4x4.class};

    private int kind() {
        if (this instanceof RadarWidgetProvider4x1) return 1;
        if (this instanceof RadarWidgetProvider4x3) return 3;
        if (this instanceof RadarWidgetProvider4x4) return 4;
        return 2;
    }

    private static int kindOf(Class<?> cls) {
        if (cls == RadarWidgetProvider4x1.class) return 1;
        if (cls == RadarWidgetProvider4x3.class) return 3;
        if (cls == RadarWidgetProvider4x4.class) return 4;
        return 2;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_TICK.equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            // miejscowosc w tle (geokodowanie nie moze blokowac odbioru)
            final PendingResult pending = goAsync();
            final Context app = context.getApplicationContext();
            new Thread(() -> {
                try {
                    refreshPlace(app);
                } catch (Exception ignored) {
                } finally {
                    if (pending != null) pending.finish();
                }
            }).start();
        }
        if (ACTION_TICK.equals(action)) {
            updateAll(context);
            scheduleNextTick(context);
            return;
        }
        super.onReceive(context, intent);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) updateOne(context, manager, id, kind());
        scheduleNextTick(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context,
            AppWidgetManager manager, int id, Bundle options) {
        updateOne(context, manager, id, kind());
    }

    @Override
    public void onEnabled(Context context) {
        scheduleNextTick(context);
    }

    @Override
    public void onDisabled(Context context) {
        // alarm kasujemy dopiero, gdy nie ma juz zadnego widgetu
        // w zadnym rozmiarze
        if (anyWidgetIds(context)) return;
        AlarmManager am = (AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(tickPendingIntent(context));
    }

    private static boolean anyWidgetIds(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (Class<?> cls : PROVIDERS) {
            if (manager.getAppWidgetIds(
                    new ComponentName(context, cls)).length > 0) return true;
        }
        return false;
    }

    // ---- budowanie widoku ----

    private static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (Class<?> cls : PROVIDERS) {
            int[] ids = manager.getAppWidgetIds(
                    new ComponentName(context, cls));
            for (int id : ids) updateOne(context, manager, id, kindOf(cls));
        }
    }

    private static void updateOne(Context context,
            AppWidgetManager manager, int widgetId, int kind) {
        Bundle opts = manager.getAppWidgetOptions(widgetId);
        int width = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
        int height = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110);
        // uklad wg rozmiaru widgetu, dopasowany do faktycznej wysokosci
        // po przeskalowaniu (4x1 zawsze sam pasek)
        int layout;
        boolean small = false;
        if (kind == 1) {
            layout = R.layout.widget_radar_4x1;
        } else if (width < 260 || height < 120) {
            layout = R.layout.widget_radar_small;
            small = true;
        } else if (height >= 260 && width >= 300) {
            layout = R.layout.widget_radar_4x4;
        } else if (height >= 170 && width >= 300) {
            layout = R.layout.widget_radar_4x3;
        } else {
            layout = R.layout.widget_radar;
        }
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);

        // miejscowosc: tylko gdy jest zgoda i znana nazwa; inaczej sam zegar
        String place = null;
        if (hasLocationPermission(context)) {
            place = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_PLACE, null);
        }
        if (place != null && !place.trim().isEmpty() && !small) {
            views.setTextViewText(R.id.widget_place, place);
            views.setViewVisibility(R.id.widget_place, View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.widget_place, View.GONE);
        }

        // tytul/zegar -> ekran glowny aplikacji
        PendingIntent home = openPendingIntent(context, "home", 10);
        views.setOnClickPendingIntent(R.id.widget_header, home);
        views.setOnClickPendingIntent(R.id.widget_root, home);

        // graficzne kafelki dzialow (nazwy i podtytuly z Sections.ALL);
        // pasek 4x1 kafelkow nie ma
        if (layout != R.layout.widget_radar_4x1) {
            for (int i = 0; i < SHORTCUTS.length; i++) {
                int idx = Sections.indexOf(SHORTCUTS[i]);
                if (idx < 0) continue;
                views.setTextViewText(LABEL_IDS[i], Sections.ALL[idx].name);
                if (layout == R.layout.widget_radar_4x4) {
                    views.setTextViewText(DESC_IDS[i], Sections.ALL[idx].desc);
                }
                views.setOnClickPendingIntent(BUTTON_IDS[i],
                        openPendingIntent(context, SHORTCUTS[i], 20 + i));
            }
        }
        manager.updateAppWidget(widgetId, views);
    }

    private static PendingIntent openPendingIntent(Context context,
            String target, int requestCode) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.setAction("pl.marecki.panelnazywo.action.OPEN_SECTION");
        intent.putExtra(EXTRA_OPEN_SECTION, target);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---- odswiezanie co minute (bez wybudzania telefonu) ----

    private static PendingIntent tickPendingIntent(Context context) {
        Intent intent = new Intent(context, RadarWidgetProvider.class);
        intent.setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(context, 100, intent,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void scheduleNextTick(Context context) {
        try {
            if (!anyWidgetIds(context)) return;
            AlarmManager am = (AlarmManager)
                    context.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            long now = System.currentTimeMillis();
            long nextMinute = (now / 60000L + 1) * 60000L + 500L;
            // RTC bez WAKEUP: nie budzi telefonu, w doze moze sie opoznic
            // (godzina i tak jest poprawna dzieki TextClock)
            am.setAndAllowWhileIdle(AlarmManager.RTC, nextMinute,
                    tickPendingIntent(context));
        } catch (Exception ignored) {
        }
    }

    // ---- miejscowosc z ostatniej znanej pozycji (bez ciaglego GPS) ----

    private static boolean hasLocationPermission(Context context) {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED
                || context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
    }

    private static void refreshPlace(Context context) {
        if (!hasLocationPermission(context)) return;
        LocationManager lm = (LocationManager)
                context.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        Location best = null;
        for (String prov : new String[]{LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(prov);
                if (l != null && (best == null || l.getTime() > best.getTime()))
                    best = l;
            } catch (Exception ignored) {
            }
        }
        if (best == null) return;
        SharedPreferences prefs =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String cached = prefs.getString(KEY_PLACE, null);
        if (cached != null && !cached.isEmpty()
                && prefs.contains(KEY_PLACE_LAT)) {
            float[] d = new float[1];
            Location.distanceBetween(
                    prefs.getFloat(KEY_PLACE_LAT, 0f),
                    prefs.getFloat(KEY_PLACE_LON, 0f),
                    best.getLatitude(), best.getLongitude(), d);
            if (d[0] < 3000f) return; // ta sama okolica
        }
        String name = reverseGeocode(context,
                best.getLatitude(), best.getLongitude());
        if (name == null || name.trim().isEmpty()) return;
        prefs.edit()
                .putString(KEY_PLACE,
                        name.trim().toUpperCase(new Locale("pl", "PL")))
                .putFloat(KEY_PLACE_LAT, (float) best.getLatitude())
                .putFloat(KEY_PLACE_LON, (float) best.getLongitude())
                .apply();
        updateAll(context);
    }

    private static String reverseGeocode(Context context, double lat, double lon) {
        // 1) Android Geocoder
        try {
            if (Geocoder.isPresent()) {
                Geocoder g = new Geocoder(context, new Locale("pl", "PL"));
                java.util.List<Address> list = g.getFromLocation(lat, lon, 1);
                if (list != null && !list.isEmpty()) {
                    Address a = list.get(0);
                    String n = a.getLocality();
                    if (n == null) n = a.getSubAdminArea();
                    if (n == null) n = a.getAdminArea();
                    if (n != null && !n.trim().isEmpty()) return n;
                }
            }
        } catch (Exception ignored) {
        }
        // 2) awaryjnie Nominatim (OSM), po polsku - jak w MainActivity
        try {
            String url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=10"
                    + "&accept-language=pl&lat=" + lat + "&lon=" + lon;
            java.net.HttpURLConnection c =
                    (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", "RadarMareckiego/7.14 (+https://muse.ai)");
            if (c.getResponseCode() == 200) {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                org.json.JSONObject addr =
                        new org.json.JSONObject(out.toString("UTF-8")).optJSONObject("address");
                if (addr != null) {
                    for (String k : new String[]{"city", "town", "village",
                            "municipality", "county", "state"}) {
                        String v = addr.optString(k, "");
                        if (!v.isEmpty()) return v;
                    }
                }
            }
            c.disconnect();
        } catch (Exception ignored) {
        }
        return null;
    }
}

/** Widget 4x1: waski pasek - orzel, nazwa, miejscowosc i zegar. */
class RadarWidgetProvider4x1 extends RadarWidgetProvider { }

/** Widget 4x3: pasek i wieksze kafelki 2x2. */
class RadarWidgetProvider4x3 extends RadarWidgetProvider { }

/** Widget 4x4: pasek i duze kafelki 2x2 z podtytulami dzialow. */
class RadarWidgetProvider4x4 extends RadarWidgetProvider { }
