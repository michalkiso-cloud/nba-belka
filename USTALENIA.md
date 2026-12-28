# NBA Belka – co już sprawdzone (żeby nie wracać do ślepych uliczek)

Przed proponowaniem nowego źródła czasu / danych: przeczytać tę listę.

## Źródła czasu meczu – NIE działają
- **Napisy (CC)** w League Pass – renderowane jako obrazki, nie tekst.
- **Debugowanie WebView aplikacji NBA na TV** (narzędzia deweloperskie) – nic nie widać.
- **Zrzut ekranu / odczyt obrazu** – wideo chronione DRM, zrzut czarny. Obchodzenia DRM nie robimy.
- **Karta przechwytująca HDMI** – HDCP; zdejmowanie to obchodzenie zabezpieczeń.
- **Kamera skierowana na TV** – legalne, ale odrzucone (uciążliwe).
- **Pasek z czasem i wynikiem (EaseLive) z aplikacji na telefonie/tablecie** – na TV aplikacja nie łączy
  się z tym elementem; aplikacja jest jedna, serwer sam decyduje, czy podać wersję TV czy telefonu.
  Instalacja wersji z telefonu na TV niczego nie zmienia. Podszywania się pod telefon nie robimy.
- **League Pass w przeglądarce (nba.com)** – brak panelu EaseLive; strumień z DRM i jednorazowymi tokenami.
- **Oficjalne dane NBA (cdn.nba.com)** – działają w przeglądarce, ale `timeActual` to ten sam czas co ESPN
  `wallclock` (ESPN = NBA ucięte do pełnych sekund). Nic nie zyskujemy. Z chmury i z TV: 403.
- **Podsłuch ruchu aplikacji NBA na telefonie** – wymagałby łamania przypinania certyfikatów. Nie robimy.

## Fakty, na których stoi belka
- Panel Stats (EaseLive) na TV pokazuje statystyki z **oglądanego momentu**, także w transmisji na żywo.
- W transmisji na żywo odtwarzacz NBA podaje pozycję 0 → własny zegar (od 3.74).
- Na żywo skok do pozycji (`seekTo`) nie ma sensu (pozycja 0) – cofanie tylko klawiszami; 3.74–4.05 przez to w ogóle nie cofały (Wizards – Nets, 20.12). Od 4.06 ◀ z pomiarem kroku.
- Na żywo ESPN wpisuje akcje z opóźnieniem ok. 1 min: przy zapasie ~50 s część wpisów spóźniona, przy ≥ 94 s w czas (20.12, Wizards – Nets) → próg 100 s. Aplikacja NBA na żywo: krótkie ◀ = 10 s, przytrzymanie = przewijanie 2x/4x/8x (Michał).
- „Full game” z wyciętymi przerwami pojawia się ok. 30 min po meczu; wcześniej pełna transmisja.
- ESPN zapisuje wpisy przerwy/challenge czasem z momentu werdyktu → korekta na moment gwizdka (3.75).
- Stolik poprawia statystyki (np. zbiórka przepisana na innego zawodnika) → spadek wartości = korekta (3.66).
- Panel po otwarciu bywa chwilę pusty albo z niepełną listą zawodników (np. 5 z 12) – nie wolno tego brać za studio
  przed meczem ani za akcję (Pelicans @ Lakers, 15.12, poprawione w 3.88). Przyczyna (Michał, 16.12): nowa wersja
  aplikacji NBA wsuwa zawodników w panelu po kolei (animacja ok. 1–1,5 s).
- Panel i ESPN mogą się na stałe różnić zbiórkami/asystami → dopasowanie przede wszystkim po punktach (3.65).
- Przesunięcie z ustawień (Michał: −2 s) musi działać także przy synchronizacji na rzucie sędziowskim –
  bez niego (3.63–3.75) pasek był spóźniony do 1. przerwy (Jazz @ Lakers, 11.12). Przywrócone w 3.77.
  Odrzucone (3.76): panel otwarty po rzucie do 1. akcji – zasłania początek meczu.
- W chmurze Claude nie ma dostępu do ESPN ani dl.google.com (Android SDK) – APK budować `tools/build_apt.sh`.
- Faule drużyny (Rule 12-B): 4/kwartę, 3/dogrywkę, w ostatnich 2 min 1 faul bez kary. Do TEAM: faule obrony, loose ball (też atak),
  flagrant, take foul, clear path, away-from-play, punching. NIE: faul w ataku i szarża (ESPN „Offensive Charge”), techniczne, podwójny faul osobisty (3.85).
- Faule techniczne przy przerwie (Atlanta – Orlando, 12.2026): w takim zatrzymaniu na ekranie są przepychanki/sędziowie, a nie reklamy – tablica
  statystyk nie wjeżdża (4.02), ale zasady przerw (długa → panel, krótka → bez) zostają, bo tak chce Michał.
- Długość przerw (182 mecze, XI–XII 2026): bloki reklamowe (1. i 2. przerwa w kwarcie) prawie zawsze ≥ 2:55,
  kolejne przerwy zwykle < 2:55 i nie są wycinane; końce kwart zawsze traktowane jako długie.

