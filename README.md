# SAGA Mobile · Yggdrasil

Android 8+ · lokalny odtwarzacz muzyczny · wersja testowa 0.1.0

## Instalacja
W [Actions](https://github.com/ajozefczak/SAGA-Mobile/actions/workflows/android.yml) otwórz ostatni udany przebieg **SAGA Mobile APK**. W sekcji **Artifacts** pobierz **SAGA-Mobile**, rozpakuj ZIP i otwórz **SAGA-Mobile.apk** na telefonie.

To kompilacja debug. Kolejne kompilacje na różnych maszynach mogą mieć inne klucze podpisu. Przed odinstalowaniem zachowaj oryginalne nagrania: odinstalowanie lub wyczyszczenie danych usuwa lokalną bibliotekę, w tym ulubione.

## Obsługa
- **＋ Import** — zaznacz jeden lub wiele lokalnych plików audio. Zostaw aplikację otwartą do zakończenia kopiowania.
- Wpisz tytuł, wykonawcę albo album. Dotknij nagrania, aby utworzyć kolejkę z widocznych wyników.
- Serce przy utworze zapisuje go w ulubionych. Serce obok wyszukiwarki filtruje listę.
- Przytrzymaj pozycję, aby usunąć kopię z biblioteki. Oryginał pozostaje na miejscu.
- Sterowanie w tle korzysta z Android Media3. Obsługa formatów zależy od dekoderów urządzenia.

## Prywatność
Bez Jellyfina, logowania i uprawnienia INTERNET w manifeście aplikacji. Yggdrasil.db (SQLite) zawiera tytuły, wykonawców, albumy, długości, ulubione i identyfikatory SHA-256. Pliki trafiają do prywatnego katalogu noBackupFilesDir/Yggdrasil. To izolacja aplikacji Androida, bez osobnego hasła. Import wymaga dodatkowego miejsca na kopię. Do repozytorium i APK nie trafiają pliki użytkownika.

## Budowanie
JDK 17, Android SDK 35, Gradle 8.11.1. W katalogu głównym uruchom `gradle assembleDebug testDebugUnitTest`. Wynik: `app/build/outputs/apk/debug/app-debug.apk`. Workflow sprawdza również podpis APK.
