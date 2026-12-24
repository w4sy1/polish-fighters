# Diagnostyka Androida i autorzy modułów — 2026-12-24

Zakres: Android, tekst istniejącego ekranu Twórcy (oba języki). Nie zmieniano
mechaniki, sterowania, rendererów, zasobów, manifestów pakietów, zapisów
rozgrywki, identyfikatora APK, wersji ani konfiguracji podpisywania.

## Dlaczego wcześniejszy reporter nie działał po wyrzuceniu ze Stage Mode

`run_application()` może otrzymać błąd z symulacji Lua, renderowania,
dźwięku lub innych etapów `run()`, po czym przywrócić poprzedni moduł
bez zakończenia procesu Androida. Komunikat `profile_load_failed`
jest wówczas mylący: dotyczy również błędów po poprawnym załadowaniu
modułu. Nie zmieniono zachowania powrotu do poprzedniego modułu.
Przed tym powrotem dodano powiadomienie Java z treścią błędu i nazwą
modułu, a istniejący zapis Lua dostarcza kontekst walki oraz traceback.
Przyczyna zgłoszonej awarii DBS / Stage 1 / Goku Ultra Instinct pozostaje
nieznana, dopóki nie otrzymamy raportu z telefonu.

## Raportowanie

- Logcat własnego procesu (ostrzeżenia i błędy), bez ADB i READ_LOGS.
  Filtr PID jest sprawdzany również po odczycie. Starsze lub ograniczone
  urządzenie może nie udostępnić własnego logcata: jawny zapis błędów
  silnika i Java nadal działa.
- Lokalne raporty obejmują ostatni błąd silnika, wyjątek Java, kod wyjścia,
  dostępny ślad systemowy (Android 11+), fragment logcata i istniejące
  runtime.log/session.log oraz kontekst gry. Logcat i podgląd są ograniczone
  rozmiarowo. Pełny systemowy logcat innych aplikacji nie jest odczytywany.
- Ustawienia → Diagnostyka → LOGCAT otwiera istniejące okno Androida ze
  skopiowaniem/udostępnieniem raportu i zmianą zgody.
- Po jednorazowej zgodzie raporty silnika, Java, główne logcat E z tagów
  gry i wykryte po restarcie awarie procesu wysyłane są w tle na istniejący
  HTTPS API `/v1/bug-report`. Żaden sekret webhooka nie jest osadzany w APK.
  Windows zachowuje dotychczasową obsługę raportera.
- Kolejka 48 raportów jest zapisana atomowo w prywatnym katalogu.
  Po błędzie sieci zdarzenie pozostaje w kolejce z tym samym client_ref;
  odpowiedź ok=true potwierdza przyjęcie przez istniejącą usługę.
  Powtórzenie identycznej awarii jest blokowane przez 10 minut. Po odmowie
  lub wyłączeniu zgody logi pozostają lokalne, kolejka wysyłki jest usuwana.
- API i Discord mają istniejące limity wielkości/wysyłki, więc raport
  zdalny ma ograniczony opis i fragment stosu; pełny log jest lokalny.
  Raporty nie zawierają całego config.json ani surowego logcata.
  Nie ma gwarancji zapisania śladu przy natychmiastowym zabiciu procesu,
  braku miejsca na dysku lub niedostępnym API. Przy pełnej kolejce ostatni
  błąd nadal jest zapisywany lokalnie.

## Autorstwo

Oryginalny LF2 (Marti Wong i Starsky Wong) oraz silnik OpenLF2 zachowują
oddzielne autorstwo. Dominik Wasilak (w4sy1) jest twórcą projektu Polish
Fighters/Polish Originals, nie twórcą zewnętrznych modów. Dla każdej
aktualnie dołączonej samodzielnej paczki jest wiersz lub wspólny wiersz
w istniejącym ekranie Twórcy. Mixed All nie zmienia autorstwa.

Źródła w repo: `content-packs/*/SOURCE.md`, `data/mods/catalog.json`.
Dodatkowe źródła przypisania:
- LF2 Kate i Reinforced: https://lf-empire.de/lfe-fileplanet/versions
- LF4 Turbo: https://naszthearcher.itch.io/little-fighter-4-turbo
- DBZ LF2: https://dbzlf2.itch.io/dbzlf2
- LF3: https://lf-empire.de/forum/showthread.php?tid=11246
- One Piece Legends of Sea: https://baptixta.com/newsletter/conhecendo-gamedevs-2-rennan-costa/
  (autor oryginalnego projektu; niepełna lista współtwórców edycji 2.1X).
- Bleach BBR: https://lf-empire.de/forum/printthread.php?tid=9077
  (autorzy aktualizacji 2.0a, nie deklaracja autorstwa całej gry).
  Oryginalny projekt: https://lf-empire.de/forum/printthread.php?tid=199
  (ShadowChow, Dennis/DTC, Kiltev — wczesny zespół; pełna lista
  oryginalnego BBR 2.0 niepotwierdzona).
- Mortal Kombat LF2: nazwiska autorów niepotwierdzone. Nie przypisano
  autorstwa Dominikowi ani przypadkowemu uploaderowi.

## Przed wydaniem

1. Uruchom testy Androida na rzeczywistym SDK: `./gradlew :app:testDebugUnitTest`
   oraz `./gradlew :app:lintDebug`; zbuduj APK dotychczasowym pipeline.
2. Na telefonie: włącz zgodę, uruchom DBS → Stage 1 → Goku Ultra Instinct;
   sprawdź, czy ewentualny powrót do LF2 generuje jeden raport z przyczyną.
3. Powtórz offline, sprawdź kolejkę po ponownym uruchomieniu, a po
   włączeniu internetu sprawdź, czy raport dotarł raz. Sprawdź odmowę.
4. Sprawdź ekran Twórcy po polsku i angielsku oraz zwykłe uruchomienie
   LF2/DBS, powrót do menu, sterowanie, tryby i zachowanie zapisów.
5. Użyj testowego kanału Discord przed produkcyjnym wdrożeniem.
   Żadnego prawdziwego raportu nie wysyłano w trakcie tej zmiany.