- Kolory strojów (17.12.2026): grafiki LockerVision mają różne oświetlenie dla każdego stroju (MIA Statement wyrenderowane jako
  brązowawy bordo, w sklepie czerwień #8a1426). Sprawdzone i odrzucone jako wspólna reguła (walidacja „bez jednego”): macierz barw 3×3,
  korekta zależna od odcienia, krzywa Lab, kolory marki klubu, odczyt oświetlonej części grafiki – wszystkie gorsze od prostej
  reguły ×1,2 / nasycenie ×1,15. 20.12 Michał zdecydował: kolory kolorowych strojów co sezon ze zdjęć sklepu NBA
  (`tools/stroje/kolory_sklep.json`), dla pozostałych `z_pomiarow()` (od 20.12.2026; analiza 82 par LV→zdjęcie: odcień LV zachowany, jasność i nasycenie zaniżone nierówno, LV daje ten sam kolor różnym strojom – brak jednego „filtra”; kNN ΔE 5,4 vs ×1,5 12,3). Od sezonu 2027-28 mierzyć WSZYSTKIE stroje (też białe i czarne).
  Sklep NBA blokuje automat z GitHub Actions („Access Denied”, 20.12) – nie obchodzić; workflow i skrypt pomiaru w Actions usunięte.
  Przeglądarka w chmurze Claude bywa niedostępna w zadaniach zaplanowanych – mierzyć w Chrome Michała (z Polski nbastore.eu).
  27.12: zdjęcia ciemnych, mocnych kolorów (fiolety, granaty) potrafią wyjść „sprane” (PHX Icon #3f3b60 zamiast fioletu) –
  generator pomija takie pomiary (`sprany()`) i bierze ×1,5. Przy nowych pomiarach porównywać nasycenie z LV.

## Pomysły odrzucone przez Michała
- Polski komentarz z polskiej TV nałożony na League Pass – niewykonalne w praktyce.
- Automatyczne aktualizacje APK przez GitHub – aktualizacje zostają ręcznie (Termux).
- Codzienna kontrola danych ESPN w GitHub Actions – mała wartość, zostają nagrania.
- Trivia/ciekawostki, statystyki przybliżone, rekordy wszech czasów, liczenie własnych statystyk.

## Wygląd „telewizyjny” (12.12.2026, 3.79)
- Nazwiska NIE wersalikami (np. „V. Wembanyama” zajmuje za dużo miejsca) – ani na pasku, ani w składach.
- Nie robimy: podświetlania zmiany statystyk na pasku, marginesów 5% od krawędzi. Animacje tylko jako opcja (domyślnie wyłączone).
- Podświetlenie zmiany zawodnika (13.12, 3.87): NIE w kolorze stroju (przy czarnych strojach obu drużyn było niewidoczne),
  tylko wspólny kolor piłki #EE6730 z prawie czarnym napisem (kontrast ok. 6:1; biały na tym pomarańczu tylko ok. 3:1).
  Punkty i faule zawodnika też ciemnieją na czas podświetlenia (niebieski/pomarańczowy znikały na tle).

## Średnie z sezonu (4.09, 21.12.2026)
- Michał ogląda głównie mecze zakończone – „ostatnie punkty” zawodnika da się wskazać tylko wtedy (ESPN ma cały przebieg); na żywo podsumowania nie ma.
- Zbiórki/asysty na pasku „ostatnich punktów” są do tej chwili meczu, nie końcowe (końcowe zdradzałyby resztę meczu).
- Średnie z meczów sprzed oglądanego (oglądanie po czasie – średnia ESPN „na dziś” zawierałaby ten i późniejsze mecze).
- Błysk przy przebiciu średniej: Michał chciał BEZ napisu „powyżej średniej”.
- 4.18: belka przy ostatniej akcji z punktami zawodnika odrzucona – zdradza, że zawodnik już nie zdobędzie punktów (Michał).

## Nowy wygląd – temat zamknięty (22.12.2026)
- Michał obejrzał podglądy i żadnego nie wybrał: nowe-pomysly (mini boisko, kreska do średniej, kropki rzutów, wiersz ze składu, koszulka),
  nowe-style-statystyki (ukos, pełny kolor stroju, jasna karta, tablica diodowa), ukos-dwa-wiersze, belka-3d, material-3d, bez-belki.
- Grafiki z transmisji NBA mu się nie podobają. Zostają obecne style. Nie wracać do tematu bez prośby Michała.
- Propozycje nowych statystyk (seria drużyny, celne z rzędu, punkty w kwarcie, duet, odległość, koniec przestoju) – bez decyzji, nie wdrożone.

## Uwagi ChatGPT (26.12.2026) – co pominięte i dlaczego
- Błędy z jego listy poprawione w 4.24. Pozostałe pomysły:
- Kolejka paska z priorytetami i maksymalnym wiekiem: na razie nie – symulacja na 13 nagraniach (214 pasków): 14 czekało > 5 s, 1 > 10 s, żaden nie przepadł.
- Ocena pewności synchronizacji: nie teraz – belka już odrzuca niepewne dopasowania i ponawia próbę.
- Uczenie się opóźnienia transmisji: nie teraz – panel Stats ustawia czas od nowa po długich przerwach.
- Tryb Clutch: odradzony – przy błędzie synchronizacji zdradzałby wyrównaną końcówkę.
- Na później (4.25+): podgląd przykładowych pasków bez meczu; nie rysować składu od nowa, gdy piątka się nie zmieniła
  (na żywo przy nazwiskach nie ma punktów ani fauli, więc aktualizacja pojedynczych liczb nie ma sensu).
- Styl „Grafit” (wariant 3 z obrazka od ChatGPT, podgląd `podglad-tv/styl-grafit.*`): Michał obejrzał i zrezygnował z belek (26.12); sam układ czcionek wszedł jako styl „Material 2” (4.25).
