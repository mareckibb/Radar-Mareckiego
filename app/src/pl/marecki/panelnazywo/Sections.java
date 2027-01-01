package pl.marecki.panelnazywo;

/**
 * JEDYNA lista dzialow aplikacji.
 *
 * Z tej listy budowane sa: zakladki gornego paska, menu wysuwane,
 * kafelki ekranu glownego i opcje ustawienia "Ekran startowy".
 * Skroty widgetu ekranu glownego (RadarWidgetProvider) tez
 * opieraja sie o id dzialow z tej listy.
 * Nowy dzial dopisuje sie TYLKO tutaj (jeden wpis w ALL) - sam pojawi
 * sie we wszystkich tych miejscach, takze w wyborze ekranu startowego.
 *
 * Kolejnosc wpisow w ALL = kolejnosc zakladek gornego paska i menu.
 * homeOrder = kolejnosc kafelkow ekranu glownego i opcji ekranu
 * startowego (mniejsza liczba = wyzej).
 * id = stala wartosc zapisywana w ustawieniach (nie zmieniac istniejacych;
 * "map" to MAPA - wartosc sprzed v5.0, musi dalej dzialac).
 */
final class Sections {

    static final class Section {
        final String id;
        final String name;
        final String url; // null = dzial natywny (np. Ustawienia), bez WebView
        final int accent;
        final String desc;
        final String icon;
        final int homeOrder;
        final boolean inTopBar;
        final boolean homeFullWidth; // kafelek na cala szerokosc ekranu glownego

        Section(String id, String name, String url, int accent, String desc,
                String icon, int homeOrder, boolean inTopBar, boolean homeFullWidth) {
            this.id = id;
            this.name = name;
            this.url = url;
            this.accent = accent;
            this.desc = desc;
            this.icon = icon;
            this.homeOrder = homeOrder;
            this.inTopBar = inTopBar;
            this.homeFullWidth = homeFullWidth;
        }
    }

    static final Section[] ALL = {
            new Section("perun", "PERUN", "https://www.perunsys.pl/",
                    0xFFC96F4E, "Drony i zagrożenia przy wschodniej granicy",
                    "shield", 3, true, false),
            new Section("ads-b", "ADS-B", "https://globe.adsbexchange.com/",
                    0xFF9CAF5F, "Samoloty na żywo, także wojskowe",
                    "plane", 4, true, false),
            new Section("map", "MAPA", "file:///android_asset/mapa.html",
                    0xFFE8A33D,
                    "Samoloty i statki na cały świat, kamery z podglądem, "
                            + "radary drogowe, wyszukiwarka miejsc",
                    "map", 1, true, false),
            new Section("gddkia", "GDDKIA", "https://drogi.gddkia.gov.pl/",
                    0xFFE8A33D, "Kamery i utrudnienia na drogach krajowych",
                    "car", 5, true, false),
            new Section("osiris", "OSIRIS", "https://osirisai.live",
                    0xFFC9B458, "Globalna mapa OSINT",
                    "globe", 6, true, false),
            new Section("ruhavik", "RUHAVIK", "https://ruhavik.gurtam.space/",
                    0xFFC96F4E,
                    "Śledzenie lokalizatora GPS — zaloguj się na swoje konto Ruhavik",
                    "pin", 7, true, false),
            new Section("kamery", "KAMERY", "file:///android_asset/kamery.html",
                    0xFFD6C48F, "Wyszukiwarka 1395 kamer w Polsce",
                    "video", 2, true, false),
            new Section("nawigacja", "NAWIGACJA",
                    "file:///android_asset/nawigacja.html",
                    0xFF9CAF5F,
                    "Motorower 50 ccm, maks. 45 km/h, bez autostrad i ekspresówek",
                    "scooter", 0, true, false),
            new Section("pogoda", "POGODA",
                    "file:///android_asset/pogoda.html",
                    0xFFC9B458, "Pogoda dla Twojej okolicy i prognoza na 7 dni",
                    "cloud", 8, true, false),
            new Section("ustawienia", "USTAWIENIA", null,
                    0xFFA8A794, "Ekran startowy, warstwy, zegar i więcej",
                    "gear", 9, false, true),
    };

    private Sections() { }

    /** Indeks dzialu o danym id albo -1. */
    static int indexOf(String id) {
        if (id != null) {
            for (int i = 0; i < ALL.length; i++) {
                if (ALL[i].id.equals(id)) return i;
            }
        }
        return -1;
    }

    /** Indeksy dzialow w kolejnosci ekranu glownego (wg homeOrder). */
    static int[] homeOrderIndices() {
        int[] idx = new int[ALL.length];
        for (int i = 0; i < ALL.length; i++) idx[i] = i;
        // sortowanie przez wstawianie - lista jest krotka i stala
        for (int i = 1; i < idx.length; i++) {
            int v = idx[i], j = i - 1;
            while (j >= 0 && ALL[idx[j]].homeOrder > ALL[v].homeOrder) {
                idx[j + 1] = idx[j];
                j--;
            }
            idx[j + 1] = v;
        }
        return idx;
    }
}
