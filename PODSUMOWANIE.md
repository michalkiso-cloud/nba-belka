# NBA Belka – podsumowanie projektu (stan: 28.12.2026, wersja 4.25)

Do wiedzy projektu „Belka NBA”. Kod jest w publicznym repozytorium **github.com/michalkiso-cloud/nba-belka**
(gałąź `main`) – nie wklejać plików do czatu; w nowym czacie poprosić Claude o dołączenie repozytorium.
Przed nowymi pomysłami zajrzeć do **USTALENIA.md** (co już sprawdzone i odrzucone).

## Cel
Nakładka na Sony BRAVIA XR-65X94K (Google TV, IP 192.168.1.46, ADB :5555, Termux na TV i telefonie)
do oglądania meczów NBA w League Pass (nagrania „Full game” z wyciętymi przerwami albo transmisja
z opóźnieniem). **Zero spoilerów.** Pokazuje:
- belkę ze składami (piątka na boisku, bez statystyk), stroje z LockerVision, kolory ze sklepu NBA; wygląd „fazowanej tabliczki”
  (od 3.78: jaśniejsza góra, ciemniejszy dół, jasna/ciemna krawędź) na belce i pasku wydarzeń;
  od 3.79 ustawienie „Animacja”: bez / A (wsuwanie, Roboto Condensed, 10 s podświetlenia zawodnika wchodzącego na boisko –
  od 3.87 tło w kolorze piłki #EE6730, ciemny napis, jednakowo dla obu drużyn) /
  B (A + linia w kolorze stroju, cień, rogi 3 dp) – szczegóły w DZIENNIK.md i `Tv.java`;
  od 3.93 ustawienie „Styl”: dotychczasowy / Material / kontrast / Material z lustrem / szkło (4.00) / Material 2 (4.25: Material z czcionką Figtree, duże liczby i małe szare skróty); od 3.99 „Lustro na plakietkach” i „Material – krycie tła”; tablice w przerwie wg stylu – `Tv.java`;
- pasek wydarzeń po angielsku w chwili akcji (od 4.21 części oddzielone pionowymi kreskami 1 dp / 70% bieli (4.23 na próbę; 4.22: 50%) zamiast „|”): punkty (PTS, AST/REB od 5, FG/3P/FT trafione-oddane (%),
  rekord sezonu/kariery), faule („FOUL / OFFENSIVE FOUL / FLAGRANT 1 … | n PF | TEAM: x” albo w karze skrót rywala „SAS: BONUS” wg przepisów NBA; techniczne „TECHNICAL | n TF”), bloki/przechwyty („BLOCK | n BLK | TEAM: x”),
  opcjonalnie pudła;
- od 4.09 (stan 4.20) średnie zawodnika z sezonu (`Averages.java`, dziennik meczów ESPN sprzed oglądanego meczu; w play-off tylko play-off; min. 5 meczów):
  belka w dwóch wierszach – wartości z meczu, pod cienką przezroczystą linią „SEASON AVG” i średnie pod swoimi kolumnami; przy każdym rzucie
  za 3 / wolnym (3P%/FT%), po przebiciu średniej punktów przy każdym koszu (PTS) i przy pierwszym przebiciu średniej PTS/REB/AST
  (raz na mecz, przebita liczba świeci kolorem piłki, 10 s); NIE przy ostatniej akcji (spoiler);
- tablicę statystyk zespołów w długich przerwach (20 s; od 4.02 nie przy faulach technicznych w tym samym zatrzymaniu gry), tablicę końcową ESPN po meczu.
Tylko dane z ESPN – bez przybliżeń i własnych wyliczeń.

## Jak działa synchronizacja
- **PanelA11y** (usługa ułatwień dostępu) czyta panel Stats (EaseLive) w aplikacji NBA na TV; panel
  pokazuje stan z oglądanego momentu. Zmiana statystyk (2 identyczne odczyty) → dopasowanie do
  play-by-play ESPN → punkt odniesienia; dalej czas wg `wallclock` ESPN.
- Dopasowanie przede wszystkim **po punktach** (zbiórki/asysty bywają później poprawiane w ESPN).
- **Spadek** dowolnej statystyki w odczycie = korekta stolika, nie akcja.
- Odczyt różniący się tylko **dopisanymi zawodnikami** = panel się dorysowywał, nowy punkt wyjścia, nie akcja (3.88).
- Start meczu: puste panel → szukanie rzutu sędziowskiego przeskokami 90 s (studio przed meczem);
  synchronizacja na rzucie sędziowskim: wpis „Jump Ball” ESPN, bez przesunięcia z ustawień (3.76/3.77 to zmieniały –
  Michał ich nie chciał; od 3.78 logika jak w 3.75).
- **Przerwy**: długa = ≥ 2:55 albo koniec kwarty → panel czeka na wznowienie (wycięte w nagraniu);
  krótsza → belka liczy dalej bez panelu. Wpisy przerwy/challenge/zmian ESPN przesuwane na moment gwizdka.
- Challenge / analiza sędziów: faul i pudło z tego momentu nie pokazują się; kosz dopiero po wznowieniu.
- **Guide** na pilocie: w przerwie = „gra ruszyła” (przytrzymanie cofa); poza przerwą = otwórz panel
  i zsynchronizuj. Ręczne otwarcie panelu pilotem też wymusza synchronizację.
- Od 4.24: wyłącznik „Belka” zatrzymuje też synchronizację i klawisze; przewinięcie i zmiana meczu usuwają pasek i tablicę, a kroki
  zaplanowane na panelu są kasowane (nowe opóźnione kroki w `Live` zawsze przez `later()`, nie `h.postDelayed`).
- Nieudana próba w przerwie: ponowienie po 15 s, 1 min, 3 min, potem stop.
- **Mecz w trakcie** (lub pełna transmisja do ok. 30 min po meczu – rozpoznawana po długości nagrania):
  odświeżanie ESPN co 15 s, przerwy bez panelu; odtwarzacz podaje pozycję 0 → własny zegar
  odtwarzania; po strzałkach/przewijaniu nowa synchronizacja; przy zapasie < 100 s (od 4.07; wcześniej 1 min) belka sama cofa
  o ok. 3 min (od 4.06: krótkie ◀ po 10 s przez Termux, krok mierzony po synchronizacji; gdy nie działa – komunikat na TV).

## Pliki (src/pl/nbaclutch/belka/)
- `Live.java` – maszyna stanów (TRACK / SYNC / BREAK), synchronizacja, przerwy, Guide, tryb na żywo.
- `Pbp.java` – play-by-play ESPN: czasy, statystyki, przerwy, zdarzenia paska, korekty czasu.
- `PanelA11y.java` – odczyt panelu Stats; `GuideKeys.java` – przycisk Guide i klawisze użytkownika.
- `Belka.java`, `BarView.java`, `EntriesView.java` – nakładki (belka, pasek, tablice); `Tv.java` – animacje i wygląd A/B (3.79).
- `BelkaService.java` – sesja odtwarzacza (pozycja, przewijanie, własny zegar).
- `Espn.java`, `Records.java` (rekordy), `Uniforms.java` (stroje, pobierane z GitHuba raz na dobę),
  `Prefs.java`, `Keys.java` (Termux RUN_COMMAND → adb), `Recorder.java` (nagrania), `A11yFix.java`,
  `MainActivity.java`, `BootReceiver.java`.
- `tools/stroje/` – stroje i ich kolory, trzy niezależne części:
  1. **GitHub Actions** (`.github/workflows/stroje.yml`, jedyny workflow; codziennie 6:17 UTC): `aktualizuj_lv.py` czyta
     LockerVision w Chromium (terminarz strojów + grafiki → `rozpiska_2026-27.txt`, `colors.json`), potem `generuj_stroje.py`
     zapisuje `assets/uniforms.txt` (commit tylko, gdy coś się zmieniło). Actions NIE mierzy sklepu – store.nba.com blokuje automaty.
  2. **Zadanie zaplanowane „Pomiar kolorów strojów NBA”** (claude.ai/code/routines; 15.10 pomiar pełny wszystkich strojów, potem
     1. dzień roboczy miesiąca XI–VI uzupełniający, po błędzie ponawia się w dni 1–5 / 15–19): Claude w Chrome Michała mierzy kolory
     ze zdjęć produktów nbastore.eu (+ basketballjerseyarchive.com) → `kolory_sklep.json` i wynik w `_pomiar` (OK / BŁĄD).
     Wymaga włączonego komputera. Prompt: `/mnt/project-files/harmonogram/pomiar-strojow-prompt.txt`.
  2a. **GitHub Actions `stroje-channel3`** (od 4.05; godzinę przed zadaniem z Chrome): `channel3_pomiar.py` pobiera kolory z API
     Channel3 (sekret `CHANNEL3_API_KEY`, darmowe 1000 zapytań/mies.), przyjmuje tylko zgodne z LockerVision, resztę wpisuje do
     `_sprawdzic`; stan w `_channel3` (OK / BŁĄD) → `c3=` w nagłówku uniforms.txt.
  3. **Aplikacja** (`Uniforms.java`) pobiera `uniforms.txt` z GitHuba najwyżej raz na 20 h i pokazuje na ekranie ustawień stan
     pobrania (albo błąd), ile strojów ma kolor ze sklepu i wynik ostatniego pomiaru (od 4.03). Od 4.05 ostrzeżenie ⚠ (ustawienia +
     komunikat na TV raz dziennie przy starcie meczu): brak pobrania od 3 dni, BŁĄD Channel3 albo Channel3 bez odświeżenia 45 dni w XI–VI.
  Kolor na belce: zmierzony ze sklepu, a gdy go brak – z grafiki LockerVision przeliczonej przez `z_pomiarow()` (3 najbliższe zmierzone stroje w Lab, ich poprawka; białe zawsze f4f4f4).
- `tools/analiza/odtworz.py` – odtwarzanie nagrań. `build.sh` – budowanie APK z Android SDK (klucz
  `nbatv.keystore` poza repozytorium; hasło „android”). `tools/build_apt.sh` – budowanie bez SDK
  (pakiety Ubuntu + Maven Central; działa w chmurze Claude, gdzie dl.google.com jest zablokowane).

## Nagrania (do diagnozy)
Opcja „Nagranie” w aplikacji → `/sdcard/Android/data/pl.nbaclutch.belka/files/nagrania/`
`gość_gospodarz_RRRRMMDD_GGMM.jsonl` (numer meczu ESPN w 1. linii). Pobranie z telefonu (Termux):
`adb connect 192.168.1.46:5555 && adb -s 192.168.1.46:5555 pull /sdcard/Android/data/pl.nbaclutch.belka/files/nagrania/ ~/storage/downloads/nagrania`
Pliki wysyłać bez otwierania (mogą zawierać wynik). Instalacja APK:
`adb connect 192.168.1.46:5555 && adb -s 192.168.1.46:5555 install -r ~/storage/downloads/NBA-Belka.apk`

## Wersja referencyjna
- **3.75** (płaski wygląd, przed fazowaniem z 3.78) – gałąź `referencja-3.75` w repo, APK podpisane obecnym kluczem:
  plik projektu `apk/NBA-Belka-3.75-referencja.apk`. Powrót: odinstalować nowszą wersję i zainstalować ten plik
  (Android nie pozwala instalować starszej wersji na nowszą). Ustalone z Michałem 12.12.2026.

## Zasady współpracy
- Po polsku; polecenia do wpisania zawsze w blokach do skopiowania.
- Żadnych spoilerów (wyników, zwycięzców – także np. par finałowych).
- Nie obchodzimy zabezpieczeń (DRM, HDCP, klucze API, podszywanie się pod urządzenia).
- Aktualizacje APK ręcznie przez Termux (bez automatycznych).

## Do sprawdzenia / zrobienia
- 3.77: czy pasek po rzucie sędziowskim trafia w czas (nagranie od początku meczu).
- Wersje 3.74 (własny zegar na żywo) i 3.75 (czas gwizdka przy przerwach) – sprawdzić na nagraniach.
- Czy przerwy < 2:55 bywają wycinane (wtedy Guide; ew. korekta progu).
- Czy analizy wideo bywają wycinane w nagraniach.
- Refaktoryzacja `Live.java` na etapy (gdy będzie więcej nagrań).
