<div align="center">

# SAGA Mobile

**Twoja muzyka offline na Androidzie i pilot do [Sagi](https://github.com/ajozefczak/saga-player) na komputerze.**

[**Pobierz APK**](https://github.com/ajozefczak/SAGA-Mobile/releases/latest/download/SAGA-Mobile.apk) · [Saga na Windows](https://github.com/ajozefczak/saga-player) · [English](README.md)

<img src="docs/images/hero.webp" alt="SAGA Mobile: ekran główny, odtwarzacz, albumy i pilot" width="100%">

</div>

Android 8 lub nowszy z aktualnym Android System WebView. Do lokalnej kolekcji nie potrzebujesz Jellyfina ani konta.

## Pierwsze uruchomienie

Pobierz SAGA-Mobile.apk z [najnowszego wydania](https://github.com/ajozefczak/SAGA-Mobile/releases/latest). Od wersji 0.3 aplikacja ma identyfikator pl.saga.mobile.app i stały klucz podpisu, więc instaluje się obok 0.2 i starszych. Każda z nich ma własną bibliotekę: zaimportuj nagrania ponownie, zanim usuniesz starą. Zachowaj oryginały, bo usunięcie aplikacji usuwa jej bibliotekę.

## Biblioteka

- ☰ → Yggdrasil: importuj nagrania jako Music, Music videos albo Concerts. Poczekaj na podsumowanie przed zamknięciem aplikacji. Kopie i metadane zapisują się w prywatnym katalogu oraz SQLite. Identyczne pliki wykrywane są przez SHA-256.
- Import from YouTube: pojedynczy adres HTTPS, z potwierdzeniem na telefonie. Wymaga sieci. Obsługa serwisu zależy od yt-dlp i dostępności materiału. Brak importu całych playlist i aktualizacji narzędzi z poziomu aplikacji.
- Menu obejmuje Sanctuary, kolekcje, relacje, playlisty, wyszukiwanie, Listening Room, Canvas, koncerty i Saga TV. Dotknij tytułu w dolnym pasku, by otworzyć duży odtwarzacz. Część funkcji edycji wymaga aktualnego WebView.
- Odtwarzanie muzyki na pierwszym planie korzysta z WebView, w tle z Media3. Efekty Web Audio, wideo i wizualizacje nie przechodzą do natywnego odtwarzacza. Pliki wideo warto importować przez Yggdrasil, a nie tymczasowy selektor wideo.
- W tle muzyką sterujesz z własnego odtwarzacza SAGI na panelu powiadomień: okładka, postęp, ulubione i powtarzanie utworu. Wymaga zgody na powiadomienia. Bez niej Android pokazuje swoją kartę multimediów.
- Playlisty, poprawki tagów, teksty, ustawienia i historia są lokalne w pamięci WebView. Brak transkodowania serwerowego, synchronizacji z innymi telefonami i obsługi wielu kont.

## Synchronizacja muzyki z komputera

<img src="docs/images/sync.webp" alt="Pilot, wybór muzyki i postęp synchronizacji" width="100%">

1. Na komputerze: Settings → Jellyfin → Mobile remote, zaznacz „Let the paired phone download music and sync favorites” i kliknij Enable.
2. Na telefonie: ikona komputera, połącz się kodem i wybierz „Sync music” (albo „Sync from computer” na stronie Yggdrasil).
3. Wybierz ulubione, konkretne playlisty i albumy albo całą bibliotekę, potem „Sync now”.

Telefon pobiera oryginalne pliki z Jellyfina razem z okładkami, tagami i playlistami. Formaty, których telefon nie odtworzy (np. ALAC, WMA), Jellyfin zamienia na MP3 320 kb/s. Kolejna synchronizacja pobiera tylko nowe i zmienione pliki, a przerwana rusza od miejsca, w którym stanęła. Działa w tle, postęp widać w powiadomieniu.

- Ulubione działają w obie strony: wygrywa strona, na której coś się zmieniło od ostatniej synchronizacji. To jedyna rzecz, którą telefon zapisuje w Jellyfinie.
- Playlisty idą tylko z komputera na telefon. Zmiany w skopiowanej playliście nadpisze następna synchronizacja, playlisty utworzone na telefonie zostają nietknięte.
- Synchronizacja nigdy nie usuwa utworów z telefonu, gdy znikną z komputera. Utwór usunięty z telefonu wróci, jeśli nadal należy do wybranej muzyki.
- Adres i token Jellyfina nie opuszczają komputera, ale pliki i kod idą po sieci lokalnej bez szyfrowania. Używaj tylko w zaufanym Wi-Fi.
- Komputer musi mieć wersję SAGI z tą funkcją.

## Pilot

Na zaktualizowanym komputerze: Settings → Jellyfin → Mobile remote → Enable. Na telefonie: ikona komputera u góry, adres IP:port i kod z komputera. Pilot to osobny pełny ekran. Okładkę pokazuje, gdy ten sam utwór jest w bibliotece telefonu, bo komputer jej nie przesyła. Telefon pamięta adres, a kod tylko do zamknięcia aplikacji. Dla telewizji na komputerze użyj zamiast tego desktopowego Saga TV → Remote. Na telefonie działa wyłącznie klient, bez serwera zdalnego sterowania. Sesja TV i odtwarzacz desktopowy korzystają z jednego odbiornika, uruchomienie nowej sesji zastępuje poprzednią. Włączaj tylko w zaufanej sieci Wi-Fi: lokalny HTTP nie szyfruje kodu, tytułu ani poleceń. Wyłącz odbiornik po zakończeniu.

## Aktualizacje

Settings → Updates → Check for updates. Raz dziennie przy starcie aplikacja sama sprawdza GitHub (można to wyłączyć) i pokazuje zieloną strzałkę u góry, gdy jest nowa wersja. Instalację zawsze potwierdzasz. Biblioteka i ustawienia zostają.

Budowanie, testy i wydania opisuje [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) (po angielsku).
