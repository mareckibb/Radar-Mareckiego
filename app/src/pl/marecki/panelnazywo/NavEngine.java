package pl.marecki.panelnazywo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Trasa motorowerowa 50 ccm (maks. 45 km/h).
 * Router: publiczna Valhalla (valhalla1.openstreetmap.de), profil
 * "motor_scooter" z use_highways=0 — omija autostrady i drogi
 * ekspresowe, komunikaty po polsku. Publiczny OSRM nie przyjmuje
 * exclude=motorway ("Exclude flag combination is not supported"),
 * dlatego Valhalla jest glownym routerem.
 * UWAGA: publiczna Valhalla odrzuca trasy motor_scooter dluzsze
 * niz 200 km (error_code 154 "Path distance exceeds the max
 * distance limit: 200000 meters" — np. Bielsko-Biala -> Basznia
 * Dolna). Dla dlugich tras zapasowo profil "auto" z
 * use_highways=0 i top_speed=45: tez bez autostrad/ekspresowek,
 * limit dlugosci znacznie wyzszy (zweryfikowane curlem).
 */
public final class NavEngine {

    public static final double MAX_SPEED_KMH = 45.0;

    public static final class Maneuver {
        public int type;
        public String instruction;
        public double lengthKm;
        public double timeSec;
        public int beginIdx;
        public int endIdx;
        public int leg;
    }

    public static final class Route {
        public List<double[]> points = new ArrayList<>(); // {lat, lon}
        public double[] cumM;                              // narastajacy dystans [m]
        public List<Maneuver> maneuvers = new ArrayList<>();
        public double totalKm;
        public double totalSec;      // czas wg routera dla motoroweru
        public boolean hasHighway;
        public String destName = "";
        // odcinki miedzy przystankami: leg i prowadzi do stopNames[i]
        public double[] legKm = new double[0];
        public double[] legSec = new double[0];
        public int[] legEndIdx = new int[0]; // indeks punktu konca odcinka
        public java.util.List<String> stopNames = new ArrayList<>();

        public double totalM() { return totalKm * 1000.0; }

        /** Indeks najblizszego punktu trasy + dystans od trasy [m]. */
        public double[] progress(double lat, double lon) {
            double best = Double.MAX_VALUE;
            int bestIdx = 0;
            for (int i = 0; i < points.size(); i++) {
                double d = haversineM(lat, lon, points.get(i)[0], points.get(i)[1]);
                if (d < best) { best = d; bestIdx = i; }
            }
            return new double[]{bestIdx, best};
        }

        public double remainingM(int idx) {
            if (cumM == null || cumM.length == 0) return totalM();
            idx = Math.max(0, Math.min(idx, cumM.length - 1));
            return Math.max(0, cumM[cumM.length - 1] - cumM[idx]);
        }

        /** Pozostaly czas: proporcjonalnie do dystansu, nie szybciej niz 45 km/h. */
        public double remainingSec(int idx) {
            double remM = remainingM(idx);
            double byRouter = totalM() > 0 ? totalSec * (remM / totalM()) : 0;
            double byLimit = remM / (MAX_SPEED_KMH / 3.6);
            return Math.max(byRouter, byLimit);
        }

        /** Nastepny manewr po pozycji idx (pierwszy, ktorego poczatek jest przed nami). */
        public Maneuver nextManeuver(int idx) {
            for (Maneuver m : maneuvers) {
                if (m.beginIdx > idx + 1) return m;
            }
            return maneuvers.isEmpty() ? null : maneuvers.get(maneuvers.size() - 1);
        }

        public double distToManeuverM(Maneuver m, int idx) {
            if (m == null || cumM == null) return 0;
            int bi = Math.max(0, Math.min(m.beginIdx, cumM.length - 1));
            int ci = Math.max(0, Math.min(idx, cumM.length - 1));
            return Math.max(0, cumM[bi] - cumM[ci]);
        }
    }

