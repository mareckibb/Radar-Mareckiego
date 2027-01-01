package pl.marecki.panelnazywo.car;

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.car.app.CarAppService;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.car.app.validation.HostValidator;

/**
 * Android Auto: caly Radar Mareckiego jako aplikacja nawigacyjna
 * (kategoria NAVIGATION). Ekrany szablonowe Car App Library —
 * WebView z mapami nie dziala w Android Auto, wiec mapa rysowana
 * jest na powierzchni (Surface), a dzialy programu sa lista.
 */
public class RadarCarAppService extends CarAppService {

    @NonNull
    @Override
    public HostValidator createHostValidator() {
        // aplikacja instalowana spoza Google Play (tryb dewelopera AA)
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR;
    }

    @NonNull
    @Override
    public Session onCreateSession() {
        return new Session() {
            @NonNull
            @Override
            public Screen onCreateScreen(@NonNull Intent intent) {
                return new CarScreens.HomeScreen(getCarContext());
            }
        };
    }
}
