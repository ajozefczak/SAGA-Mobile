# SAGA Mobile 0.2 · Yggdrasil

Mobilna wersja Sagi oparta na widokach [saga-player](https://github.com/ajozefczak/saga-player/tree/f407b0dddfb16d3ae4bae99570e8da907a0a2ddf). Android 8+ z aktualnym Android System WebView. Do korzystania z lokalnej kolekcji nie jest potrzebny Jellyfin ani konto.

## Pierwsze uruchomienie

Z ostatniego zielonego przebiegu [Actions](https://github.com/ajozefczak/SAGA-Mobile/actions/workflows/android.yml) pobierz archiwum SAGA-Mobile i otwórz znajdujący się w nim APK. Pakiet testowy pl.saga.mobile.yggdrasil można zainstalować obok 0.1. Każda instalacja ma własną bibliotekę. Zachowaj oryginały: usunięcie aplikacji usuwa bibliotekę, a kolejne kompilacje debug mogą mieć inne klucze podpisu.

- ☰ → Yggdrasil: importuj nagrania jako Music, Music videos albo Concerts. Poczekaj na podsumowanie przed zamknięciem aplikacji. Kopie i metadane zapisują się w prywatnym katalogu oraz SQLite. Identyczne pliki wykrywane są przez SHA-256.
- Import from YouTube: pojedynczy adres HTTPS, z potwierdzeniem na telefonie. Wymaga sieci. Obsługa serwisu zależy od yt-dlp i dostępności materiału. Brak importu całych playlist i aktualizacji narzędzi z poziomu aplikacji.
- Menu obejmuje Sanctuary, kolekcje, relacje, playlisty, wyszukiwanie, Listening Room, Canvas, koncerty i Saga TV. Dotknij tytułu w dolnym pasku, by otworzyć duży odtwarzacz. Część funkcji edycji wymaga aktualnego WebView.
- Odtwarzanie muzyki na pierwszym planie korzysta z WebView, w tle z Media3. Efekty Web Audio, wideo i wizualizacje nie przechodzą do natywnego odtwarzacza. Pliki wideo warto importować przez Yggdrasil, a nie tymczasowy selektor wideo.
- Playlisty, poprawki tagów, teksty, ustawienia i historia są lokalne w pamięci WebView. Brak transkodowania serwerowego, synchronizacji z innymi telefonami i obsługi wielu kont.

## Wygląd

Kolory, motywy i strony pochodzą z saga-player. Układ telefonu (dolne zakładki, mini odtwarzacz, arkusze) jest w phone.css i phone.js, a kroje pisma w fonts.css. Przy przenoszeniu style.css z saga-player usuń całą linię @import: pozostawiony fragment unieważnia paletę kolorów. Licencje fontów: katalog licenses.

## Pilot

Na zaktualizowanym komputerze: Settings → Jellyfin → Mobile remote → Enable. Na telefonie: ikona komputera u góry, adres IP:port i kod z komputera. Pilot to osobny pełny ekran (desktop-remote.js). Okładkę pokazuje, gdy ten sam utwór jest w bibliotece telefonu, bo komputer jej nie przesyła. Telefon pamięta adres, a kod tylko do zamknięcia aplikacji. Dla telewizji na komputerze użyj zamiast tego desktopowego Saga TV → Remote. Na telefonie działa wyłącznie klient, bez serwera zdalnego sterowania. Sesja TV i odtwarzacz desktopowy korzystają z jednego odbiornika, uruchomienie nowej sesji zastępuje poprzednią. Włączaj tylko w zaufanej sieci Wi-Fi: lokalny HTTP nie szyfruje kodu, tytułu ani poleceń. Wyłącz odbiornik po zakończeniu.

## Budowanie

JDK 17, Android SDK 35, Gradle 8.11.1. Uruchom gradle assembleDebug testDebugUnitTest. Test widoków: Chrome i playwright-core, node smoke.cjs. Projekt używa AndroidX Media3, yt-dlp i FFmpeg przez [youtubedl-android](https://github.com/yausername/youtubedl-android). Wersja testowa, bez gwarancji zgodności wszystkich kodeków i zachowań desktopowych.
