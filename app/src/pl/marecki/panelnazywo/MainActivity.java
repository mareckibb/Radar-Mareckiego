package pl.marecki.panelnazywo;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.ViewOutlineProvider;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.GeolocationPermissions;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public class MainActivity extends Activity {

    // Dzialy aplikacji: jedna wspolna lista (Sections.ALL) - z niej
    // budowane sa zakladki gornego paska, menu, kafelki ekranu
    // glownego i opcje ustawienia "Ekran startowy". Nowy dzial
    // dopisuje sie tylko w Sections.java.
    // Styl taktyczny (wybor Mareckiego): oliwkowo-grafitowe panele,
    // bursztynowe ramki i akcenty, ciepla biel, stonowane opisy.
    private static final int BG = 0xFF11130E;
    private static final int CARD = 0xFF1B1E16;
    private static final int ACTIVE_FILL = 0xFF332A18;
    private static final int AMBER = 0xFFE8A33D;
    private static final int BORDER = 0xFF5C5236;
    private static final int TEXT_MAIN = 0xFFF0EBDB;
    private static final int TEXT_DIM = 0xFFA8A794;
    private static final String PREFS = "panel";
    private static final String KEY_MAP = "last_map";
    private static final int REQ_LOCATION = 42;

    private WebView web;
    private View homeView;
    private ScrollView settingsView;
    private int settingsReturn = -1;
    private final java.util.List<Runnable> setRefresh = new java.util.ArrayList<>();
    private FrameLayout drawer;
    private TextView homeClock;
    private TextView homeCoords;
    private TextView homePlace;
    private TextView homeStatus;
    private TextView homeMonCoords;
    private boolean homePortrait;
    private int lastOrientation;
    private RadarView homeRadar;
    private Button[] drawerItems;
    private int[] drawerSection; // -1 = ekran glowny, inaczej indeks w Sections.ALL
    private int loadedIdx = -2;
    private Button[] buttons;
    private LinearLayout bottomBar;
    private Button[] bottomItems;
    private HorizontalScrollView topScroll;
    private LinearLayout topBar;
    private Button barShowBtn;
    // Gorny pasek zakladek jest DOMYSLNIE UKRYTY we wszystkich dzialach
    // i na ekranie glownym. Rozwija go tylko reczne klikniecie przycisku
    // menu; zadne wejscie na dzial, restart, odswiezenie ani obrot ekranu
    // nie rozwija go samo. Stan nie jest pamietany miedzy uruchomieniami.
    private boolean barExpanded = false;
    // Otwarty panel strony MAPA (karta samolotu/statku, wyszukiwarka,
    // status) chowa plywajacy przycisk menu, zeby nie nachodzil na
    // karte i nie zaslanial jej przycisku zamykania X.
    private boolean webPanelOpen = false;
    private boolean navFullscreen = false;
    private TextView clock;
    private TextView note;
    private ProgressBar progress;
    private int current = -1; // -1 ekran glowny, -2 ustawienia, >=0 indeks dzialu
    private volatile String placeName = "TWOJA LOKALIZACJA";
    private LocationManager locationManager;
    private double geoLat = Double.NaN, geoLon = Double.NaN;
    private final LocationListener locListener = new LocationListener() {
        @Override public void onLocationChanged(Location loc) { onPlaceLocation(loc); }
        @Override public void onStatusChanged(String p, int st, Bundle e) { }
        @Override public void onProviderEnabled(String p) { }
        @Override public void onProviderDisabled(String p) { }
    };
    private final Handler handler = new Handler(Looper.getMainLooper());
    // Automatyczne zwijanie RECZNIE rozwinietego gornego paska po
    // bezczynnosci (ustawienie w ustawieniach). Nigdy go nie rozwija.
    private static final long BAR_AUTO_COLLAPSE_MS = 6000L;
    private final Runnable barAutoCollapse = () -> {
        if (canAutoCollapseBar()) {
            barExpanded = false;
            applyBarVisibility();
            notifyWebResize();
        }
    };
    private android.speech.tts.TextToSpeech tts;
    private volatile boolean ttsReady = false;
    private volatile boolean navActive = false;
    private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            String t = fmt.format(new Date());
            String label = clockLabelText();
            String text = label.isEmpty() ? t : t + "  " + label;
            clock.setText(text);
            if (homeClock != null) {
                homeClock.setText(t);
                homePlace.setText(placeName);
                homeCoords.setText(homeCoordsText());
                homeStatus.setText(placeName + "  •  " + t);
                if (homeMonCoords != null) homeMonCoords.setText(homeMonCoordsText());
            }
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        fmt.setTimeZone(TimeZone.getTimeZone("Europe/Warsaw"));

        // ---- uklad: pasek + notka + postep + WebView ----
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout bar = new LinearLayout(this);
        topBar = bar;
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(2));
        bar.setBackgroundColor(BG);

        Button menuBtn = new Button(this);
        setIconOnly(menuBtn, "menu", 22, AMBER);
        menuBtn.setContentDescription("Menu");
        menuBtn.setBackground(makeBg(CARD, AMBER, 1));
        menuBtn.setMinWidth(0);
        menuBtn.setMinimumWidth(0);
        menuBtn.setPadding(dp(12), dp(2), dp(12), dp(2));
        LinearLayout.LayoutParams menuLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        menuLp.setMargins(0, 0, dp(6), 0);
        menuBtn.setLayoutParams(menuLp);
        menuBtn.setOnClickListener(v -> setDrawer(true));
        bar.addView(menuBtn);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        topScroll = scroll;
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(true);
        scroll.setPadding(0, 0, dp(4), 0);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        buttons = new Button[Sections.ALL.length];
        for (int i = 0; i < Sections.ALL.length; i++) {
            if (!Sections.ALL[i].inTopBar) continue;
            final int idx = i;
            Button b = new Button(this);
            b.setText(Sections.ALL[i].name);
            setIcon(b, Sections.ALL[i].icon, 16, TEXT_DIM);
            b.setTextSize(13);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setAllCaps(false);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(dp(11), dp(6), dp(14), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(3), 0, dp(3), 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> loadMap(idx));
            buttons[i] = b;
            row.addView(b);
        }
        scroll.addView(row);
        bar.addView(scroll, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button refresh = new Button(this);
        setIconOnly(refresh, "refresh", 20, TEXT_DIM);
        refresh.setContentDescription("Odśwież");
        refresh.setBackground(makeBg(CARD, BORDER, 1));
        refresh.setMinWidth(0);
        refresh.setMinimumWidth(0);
        refresh.setPadding(0, 0, 0, 0);
        refresh.setOnClickListener(v -> { if (web != null) web.reload(); });
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(
                dp(44), dp(44));
        refreshLp.setMargins(dp(6), 0, 0, 0);
        refresh.setLayoutParams(refreshLp);
        bar.addView(refresh);

        Button collapseBtn = new Button(this);
        setIconOnly(collapseBtn, "chev-up", 20, TEXT_DIM);
        collapseBtn.setBackground(makeBg(CARD, BORDER, 1));
        collapseBtn.setMinWidth(0);
        collapseBtn.setMinimumWidth(0);
        collapseBtn.setPadding(0, 0, 0, 0);
        collapseBtn.setContentDescription("Zwiń menu");
        LinearLayout.LayoutParams collapseLp = new LinearLayout.LayoutParams(
                dp(44), dp(44));
        collapseLp.setMargins(dp(6), 0, 0, 0);
        collapseBtn.setLayoutParams(collapseLp);
        collapseBtn.setOnClickListener(v -> setBarCollapsed(true));
        bar.addView(collapseBtn);
        root.addView(bar);

        clock = new TextView(this);
        clock.setTextColor(AMBER);
        clock.setTextSize(12);
        clock.setTypeface(Typeface.MONOSPACE);
        clock.setLetterSpacing(0.08f);
        clock.setGravity(Gravity.END);
        clock.setPadding(dp(12), 0, dp(12), dp(2));
        root.addView(clock);

        note = new TextView(this);
        note.setText("PERUN to projekt obywatelski — nie zastępuje alertów RCB.");
        note.setTextColor(AMBER);
        note.setTextSize(11);
        note.setGravity(Gravity.CENTER);
        note.setPadding(dp(8), 0, dp(8), dp(4));
        root.addView(note);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(AMBER));
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        FrameLayout content = new FrameLayout(this);
        web = new WebView(this);
        web.setBackgroundColor(BG);
        content.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        homeView = buildHome();
        content.addView(homeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        settingsView = buildSettings();
        settingsView.setVisibility(View.GONE);
        content.addView(settingsView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // zwiniety gorny pasek: maly okragly przycisk w rogu ekranu
        barShowBtn = new Button(this);
        setIconOnly(barShowBtn, "menu", 22, AMBER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.RECTANGLE);
        circle.setCornerRadius(dp(8));
        circle.setColor(0xE61B1E16);
        circle.setStroke(dp(1), AMBER);
        barShowBtn.setBackground(circle);
        barShowBtn.setMinWidth(0);
        barShowBtn.setMinimumWidth(0);
        barShowBtn.setMinHeight(0);
        barShowBtn.setMinimumHeight(0);
        barShowBtn.setPadding(0, 0, 0, 0);
        barShowBtn.setContentDescription("Pokaż menu");
        barShowBtn.setVisibility(View.GONE);
        barShowBtn.setOnClickListener(v -> expandBar());
        FrameLayout.LayoutParams showLp = new FrameLayout.LayoutParams(dp(46), dp(46));
        showLp.gravity = Gravity.TOP | Gravity.END;
        showLp.setMargins(0, dp(8), dp(8), 0);
        content.addView(barShowBtn, showLp);
        drawer = buildDrawer();
        drawer.setVisibility(View.GONE);
        content.addView(drawer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // Dolny pasek na WSZYSTKICH zakladkach (nie tylko ekran glowny):
        // jest czescia glownego ukladu, wiec tresc dzialow dostaje
        // wysokosc pomniejszona o pasek i nic nie jest pod nim ukryte.
        bottomBar = buildBottomBar();
        root.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        applyKeepScreenOn();

        // ---- WebView ----
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setGeolocationEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new NetBridge(), "PanelNet");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                syncCurrentWithUrl(url);
            }
            @Override
            public void doUpdateVisitedHistory(WebView view, String url,
                    boolean isReload) {
                // Wstecz/naprzod w historii jednej WebView potrafi wrocic
                // do strony innego dzialu - wskaznik aktywnego dzialu ma
                // zawsze zgadzac sie z trescia na ekranie.
                syncCurrentWithUrl(url);
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    return false; // laduj w tej samej WebView
                }
                return true; // inne schematy ignoruj
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin,
                    GeolocationPermissions.Callback callback) {
                boolean granted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED
                        || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
                callback.invoke(origin, granted, false);
            }
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                    Message resultMsg) {
                // target=_blank / window.open -> ta sama WebView
                WebView.HitTestResult result = view.getHitTestResult();
                String url = result != null ? result.getExtra() : null;
                if (url != null) {
                    view.loadUrl(url);
                    return true;
                }
                WebView transport = new WebView(MainActivity.this);
                transport.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                        web.loadUrl(r.getUrl().toString());
                        return true;
                    }
                });
                WebView.WebViewTransport t = (WebView.WebViewTransport) resultMsg.obj;
                t.setWebView(transport);
                resultMsg.sendToTarget();
                return true;
            }
        });

        // ---- uprawnienie lokalizacji (dla PERUN-a) ----
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
        }

        if ("location".equals(prefs().getString("set_clock_label", "location")))
            startPlaceUpdates();

        // ostatnia rozpoznana miejscowosc (wspolna z widgetem)
        String cachedPlace = prefs().getString(RadarWidgetProvider.KEY_PLACE, null);
        if (cachedPlace != null && !cachedPlace.isEmpty()) {
            placeName = cachedPlace;
            if (prefs().contains(RadarWidgetProvider.KEY_PLACE_LAT)) {
                geoLat = prefs().getFloat(RadarWidgetProvider.KEY_PLACE_LAT, 0f);
                geoLon = prefs().getFloat(RadarWidgetProvider.KEY_PLACE_LON, 0f);
            }
        }

        // ---- ekran startowy z ustawien ----
        // Gorny pasek startuje ukryty (barExpanded=false) niezaleznie od
        // ekranu startowego i ustawien - rozwija go tylko przycisk menu.
        SharedPreferences prefs = prefs();
        String widgetTarget = consumeOpenSectionExtra(getIntent());
        {
            if (widgetTarget != null) {
                // otwarcie z widgetu: od razu wskazany dzial / ekran glowny
                prefs.edit().putBoolean("home_seen_v34", true).apply();
                openWidgetTarget(widgetTarget);
            } else if (!prefs.getBoolean("home_seen_v34", false)) {
                // pierwsze uruchomienie po aktualizacji: pokaz indeks
                prefs.edit().putBoolean("home_seen_v34", true).apply();
                showHome();
            } else {
                openStartScreen(prefs.getString("set_start_screen", "last"));
            }
        }

        handler.post(tick);
    }

    // ---- otwarcie dzialu z widgetu (deep link przez intent extra) ----
    private String consumeOpenSectionExtra(Intent intent) {
        if (intent == null) return null;
        String target = intent.getStringExtra(
                RadarWidgetProvider.EXTRA_OPEN_SECTION);
        if (target != null)
            intent.removeExtra(RadarWidgetProvider.EXTRA_OPEN_SECTION);
        return target;
    }

    private void openWidgetTarget(String target) {
        if ("home".equals(target)) {
            showHome();
        } else {
            // id dzialu z Sections.ALL; nieznane id -> ekran glowny
            openSection(Sections.indexOf(target));
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String target = consumeOpenSectionExtra(intent);
        if (target != null) openWidgetTarget(target);
    }


    // ---- podpis zegara: biezaca miejscowosc zamiast stolicy ----
    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void startPlaceUpdates() {
        if (!hasLocationPermission()) return; // podpis zostaje "TWOJA LOKALIZACJA"
        try {
            if (locationManager == null)
                locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (locationManager == null) return;
            Location best = null;
            for (String prov : new String[]{LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                try {
                    Location l = locationManager.getLastKnownLocation(prov);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (Exception ignored) { }
            }
            if (best != null) onPlaceLocation(best);
            // rzadkie aktualizacje: co minute i po przesunieciu o 3 km
            for (String prov : new String[]{LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER}) {
                try {
                    if (locationManager.isProviderEnabled(prov))
                        locationManager.requestLocationUpdates(prov, 60000L, 3000f, locListener);
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
    }

    private void onPlaceLocation(final Location loc) {
        if (loc == null) return;
        if (!Double.isNaN(geoLat)) {
            float[] d = new float[1];
            Location.distanceBetween(geoLat, geoLon, loc.getLatitude(), loc.getLongitude(), d);
            if (d[0] < 3000f) return; // ta sama okolica, nie geokoduj ponownie
        }
        geoLat = loc.getLatitude();
        geoLon = loc.getLongitude();
        new Thread(() -> {
            String name = reverseGeocode(loc.getLatitude(), loc.getLongitude());
            if (name != null && !name.trim().isEmpty()) {
                placeName = name.trim().toUpperCase(new Locale("pl", "PL"));
                // wspolny zapis z widgetem ekranu glownego
                prefs().edit()
                        .putString(RadarWidgetProvider.KEY_PLACE, placeName)
                        .putFloat(RadarWidgetProvider.KEY_PLACE_LAT,
                                (float) loc.getLatitude())
                        .putFloat(RadarWidgetProvider.KEY_PLACE_LON,
                                (float) loc.getLongitude())
                        .apply();
            }
        }).start();
    }

    private String reverseGeocode(double lat, double lon) {
        // 1) Android Geocoder
        try {
            if (Geocoder.isPresent()) {
                Geocoder g = new Geocoder(this, new Locale("pl", "PL"));
                java.util.List<Address> list = g.getFromLocation(lat, lon, 1);
                if (list != null && !list.isEmpty()) {
                    Address a = list.get(0);
                    String n = a.getLocality();
                    if (n == null) n = a.getSubAdminArea();
                    if (n == null) n = a.getAdminArea();
                    if (n != null && !n.trim().isEmpty()) return n;
                }
            }
        } catch (Exception ignored) { }
        // 2) awaryjnie Nominatim (OSM), po polsku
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
        } catch (Exception ignored) { }
        return null;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION
                && "location".equals(prefs().getString("set_clock_label", "location")))
            startPlaceUpdates();
    }


    // Rotacja: w nawigacji ekran obraca sie za telefonem (pion i poziom,
    // takze na pelnym ekranie); poza nia orientacja jak dotad (systemowa).
    private void applyOrientationForCurrent() {
        setRequestedOrientation(current == Sections.indexOf("nawigacja")
                ? ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    // Zwijany gorny pasek: zakladki, zegar i notka chowaja sie do malego
    // przycisku menu w rogu. Pasek jest domyslnie ukryty wszedzie;
    // rozwija go wylacznie reczne klikniecie przycisku menu, a wybor
    // dzialu, przycisk zwijania albo bezczynnosc (jesli wlaczone
    // w ustawieniach) zwijaja go z powrotem. Osobna rzecz niz pelny
    // ekran nawigacji (ten chowa tez przycisk).
    private void setBarCollapsed(boolean collapsed) {
        barExpanded = !collapsed;
        cancelBarAutoCollapse();
        applyBarVisibility();
        notifyWebResize();
        if (!collapsed) scheduleBarAutoCollapse();
    }

    // Rozwiniecie przyciskiem menu - jedyny sposob pokazania paska.
    private void expandBar() {
        setBarCollapsed(false);
        refreshTopButtons(current);
        refreshDrawerHighlight();
    }

    private boolean barEffectivelyCollapsed() {
        return !barExpanded;
    }

    private boolean autoCollapseEnabled() {
        return prefs().getBoolean("set_bar_auto_collapse", true);
    }

    // Automatycznie zwijamy tylko recznie rozwiniety pasek, nie przy
    // otwartym menu bocznym i nie na pelnym ekranie nawigacji.
    private boolean canAutoCollapseBar() {
        return autoCollapseEnabled() && barExpanded && !navFullscreen
                && (drawer == null || drawer.getVisibility() != View.VISIBLE);
    }

    private void scheduleBarAutoCollapse() {
        cancelBarAutoCollapse();
        if (canAutoCollapseBar())
            handler.postDelayed(barAutoCollapse, BAR_AUTO_COLLAPSE_MS);
    }

    private void cancelBarAutoCollapse() {
        handler.removeCallbacks(barAutoCollapse);
    }

    // Dotkniecie paska (zakladki, przewijanie zakladek, zegar) resetuje
    // licznik automatycznego zwijania.
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if ((ev.getActionMasked() == MotionEvent.ACTION_DOWN
                || ev.getActionMasked() == MotionEvent.ACTION_MOVE)
                && !barEffectivelyCollapsed() && !navFullscreen
                && topBar != null && topBar.getVisibility() == View.VISIBLE) {
            int[] loc = new int[2];
            topBar.getLocationOnScreen(loc);
            float x = ev.getRawX(), y = ev.getRawY();
            boolean onBar = x >= loc[0] && x < loc[0] + topBar.getWidth()
                    && y >= loc[1] && y < loc[1] + topBar.getHeight();
            if (!onBar && clock != null && clock.getVisibility() == View.VISIBLE) {
                clock.getLocationOnScreen(loc);
                onBar = x >= loc[0] && x < loc[0] + clock.getWidth()
                        && y >= loc[1] && y < loc[1] + clock.getHeight();
            }
            if (onBar) scheduleBarAutoCollapse();
        }
        return super.dispatchTouchEvent(ev);
    }

    // Tresc dostaje wiecej/mniej miejsca - kaz mapie dopasowac rozmiar.
    private void notifyWebResize() {
        if (web != null) {
            handler.postDelayed(() -> {
                if (web != null) web.evaluateJavascript(
                        "window.__onRotate && window.__onRotate();"
                                + "window.dispatchEvent(new Event('resize'))", null);
            }, 60);
        }
    }

    private void applyBarVisibility() {
        boolean showBar = !barEffectivelyCollapsed() && !navFullscreen;
        if (topBar != null) topBar.setVisibility(showBar ? View.VISIBLE : View.GONE);
        if (clock != null) clock.setVisibility(showBar ? View.VISIBLE : View.GONE);
        if (note != null)
            note.setVisibility(showBar && current == Sections.indexOf("perun")
                    ? View.VISIBLE : View.GONE);
        if (barShowBtn != null) {
            // Na ekranie glownym przycisk menu jest w naglowku, wiec
            // plywajacy przycisk zwinietego paska tam nie wyswietlamy.
            barShowBtn.setVisibility(barEffectivelyCollapsed() && !navFullscreen
                    && !webPanelOpen && current != -1
                    ? View.VISIBLE : View.GONE);
            updateBarShowBtnPosition();
        }
        refreshBottomBar();
    }

    // Przycisk zwinietego paska w prawym gornym rogu, ale tak, zeby nie
    // zaslanial przyciskow map: na MAPA pod lupka i celownikiem,
    // w KAMERACH pod wyszukiwarka, w nawigacji w pionie podczas jazdy
    // pod banerem manewru (w poziomie baner jest z lewej, rog wolny).
    private void updateBarShowBtnPosition() {
        if (barShowBtn == null) return;
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        int topDp = 8;
        if (current == Sections.indexOf("map")) {
            topDp = 174; // MAPA: pod lupka (70) i celownikiem (122)
        } else if (current == Sections.indexOf("kamery")) {
            topDp = 72; // KAMERY: pod przyklejonym polem wyszukiwania
        } else if (current == Sections.indexOf("nawigacja")
                && !landscape && navActive) {
            topDp = 124; // nawigacja w pionie: pod banerem manewru
        }
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) barShowBtn.getLayoutParams();
        if (lp != null) {
            int rightDp = 8;
            if (lp.topMargin != dp(topDp) || lp.rightMargin != dp(rightDp)) {
                lp.topMargin = dp(topDp);
                lp.rightMargin = dp(rightDp);
                barShowBtn.setLayoutParams(lp);
            }
        }
    }

    // Pelny ekran nawigacji: chowa gorny pasek aplikacji (menu, zakladki,
    // zegar) i paski systemowe Androida (immersive); mapa na caly ekran.
    private void setNavFullscreen(boolean on, boolean notifyJs) {
        if (on && current != Sections.indexOf("nawigacja")) return;
        navFullscreen = on;
        if (on) { barExpanded = false; cancelBarAutoCollapse(); }
        else scheduleBarAutoCollapse();
        applyBarVisibility();
        if (progress != null && on) progress.setVisibility(View.GONE);
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
        applySystemBars();
        if (notifyJs && web != null) {
            web.evaluateJavascript("window.__setFullscreenState && "
                    + "window.__setFullscreenState(" + on + ")", null);
        }
    }

    private void applySystemBars() {
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(!navFullscreen);
            WindowInsetsController c = decor.getWindowInsetsController();
            if (c != null) {
                if (navFullscreen) {
                    c.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    c.hide(WindowInsets.Type.systemBars());
                } else {
                    c.show(WindowInsets.Type.systemBars());
                }
            }
        } else if (navFullscreen) {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        } else {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && navFullscreen) applySystemBars();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // po obrocie paski systemowe potrafia wrocic - schowaj je znowu,
        // a stronie nawigacji kaz dopasowac mape do nowego rozmiaru
        if (navFullscreen) applySystemBars();
        // Ekran glowny budowany jest pod orientacje (w pionie mniejszy
        // radar i napis panelu MONITORING), wiec po obrocie przebuduj go.
        if (newConfig.orientation != lastOrientation
                && newConfig.orientation != Configuration.ORIENTATION_UNDEFINED
                && homeView != null && homeView.getParent() instanceof ViewGroup) {
            lastOrientation = newConfig.orientation;
            ViewGroup parent = (ViewGroup) homeView.getParent();
            int index = parent.indexOfChild(homeView);
            parent.removeView(homeView);
            homeView = buildHome();
            homeView.setVisibility(current == -1 ? View.VISIBLE : View.GONE);
            parent.addView(homeView, index, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        updateBarShowBtnPosition();
        if (web != null) {
            web.evaluateJavascript("window.__onRotate && window.__onRotate()", null);
        }
    }

    // Otwarcie dzialu z listy Sections.ALL (dzial bez URL = natywny,
    // np. Ustawienia).
    private void openSection(int idx) {
        if (idx < 0 || idx >= Sections.ALL.length) {
            showHome();
        } else if (Sections.ALL[idx].url == null) {
            showSettings();
        } else {
            loadMap(idx);
        }
    }

    // Ekran startowy z ustawien: "home" = ekran glowny, "last" = ostatnia
    // zakladka, kazda inna wartosc to id dzialu z Sections.ALL (w tym
    // "map" = MAPA, wartosc sprzed v5.0).
    private void openStartScreen(String start) {
        if ("home".equals(start)) {
            showHome();
        } else if ("last".equals(start)) {
            String lastId = prefs().getString("last_section_id", null);
            if ("home".equals(lastId)) {
                showHome();
                return;
            }
            int idx = Sections.indexOf(lastId);
            if (idx >= 0 && Sections.ALL[idx].url != null) {
                loadMap(idx);
                return;
            }
            // zapas: stary zapis indeksu zakladki (sprzed v5.0)
            int last = prefs().getInt(KEY_MAP, -1);
            if (last >= 0 && last < Sections.ALL.length
                    && Sections.ALL[last].url != null) {
                loadMap(last);
            } else {
                showHome();
            }
        } else {
            openSection(Sections.indexOf(start));
        }
    }

    private void refreshTopButtons(int activeIdx) {
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i] == null) continue; // dzial spoza gornego paska
            if (i == activeIdx) {
                buttons[i].setBackground(makeBg(ACTIVE_FILL,
                        Sections.ALL[i].accent, 1));
                buttons[i].setTextColor(AMBER);
                setIcon(buttons[i], Sections.ALL[i].icon, 16, AMBER);
            } else {
                buttons[i].setBackground(makeBg(CARD, 0xFF3D3A2C, 1));
                buttons[i].setTextColor(TEXT_DIM);
                setIcon(buttons[i], Sections.ALL[i].icon, 16, TEXT_DIM);
            }
        }
        scrollActiveTabIntoView(activeIdx);
    }

    // Aktywna zakladka ma byc widoczna w przewijanym pasku.
    private void scrollActiveTabIntoView(final int idx) {
        if (topScroll == null || idx < 0 || idx >= buttons.length
                || buttons[idx] == null) return;
        topScroll.post(() -> {
            if (buttons[idx] == null || topBar == null
                    || topBar.getVisibility() != View.VISIBLE) return;
            int x = buttons[idx].getLeft() - dp(48);
            topScroll.smoothScrollTo(Math.max(0, x), 0);
        });
    }

    // Ktory dzial pokazuje dany adres WebView (-1 = nie wiadomo, np.
    // kamera otwarta z KAMER albo link zewnetrzny - wtedy dzial zostaje).
    private int sectionIndexForUrl(String url) {
        if (url == null) return -1;
        String u = url.toLowerCase(Locale.ROOT);
        int cut = u.length();
        int q = u.indexOf('?'); if (q >= 0) cut = Math.min(cut, q);
        int h = u.indexOf('#'); if (h >= 0) cut = Math.min(cut, h);
        u = u.substring(0, cut);
        // dzialy lokalne: pliki z assets
        if (u.endsWith("/mapa.html")) return Sections.indexOf("map");
        if (u.endsWith("/kamery.html")) return Sections.indexOf("kamery");
        if (u.endsWith("/nawigacja.html"))
            return Sections.indexOf("nawigacja");
        if (u.endsWith("/pogoda.html")) return Sections.indexOf("pogoda");
        String host = null;
        try { host = android.net.Uri.parse(url).getHost(); }
        catch (Exception ignored) { }
        if (host == null) return -1;
        host = host.toLowerCase(Locale.ROOT);
        // aliasy: strona logowania Ruhavik i adresy glowne serwisow
        if (host.equals("login.gurtam.space")
                || host.equals("ruhavik.gurtam.space"))
            return Sections.indexOf("ruhavik");
        if (host.equals("adsbexchange.com")
                || host.endsWith(".adsbexchange.com"))
            return Sections.indexOf("ads-b");
        if (host.equals("perunsys.pl") || host.endsWith(".perunsys.pl"))
            return Sections.indexOf("perun");
        if (host.equals("gddkia.gov.pl") || host.endsWith(".gddkia.gov.pl"))
            return Sections.indexOf("gddkia");
        if (host.equals("osirisai.live") || host.endsWith(".osirisai.live"))
            return Sections.indexOf("osiris");
        // ogolnie: host dzialu z Sections.ALL (nowy dzial dziala sam)
        for (int i = 0; i < Sections.ALL.length; i++) {
            String secUrl = Sections.ALL[i].url;
            if (secUrl == null || !secUrl.startsWith("http")) continue;
            String secHost = null;
            try { secHost = android.net.Uri.parse(secUrl).getHost(); }
            catch (Exception ignored) { }
            if (secHost != null && (host.equals(secHost.toLowerCase(Locale.ROOT))
                    || host.endsWith("." + secHost.toLowerCase(Locale.ROOT))))
                return i;
        }
        return -1;
    }

    // Tresc WebView jest zrodlem prawdy o aktywnym dziale: po cofnieciu
    // historii do strony innego dzialu (np. z NAWIGACJI z powrotem na
    // RUHAVIK) podswietlenie, menu i zapis ostatniej zakladki maja
    // podazac za trescia, inaczej ponowne klikniecie dzialu nie ladowalo
    // strony (loadedIdx zgadzal sie z kliknietym dzialem, tresc nie).
    private void syncCurrentWithUrl(String url) {
        if (current < 0) return; // ekran glowny/ustawienia nad WebView
        int idx = sectionIndexForUrl(url);
        if (idx < 0) return; // link zewnetrzny w ramach dzialu
        if (idx == current) {
            loadedIdx = idx;
            return;
        }
        if (idx != Sections.indexOf("nawigacja") && navFullscreen)
            setNavFullscreen(false, true);
        current = idx;
        loadedIdx = idx;
        webPanelOpen = false;
        barExpanded = false; // zmiana dzialu nie rozwija paska
        applyOrientationForCurrent();
        prefs().edit().putInt(KEY_MAP, idx)
                .putString("last_section_id", Sections.ALL[idx].id).apply();
        refreshTopButtons(idx);
        refreshDrawerHighlight();
        applyBarVisibility();
        scheduleBarAutoCollapse();
    }

    private void loadMap(int idx) { loadMap(idx, true); }

    private void loadMap(int idx, boolean resetLayers) {
        if (idx != Sections.indexOf("nawigacja") && navFullscreen)
            setNavFullscreen(false, true);
        current = idx;
        webPanelOpen = false;
        if (idx == Sections.indexOf("pogoda")) startPlaceUpdates();
        // Wejscie na dzial (takze wybor z rozwinietego paska) zwija
        // pasek - bez potrzeby nie rozwijamy go w zadnym dziale.
        barExpanded = false;
        applyOrientationForCurrent();
        setDrawer(false);
        prefs().edit().putInt(KEY_MAP, idx)
                .putString("last_section_id", Sections.ALL[idx].id).apply();
        refreshTopButtons(idx);
        refreshDrawerHighlight();
        applyBarVisibility();
        scheduleBarAutoCollapse();
        homeView.setVisibility(View.GONE);
        settingsView.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        // Nie ufamy samemu loadedIdx: historia WebView (Wstecz) mogla
        // zostawic na ekranie strone innego dzialu przy loadedIdx
        // rownym kliknietemu - wtedy tresc MUSI sie przeladowac.
        int contentIdx = sectionIndexForUrl(web.getUrl());
        if (loadedIdx != idx || (contentIdx >= 0 && contentIdx != idx)) {
            loadedIdx = idx;
            web.loadUrl(Sections.ALL[idx].url);
        } else if (idx == Sections.indexOf("map") && resetLayers) {
            // MAPA zostala w pamieci WebView (np. powrot z ekranu
            // glownego): przy kazdym wejsciu warstwy wracaja do ustawien
            // startowych (domyslnie wszystkie odznaczone)
            web.evaluateJavascript(
                    "window.__resetLayers && window.__resetLayers();"
                            + "window.__syncMenuBtn && window.__syncMenuBtn()",
                    null);
        }
    }

    private void showHome() {
        if (navFullscreen) setNavFullscreen(false, true);
        current = -1;
        webPanelOpen = false;
        // Ekran glowny: pasek ukryty jak wszedzie; rozwija go przycisk
        // menu w naglowku ekranu glownego.
        barExpanded = false;
        applyOrientationForCurrent();
        setDrawer(false);
        prefs().edit().putInt(KEY_MAP, -1)
                .putString("last_section_id", "home").apply();
        refreshTopButtons(-1);
        refreshDrawerHighlight();
        applyBarVisibility();
        scheduleBarAutoCollapse();
        web.setVisibility(View.GONE);
        settingsView.setVisibility(View.GONE);
        homeView.setVisibility(View.VISIBLE);
    }

    private void showSettings() {
        if (navFullscreen) setNavFullscreen(false, true);
        if (current != -2) settingsReturn = current;
        current = -2;
        webPanelOpen = false;
        // Ustawienia: pasek ukryty jak w kazdym dziale.
        barExpanded = false;
        applyOrientationForCurrent();
        setDrawer(false);
        refreshTopButtons(-1);
        refreshDrawerHighlight();
        applyBarVisibility();
        scheduleBarAutoCollapse();
        web.setVisibility(View.GONE);
        homeView.setVisibility(View.GONE);
        settingsView.setVisibility(View.VISIBLE);
        settingsView.scrollTo(0, 0);
    }

    private void backFromSettings() {
        if (settingsReturn >= 0) {
            // powrot bez resetu warstw: to nie jest nowe wejscie na mape
            loadMap(settingsReturn, false);
        } else {
            showHome();
        }
    }

    private void setDrawer(boolean open) {
        if (open) {
            if (web != null && current >= 0) syncCurrentWithUrl(web.getUrl());
            refreshDrawerHighlight();
        }
        if (drawer != null) drawer.setVisibility(open ? View.VISIBLE : View.GONE);
        // przy otwartym menu bocznym paska nie zwijamy; po zamknieciu
        // licznik bezczynnosci rusza od nowa
        if (open) cancelBarAutoCollapse(); else scheduleBarAutoCollapse();
    }

    private void refreshDrawerHighlight() {
        if (drawerItems == null) return;
        for (int i = 0; i < drawerItems.length; i++) {
            int sec = drawerSection[i]; // -1 = ekran glowny
            boolean active;
            int accent;
            if (sec < 0) {
                active = current == -1; accent = AMBER;
            } else if (Sections.ALL[sec].url == null) {
                active = current == -2; accent = Sections.ALL[sec].accent;
            } else {
                active = current == sec; accent = Sections.ALL[sec].accent;
            }
            drawerItems[i].setBackground(makeBg(active ? ACTIVE_FILL : CARD,
                    active ? accent : 0xFF3D3A2C, 1));
            drawerItems[i].setTextColor(active ? AMBER : TEXT_MAIN);
            setIcon(drawerItems[i],
                    sec < 0 ? "home" : Sections.ALL[sec].icon, 22,
                    active ? AMBER : TEXT_DIM);
        }
    }


    // Wspolrzedne telefonu na ekran glowny; bez pozycji sama miejscowosc.
    private String homeCoordsText() {
        if (Double.isNaN(geoLat) || Double.isNaN(geoLon)) return placeName;
        return String.format(Locale.US, "%.4f° %s  %.4f° %s",
                Math.abs(geoLat), geoLat >= 0 ? "N" : "S",
                Math.abs(geoLon), geoLon >= 0 ? "E" : "W");
    }

    // W pionie wspolrzedne w panelu MONITORING w dwoch liniach
    // (szerokosc / dlugosc), zeby "E" nie zostawalo samo w drugiej linii.
    private String homeMonCoordsText() {
        if (!homePortrait || Double.isNaN(geoLat) || Double.isNaN(geoLon)) {
            return homeCoordsText();
        }
        return String.format(Locale.US, "%.4f° %s\n%.4f° %s",
                Math.abs(geoLat), geoLat >= 0 ? "N" : "S",
                Math.abs(geoLon), geoLon >= 0 ? "E" : "W");
    }

    // Ekran glowny odwzorowany z makiety stylu 4 (taktyczny), ktora
    // Marecki pokazal i powiedzial "Ma wygladac tak": naglowek z
    // emblematem, pasek wspolrzednych/zegara/miejscowosci (prawdziwe
    // dane), panel MONITORING z rysowanym ekranem radaru, kafelki
    // dzialow z Sections.ALL i dolny pasek START/MAPA/POGODA/ALERTY/
    // USTAWIENIA. Z makiety wziety uklad i styl, bez wymyslonych
    // pomiarow (zadnych falszywych procentow sygnalu ani zasiegow).
    private View buildHome() {
        homePortrait = getResources().getConfiguration().orientation
                != Configuration.ORIENTATION_LANDSCAPE;
        lastOrientation = getResources().getConfiguration().orientation;
        LinearLayout rootHome = new LinearLayout(this);
        rootHome.setOrientation(LinearLayout.VERTICAL);
        rootHome.setBackgroundColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(12), dp(12), dp(10));
        scroll.addView(col);
        rootHome.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- naglowek: emblemat | tytul | menu (ustawienia sa na
        // dolnym pasku i w menu, przycisku zebatki tu nie ma) ----
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        ImageView emblem = new ImageView(this);
        emblem.setImageResource(R.drawable.emblem_eagle);
        emblem.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        emblemLp.setMargins(0, 0, dp(8), 0);
        head.addView(emblem, emblemLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        SpannableString titleText = new SpannableString("Radar Mareckiego");
        titleText.setSpan(new ForegroundColorSpan(TEXT_MAIN), 0, 5,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        titleText.setSpan(new ForegroundColorSpan(AMBER), 6,
                titleText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(titleText);
        title.setTextSize(23);
        title.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        title.setSingleLine(true);
        title.setAutoSizeTextTypeUniformWithConfiguration(14, 23, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        titleCol.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView titleSub = new TextView(this);
        titleSub.setText("TAKTYCZNY SYSTEM OPERACYJNY");
        titleSub.setTextColor(TEXT_DIM);
        titleSub.setTextSize(8.5f);
        titleSub.setSingleLine(true);
        titleSub.setAutoSizeTextTypeUniformWithConfiguration(6, 9, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        titleSub.setLetterSpacing(0.06f);
        titleCol.addView(titleSub, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        head.addView(titleCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button homeMenuBtn = new Button(this);
        setIconOnly(homeMenuBtn, "menu", 22, AMBER);
        homeMenuBtn.setBackground(makeBg(CARD, AMBER, 1));
        homeMenuBtn.setMinWidth(0);
        homeMenuBtn.setMinimumWidth(0);
        homeMenuBtn.setMinHeight(0);
        homeMenuBtn.setMinimumHeight(0);
        homeMenuBtn.setPadding(0, 0, 0, 0);
        homeMenuBtn.setContentDescription("Menu");
        homeMenuBtn.setOnClickListener(v -> expandBar());
        LinearLayout.LayoutParams hmLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        hmLp.setMargins(dp(6), 0, 0, 0);
        head.addView(homeMenuBtn, hmLp);

        col.addView(head);

        // ---- pasek: wspolrzedne / zegar warszawski / miejscowosc ----
        // Dwa wiersze, zeby nic nie bylo ucinane z "...".
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.VERTICAL);
        strip.setBackground(makeBg(CARD, BORDER, 1));
        strip.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        stripLp.setMargins(0, dp(10), 0, dp(10));
        strip.setLayoutParams(stripLp);

        homeCoords = new TextView(this);
        homeCoords.setTextColor(TEXT_DIM);
        homeCoords.setTextSize(12);
        homeCoords.setTypeface(Typeface.MONOSPACE);
        homeCoords.setGravity(Gravity.CENTER);
        homeCoords.setSingleLine(true);
        homeCoords.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        setIcon(homeCoords, "pin", 14, AMBER);
        strip.addView(homeCoords, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout stripRow = new LinearLayout(this);
        stripRow.setOrientation(LinearLayout.HORIZONTAL);
        stripRow.setGravity(Gravity.CENTER_VERTICAL);
        stripRow.setPadding(0, dp(2), 0, 0);
        homeClock = new TextView(this);
        homeClock.setTextColor(TEXT_MAIN);
        homeClock.setTextSize(15);
        homeClock.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        stripRow.addView(homeClock);
        homePlace = new TextView(this);
        homePlace.setTextColor(AMBER);
        homePlace.setTextSize(12);
        homePlace.setTypeface(Typeface.DEFAULT_BOLD);
        homePlace.setLetterSpacing(0.05f);
        homePlace.setSingleLine(true);
        fitText(homePlace, 8, 12);
        homePlace.setPadding(dp(12), 0, 0, 0);
        stripRow.addView(homePlace, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        strip.addView(stripRow);
        col.addView(strip);

        // ---- panel MONITORING z ekranem radaru ----
        FrameLayout monFrame = new FrameLayout(this);
        LinearLayout mon = new LinearLayout(this);
        mon.setOrientation(LinearLayout.HORIZONTAL);
        mon.setGravity(Gravity.CENTER_VERTICAL);
        mon.setBackground(tacticalBg());
        mon.setPadding(dp(10), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams monLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        monLp.setMargins(0, 0, 0, dp(10));
        monFrame.setLayoutParams(monLp);

        homeRadar = new RadarView(this, false);
        int radarSize = homePortrait ? 104 : 136;
        LinearLayout.LayoutParams radarLp = new LinearLayout.LayoutParams(
                dp(radarSize), dp(radarSize));
        radarLp.setMargins(0, 0, dp(homePortrait ? 10 : 12), 0);
        mon.addView(homeRadar, radarLp);

        LinearLayout monCol = new LinearLayout(this);
        monCol.setOrientation(LinearLayout.VERTICAL);
        monCol.setGravity(Gravity.CENTER_VERTICAL);
        TextView monHead = new TextView(this);
        monHead.setText("MONITORING");
        setIcon(monHead, "radar", 15, AMBER);
        monHead.setTextColor(AMBER);
        monHead.setTextSize(11);
        monHead.setTypeface(Typeface.DEFAULT_BOLD);
        monHead.setLetterSpacing(0.14f);
        monHead.setSingleLine(true);
        fitText(monHead, 8, 11);
        monCol.addView(monHead, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView monTitle = new TextView(this);
        monTitle.setText("SEKTOR PL - CENTRALA");
        monTitle.setTextColor(TEXT_MAIN);
        monTitle.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        monTitle.setSingleLine(true);
        if (homePortrait) {
            // Pion: napis w jednej linii, po prostu mniejsza czcionka
            // (staly rozmiar - autosize przy duzej czcionce systemowej
            // nie zmniejszal go i koniec wychodzil poza panel).
            monTitle.setTextSize(14.5f);
        } else {
            monTitle.setTextSize(19);
            monTitle.setAutoSizeTextTypeUniformWithConfiguration(9, 19, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        monTitle.setPadding(0, dp(2), 0, 0);
        monCol.addView(monTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        homeStatus = new TextView(this);
        homeStatus.setTextColor(TEXT_DIM);
        homeStatus.setTextSize(11.5f);
        homeStatus.setLetterSpacing(0.04f);
        homeStatus.setPadding(0, dp(2), 0, dp(2));
        homeStatus.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        monCol.addView(homeStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        homeMonCoords = new TextView(this);
        homeMonCoords.setTextColor(TEXT_DIM);
        homeMonCoords.setTextSize(11);
        homeMonCoords.setTypeface(Typeface.MONOSPACE);
        homeMonCoords.setPadding(0, 0, 0, dp(8));
        setIcon(homeMonCoords, "pin", 13, AMBER);
        if (homePortrait) {
            homeMonCoords.setTextSize(11);
            homeMonCoords.setLineSpacing(0, 1.15f);
        } else {
            homeMonCoords.setAutoSizeTextTypeUniformWithConfiguration(8, 11, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        monCol.addView(homeMonCoords, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        ProgressBar monBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        monBar.setMax(100);
        monBar.setProgress(72); // pasek dekoracyjny jak na makiecie
        monBar.setProgressTintList(ColorStateList.valueOf(AMBER));
        monBar.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF3D3A2C));
        monCol.addView(monBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(5)));
        TextView monFoot = new TextView(this);
        monFoot.setText("SKANOWANIE AKTYWNE");
        monFoot.setTextColor(TEXT_DIM);
        monFoot.setTextSize(10);
        monFoot.setLetterSpacing(0.1f);
        monFoot.setPadding(0, dp(8), 0, 0);
        monFoot.setSingleLine(true);
        fitText(monFoot, 7, 10);
        monCol.addView(monFoot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        mon.addView(monCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        monFrame.addView(mon, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // narozne znaczniki jak na makiecie (rysowana ikona, obracana)
        int[] cornerGrav = {Gravity.TOP | Gravity.START, Gravity.TOP | Gravity.END,
                Gravity.BOTTOM | Gravity.END, Gravity.BOTTOM | Gravity.START};
        for (int i = 0; i < cornerGrav.length; i++) {
            ImageView corner = new ImageView(this);
            corner.setImageDrawable(iconDrawable("corner", 16, AMBER));
            corner.setRotation(i * 90);
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    dp(16), dp(16), cornerGrav[i]);
            clp.setMargins(dp(3), dp(3), dp(3), dp(3));
            monFrame.addView(corner, clp);
        }
        col.addView(monFrame);

        // ---- kafelki dzialow z Sections.ALL (nowy dzial sam sie pojawia) ----
        int[] homeOrder = Sections.homeOrderIndices();
        java.util.List<Integer> grid = new java.util.ArrayList<>();
        java.util.List<Integer> wide = new java.util.ArrayList<>();
        for (int idx : homeOrder) {
            (Sections.ALL[idx].homeFullWidth ? wide : grid).add(idx);
        }
        for (int r = 0; r < grid.size(); r += 2) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 2; c++) {
                if (r + c < grid.size()) {
                    rowLayout.addView(buildHomeTile(grid.get(r + c)),
                            tileLp());
                } else {
                    // nieparzysta liczba kafelkow: puste miejsce w rzedzie
                    View spacer = new View(this);
                    rowLayout.addView(spacer, tileLp());
                }
            }
            col.addView(rowLayout);
        }
        for (final int idx : wide) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            col.addView(buildHomeTile(idx), lp);
        }

        TextView foot = new TextView(this);
        foot.setText("PERUN to projekt obywatelski — nie zastępuje alertów RCB.\n"
                + "Przycisk menu w nagłówku otwiera menu.");
        foot.setTextColor(TEXT_DIM);
        foot.setTextSize(11);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(dp(8), dp(14), dp(8), dp(4));
        col.addView(foot);

        return rootHome;
    }

    private LinearLayout.LayoutParams tileLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        return lp;
    }

    // Kafelek dzialu jak na makiecie: graficzne tlo (assets/tiles/<id>.jpg)
    // z ciemnym przyciemnieniem, wielka nazwa, bursztynowy podtytul,
    // linia statusu z kropka i strzalka. Bez emoji, nic nie ucinane.
    private View buildHomeTile(final int idx) {
        Sections.Section sec = Sections.ALL[idx];
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.Drawable tileBg = tileBackground(sec.id);
        tile.setBackground(tileBg != null ? tileBg : tacticalBg());
        tile.setClipToOutline(true);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(6));
            }
        });
        tile.setPadding(dp(12), dp(12), dp(12), dp(10));
        tile.setMinimumHeight(dp(sec.homeFullWidth ? 120 : 176));
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setContentDescription(sec.name + ". " + sec.desc);
        tile.setOnClickListener(v -> openSection(idx));

        // plakietka z ikona dzialu w lewym gornym rogu kafelka
        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        ImageView badge = new ImageView(this);
        badge.setImageDrawable(iconDrawable(sec.icon, 22, AMBER));
        badge.setBackground(makeBg(0xCC14160F, AMBER, 1));
        badge.setPadding(dp(6), dp(6), dp(6), dp(6));
        badgeRow.addView(badge, new LinearLayout.LayoutParams(dp(36), dp(36)));
        tile.addView(badgeRow);
        // miejsce na grafike tla miedzy plakietka a nazwa
        View spacer = new View(this);
        tile.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView name = new TextView(this);
        name.setText(sec.name);
        name.setTextColor(TEXT_MAIN);
        name.setTextSize(21);
        name.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        name.setLetterSpacing(0.03f);
        name.setSingleLine(true);
        name.setAutoSizeTextTypeUniformWithConfiguration(14, 21, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        name.setShadowLayer(dp(2), 0, dp(1), 0xFF000000);
        tile.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView sub = new TextView(this);
        sub.setText(tileSubtitle(sec));
        sub.setTextColor(AMBER);
        sub.setTextSize(9);
        sub.setSingleLine(true);
        fitText(sub, 6, 9);
        sub.setTypeface(Typeface.DEFAULT_BOLD);
        sub.setLetterSpacing(0.02f);
        sub.setShadowLayer(dp(2), 0, dp(1), 0xFF000000);
        sub.setPadding(0, dp(2), 0, dp(8));
        tile.addView(sub, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xFF9CAF5F);
        dot.setBackground(dotBg);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotLp.setMargins(0, 0, dp(7), 0);
        statusRow.addView(dot, dotLp);
        TextView status = new TextView(this);
        status.setText(tileStatus(sec));
        status.setTextColor(0xFFD8D2BE);
        status.setTextSize(9.5f);
        status.setSingleLine(true);
        fitText(status, 6, 10);
        status.setLetterSpacing(0f);
        status.setShadowLayer(dp(2), 0, dp(1), 0xFF000000);
        statusRow.addView(status, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(iconDrawable("chev-right", 18, AMBER));
        statusRow.addView(arrow, new LinearLayout.LayoutParams(dp(18), dp(18)));
        tile.addView(statusRow);
        return tile;
    }

    // Tlo kafelka: grafika z assets + gradient przyciemnienia pod tekstem
    // + cienka bursztynowa ramka. Brak grafiki (np. nowy dzial) = null
    // i kafelek dostaje zwykly panel taktyczny.
    private android.graphics.drawable.Drawable tileBackground(String id) {
        try (java.io.InputStream in = getAssets().open("tiles/" + id + ".jpg")) {
            Bitmap bmp = BitmapFactory.decodeStream(in);
            if (bmp == null) return null;
            BitmapDrawable img = new BitmapDrawable(getResources(), bmp);
            img.setGravity(Gravity.CENTER);
            GradientDrawable shade = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x3311130E, 0xB311130E, 0xE611130E});
            shade.setShape(GradientDrawable.RECTANGLE);
            GradientDrawable border = new GradientDrawable();
            border.setShape(GradientDrawable.RECTANGLE);
            border.setCornerRadius(dp(6));
            border.setColor(0x00000000);
            border.setStroke(dp(1), BORDER);
            return new LayerDrawable(
                    new android.graphics.drawable.Drawable[]{img, shade, border});
        } catch (Exception e) {
            return null;
        }
    }

    // Krotki bursztynowy podtytul kafelka; nieznany (nowy) dzial bierze
    // swoj opis z Sections.ALL.
    private String tileSubtitle(Sections.Section sec) {
        switch (sec.id) {
            case "nawigacja": return "TRASA • GPS • PUNKTY";
            case "map": return "SAMOLOTY • STATKI • KAMERY";
            case "kamery": return "PODGLĄD NA ŻYWO";
            case "perun": return "DRONY • ZAGROŻENIA";
            case "ads-b": return "SAMOLOTY • ŚLEDZENIE";
            case "gddkia": return "DROGI • UTRUDNIENIA";
            case "osiris": return "GLOBALNA MAPA OSINT";
            case "ruhavik": return "LOKALIZATOR GPS";
            case "pogoda": return "TEMPERATURA • WIATR • PROGNOZA";
            case "ustawienia": return "EKRAN STARTOWY • WARSTWY • ZEGAR";
            default: return sec.desc.toUpperCase(new Locale("pl", "PL"));
        }
    }

    private String tileStatus(Sections.Section sec) {
        switch (sec.id) {
            case "nawigacja": return "MOTOROWER 45 KM/H";
            case "map": return "CAŁY ŚWIAT NA ŻYWO";
            case "kamery": return "1395 KAMER";
            case "perun": return "PROJEKT OBYWATELSKI";
            case "ads-b": return "TAKŻE WOJSKOWE";
            case "gddkia": return "DROGI KRAJOWE";
            case "osiris": return "MAPA GLOBALNA";
            case "ruhavik": return "TWOJE KONTO GPS";
            case "pogoda": return "TWOJA OKOLICA";
            case "ustawienia": return "DOSTOSUJ PROGRAM";
            default: return "GOTOWY";
        }
    }

    // Dolny pasek START/MAPA/POGODA/ALERTY/USTAWIENIA - jeden,
    // wspolny dla ekranu glownego i wszystkich dzialow.
    private LinearLayout buildBottomBar() {
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setBackgroundColor(0xFF14160F);
        bottom.setPadding(dp(4), dp(4), dp(4), dp(6));
        bottomItems = new Button[5];
        bottomItems[0] = (Button) bottomItem("home", "START", false,
                v -> showHome());
        bottomItems[1] = (Button) bottomItem("map", "MAPA", false,
                v -> openSection(Sections.indexOf("map")));
        bottomItems[2] = (Button) bottomItem("cloud", "POGODA", false,
                v -> openSection(Sections.indexOf("pogoda")));
        bottomItems[3] = (Button) bottomItem("alert", "ALERTY", false,
                v -> openSection(Sections.indexOf("perun")));
        bottomItems[4] = (Button) bottomItem("gear", "USTAWIENIA", false,
                v -> showSettings());
        for (Button b : bottomItems) bottom.addView(b);
        return bottom;
    }

    // Podswietlenie dolnego paska wg biezacego dzialu; w dzialach spoza
    // paska (NAWIGACJA, KAMERY, ADS-B, GDDKIA, OSIRIS, RUHAVIK) zadna
    // pozycja nie jest podswietlona. Na pelnym ekranie nawigacji pasek
    // jest schowany razem z reszta interfejsu aplikacji.
    private void refreshBottomBar() {
        if (bottomBar == null || bottomItems == null) return;
        bottomBar.setVisibility(navFullscreen ? View.GONE : View.VISIBLE);
        int active = -1;
        if (current == -1) active = 0;
        else if (current == -2) active = 4;
        else if (current == Sections.indexOf("map")) active = 1;
        else if (current == Sections.indexOf("pogoda")) active = 2;
        else if (current == Sections.indexOf("perun")) active = 3;
        for (int i = 0; i < bottomItems.length; i++) {
            boolean on = i == active;
            bottomItems[i].setTextColor(on ? AMBER : TEXT_DIM);
            bottomItems[i].setCompoundDrawables(null,
                    iconDrawable((String) bottomItems[i].getTag(), 22,
                            on ? AMBER : TEXT_DIM), null, null);
            bottomItems[i].setBackground(on
                    ? makeBg(ACTIVE_FILL, AMBER, 1)
                    : makeBg(0xFF14160F, 0xFF14160F, 0));
        }
    }

    // Napis ma sie miescic w ramce takze przy powiekszonej czcionce
    // systemowej: autosize zmniejsza go zamiast wychodzic poza przycisk.
    private void fitText(TextView v, int minSp, int maxSp) {
        v.setAutoSizeTextTypeUniformWithConfiguration(minSp, maxSp, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
    }

    private View bottomItem(String icon, String label, boolean active,
            View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setTag(icon);
        b.setCompoundDrawables(null,
                iconDrawable(icon, 22, active ? AMBER : TEXT_DIM), null, null);
        b.setCompoundDrawablePadding(dp(3));
        b.setGravity(Gravity.CENTER);
        b.setTextSize(9);
        fitText(b, 7, 9);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setLetterSpacing(0f);
        b.setSingleLine(true);
        b.setAllCaps(false);
        b.setTextColor(active ? AMBER : TEXT_DIM);
        b.setBackground(active ? makeBg(ACTIVE_FILL, AMBER, 1)
                : makeBg(0xFF14160F, 0xFF14160F, 0));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(1), dp(6), dp(1), dp(4));
        b.setOnClickListener(click);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return b;
    }

    // Panel taktyczny: ciemny oliwkowy gradient + cienka bursztynowa ramka.
    private GradientDrawable tacticalBg() {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF20241A, 0xFF14160F});
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(6));
        d.setStroke(dp(1), BORDER);
        return d;
    }

    // Rysowany ekran radaru (panel MONITORING i emblemat naglowka):
    // pierscienie, krzyz, bursztynowa wiazka, cele, oznaczenia N/E/S/W.
    private class RadarView extends View {
        private final boolean emblem;
        private final android.graphics.Paint paint =
                new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        // Animacja w rytmie odswiezania ekranu (vsync), kat liczony
        // z czasu z ulamkiem stopnia - bez skokow co sekunde.
        // Dziala tylko, gdy widok jest faktycznie widoczny.
        private boolean animRunning = false;
        // Cele radaru: pojawiaja sie losowo co kilka sekund, rozblyskuja,
        // gdy wiazka przez nie przechodzi, potem gasna przez kilka
        // obrotow i znikaja. Liczba zmienna, czasem zero.
        private static class Blip {
            float angleDeg;   // kat na ekranie radaru
            float dist;       // 0..1 promienia
            long bornMs;
            long lifeMs;
        }
        private final java.util.List<Blip> blips = new java.util.ArrayList<>();
        private final java.util.Random blipRnd = new java.util.Random();
        private long nextBlipMs = 0;
        private final android.view.Choreographer.FrameCallback frameCb =
                new android.view.Choreographer.FrameCallback() {
            @Override public void doFrame(long frameTimeNanos) {
                if (!animRunning) return;
                if (isShown() && getWindowVisibility() == VISIBLE) {
                    invalidate();
                    android.view.Choreographer.getInstance()
                            .postFrameCallback(this);
                } else {
                    animRunning = false;
                }
            }
        };

        RadarView(Context ctx, boolean emblem) {
            super(ctx);
            this.emblem = emblem;
        }

        private void startAnim() {
            if (emblem || animRunning) return;
            if (!isShown() || getWindowVisibility() != VISIBLE) return;
            animRunning = true;
            android.view.Choreographer.getInstance()
                    .postFrameCallback(frameCb);
        }

        private void stopAnim() {
            animRunning = false;
            android.view.Choreographer.getInstance()
                    .removeFrameCallback(frameCb);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startAnim();
        }

        @Override protected void onDetachedFromWindow() {
            stopAnim();
            super.onDetachedFromWindow();
        }

        @Override public void onVisibilityAggregated(boolean isVisible) {
            super.onVisibilityAggregated(isVisible);
            if (isVisible) startAnim(); else stopAnim();
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == VISIBLE) startAnim(); else stopAnim();
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - dp(emblem ? 4 : 12);
            if (r <= 0) return;

            // wiazka skanowania: kat z ulamkiem stopnia wg czasu
            // (25 stopni/s, pelny obrot co 14,4 s jak dotychczas),
            // ogon zanika plasterkami o malejacej przezroczystosci
            float sweep = (System.currentTimeMillis() % 14400L) / 40f;
            paint.setStyle(android.graphics.Paint.Style.FILL);
            android.graphics.RectF arcRect =
                    new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
            int slices = 28;
            float sliceDeg = 42f / slices;
            for (int i = 0; i < slices; i++) {
                int alpha = (int) (0x55 * (i + 1) / (float) slices);
                paint.setColor((alpha << 24) | 0x00E8A33D);
                canvas.drawArc(arcRect, sweep - 42f + i * sliceDeg,
                        sliceDeg + 0.5f, true, paint);
            }

            // pierscienie i krzyz
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(0xFF8A7A4A);
            for (int i = 1; i <= 4; i++) {
                canvas.drawCircle(cx, cy, r * i / 4f, paint);
            }
            paint.setColor(0xFF5C5236);
            canvas.drawLine(cx - r, cy, cx + r, cy, paint);
            canvas.drawLine(cx, cy - r, cx, cy + r, paint);
            // jasna krawedz wiazki
            paint.setColor(AMBER);
            paint.setStrokeWidth(dp(2));
            double rad = Math.toRadians(sweep);
            canvas.drawLine(cx, cy,
                    cx + (float) (r * Math.cos(rad)),
                    cy + (float) (r * Math.sin(rad)), paint);

            // cele: losowe pojawianie sie, rozblysk przy przejsciu
            // wiazki, stopniowe gasniecie przez kilka obrotow
            paint.setStyle(android.graphics.Paint.Style.FILL);
            if (!emblem) {
                long now = System.currentTimeMillis();
                if (nextBlipMs == 0) nextBlipMs = now + 1500;
                if (now >= nextBlipMs) {
                    if (blips.size() < 6) {
                        Blip b = new Blip();
                        b.angleDeg = blipRnd.nextFloat() * 360f;
                        b.dist = 0.25f + blipRnd.nextFloat() * 0.65f;
                        b.bornMs = now;
                        // zycie 1,5-3,5 obrotu wiazki (obrot = 14,4 s)
                        b.lifeMs = (long) ((1.5f + blipRnd.nextFloat() * 2f)
                                * 14400f);
                        blips.add(b);
                    }
                    // nastepny cel za 3-11 s (losowo, czasem dluzsza cisza)
                    nextBlipMs = now + 3000 + blipRnd.nextInt(8000);
                }
                java.util.Iterator<Blip> it = blips.iterator();
                while (it.hasNext()) {
                    Blip b = it.next();
                    long age = now - b.bornMs;
                    if (age > b.lifeMs) { it.remove(); continue; }
                    float lifeFade = 1f - (float) age / (float) b.lifeMs;
                    // ile stopni wiazka minela cel (0 = wlasnie go mija)
                    float sincePass = (sweep - b.angleDeg) % 360f;
                    if (sincePass < 0) sincePass += 360f;
                    float flash = (float) Math.exp(-sincePass / 55f);
                    float bright = lifeFade * (0.22f + 0.78f * flash);
                    int alpha = Math.max(0, Math.min(255,
                            (int) (255 * bright)));
                    double brad = Math.toRadians(b.angleDeg);
                    float bx = cx + (float) (b.dist * r * Math.cos(brad));
                    float by = cy + (float) (b.dist * r * Math.sin(brad));
                    // poswiata przy rozblysku
                    if (flash > 0.35f) {
                        paint.setColor(((int) (90 * flash * lifeFade) << 24)
                                | 0x00E8A33D);
                        canvas.drawCircle(bx, by, dp(7), paint);
                    }
                    paint.setColor((alpha << 24) | 0x00E8A33D);
                    canvas.drawCircle(bx, by, dp(3) * (0.8f + 0.5f * flash),
                            paint);
                }
            }
            paint.setColor(AMBER);
            canvas.drawCircle(cx, cy, dp(2), paint);

            if (!emblem) {
                paint.setColor(TEXT_DIM);
                paint.setTextSize(dp(10));
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText("N", cx, cy - r - dp(2), paint);
                canvas.drawText("S", cx, cy + r + dp(11), paint);
                canvas.drawText("W", cx - r - dp(6), cy + dp(4), paint);
                canvas.drawText("E", cx + r + dp(6), cy + dp(4), paint);
            }
        }
    }

    private FrameLayout buildDrawer() {
        FrameLayout wrap = new FrameLayout(this);
        View scrim = new View(this);
        scrim.setBackgroundColor(0xB3000000);
        scrim.setOnClickListener(v -> setDrawer(false));
        wrap.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView panelScroll = new ScrollView(this);
        panelScroll.setBackgroundColor(0xFF14160F);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(16), dp(14), dp(16));
        panelScroll.addView(panel);

        TextView head = new TextView(this);
        head.setText("Radar Mareckiego");
        setIcon(head, "radar", 24, AMBER);
        head.setTextColor(AMBER);
        head.setTextSize(20);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setLetterSpacing(0.02f);
        head.setPadding(dp(4), 0, dp(4), dp(12));
        panel.addView(head);

        drawerItems = new Button[Sections.ALL.length + 1];
        drawerSection = new int[Sections.ALL.length + 1];
        for (int i = 0; i < drawerItems.length; i++) {
            final int idx = i - 1; // -1 = ekran glowny, dalej dzialy z listy
            drawerSection[i] = idx;
            Button b = new Button(this);
            if (idx < 0) {
                b.setText("Ekran główny");
            } else {
                Sections.Section sec = Sections.ALL[idx];
                b.setText(sectionText(sec));
            }
            b.setTextSize(14);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setAllCaps(false);
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setPadding(dp(12), dp(12), dp(12), dp(12));
            b.setMinHeight(dp(56));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(4), 0, dp(4));
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                if (idx < 0) showHome();
                else openSection(idx);
            });
            drawerItems[i] = b;
            panel.addView(b);
        }

        Button close = new Button(this);
        close.setText("Zamknij menu");
        setIcon(close, "close", 18, TEXT_DIM);
        close.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        close.setTextSize(15);
        close.setAllCaps(false);
        close.setTextColor(TEXT_DIM);
        close.setBackground(makeBg(CARD, BORDER, 1));
        close.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, dp(10), 0, 0);
        close.setLayoutParams(clp);
        close.setOnClickListener(v -> setDrawer(false));
        panel.addView(close);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                dp(300), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START);
        wrap.addView(panelScroll, plp);
        return wrap;
    }


    // ================= USTAWIENIA =================
    // Zapisywane w SharedPreferences, dzialaja od razu po zmianie
    // (ekran startowy od nastepnego uruchomienia). Wartosci domyslne =
    // zachowanie v3.6: warstwy odznaczone, podpis lokalizacji, 15 s.
    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private String clockLabelText() {
        String v = prefs().getString("set_clock_label", "location");
        if ("warsaw".equals(v)) return "WARSZAWA";
        if ("none".equals(v)) return "";
        return placeName;
    }

    private void applyKeepScreenOn() {
        if (navActive || prefs().getBoolean("set_keep_screen_on", false)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private String settingsJson() {
        try {
            SharedPreferences p = prefs();
            org.json.JSONObject layers = new org.json.JSONObject();
            layers.put("planes", p.getBoolean("set_layer_planes", false));
            layers.put("ships", p.getBoolean("set_layer_ships", false));
            layers.put("cams", p.getBoolean("set_layer_cams", false));
            layers.put("radars", p.getBoolean("set_layer_radars", false));
            int refresh = 15;
            try {
                refresh = Integer.parseInt(p.getString("set_plane_refresh", "15"));
            } catch (NumberFormatException ignored) { }
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("startScreen", p.getString("set_start_screen", "last"));
            o.put("layers", layers);
            o.put("clockLabel", p.getString("set_clock_label", "location"));
            o.put("planeRefreshSec", refresh);
            o.put("speedUnits", p.getString("set_speed_units", "both"));
            o.put("keepScreenOn", p.getBoolean("set_keep_screen_on", false));
            org.json.JSONObject nav = new org.json.JSONObject();
            nav.put("voice", p.getBoolean("set_nav_voice", true));
            nav.put("metrolistPlayer",
                    p.getBoolean("set_nav_metrolist", true));
            nav.put("radarWarn", p.getBoolean("set_nav_radar", true));
            nav.put("avoidTolls", p.getBoolean("set_nav_tolls", true));
            nav.put("avoidFerries", p.getBoolean("set_nav_ferries", false));
            nav.put("avoidUnpaved", p.getBoolean("set_nav_unpaved", false));
            nav.put("fuelPer100", parseDouble(p.getString("set_nav_fuel", "2.5"), 2.5));
            nav.put("tankLiters", parseDouble(p.getString("set_nav_tank", "5"), 5));
            nav.put("fullscreenAuto",
                    p.getBoolean("set_nav_fullscreen_auto", false));
            nav.put("speedWarnKmh",
                    parseDouble(p.getString("set_nav_speed_warn", "45"), 45));
            o.put("nav", nav);
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    private static double parseDouble(String v, double def) {
        try { return Double.parseDouble(v); } catch (Exception e) { return def; }
    }

    private void pushSettingsToMap() {
        if (web == null) return; // strona bez __applySettings po prostu zignoruje
        web.evaluateJavascript("window.__applySettings && window.__applySettings("
                + org.json.JSONObject.quote(settingsJson()) + ")", null);
    }

    private void onSettingChanged(String key) {
        if ("set_bar_auto_collapse".equals(key)) {
            if (!autoCollapseEnabled()) {
                // wylaczone: rozwiniety pasek zwija sie tylko recznie;
                // samo wylaczenie ustawienia nigdy paska nie rozwija
                cancelBarAutoCollapse();
            } else {
                scheduleBarAutoCollapse();
            }
        }
        if ("set_keep_screen_on".equals(key)) applyKeepScreenOn();
        if ("set_clock_label".equals(key)
                && "location".equals(prefs().getString("set_clock_label", "location")))
            startPlaceUpdates();
        pushSettingsToMap();
        for (Runnable r : new java.util.ArrayList<>(setRefresh)) r.run();
    }

    private void doClearCache() {
        if (web != null) {
            web.clearCache(true);
            web.clearHistory();
        }
        try { WebStorage.getInstance().deleteAllData(); } catch (Exception ignored) { }
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Exception ignored) { }
        // nastepne wejscie na zakladke wczyta strone od nowa
        loadedIdx = -2;
        Toast.makeText(this, "Pamięć podręczna wyczyszczona", Toast.LENGTH_SHORT).show();
    }

    private void addSection(LinearLayout col, String title, String desc) {
        addSection(col, null, title, desc);
    }

    private void addSection(LinearLayout col, String icon, String title,
            String desc) {
        TextView t = new TextView(this);
        t.setText(title);
        if (icon != null) setIcon(t, icon, 19, AMBER);
        t.setTextColor(AMBER);
        t.setTextSize(17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setAllCaps(true);
        t.setLetterSpacing(0.06f);
        t.setPadding(dp(2), dp(20), dp(2), dp(2));
        col.addView(t);
        if (desc != null) {
            TextView d = new TextView(this);
            d.setText(desc);
            d.setTextColor(TEXT_DIM);
            d.setTextSize(13);
            d.setPadding(dp(2), 0, dp(2), dp(8));
            col.addView(d);
        }
    }

    // przyciski wyboru (jak segment), zawijane po 3 w rzedzie:
    // wybrany podswietlony
    private void addChoice(LinearLayout col, final String key, final String def,
            String[][] options) {
        final int perRow = 3;
        LinearLayout row = null;
        for (int i = 0; i < options.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                col.addView(row);
            }
            String[] opt = options[i];
            final String val = opt[0];
            final String icon = opt.length > 2 ? opt[2] : null;
            final Button b = new Button(this);
            b.setText(opt[1]);
            b.setTextSize(13);
            fitText(b, 10, 13);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setAllCaps(false);
            b.setGravity(Gravity.CENTER);
            b.setMaxLines(3);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(0);
            b.setMinimumHeight(0);
            b.setPadding(dp(4), dp(10), dp(4), dp(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                prefs().edit().putString(key, val).apply();
                onSettingChanged(key);
            });
            setRefresh.add(() -> {
                boolean sel = val.equals(prefs().getString(key, def));
                b.setBackground(makeBg(sel ? ACTIVE_FILL : CARD,
                        sel ? AMBER : 0xFF3D3A2C, 1));
                b.setTextColor(sel ? AMBER : TEXT_DIM);
                if (icon != null) setIconTop(b, icon, 18, sel ? AMBER : TEXT_DIM);
            });
            row.addView(b);
        }
        int rest = options.length % perRow;
        if (row != null && rest != 0 && options.length > perRow) {
            for (int i = rest; i < perRow; i++) {
                View spacer = new View(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                spacer.setLayoutParams(lp);
                row.addView(spacer);
            }
        }
    }

    private void addToggle(LinearLayout col, final String key,
                           final boolean def, String label) {
        addToggle(col, key, def, null, label);
    }

    private void addToggle(LinearLayout col, final String key,
                           final boolean def, final String icon, String label) {
        final Button b = new Button(this);
        b.setTextSize(14);
        fitText(b, 11, 14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(10), dp(13), dp(10), dp(13));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            prefs().edit().putBoolean(key, !prefs().getBoolean(key, def)).apply();
            onSettingChanged(key);
        });
        b.setText(label);
        setRefresh.add(() -> {
            boolean on = prefs().getBoolean(key, def);
            setToggleIcons(b, icon, on, on ? AMBER : TEXT_DIM);
            b.setBackground(makeBg(on ? ACTIVE_FILL : CARD,
                    on ? AMBER : 0xFF3D3A2C, 1));
            b.setTextColor(on ? AMBER : TEXT_DIM);
        });
        col.addView(b);
    }

    // liczba z przecinkiem dziesietnym do wyswietlenia (2.75 -> "2,75", 5.0 -> "5")
    private static String fmtNum(double v) {
        String s = String.format(Locale.US, "%.2f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s.replace('.', ',');
    }

    // pole do wpisania wlasnej liczby (np. spalanie, bak) z walidacja zakresu;
    // zapisuje sie przyciskiem Zapisz, klawiszem Gotowe albo po zejsciu z pola
    private void addNumberInput(LinearLayout col, final String key, final String def,
            String label, final String unit, final double min, final double max,
            final boolean decimal) {
        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(TEXT_DIM);
        lbl.setTextSize(13);
        lbl.setPadding(dp(2), dp(10), dp(2), dp(2));
        col.addView(lbl);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        final EditText input = new EditText(this);
        input.setText(fmtNum(parseDouble(prefs().getString(key, def),
                parseDouble(def, min))));
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(TEXT_DIM);
        input.setTextSize(17);
        input.setTypeface(Typeface.DEFAULT_BOLD);
        input.setSingleLine(true);
        input.setSelectAllOnFocus(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER
                | (decimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setBackground(makeBg(CARD, AMBER, 1));
        input.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.setMargins(dp(3), dp(3), dp(3), dp(3));
        input.setLayoutParams(ilp);
        row.addView(input);

        TextView unitLbl = new TextView(this);
        unitLbl.setText(unit);
        unitLbl.setTextColor(TEXT_DIM);
        unitLbl.setTextSize(14);
        unitLbl.setPadding(dp(2), 0, dp(6), 0);
        row.addView(unitLbl);

        Button save = new Button(this);
        save.setText("Zapisz");
        save.setTextSize(14);
        fitText(save, 11, 14);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setAllCaps(false);
        save.setTextColor(0xFF11130E);
        save.setBackground(makeBg(AMBER, AMBER, 1));
        save.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(dp(3), dp(3), dp(3), dp(3));
        save.setLayoutParams(slp);
        row.addView(save);
        col.addView(row);

        final TextView msg = new TextView(this);
        msg.setText("Wpisz własną wartość: od " + fmtNum(min) + " do "
                + fmtNum(max) + " " + unit + ".");
        msg.setTextColor(TEXT_DIM);
        msg.setTextSize(12);
        msg.setPadding(dp(5), 0, dp(2), dp(2));
        col.addView(msg);

        final Runnable doSave = () -> {
            String raw = input.getText().toString().trim().replace(" ", "");
            String norm = raw.replace(',', '.');
            boolean formatOk = decimal
                    ? norm.matches("\\d+(\\.\\d+)?")
                    : norm.matches("\\d+");
            double v = formatOk ? parseDouble(norm, Double.NaN) : Double.NaN;
            if (Double.isNaN(v) || v < min || v > max) {
                setIcon(msg, "alert", 15, 0xFFFCA5A5);
                msg.setText("Nie zapisano — wpisz liczbę od " + fmtNum(min)
                        + " do " + fmtNum(max) + " " + unit
                        + (decimal ? " (np. " + fmtNum(parseDouble(def, min)) + ")." : "."));
                msg.setTextColor(0xFFFCA5A5);
                return;
            }
            String stored = decimal
                    ? String.format(Locale.US, "%.2f", v)
                            .replaceAll("0+$", "").replaceAll("\\.$", "")
                    : String.valueOf(Math.round(v));
            prefs().edit().putString(key, stored).apply();
            input.setText(fmtNum(v));
            setIcon(msg, "check", 15, 0xFF86EFAC);
            msg.setText("Zapisano: " + fmtNum(v) + " " + unit + ".");
            msg.setTextColor(0xFF86EFAC);
            onSettingChanged(key);
        };
        save.setOnClickListener(v -> doSave.run());
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                doSave.run();
                input.clearFocus();
                return true;
            }
            return false;
        });
        input.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                String cur = fmtNum(parseDouble(prefs().getString(key, def),
                        parseDouble(def, min)));
                if (!cur.equals(input.getText().toString().trim())) doSave.run();
            }
        });
    }

    private ScrollView buildSettings() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(18), dp(16), dp(24));
        scroll.addView(col);

        TextView title = new TextView(this);
        title.setText("Ustawienia");
        setIcon(title, "gear", 28, AMBER);
        title.setTextColor(AMBER);
        title.setTextSize(28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Zmiany zapisują się od razu na telefonie i działają bez restartu "
                + "(ekran startowy od następnego uruchomienia).");
        sub.setTextColor(TEXT_DIM);
        sub.setTextSize(13);
        sub.setPadding(dp(2), dp(6), dp(2), 0);
        col.addView(sub);

        // 1) ekran startowy: ekran glowny, ostatnia zakladka i WSZYSTKIE
        // dzialy z Sections.ALL (kolejnosc jak kafelki ekranu glownego).
        // Nowy dzial dopisany do Sections.ALL sam pojawi sie tutaj.
        addSection(col, "home", "Ekran startowy",
                "Co otwiera się po uruchomieniu programu.");
        int[] startOrder = Sections.homeOrderIndices();
        String[][] startOptions = new String[startOrder.length + 2][];
        startOptions[0] = new String[]{"home", "Ekran główny", "home"};
        startOptions[1] = new String[]{"last", "Ostatnia zakładka", "clock"};
        for (int i = 0; i < startOrder.length; i++) {
            Sections.Section sec = Sections.ALL[startOrder[i]];
            startOptions[i + 2] = new String[]{sec.id, sec.name, sec.icon};
        }
        addChoice(col, "set_start_screen", "last", startOptions);

        // 1b) automatyczne zwijanie gornego menu/paska
        addSection(col, "menu", "Górny pasek menu",
                "Pasek z zakładkami jest ukryty we wszystkich działach "
                        + "i na ekranie głównym. Rozwija go tylko przycisk "
                        + "menu, a po wyborze działu sam się zwija. "
                        + "Po ręcznym rozwinięciu może też zwinąć się sam "
                        + "po kilku sekundach bezczynności; dotknięcie "
                        + "paska odlicza czas od nowa.");
        addToggle(col, "set_bar_auto_collapse", true, "menu",
                "Menu zwijaj automatycznie");

        // 2) warstwy na starcie MAPA
        addSection(col, "layers", "Warstwy na starcie MAPA",
                "Zaznaczone warstwy włączą się same przy wejściu na mapę. "
                        + "Fabrycznie żadna — wybór jest Twój.");
        final String[][] layerDefs = {
                {"set_layer_planes", "Samoloty", "plane"},
                {"set_layer_ships", "Statki", "ship"},
                {"set_layer_cams", "Kamery", "camera"},
                {"set_layer_radars", "Radary", "speedcam"}};
        final int[] layerColors = {0xFFE8A33D, 0xFF9CAF5F, 0xFFD6C48F, 0xFFE4572E};
        for (int r = 0; r < layerDefs.length; r += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 2 && r + c < layerDefs.length; c++) {
                final String key = layerDefs[r + c][0];
                final String label = layerDefs[r + c][1];
                final String icon = layerDefs[r + c][2];
                final int color = layerColors[r + c];
                final Button b = new Button(this);
                b.setTextSize(14);
                fitText(b, 11, 14);
                b.setTypeface(Typeface.DEFAULT_BOLD);
                b.setAllCaps(false);
                b.setSingleLine(true);
                b.setPadding(dp(6), dp(13), dp(6), dp(13));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                b.setLayoutParams(lp);
                b.setOnClickListener(v -> {
                    prefs().edit().putBoolean(key, !prefs().getBoolean(key, false)).apply();
                    onSettingChanged(key);
                });
                b.setText(label);
                b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                setRefresh.add(() -> {
                    boolean on = prefs().getBoolean(key, false);
                    b.setCompoundDrawables(
                            iconDrawable(icon, 20, on ? 0xFF11130E : TEXT_DIM),
                            null,
                            iconDrawable(on ? "check" : "circle", 18,
                                    on ? 0xFF11130E : TEXT_DIM), null);
                    b.setCompoundDrawablePadding(dp(8));
                    b.setBackground(makeBg(on ? color : CARD,
                            on ? color : 0xFF3D3A2C, on ? 2 : 1));
                    b.setTextColor(on ? 0xFF11130E : TEXT_DIM);
                });
                row.addView(b);
            }
            col.addView(row);
        }

        // 3) podpis zegara
        addSection(col, "clock", "Podpis zegara",
                "Napis przy godzinie na górnym pasku i ekranie głównym. "
                        + "Godzina zawsze warszawska.");
        addChoice(col, "set_clock_label", "location", new String[][]{
                {"location", "Bieżąca lokalizacja", "target"},
                {"warsaw", "Warszawa", "pin"},
                {"none", "Bez podpisu", "close"}});

        // 4) odswiezanie samolotow
        addSection(col, "plane", "Odświeżanie samolotów",
                "Jak często mapa pobiera nowe pozycje samolotów. "
                        + "Rzadsze oszczędza limit źródła i baterię.");
        addNumberInput(col, "set_plane_refresh", "15",
                "Odświeżaj pozycje samolotów co", "sekund", 10, 600, false);

        // 5) jednostki predkosci
        addSection(col, "gauge", "Jednostki prędkości",
                "Na kartach samolotu i statku po kliknięciu na mapie.");
        addChoice(col, "set_speed_units", "both", new String[][]{
                {"both", "Węzły + km/h", "gauge"},
                {"kmh", "Tylko km/h", "gauge"}});

        // 6) nie gas ekranu
        addSection(col, "sun", "Nie gaś ekranu",
                "Ekran telefonu nie wygaśnie, dopóki program jest otwarty.");
        final Button keepBtn = new Button(this);
        keepBtn.setTextSize(14);
        fitText(keepBtn, 11, 14);
        keepBtn.setTypeface(Typeface.DEFAULT_BOLD);
        keepBtn.setAllCaps(false);
        keepBtn.setPadding(dp(10), dp(14), dp(10), dp(14));
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.setMargins(dp(3), dp(3), dp(3), dp(3));
        keepBtn.setLayoutParams(klp);
        keepBtn.setOnClickListener(v -> {
            prefs().edit().putBoolean("set_keep_screen_on",
                    !prefs().getBoolean("set_keep_screen_on", false)).apply();
            onSettingChanged("set_keep_screen_on");
        });
        keepBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        setRefresh.add(() -> {
            boolean on = prefs().getBoolean("set_keep_screen_on", false);
            keepBtn.setText(on ? "Włączone — ekran nie gaśnie"
                    : "Wyłączone — ekran gaśnie jak zwykle");
            keepBtn.setCompoundDrawables(
                    iconDrawable("sun", 20, on ? 0xFF11130E : TEXT_DIM), null,
                    iconDrawable(on ? "check" : "circle", 18,
                            on ? 0xFF11130E : TEXT_DIM), null);
            keepBtn.setCompoundDrawablePadding(dp(10));
            keepBtn.setBackground(makeBg(on ? AMBER : CARD,
                    on ? AMBER : 0xFF3D3A2C, 1));
            keepBtn.setTextColor(on ? 0xFF11130E : TEXT_DIM);
        });
        col.addView(keepBtn);


        // nawigacja motorowerowa
        addSection(col, "scooter", "Nawigacja motorowerowa",
                "Autostrady i drogi ekspresowe są zawsze omijane (motorower 50 ccm).");
        addToggle(col, "set_nav_voice", true, "speaker",
                "Komunikaty głosowe po polsku");
        addToggle(col, "set_nav_metrolist", true, "music",
                "Odtwarzacz Metrolist w nawigacji");
        addToggle(col, "set_nav_radar", true, "speedcam",
                "Ostrzeżenia o fotoradarach na trasie");
        addToggle(col, "set_nav_fullscreen_auto", false, "fullscreen",
                "Nawigacja zawsze na pełnym ekranie");
        addToggle(col, "set_nav_tolls", true, "car", "Unikaj dróg płatnych");
        addToggle(col, "set_nav_ferries", false, "ship", "Unikaj promów");
        addToggle(col, "set_nav_unpaved", false, "mountain",
                "Unikaj dróg gruntowych");
        addNumberInput(col, "set_nav_fuel", "2.5",
                "Spalanie motoroweru", "l/100 km", 0.5, 15, true);
        addNumberInput(col, "set_nav_tank", "5",
                "Pojemność baku", "litrów", 1, 30, true);
        addNumberInput(col, "set_nav_speed_warn", "45",
                "Ostrzegaj, gdy prędkość przekroczy", "km/h", 20, 120, false);

        // 7) pamiec podreczna
        addSection(col, "trash", "Pamięć podręczna",
                "Zapisane strony, mapy i ciasteczka. Po wyczyszczeniu program "
                        + "pobierze je od nowa; ustawienia zostaną.");
        Button clearBtn = new Button(this);
        clearBtn.setText("Wyczyść pamięć podręczną");
        setIcon(clearBtn, "trash", 20, 0xFFFCA5A5);
        clearBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        clearBtn.setTextSize(14);
        fitText(clearBtn, 11, 14);
        clearBtn.setTypeface(Typeface.DEFAULT_BOLD);
        clearBtn.setAllCaps(false);
        clearBtn.setTextColor(0xFFFCA5A5);
        clearBtn.setBackground(makeBg(CARD, 0xFFEF4444, 1));
        clearBtn.setPadding(dp(10), dp(14), dp(10), dp(14));
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp2.setMargins(dp(3), dp(3), dp(3), dp(3));
        clearBtn.setLayoutParams(clp2);
        clearBtn.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Wyczyścić pamięć podręczną?")
                .setMessage("Usunie zapisane strony, mapy i ciasteczka. "
                        + "Program pobierze je od nowa. Ustawienia zostaną.")
                .setPositiveButton("Wyczyść", (d, w) -> doClearCache())
                .setNegativeButton("Anuluj", null)
                .show());
        col.addView(clearBtn);

        // Android Auto: instrukcja wlaczenia (aplikacja spoza Google Play)
        addSection(col, "car", "Android Auto",
                "Cały program działa w Android Auto: nawigacja motorowerowa z mapą "
                        + "i manewrami na ekranie auta oraz indeks działów. Mapy WWW "
                        + "(PERUN, ADS-B, GDDKIA, OSIRIS) i podgląd kamer zostają "
                        + "na telefonie, bo Android Auto nie pokazuje stron WWW.");
        TextView aaInfo = new TextView(this);
        aaInfo.setText("Program jest instalowany spoza Google Play, więc Android Auto "
                + "pokaże go dopiero po włączeniu trybu dewelopera:\n\n"
                + "1. Na telefonie otwórz ustawienia Android Auto "
                + "(Ustawienia → Połączone urządzenia → Android Auto, albo aplikacja "
                + "Android Auto).\n"
                + "2. Przewiń na sam dół i stukaj 10 razy w napis „Wersja”, "
                + "aż pojawi się komunikat o trybie dewelopera.\n"
                + "3. W menu z trzema kropkami (prawy górny róg) wybierz „Ustawienia dewelopera”.\n"
                + "4. Włącz „Nieznane źródła” (Unknown sources).\n"
                + "5. Podłącz telefon do auta — Radar Mareckiego pojawi się "
                + "na ekranie auta jako aplikacja nawigacyjna.\n\n"
                + "Uwaga: nawigacja w aucie używa pozycji GPS telefonu, więc telefon "
                + "musi mieć włączoną lokalizację i zgodę dla programu.");
        aaInfo.setTextColor(0xFFD8D2BE);
        aaInfo.setTextSize(14);
        aaInfo.setLineSpacing(0, 1.25f);
        aaInfo.setPadding(dp(2), dp(4), dp(2), dp(8));
        col.addView(aaInfo);

        // o programie
        addSection(col, "radar", "O programie", null);
        String version = "4.5";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) { }
        TextView about = new TextView(this);
        setIcon(about, "radar", 20, AMBER);
        about.setText("Radar Mareckiego\nWersja " + version + "\n\n"
                + "Źródła danych:\n"
                + "• Samoloty: adsb.lol (zapas: OpenSky)\n"
                + "• Statki: facha.dev (AIS, pozycje mogą być opóźnione)\n"
                + "• Mapa i wyszukiwarka miejsc: OpenStreetMap\n"
                + "• Zdjęcia samolotów: planespotters.net, poglądowe typu: Wikipedia / Wikimedia Commons\n"
                + "• Zdjęcia statków: Wikimedia Commons\n"
                + "• Kamery: publiczne kamery online\n"
                + "• Pogoda: Open-Meteo\n"
                + "• Trasa motorowerowa: Valhalla / OpenStreetMap (profil motor_scooter, bez autostrad)\n\n"
                + "PERUN to projekt obywatelski — nie zastępuje alertów RCB.");
        about.setTextColor(0xFFD8D2BE);
        about.setTextSize(14);
        about.setLineSpacing(0, 1.25f);
        about.setPadding(dp(2), dp(4), dp(2), dp(8));
        col.addView(about);

        Button back = new Button(this);
        back.setText("Wróć");
        setIcon(back, "chev-left", 18, AMBER);
        back.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        back.setTextSize(14);
        fitText(back, 11, 14);
        back.setTypeface(Typeface.DEFAULT_BOLD);
        back.setAllCaps(false);
        back.setTextColor(AMBER);
        back.setBackground(makeBg(CARD, AMBER, 1));
        back.setPadding(dp(10), dp(14), dp(10), dp(14));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(3), dp(14), dp(3), dp(3));
        back.setLayoutParams(blp);
        back.setOnClickListener(v -> backFromSettings());
        col.addView(back);

        for (Runnable r : setRefresh) r.run();
        return scroll;
    }

    // Tekst dzialu: nazwa wyrazna (ciepla biel), opis mniejszy i stonowany.
    private SpannableString sectionText(Sections.Section sec) {
        String head = sec.name;
        SpannableString text = new SpannableString(head + "\n" + sec.desc);
        text.setSpan(new ForegroundColorSpan(TEXT_MAIN), 0, head.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new RelativeSizeSpan(1.12f), 0, head.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new ForegroundColorSpan(TEXT_DIM), head.length(),
                text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new RelativeSizeSpan(0.82f), head.length(),
                text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    // Ikony taktyczne: bursztynowe ikony liniowe (res/drawable/ic_*.xml),
    // wspolny zestaw z dzialami HTML (assets/tactical-icons.js).
    // Nazwa ikony -> zasob; nieznana nazwa = brak ikony.
    private int iconRes(String name) {
        if (name == null) return 0;
        switch (name) {
            case "menu": return R.drawable.ic_menu;
            case "gear": return R.drawable.ic_gear;
            case "refresh": return R.drawable.ic_refresh;
            case "chev-up": return R.drawable.ic_chev_up;
            case "chev-down": return R.drawable.ic_chev_down;
            case "chev-left": return R.drawable.ic_chev_left;
            case "chev-right": return R.drawable.ic_chev_right;
            case "home": return R.drawable.ic_home;
            case "radar": return R.drawable.ic_radar;
            case "close": return R.drawable.ic_close;
            case "check": return R.drawable.ic_check;
            case "circle": return R.drawable.ic_circle;
            case "alert": return R.drawable.ic_alert;
            case "plane": return R.drawable.ic_plane;
            case "ship": return R.drawable.ic_ship;
            case "camera": return R.drawable.ic_camera;
            case "speedcam": return R.drawable.ic_speedcam;
            case "scooter": return R.drawable.ic_scooter;
            case "speaker": return R.drawable.ic_speaker;
            case "music": return R.drawable.ic_music;
            case "fullscreen": return R.drawable.ic_fullscreen;
            case "trash": return R.drawable.ic_trash;
            case "car": return R.drawable.ic_car;
            case "shield": return R.drawable.ic_shield;
            case "map": return R.drawable.ic_map;
            case "globe": return R.drawable.ic_globe;
            case "pin": return R.drawable.ic_pin;
            case "video": return R.drawable.ic_video;
            case "cloud": return R.drawable.ic_cloud;
            case "target": return R.drawable.ic_target;
            case "star": return R.drawable.ic_star;
            case "clock": return R.drawable.ic_clock;
            case "layers": return R.drawable.ic_layers;
            case "gauge": return R.drawable.ic_gauge;
            case "sun": return R.drawable.ic_sun;
            case "mountain": return R.drawable.ic_mountain;
            case "corner": return R.drawable.ic_corner;
            default: return 0;
        }
    }

    private android.graphics.drawable.Drawable iconDrawable(String name,
            int sizeDp, int tint) {
        int res = iconRes(name);
        if (res == 0) return null;
        android.graphics.drawable.Drawable d =
                getResources().getDrawable(res, null).mutate();
        d.setTint(tint);
        d.setBounds(0, 0, dp(sizeDp), dp(sizeDp));
        return d;
    }

    // Ikona po lewej napisu (przyciski, naglowki, wiersze menu).
    private void setIcon(TextView v, String name, int sizeDp, int tint) {
        v.setCompoundDrawables(iconDrawable(name, sizeDp, tint), null, null, null);
        v.setCompoundDrawablePadding(dp(8));
    }

    // Ikona nad napisem (przyciski wyboru w ustawieniach): napis ma
    // cala szerokosc przycisku, wiec nie wychodzi poza ramke.
    private void setIconTop(TextView v, String name, int sizeDp, int tint) {
        v.setCompoundDrawables(null, iconDrawable(name, sizeDp, tint), null, null);
        v.setCompoundDrawablePadding(dp(4));
    }

    // Ikona po lewej + znacznik stanu po prawej (przelaczniki ustawien):
    // wlaczony = bursztynowy ptaszek, wylaczony = przygaszone kolko.
    private void setToggleIcons(TextView v, String name, boolean on,
            int iconTint) {
        v.setCompoundDrawables(iconDrawable(name, 20, iconTint), null,
                iconDrawable(on ? "check" : "circle", 18,
                        on ? AMBER : TEXT_DIM), null);
        v.setCompoundDrawablePadding(dp(10));
    }

    // Sam przycisk-ikona (menu, ustawienia, odswiez, zwijanie paska).
    private void setIconOnly(Button b, String name, int sizeDp, int tint) {
        b.setText("");
        b.setCompoundDrawables(iconDrawable(name, sizeDp, tint), null, null, null);
        b.setCompoundDrawablePadding(0);
        b.setGravity(Gravity.CENTER);
    }

    private GradientDrawable makeBg(int fill, int stroke, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(6));
        d.setColor(fill);
        d.setStroke(dp(strokeDp), stroke);
        return d;
    }

    // Natywne pobieranie JSON dla lokalnej mapy (API bez CORS, np. adsb.lol).
    // Tylko biala lista hostow; wynik wraca przez window.__netCb(id, ok, body).
    public class NetBridge {
        // ustawienia dla lokalnej mapy (warstwy startowe, odswiezanie, jednostki)
        @JavascriptInterface
        public String getSettings() {
            return settingsJson();
        }

        // bieżąca lokalizacja telefonu dla działu POGODA (JSON albo null)
        @JavascriptInterface
        public String getLocation() {
            try {
                org.json.JSONObject o = new org.json.JSONObject();
                if (!Double.isNaN(geoLat) && !Double.isNaN(geoLon)) {
                    o.put("lat", geoLat);
                    o.put("lon", geoLon);
                }
                o.put("place", placeName);
                return o.toString();
            } catch (Exception e) {
                return null;
            }
        }

        // komunikaty glosowe nawigacji (polski TTS Androida)
        @JavascriptInterface
        public void speak(final String text) {
            handler.post(() -> speakPl(text));
        }

        @JavascriptInterface
        public void stopSpeak() {
            handler.post(() -> { if (tts != null) tts.stop(); });
        }

        // podczas jazdy ekran nie gasnie
        @JavascriptInterface
        public void setNavActive(boolean active) {
            navActive = active;
            handler.post(() -> {
                applyKeepScreenOn();
                updateBarShowBtnPosition();
            });
        }

        // otwarty panel MAPA (karta samolotu/statku, wyszukiwarka,
        // status) chowa plywajacy przycisk menu, zeby nie zaslanial
        // przycisku zamykania X karty; po zamknieciu panelu wraca
        @JavascriptInterface
        public void setMenuButtonHidden(final boolean hidden) {
            handler.post(() -> {
                webPanelOpen = hidden;
                applyBarVisibility();
            });
        }

        // pelny ekran nawigacji (przycisk Pelny ekran na stronie nawigacji)
        @JavascriptInterface
        public void setNavFullscreen(final boolean on) {
            handler.post(() -> MainActivity.this.setNavFullscreen(on, false));
        }

        @JavascriptInterface
        public boolean isNavFullscreen() {
            return navFullscreen;
        }

        // ulubione i ostatnie cele (wspoldzielone z Android Auto)
        @JavascriptInterface
        public String getPlaces() {
            return prefs().getString("nav_places", "{\"fav\":[],\"recent\":[]}");
        }

        @JavascriptInterface
        public void savePlaces(String json) {
            if (json != null && json.length() < 200000)
                prefs().edit().putString("nav_places", json).apply();
        }



        // ---- odtwarzacz Metrolist (osobna aplikacja com.metrolist.music) ----
        // Sterowanie klawiszami multimedialnymi: trafiaja do aktywnej
        // sesji multimedialnej (grajacy Metrolist), bez osadzania aplikacji.
        private static final String METROLIST_PKG = "com.metrolist.music";

        @JavascriptInterface
        public boolean isMetrolistInstalled() {
            try {
                getPackageManager().getPackageInfo(METROLIST_PKG, 0);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        // czy muzyka faktycznie gra (dowolna sesja multimedialna,
        // w praktyce Metrolist) - do ikony play/pauza w panelu
        @JavascriptInterface
        public boolean isMusicPlaying() {
            try {
                AudioManager am = (AudioManager)
                        getSystemService(Context.AUDIO_SERVICE);
                return am != null && am.isMusicActive();
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean metrolistControl(final String action) {
            try {
                AudioManager am = (AudioManager)
                        getSystemService(Context.AUDIO_SERVICE);
                if (am == null) return false;
                int key = 0;
                switch (action == null ? "" : action) {
                    case "prev": key = KeyEvent.KEYCODE_MEDIA_PREVIOUS; break;
                    case "playpause": key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE; break;
                    case "next": key = KeyEvent.KEYCODE_MEDIA_NEXT; break;
                    case "volup":
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                                AudioManager.ADJUST_RAISE,
                                AudioManager.FLAG_SHOW_UI);
                        return true;
                    case "voldown":
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                                AudioManager.ADJUST_LOWER,
                                AudioManager.FLAG_SHOW_UI);
                        return true;
                    default: return false;
                }
                long now = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new KeyEvent(now, now,
                        KeyEvent.ACTION_DOWN, key, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(now, now,
                        KeyEvent.ACTION_UP, key, 0));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean openMetrolist() {
            try {
                Intent i = getPackageManager()
                        .getLaunchIntentForPackage(METROLIST_PKG);
                if (i == null) return false;
                handler.post(() -> {
                    try { startActivity(i); } catch (Exception ignored) { }
                });
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        // brak aplikacji: oficjalna strona wydan w przegladarce
        // (nic nie pobieramy ani nie instalujemy automatycznie)
        @JavascriptInterface
        public void openMetrolistReleases() {
            handler.post(() -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                            "https://github.com/MetrolistGroup/Metrolist/releases")));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this,
                            "Nie udało się otworzyć strony Metrolist",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }

        private boolean isAllowedHost(String host) {
            return "api.adsb.lol".equals(host) || "api.facha.dev".equals(host)
                    || "opensky-network.org".equals(host)
                    || "nominatim.openstreetmap.org".equals(host)
                    || "api.planespotters.net".equals(host)
                    || "commons.wikimedia.org".equals(host)
                    || "en.wikipedia.org".equals(host)
                    || "valhalla1.openstreetmap.de".equals(host)
                    || "router.project-osrm.org".equals(host)
                    || "overpass-api.de".equals(host)
                    || "api.open-meteo.com".equals(host)
                    || "danepubliczne.imgw.pl".equals(host);
        }

        // POST JSON (router Valhalla dla nawigacji motorowerowej)
        @JavascriptInterface
        public void fetchPost(final String url, final String jsonBody, final int id) {
            new Thread(() -> {
                String body = null;
                boolean ok = false;
                int status = 0;
                try {
                    java.net.URL u = new java.net.URL(url);
                    if (isAllowedHost(u.getHost())) {
                        java.net.HttpURLConnection c =
                                (java.net.HttpURLConnection) u.openConnection();
                        c.setConnectTimeout(15000);
                        c.setReadTimeout(60000);
                        c.setRequestMethod("POST");
                        c.setDoOutput(true);
                        c.setRequestProperty("Content-Type", "application/json");
                        c.setRequestProperty("User-Agent",
                                "RadarMareckiego/7.14 (+https://muse.ai)");
                        try (java.io.OutputStream os = c.getOutputStream()) {
                            os.write(jsonBody.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        }
                        status = c.getResponseCode();
                        // tresc zwracamy tez przy bledzie (router Valhalla
                        // pisze w niej error_code, np. 154 = trasa >200 km)
                        java.io.InputStream stream = status == 200
                                ? c.getInputStream() : c.getErrorStream();
                        if (stream != null) {
                            java.io.ByteArrayOutputStream out =
                                    new java.io.ByteArrayOutputStream();
                            try (java.io.InputStream in = stream) {
                                byte[] buf = new byte[16384];
                                int n;
                                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                            }
                            body = out.toString("UTF-8");
                        }
                        ok = status == 200;
                        c.disconnect();
                    }
                } catch (Exception e) {
                    ok = false;
                }
                final boolean fok = ok;
                final String fbody = body;
                final int fstatus = status;
                handler.post(() -> {
                    if (web == null) return;
                    String js = "window.__netCb && window.__netCb(" + id + "," + fok + ","
                            + (fbody == null ? "null" : org.json.JSONObject.quote(fbody))
                            + "," + fstatus + ",0)";
                    web.evaluateJavascript(js, null);
                });
            }).start();
        }

        @JavascriptInterface
        public void fetch(final String url, final int id) {
            new Thread(() -> {
                String body = null;
                boolean ok = false;
                int status = 0;
                int retrySec = 0;
                try {
                    java.net.URL u = new java.net.URL(url);
                    String host = u.getHost();
                    if (isAllowedHost(host)) {
                        java.net.HttpURLConnection c =
                                (java.net.HttpURLConnection) u.openConnection();
                        c.setConnectTimeout(10000);
                        c.setReadTimeout(30000);
                        c.setUseCaches(false);
                        if ("danepubliczne.imgw.pl".equals(host)
                                || "api.open-meteo.com".equals(host)) {
                            c.setRequestProperty("Cache-Control", "no-cache");
                            c.setRequestProperty("Pragma", "no-cache");
                        }
                        c.setRequestProperty("User-Agent",
                                "RadarMareckiego/7.14 (+https://muse.ai)");
                        status = c.getResponseCode();
                        String retry = c.getHeaderField("Retry-After");
                        if (retry != null) {
                            try { retrySec = Integer.parseInt(retry.trim()); }
                            catch (NumberFormatException ignored) { }
                        }
                        if (status == 200) {
                            java.io.ByteArrayOutputStream out =
                                    new java.io.ByteArrayOutputStream();
                            try (java.io.InputStream in = c.getInputStream()) {
                                byte[] buf = new byte[16384];
                                int n;
                                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                            }
                            body = out.toString("UTF-8");
                            ok = true;
                        }
                        c.disconnect();
                    }
                } catch (Exception e) {
                    ok = false;
                }
                final boolean fok = ok;
                final String fbody = body;
                final int fstatus = status;
                final int fretry = retrySec;
                handler.post(() -> {
                    if (web == null) return;
                    String js = "window.__netCb && window.__netCb(" + id + "," + fok + ","
                            + (fbody == null ? "null" : org.json.JSONObject.quote(fbody))
                            + "," + fstatus + "," + fretry + ")";
                    web.evaluateJavascript(js, null);
                });
            }).start();
        }
    }

    private void speakPl(String text) {
        if (text == null || text.isEmpty()) return;
        if (tts == null) {
            tts = new android.speech.tts.TextToSpeech(this, status -> {
                if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                    int r = tts.setLanguage(new Locale("pl", "PL"));
                    ttsReady = r != android.speech.tts.TextToSpeech.LANG_MISSING_DATA
                            && r != android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED;
                    if (ttsReady) tts.speak(text,
                            android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "nav");
                }
            });
        } else if (ttsReady) {
            tts.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "nav");
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onBackPressed() {
        if (navFullscreen) {
            setNavFullscreen(false, true);
        } else if (drawer != null && drawer.getVisibility() == View.VISIBLE) {
            setDrawer(false);
        } else if (current == -2) {
            backFromSettings();
        } else if (current >= 0 && web != null && web.canGoBack()) {
            web.goBack();
        } else if (current >= 0) {
            showHome();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        cancelBarAutoCollapse();
        barExpanded = false; // powrot do aplikacji: pasek ukryty
        applyBarVisibility();
        // utrwal ciasteczka (m.in. logowanie Ruhavik), zeby sesja
        // przetrwala zamkniecie aplikacji
        try { CookieManager.getInstance().flush(); } catch (Exception ignored) { }
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null && current >= 0) syncCurrentWithUrl(web.getUrl());
        refreshTopButtons(current);
        refreshDrawerHighlight();
        scheduleBarAutoCollapse();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(tick);
        cancelBarAutoCollapse();
        if (locationManager != null) {
            try { locationManager.removeUpdates(locListener); } catch (Exception ignored) { }
        }
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
