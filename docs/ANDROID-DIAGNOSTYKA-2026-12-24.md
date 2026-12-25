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

## PF-BUG-000002 — brakujący efekt dźwiękowy DBS

Raport z telefonu potwierdził przyczynę: `sprite/kanba/resultofmytraining!.wav`.
Dotychczasowy importer pomijał pliki i odwołania zawierające znak `!`, mimo
że taki znak jest dozwolony w nazwie źródłowej. Lokalnie przetestowano
poprawkę konwertera Python: zachowuje oryginalne bajty, nadaje bezpieczny
alias numeryczny i wykazuje brak pliku. Zapis pliku konwertera do repo został
zablokowany przez kontrolę publikacji jego istniejącej stałej kodowania;
integracja tej poprawki pozostaje osobnym krokiem. Adapter importu na
Androidzie obsługuje alias z wykrzyknikiem.

Silnik w rozgrywce pomija nieistniejący efekt, kontynuuje kolejne dźwięki
i zgłasza go raz na załadowany profil. Android raportuje przez istniejącą
kolejkę ze zgodą użytkownika, w kategorii „Dźwięk i muzyka”, z oznaczeniem
kontynuowania gry. Nie jest to awaria i nie ustawia flagi awarii silnika.
Błędy innych zasobów, dekodowania WAV, odczytu i urządzenia audio nie są
maskowane. Tryb headless pozostaje ścisłym audytem brakujących zasobów.

Istniejąca paczka DBS nie zawiera tego oryginalnego nagrania. Aktualizacja
APK umożliwi rozgrywkę bez niego; odzyskanie dźwięku wymaga ponownego
importu z oryginalnego, dostępnego użytkownikowi źródła i osobnego wydania
paczki. Nie wstawiono zastępczego dźwięku ani nie zmieniono manifestów modów.

## 2026-12-25 — ręczne zgłoszenia Androida

Ręczny formularz na urządzeniu zgłaszał `Account request failed (28): Connection
 timed out after 10003 milliseconds`, podczas gdy automaty zgłaszały awarie.
Ręczne zgłoszenia Androida korzystają z tego samego systemowego HTTPS i stałego
adresu API projektu co automatyczne, niezależnie od adresu serwera rozgrywek.
Zapis atomowy w osobnej kolejce do 24 raportów następuje przed próbą sieciową;
kliknięcie Wyślij jest zgodą na ten jeden raport, niezależnie od zgody na automaty.
Brak potwierdzenia po 20 s oznacza oczekiwanie na ponowienie w tle co 30 s,
nie dostarczenie. Odpowiedź `ok=true` wraz z numerem PF-BUG jest zapisywana
przed usunięciem wiadomości. Używany jest ten sam client_ref przy ponowieniu.
Automatyczna kolejka, zgoda, endpoint i polityka ponowień są nienaruszone.
Windows zachowuje dotychczasową ścieżkę HTTP. Formy ekranu i funkcji gry nie zmieniono.
Zgłoszenie kategorii Awaria gry, Sterowanie, Postacie, Rozgrywka lub Kampania
zawiera ograniczony ostatni snapshot Stage, jeśli dostępny.