    public static double haversineM(double la1, double lo1, double la2, double lo2) {
        double r = 6371000.0;
        double dLa = Math.toRadians(la2 - la1);
        double dLo = Math.toRadians(lo2 - lo1);
        double a = Math.sin(dLa / 2) * Math.sin(dLa / 2)
                + Math.cos(Math.toRadians(la1)) * Math.cos(Math.toRadians(la2))
                * Math.sin(dLo / 2) * Math.sin(dLo / 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    /** Ostatni blad routera po polsku (dla komunikatu w Android Auto). */
    public static volatile String lastError = "";

    private static final class Attempt {
        java.util.List<Route> routes = new ArrayList<>();
        int httpStatus;
        int errorCode;
    }

    /** Opcje unikania (autostrady/ekspresowki zawsze omijane). */
    public static final class Options {
        public boolean avoidTolls = true;
        public boolean avoidFerries = false;
        public boolean avoidUnpaved = false;
    }

    /**
     * Pobiera trase motorowerowa. Wywolywac z watku tla. Null przy bledzie
     * (powod w lastError). Dluga trasa >200 km: motor_scooter dostaje
     * error_code 154, wtedy zapasowo "auto" bez autostrad, maks. 45 km/h.
     * Blad sieci/serwera: jedna ponowna proba.
     */
    public static Route route(double fromLat, double fromLon,
                              double toLat, double toLon, String destName) {
        java.util.List<double[]> locs = new ArrayList<>();
        locs.add(new double[]{fromLat, fromLon});
        locs.add(new double[]{toLat, toLon});
        java.util.List<String> names = new ArrayList<>();
        names.add(destName == null ? "" : destName);
        java.util.List<Route> rs = routeMulti(locs, names, new Options(), false, null);
        return rs.isEmpty() ? null : rs.get(0);
    }

    /**
     * Trasa przez przystanki: locs[0]=start, dalej przystanki, ostatni=cel.
     * legNames[i] = nazwa punktu konczacego odcinek i (przystanek/cel).
     * Zwraca liste: [0]=glowna, dalej alternatywy (jesli alternates=true
     * i router je zwroci). Pusta lista przy bledzie (powod w lastError).
     * excludePolygon: [[lon,lat],...] albo null (objazd).
     */
    public static java.util.List<Route> routeMulti(
            java.util.List<double[]> locs, java.util.List<String> legNames,
            Options opt, boolean alternates, java.util.List<double[]> excludePolygon) {
        lastError = "";
        if (opt == null) opt = new Options();
        Attempt a = attempt(locs, legNames, "motor_scooter", opt, alternates, excludePolygon);
        if (!a.routes.isEmpty()) return a.routes;
        if (a.errorCode == 154 || a.errorCode == 442) {
            Attempt b = attempt(locs, legNames, "auto", opt, alternates, excludePolygon);
            if (!b.routes.isEmpty()) return b.routes;
            lastError = (b.errorCode == 442 || a.errorCode == 442)
                    ? "Nie znaleziono trasy bez autostrad i ekspresowek do tego celu. "
                      + "Sprawdz punkt docelowy albo wybierz blizsza miejscowosc."
                    : "Router tras nie odpowiada — sprobuj za chwile.";
            return new ArrayList<>();
        }
        try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
        Attempt b = attempt(locs, legNames, "motor_scooter", opt, alternates, excludePolygon);
        if (!b.routes.isEmpty()) return b.routes;
        if (b.errorCode == 154 || b.errorCode == 442) {
            Attempt c = attempt(locs, legNames, "auto", opt, alternates, excludePolygon);
            if (!c.routes.isEmpty()) return c.routes;
        }
        lastError = "Router tras nie odpowiada — sprobuj za chwile. "
                + "Jesli to sie powtarza, sprawdz polaczenie z internetem.";
        return new ArrayList<>();
    }

    private static Attempt attempt(java.util.List<double[]> locs,
                                   java.util.List<String> legNames,
                                   String costing, Options opt,
                                   boolean alternates,
                                   java.util.List<double[]> excludePolygon) {
        Attempt att = new Attempt();
        try {
            JSONObject body = new JSONObject();
            JSONArray locArr = new JSONArray();
            for (double[] ll : locs) {
                locArr.put(new JSONObject().put("lat", ll[0]).put("lon", ll[1]));
            }
            body.put("locations", locArr);
            body.put("costing", costing);
            JSONObject opts = new JSONObject();
            JSONObject co = new JSONObject()
                    .put("use_highways", 0)
                    .put("use_tolls", opt.avoidTolls ? 0 : 1)
                    .put("use_ferry", opt.avoidFerries ? 0 : 1)
                    .put("exclude_unpaved", opt.avoidUnpaved);
            if ("auto".equals(costing)) co.put("top_speed", 45);
            opts.put(costing, co);
            body.put("costing_options", opts);
            body.put("units", "kilometers");
            body.put("language", "pl-PL");
            if (alternates) body.put("alternates", 2);
            if (excludePolygon != null && excludePolygon.size() >= 3) {
                JSONArray poly = new JSONArray();
                for (double[] ll : excludePolygon) {
                    poly.put(new JSONArray().put(ll[0]).put(ll[1]));
                }
                body.put("exclude_polygons", new JSONArray().put(poly));
            }

            HttpURLConnection c = (HttpURLConnection) new URL(
                    "https://valhalla1.openstreetmap.de/route").openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(60000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("User-Agent", "RadarMareckiego/7.14 (+https://muse.ai)");
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            att.httpStatus = c.getResponseCode();
            InputStream stream = att.httpStatus == 200
                    ? c.getInputStream() : c.getErrorStream();
            String text = "";
            if (stream != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = stream) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                text = out.toString("UTF-8");
            }
            c.disconnect();
            if (att.httpStatus != 200) {
                try { att.errorCode = new JSONObject(text).optInt("error_code", 0); }
                catch (Exception ignored) { }
                return att;
            }
            JSONObject root = new JSONObject(text);
            Route main = parseTrip(root.optJSONObject("trip"), legNames);
            if (main == null) return att;
            att.routes.add(main);
            JSONArray alts = root.optJSONArray("alternates");
            if (alts != null) {
                for (int i = 0; i < alts.length(); i++) {
                    Route alt = parseTrip(
                            alts.getJSONObject(i).optJSONObject("trip"), legNames);
                    if (alt != null) att.routes.add(alt);
                }
            }
            return att;
        } catch (Exception e) {
            return att;
        }
    }

    private static Route parseTrip(JSONObject trip, java.util.List<String> legNames) {
        try {
            if (trip == null || trip.optInt("status", -1) != 0) return null;
            JSONObject summary = trip.optJSONObject("summary");
            JSONArray legs = trip.optJSONArray("legs");
            if (summary == null || legs == null || legs.length() == 0) return null;
            Route r = new Route();
            r.destName = legNames == null || legNames.isEmpty() ? ""
                    : legNames.get(legNames.size() - 1);
            r.totalKm = summary.optDouble("length", 0);
            r.totalSec = summary.optDouble("time", 0);
            r.hasHighway = summary.optBoolean("has_highway", false);
            r.legKm = new double[legs.length()];
            r.legSec = new double[legs.length()];
            r.legEndIdx = new int[legs.length()];
            for (int li = 0; li < legs.length(); li++) {
                JSONObject leg = legs.getJSONObject(li);
                JSONObject ls = leg.optJSONObject("summary");
                r.legKm[li] = ls == null ? 0 : ls.optDouble("length", 0);
                r.legSec[li] = ls == null ? 0 : ls.optDouble("time", 0);
                r.stopNames.add(legNames != null && li < legNames.size()
                        ? legNames.get(li) : "");
                int base = r.points.size();
                java.util.List<double[]> pts = decodePolyline6(leg.optString("shape", ""));
                for (int i = (li == 0 ? 0 : 1); i < pts.size(); i++) r.points.add(pts.get(i));
                r.legEndIdx[li] = r.points.size() - 1;
                JSONArray mans = leg.optJSONArray("maneuvers");
                if (mans != null) {
                    for (int i = 0; i < mans.length(); i++) {
                        JSONObject mo = mans.getJSONObject(i);
                        Maneuver m = new Maneuver();
                        m.type = mo.optInt("type", 0);
                        m.instruction = mo.optString("instruction", "");
                        m.lengthKm = mo.optDouble("length", 0);
                        m.timeSec = mo.optDouble("time", 0);
                        m.leg = li;
                        m.beginIdx = base + mo.optInt("begin_shape_index", 0)
                                - (li == 0 ? 0 : 1);
                        m.endIdx = base + mo.optInt("end_shape_index", 0)
                                - (li == 0 ? 0 : 1);
                        r.maneuvers.add(m);
                    }
                }
            }
            if (r.points.size() < 2) return null;
            r.cumM = new double[r.points.size()];
            for (int i = 1; i < r.points.size(); i++) {
                r.cumM[i] = r.cumM[i - 1] + haversineM(
                        r.points.get(i - 1)[0], r.points.get(i - 1)[1],
                        r.points.get(i)[0], r.points.get(i)[1]);
            }
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    /** Dekodowanie polyline Valhalli (precyzja 1e6). */
    public static List<double[]> decodePolyline6(String encoded) {
        List<double[]> pts = new ArrayList<>();
        int index = 0, lat = 0, lon = 0;
        while (index < encoded.length()) {
            int shift = 0, result = 0, b;
            do {
                b = encoded.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            lat += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
            shift = 0; result = 0;
            do {
                b = encoded.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            lon += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
            pts.add(new double[]{lat / 1e6, lon / 1e6});
        }
        return pts;
    }

    /** Czas przejazdu motoroweru: router, ale nigdy szybciej niz 45 km/h srednio. */
    public static double mopedSec(Route r) {
        if (r == null) return 0;
        double byLimit = r.totalM() / (MAX_SPEED_KMH / 3.6);
        return Math.max(r.totalSec, byLimit);
    }

    public static String fmtDist(double meters) {
        if (meters < 950) return Math.round(meters / 10.0) * 10 + " m";
        return String.format(java.util.Locale.forLanguageTag("pl"),
                "%.1f km", meters / 1000.0).replace('.', ',');
    }

    public static String fmtTime(double sec) {
        long min = Math.round(sec / 60.0);
        if (min < 60) return min + " min";
        return (min / 60) + " h " + String.format("%02d", min % 60) + " min";
    }
}
