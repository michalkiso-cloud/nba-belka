# Dziennik zmian NBA Belki (krótko: wersja, co zmieniono, co sprawdzić)

## 4.25 – 28.12.2026: nowy styl „Material 2”
- Michał (podglądy `podglad-tv/material-czcionki.*`, `material-2-wielkosc.*`): szósta pozycja w „Styl”; pozostałe style bez zmian.
- Tło, kształt, kreski i kolory jak Material. Czcionka Figtree (`assets/fonts/Figtree.ttf`, OFL): duża gruba liczba, mały szary skrót
  (#CFD0D4) i procent, średnie #E2E3E6; pasek w wielkości „+1” (tekst 18, skrót 13,5, plakietka 19, ze średnimi 21 – razy rozmiar z ustawień).
- Składy: ta sama czcionka, wielkość jak na pierwszym podglądzie (×0,94). Tablica w przerwie i po meczu też Figtree (tego nie było na podglądzie).
- Czcionka i jej grubość w Material 2 nie zależą od ustawień „Animacja” i „Pasek punktów – czcionka”; rozmiar paska – tak.
- Kod: `Tv.m2/partText/lineFont`, `EntriesView.setStyle`.
- Testy w symulatorze (Robolectric, poza repo): podział tekstu, kolor na pomarańczowym tle, wszystkie 6 stylów × animacje × położenia bez błędu.
- Sprawdzić na TV: czytelność szarych skrótów, pasek ze średnimi, składy, tablicę w przerwie (czy nic nie jest ucięte).

## Stroje: odrzucone „sprane” pomiary – 27.12.2026 (bez nowego APK)
- Michał: PHX Icon na belce nie ma koloru koszulki. Pomiar ze zdjęcia dał #3f3b60 (szary fiolet), ×1,5 z LV daje #1d1352 ≈ fiolet Suns #1d1160.
- `generuj_stroje.py`: `sprany()` pomija pomiar, gdy ten sam odcień co LV (±30°), nasycenie niższe o > 0,2 i kolor ciemny (V < 0,5);
  wtedy norm() ×1,5. Odrzucone 9: CHA Statement, DAL Statement, LAC Icon, LAL Statement, LAL Specter, MEM City, PHX Icon, UTA Icon, WAS Statement.
- Sprawdzić na TV (przycisk „Pobierz stroje teraz”): fiolety PHX/CHA/LAL/UTA i granaty DAL/LAC/MEM/WAS.

## 4.24 – 26.12.2026: poprawki błędów (uwagi ChatGPT sprawdzone w kodzie), wygląd bez zmian
- Wyłącznik „Belka” zatrzymuje wszystko: składy nie wracają przy następnej akcji, bez synchronizacji, klawiszy, paska, tablic i nagrania;
  Guide działa wtedy jak zwykły przycisk Sony. Po włączeniu belka od nowa odczytuje bieżący mecz (`BelkaService.resend`).
- Strzałka w górę przy niewidocznych przyciskach odtwarzacza: najwyżej 3 razy z rzędu (wcześniej bez końca; w nagraniu 4.01 było 6 co 1,5 s).
- Kroki na panelu zaplanowane przed zmianą meczu, przewinięciem w przerwie lub Guide już się nie wykonują (`Live.later/cancelOps`).
- Przewinięcie (też na żywo) od razu usuwa pasek, kolejkę i tablicę (`clearScreenInfo`).
- Zmiana meczu: znika tablica „KONIEC MECZU” i pasek poprzedniego; spóźniona odpowiedź ESPN o poprzednim meczu przepada także,
  gdy nowy skład jest z pamięci; przytrzymanie Guide nie cofa do poprzedniego meczu.
- Błąd pobierania przebiegu z ESPN: ponowienie po 5, 15, 30, potem co 60 s (wcześniej co sekundę).
- Testy w symulatorze Androida (Robolectric, poza repo): 9 scenariuszy – w 4.24 wszystkie dobrze, w 4.23 żaden. Michał na TV (27.12): „działa”.
- Sprawdzić na TV: wyłączenie i włączenie belki w trakcie meczu, przewinięcie przy widocznym pasku i tablicy, przejście od razu do innego meczu,
  czy panel Stats otwiera się jak dotąd (start meczu, przerwy, Guide).

## 4.23 – 22.12.2026: kreski 70% bieli (na próbę)
- Michał chce zobaczyć kreski 70% bieli na TV (1 dp jak w 4.22). Jeśli gorzej – wrócić do 4.22 (50%).

## 4.22 – 22.12.2026: kreski z powrotem cienkie (1 dp)
- Michał: cieńsze kreski lepiej wyglądały – 1 dp; jasność 50% bieli i wysokość od góry do dołu zostają (z 4.21).

## 4.21 – 22.12.2026: jednakowe pionowe kreski między statystykami
- Michał (podgląd `podglad-tv/kreski-jasnosc.*`): zwykły pasek zamiast znaku „|” ma pionowe kreski jak belka ze średnimi; wszędzie kreski
  2 dp, 50% bieli, od góry do dołu belki (`Belka.segBox`, `SEP_C/SEP_W`). Tekst w nagraniu (`ticker`) nadal z „|”.
- Sprawdzić: długie paski (faule z BONUS, rekordy) – czy nic nie ucięte; wygląd w stylach dotychczasowy/kontrast.

## 4.20 – 21.12.2026: średnie pod wartościami, oddzielone cienką przezroczystą linią
- Michał: „AVG” na końcu paska to za dużo tekstu – wracają kolumny. Zatwierdzony podgląd `podglad-tv/srednie-jedna-belka-linia.*`:
  jedna belka, plakietka na całą wysokość, u góry nazwisko i wartości z meczu w kolumnach, pod cienką przezroczystą linią (2 dp)
  „SEASON AVG” (w play-off „PLAYOFF AVG”) i średnie – każda pod swoją kolumną, pusta gdy brak.
- Kiedy: każdy rzut za 3 / wolny (celny i pudło) – średnia 3P%/FT%; po przebiciu średniej punktów każdy kosz – średnia pod PTS;
  przy przebiciu średniej PTS (PTS/REB/AST/FG) i REB/AST (PTS/REB/AST) – przebita liczba świeci na pomarańczowo, 10 s. Pozostałe 6 s / 3,5 s.
- Kod: `Belka.cellsBox` (dwa wiersze z własnym tłem, stałe szerokości kolumn), `Live.avgEvent/missCells/avgCross`.
- Sprawdzić na TV: czy kolumny i średnie są równo, linia widoczna, nic nie ucięte (różne style).

## 4.19 – 21.12.2026: przebita liczba świeci na pomarańczowo cały czas
- Michał: w belce ze średnimi przebita liczba (PTS/REB/AST) nie miga, tylko świeci kolorem piłki #EE6730 przez cały czas wyświetlania (jak zmiana w składach).

## 4.18 – 21.12.2026: bez belki przy ostatniej akcji, belka przebicia 10 s
- Michał: belka ze średnimi przy ostatniej akcji z punktami usunięta – zdradzała, że zawodnik już nie zdobędzie punktów (spoiler).
  Zostaje tylko przy pierwszym przebiciu średniej PTS/REB/AST, wyświetlana 10 s (nie zdążał przeczytać).
- Bez zmian: „| AVG x%” na końcu paska 3P/FT zawsze, „| AVG x PTS” po przebiciu średniej punktów.

## 4.17 – 21.12.2026: belka z kolumnami ucięta z prawej
- Michał: belka F1 (przebicie średniej) mocno ucięta z prawej, „nie zmienia rozmiaru”. Przyczyna (wniosek z kodu, nie z nagrania): kolumny miały
  WRAP_CONTENT, a okno nakładki z WRAP_CONTENT Android mierzy najpierw wąsko (szerokość dialogu) – ściśnięte kolumny nie zgłaszały „za mało miejsca”,
  więc okno zostawało wąskie. Teraz szerokość z pomiaru (UNSPECIFIED) jak `tw` zwykłego paska; gdy za szeroka – mniejsza czcionka.
- Sprawdzić: belka z kolumnami w całości (też przy dużym rozmiarze tekstu).

## 4.16 – 21.12.2026: mniej belek ze średnimi, średnie na końcu paska, bez poświaty
- Michał („za dużo tych statystyk”): belka F1 już NIE przy pierwszych 2/3/1 pkt. Zostaje przy przebiciu średniej (PTS/REB/AST, raz na mecz)
  i przy OSTATNIEJ akcji z punktami zawodnika w meczu (tylko mecz zakończony; PTS, REB, AST, FG ze średnimi + zielone powyżej średniej).
  Wyświetlana tak długo jak inne paski (6 s / 3,5 s przy kolejce; wcześniej 8 s).
- Każdy pasek z rzutem za 3 / wolnym (celnym i pudłem, gdy pudła włączone): na końcu „| AVG 37.6%” (skuteczność z sezonu), w jednej linii.
- Po przebiciu średniej punktów każdy kolejny kosz zawodnika: na końcu „| AVG 12.4 PTS”.
- Poświata (zdjęcie Michała: ciemny cień przy zaokrąglonym rogu kolumny składu): cień (elevation 4 dp z animacji B) w stylach z pastylką
  (Material, szkło) wyłączony na kolumnach składów i pasku. Ten cień był już przed 4.09 (zmiany 4.09–4.15 go nie dotykały).
- Pbp: pudło ma też id zawodnika i rodzaj (e[3], e[4]); flaga „Z” = ostatnia akcja z punktami zawodnika.

## 4.15 – 21.12.2026: belka ze średnimi także przy przebiciu średniej
- Michał: belka F1 pojawia się też, gdy zawodnik pierwszy raz w meczu przebija średnią z sezonu w punktach, zbiórkach albo asystach
  (każda statystyka najwyżej raz na mecz na zawodnika, `Live.crossed`); przebita liczba błyska w kolorze piłki. Procentów (FG/3P/FT) nie –
  w trakcie meczu skaczą. Zbiórka/asysta: belka „REBOUND” / „ASSIST” z PTS, REB, AST i średnimi (`Live.avgCross`, porównanie `Pbp.stats` akcji i–1 / i).
  Punkty: przy koszu (jak dotąd błysk), teraz w belce F1. Zawodnik z < 5 meczami pomijany. W nagraniu: `avgCross`, `avgBar`.
- Sprawdzić: czy belek nie jest za dużo (zwłaszcza zbiórki u zawodników z niską średnią).

## 4.14 – 21.12.2026: średnie w jednej belce (wariant F1)
- Zdjęcia Michała (4.13): pasek SEASON AVG nad paskiem zawijał się do 2. linii i był szerszy. Podglądy A/B/C (`podglad-tv/srednie-warianty-4.14.*`),
  D/E/F (`srednie-pomysly-DEF.*`), odmiany F (`srednie-F-odmiany.*`) – Michał wybrał **F1**.
- F1: bez drugiego paska; przy pierwszych/ostatnich celnych 2/3/1 jedna wyższa belka (52 dp Material/szkło, 46 dp pozostałe): nazwisko i +N,
  potem kolumny oddzielone cienką linią – u góry wartość z meczu (PTS, REB, AST, FG; przy 3/1: PTS i 3P/FT), pod nią duża biała średnia
  z małym szarym „AVG”. Przy 2 pkt REB i AST zawsze (także poniżej 5). Rekord sezonu/kariery jako ostatnia kolumna bez średniej.
  Zielone podświetlenie (ostatnie punkty) i błysk w kolorze piłki – na komórce (`Belka.cellsBox/cellMark`).
- Sprawdzić na TV: czytelność kolumn, wysokość belki, długie nazwiska.

## 4.13 – 21.12.2026: zwykły pasek ucięty pod paskiem średnich
- Zdjęcie Michała (Material, DET J. Collins +3): pasek z punktami ucięty prosto na szerokości paska średnich – brakowało „3P 1-1 (100%)”.
  Przyczyna: w pionowym układzie (pasek średnich + pasek) zwykły pasek dostawał domyślnie MATCH_PARENT. Teraz WRAP_CONTENT.

## 4.12 – 21.12.2026: bez limitu pasków średnich
- Michał: zdjęta blokada „najwyżej raz na 90 s” – pasek średnich przy każdych pierwszych/ostatnich celnych 2/3/1 (gdy są średnie, min. 5 meczów).

## 4.11 – 21.12.2026: błysk w kolorze piłki
- Michał: kolor stroju przy ciemnych strojach był za słaby → błysk jak podświetlenie zmian (3.87): #EE6730 z prawie czarnym napisem, dla każdej drużyny.

## 4.10 – 21.12.2026: błysk w kolorze drużyny
- Michał: błysk przy przebiciu średniej punktów w kolorze drużyny (strój na ten mecz, napis jak na plakietce), nie zielony.
  Bardzo ciemny strój (jasność < 0,16) zlewałby się z tłem paska (jak zmiany w 3.87) → jasnoszary f4f4f4 z ciemnym napisem (`Belka.flashColors`).
  Zielone podświetlenie „powyżej średniej” przy ostatnich punktach bez zmian.
- Sprawdzić: czytelność błysku przy ciemnych i jasnych strojach.

## 4.09 – 21.12.2026: średnie zawodnika z sezonu (pasek nad paskiem wydarzeń) + błysk
- Michał: przy **pierwszych celnych 2 pkt** zawodnika w meczu nad paskiem drugi pasek „SEASON AVG” (w play-off „PLAYOFF AVG”, tylko mecze
  play-off): PTS, FG%, REB, AST na mecz. **Pierwsza trójka / pierwszy wolny**: ten sam pasek z 3P% / FT%.
- **Ostatnie celne 2 / 3 / 1 w meczu** (tylko mecz zakończony – wtedy ESPN zna cały przebieg): zwykły pasek pokazuje PTS, REB, AST
  (też poniżej 5) i FG z meczu (przy 3/1: PTS i 3P/FT), dodatkowy pasek średnie, po ok. 3 s na zielono (#3DDC84, ciemny napis) to, co powyżej średniej.
  REB/AST do tej chwili meczu (nie do końca – bez zdradzania przyszłości).
- **Błysk** (Michał: bez napisu): gdy punkty zawodnika pierwszy raz przebijają średnią punktów z sezonu – „N PTS” na pasku dwa razy błyska na zielono.
- Limit: dodatkowy pasek najwyżej raz na 90 s (`Live.AVG_GAP_MS`); pominięty → zwykły pasek. Zawodnik z < 5 meczami (w play-off: w play-off) – bez średnich.
- Średnie = suma z dziennika meczów ESPN (`Averages.java`, ten sam endpoint co `Records`) tylko z meczów sprzed oglądanego; skuteczność = celne/oddane
  z sumy (jak ESPN/NBA). Sezon i typ z `header.season` summary. Play-in nie liczy się ani do sezonu, ani do play-off.
- Podgląd: `podglad-tv/srednie-4.09.html/.png`. Kod: `Pbp` (e[4] rodzaj, e[5] F/L, e[6] stan zawodnika), `Live.avgEvent`, `Belka.avgBar/greenParts`.
- Sprawdzić na TV: czy pasek średnich się pojawia (format dziennika ESPN nie był sprawdzony z chmury – brak dostępu do ESPN; w nagraniu wpis `avgBar`),
  czy nie zasłania, czy zielone podświetlenie i błysk są czytelne w stylu Michała.

## 4.08 – 20.12.2026: cofanie na żywo krótkimi ◀ po 10 s (bez próby 2 naciśnięć)
- Michał: krótkie ◀ cofa o 10 s; przytrzymanie przewija 2x/4x/8x (jego „3× ◀ ≈ 157 s” z nagrania to było przytrzymanie). Domyślny krok 10 s
  z 4.06 był więc dobry – usunięte ograniczenie „najpierw 2 naciśnięcia” z 4.07. Próg zapasu 100 s z 4.07 zostaje.
- Potwierdzone na TV (Michał, 20.12, Wizards – Nets na żywo): samo cofanie działa.

## 4.07 – 20.12.2026: na żywo próg 100 s, ostrożne pierwsze cofnięcie
- Nagrania Wizards – Nets (4.05 ×3, 4.06 ×1): przy zapasie ok. 50 s (po synchronizacji dokładnej) ok. 1/3 wpisów pojawiała się tuż po
  odświeżeniu ESPN (dane nie nadążały; losowo ~10%) – stąd opóźnione wpisy. Przy zapasie 94–230 s (4.06) żadnego takiego przypadku.
  → `LIVE_MIN_LAG_MS` 60 → 100 s (cel nadal 3 min).
- 4.06 nie cofało, bo zapas był 67 s i 94 s (> 60 s) – działało zgodnie z progiem. Michał cofał sam: 3× ◀ (z OK między) ≈ +157 s,
  1× ▶ ≈ −176 s (chyba skok do live). (Michał: to było przytrzymanie – patrz 4.08.)
- Sprawdzić: w nagraniu `liveRewind` / `liveRewindResult` (gotMs, presses) – jaki krok wyszedł, czy zapas po cofnięciu 2–4 min.

## 4.06 – 20.12.2026: transmisja na żywo – belka sama cofa o ok. 3 min
- Michał (Wizards – Nets na żywo): po dogonieniu transmisji belka nie cofnęła się i wpisy szły z dużym opóźnieniem (ESPN wpisuje akcje
  z opóźnieniem). Przyczyna: od 3.74 na własnym zegarze (odtwarzacz podaje pozycję 0) cofanie było wyłączone – tylko status „cofnij o 2–3 minuty”
  w ustawieniach, niewidoczny na TV; `seekTo` działał tylko na nagraniach z pozycją.
- Teraz (`Live.liveRewind`): przy zapasie < 1 min belka „naciska” ◀ (keyevent 21) przez Termux tyle razy, by zapas był ok. 3 min
  (krok domyślnie 10 s, najwyżej 24 naciśnięcia), potem synchronizuje od nowa i mierzy, ile naprawdę cofnęło → zapamiętuje krok (`liveStepMs`).
  Gdy ◀ nic nie zmienia (< 5 s) – próbuje klawisza przewijania (89); gdy i on nie działa – komunikat na TV „cofnij ręcznie”. W czasie serii
  naciśnięć `Keys.busyUntil` – GuideKeys nie bierze ich za pilota. W nagraniu: `liveRewind`, `liveRewindResult`.
- Sprawdzić (mecz na żywo, nagranie włączone): czy po dogonieniu live obraz cofa się o ok. 3 min, ile wyszło `gotMs` / naciśnięcie,
  czy pierwsze ◀ tylko pokazuje pasek odtwarzacza (wtedy krok wyjdzie trochę mniejszy – samo się wyrówna przy kolejnym cofnięciu).

## 4.05 – 20.12.2026: Channel3 automatycznie + ostrzeżenie o strojach
- Nowe: `tools/stroje/channel3_pomiar.py` + workflow `stroje-channel3` (15.10 pełny, 1. dnia XI–VI uzupełniający, 6:47 PL, sekret
  `CHANNEL3_API_KEY`). Kolor = średnia zgodnych produktów; KONTROLA z LockerVision (ΔE do przewidywania z LV, odcień, jasność, biały/ciemny).
  Test na pliku z 20.12: przyjęte 73, odrzucone przez kontrolę ~13 złych (stare City, inne edycje) – trafiają do `_sprawdzic` dla zadania z Chrome.
- Aplikacja: ⚠ na ekranie ustawień + komunikat na TV (raz dziennie przy starcie meczu), gdy plik strojów nie pobiera się od 3 dni,
  Channel3 zgłosił BŁĄD (klucz, limit, brak odpowiedzi) albo nie odświeżał od 45 dni w sezonie (XI–VI).
- Uzupełnienie: workflow rusza w dni 1–5 i 15–19 (jak zadanie z Chrome), `--tryb auto` sam decyduje (ponawia po BŁĘDZIE, po OK nic);
  `city_wzory.json` = City będące powrotem dawnego wzoru (dopisek do zapytania); zmiana pliku → ponowne zapytanie o City.
  Zadanie z Chrome (prompt zmieniony 20.12) mierzy tylko `_sprawdzic` + brakujące, a 15.10 najpierw uzupełnia `city_wzory.json`.
- Sprawdzić: ekran ustawień pokazuje linię „Channel3: …” po pierwszym przebiegu.

## Spectery z Channel3 – 20.12.2026 (bez nowego APK)
- Spectery ATL DET LAL NYK SAC: średnia (Lab) głównego koloru 3–5 produktów Channel3; na zmierzonych BOS/GSW/PHI ΔE 1,6–3,2.
  DET Specter teraz ciemnoszary 333337 (kNN dawał czerwony). Stan 108/132, brak tylko City DET.
- Raport zasobu Channel3: tools/stroje/channel3-zasob.md (123/132 edycji znalezione).

## City 2026-27 = powroty: CHA, GSW, SAC – 20.12.2026 (bez nowego APK)
- City 2026-27 (10-lecie) to dawne wzory (artykuł archiwum …/news/…/550/ podaje źródła; Charlotte potwierdził Michał). Zmierzone ze zdjęć
  produktów oryginałów w archiwum: CHA (City 2017-18) 28272e, GSW (2023-24) 1e1e1a, SAC (2020-21) 16181e. Wcześniej OKC (2023-24).
- DET (= City 2021-22) ma w archiwum tylko zdjęcie na ciemnym tle (wychodzi pomarańczowawy bb170b) – nie mierzone. Razem 103 ze 132.

## OKC City z Channel3 – 20.12.2026 (bez nowego APK)
- Michał założył konto Channel3 (API danych produktów, darmowe 1000 zapytań/mies.; klucz trzyma u siebie). City 2026-27 to powroty
  dawnych wzorów: OKC 2026-27 = wzór City 2023-24 (granat, pomarańczowe „OKC”, żółta lamówka). Zmierzone ze zdjęcia Nike: 101521. Razem 100 ze 132.

## Kolory bez pomiaru: przewidywanie z par LV→zdjęcie – 20.12.2026 (bez nowego APK)
- Pomysł Michała: z 82 par (kolor LV, kolor ze zdjęcia; bez białych) znaleźć wzór „filtra” LV i go odwrócić.
- Wynik: odcień LV prawie zawsze zgodny (±10°); jasność i nasycenie zaniżone, ale nierówno (ciemne fiolety L 8→25, czerwienie mało).
  LV daje IDENTYCZNY kolor różnym strojom (DET/GSW/PHI Icon i IND Classic = 1a336a, ~20 czarnych = 1c1a1b) – informacja stracona.
- Śr. błąd ΔE (test „bez jednego”): LV 11,8; norm() ×1,5 12,3; ×1,25 sRGB 8,6; macierze/gamma/LCh/tonemapping 7,5–11;
  kNN 3 najbliższe pary w Lab 5,4 (ciemne 2,6, kolorowe 8,2). Wdrożone jako `z_pomiarow()` w generuj_stroje.py dla strojów bez pomiaru.

## Pełny pomiar strojów – 20.12.2026, część 5: zdjęcia Nike (bez nowego APK)
- Artykuł archiwum „Official Pictures: All Nike NBA 26-27 City Edition Jerseys” (basketballjerseyarchive.com/news/…/550/) ma oficjalne
  zdjęcia produktów Nike na jasnym tle. Dodane City: BKN 27282a, LAC 4184b8, LAL 242527, MEM 282b3c, MIL ded4b2, NOP 252628,
  PHX 27282a, SAS 282a2b, TOR 232426, WAS ec527d (wzory zgodne z LV). Kontrola: ATL/NYK/POR z tego artykułu ≈ wcześniejsze pomiary. Razem 99 ze 132.
- Pominięte: GSW (makieta archiwum, nie zdjęcie Nike), DET/OKC/SAC (manekin LV), CHA (brak zdjęcia). Spectery ATL DET LAL NYK SAC (gradient).

## Pełny pomiar strojów – 20.12.2026, część 4: archiwum (bez nowego APK)
- basketballjerseyarchive.com: zdjęcia produktów na białym tle tylko dla 3 brakujących City: ATL 232326, NYK 232527, POR f2e3ce
  (wzory zgodne z LV). Razem 89 ze 132.
- Brak 20: City BKN CHA DET GSW LAC LAL MEM MIL NOP OKC PHX SAC SAS TOR WAS (w archiwum tylko render LV na manekinie lub plener),
  Specter ATL DET LAL NYK SAC (gradient/wzór). Zostają z korektą ×1,5 z LV.

## Pełny pomiar strojów – 20.12.2026, część 3 (bez nowego APK)
- Sklep znów działał (ok. 15:50): po jednym wyszukiwaniu na drużynę, 30 s przerwy. Dodane 13: MIN Statement, NOP Icon, NYK Statement,
  ORL Statement, PHI Specter, PHX Icon/Statement, POR Icon, SAC Icon/Statement, SAS Icon, TOR Statement, UTA Statement. Razem 86 ze 132.
- Brak 23: City ATL BKN CHA DET GSW LAC LAL MEM MIL NOP NYK OKC PHX POR SAC SAS TOR WAS (sklep EU nie ma City 2026-27; SAS ma tylko stare
  błękitne City – nie pasuje), Specter ATL (brak), DET/LAL/NYK/SAC (gradient/pasy – pominięte). Te zostają z korektą ×1,5 z LV.
- Poprawka: klucze w kolory_sklep.json muszą mieć końcówkę „-edition” (jak w colors.json).

## Pełny pomiar strojów – 20.12.2026, część 1 (bez nowego APK)
- Michał: pełny pomiar jak 15.10 (wszystkie stroje, także białe i ciemne; ich kolor też idzie na belkę).
- Zmierzone w nbastore.eu 35 białych/ciemnych (ATL–MIA): białe Association wychodzą ok. c5c9d4–cdcfdb (zdjęcia sklepu mają
  lekko niebieskawy, zacieniony biały), czarne ok. 1f2124–262729. LAL Specter pominięty (gradient). Razem 71 ze 132.
- Sklep po ~25 wyszukiwaniach zwrócił „Access Denied”; po przerwie (15:30) jeszcze MIL Icon 2e453b i Statement 212326, potem znów blokada.
  Razem 73 ze 132; brak 36 ciemnych/City – dokończy zadanie zaplanowane (najbliżej 4.01). Białych już nie mierzymy (zawsze f4f4f4).
- Michał: białe zostają czystą bielą f4f4f4 – generator wymusza f4f4f4 dla białych (wg grafiki LV), pomiar sklepu białych tylko w pliku.

## 4.04 – 20.12.2026: przycisk „Pobierz stroje teraz”
- Michał: ręczne pobranie pliku strojów bez czekania 20 h. Przycisk na końcu listy w ustawieniach (`Uniforms.refresh(c, true)`);
  linia „Stroje” pokazuje „pobieram…”, potem „pobrano N meczów” albo błąd.
- Sprawdzić na TV: po naciśnięciu „Kolory ze sklepu NBA: 36 z 40”.

## Porządek w strojach – 20.12.2026 (bez nowego APK)
- Michał: uporządkować kod i opisy po tym, jak pomiar sklepu w GitHub Actions okazał się niemożliwy.
- Actions ma już tylko `stroje.yml` (codziennie LockerVision → `uniforms.txt`); workflow i skrypt pomiaru sklepu usunięte wcześniej (37058bc).
- PODSUMOWANIE: opis trzech części – Actions (LockerVision), zadanie zaplanowane w Chrome (kolory ze sklepu), aplikacja (pobieranie i stan).
  USTALENIA: od 2027-28 mierzyć wszystkie stroje, mierzyć w Chrome Michała. Poprawione nieaktualne komentarze („co tydzień” → codziennie).
- Kod działa tak samo, nic do sprawdzenia na TV.

## Pomiar strojów – 20.12.2026 (bez nowego APK)
- Pierwszy przebieg (rano) nieudany: brak przeglądarki w chmurze. Powtórzony po południu w Chrome Michała (Claude in Chrome);
  z Polski store.nba.com przekierowuje na nbastore.eu (ten sam katalog), mierzono tam: mediana dominującego koloru tułowia ze zdjęcia produktu.
- Zmierzono 15: Icon ATL, CHA, CLE, ORL, PHI, TOR, UTA; Statement DEN, IND, LAC, NOP, POR, WAS; Classic DEN, SAS. Razem 32 z 40.
- Uzupełnione z basketballjerseyarchive.com (pomysł Michała), tylko zdjęcia produktów: City BOS 075b42, MIA 66b4d8, UTA 828385; IND Classic 1f2a5d.
  Razem 36 z 40. Nie zmierzono 4: City DET i LAC (w archiwum tylko rendery LockerVision na manekinie = te same kolory co LV), City WAS
  (zdjęcie w plenerze), DET Specter (gradient). Zostają z korektą ×1,5.
- Weryfikacja 15 ze sklepu EU: odcienie zgodne z LV (różnica ≤ 12°); TOR Icon, UTA Icon, WAS Statement – w archiwum ten sam wzór 2026-27
  co w sklepie (różnica kolorów wynika z ciemnych renderów LV). Archiwum mocno limituje ruch (Cloudflare 1015) – chodzić powoli.
- Sprawdzić na TV: kolory nowych 15 (zwłaszcza DEN Statement 1a3d82 i WAS Statement 1f2434 – granatowe, ciemniejsze niż ×1,5).

## 4.03 – 20.12.2026: stan strojów na ekranie ustawień
- Michał: w aplikacji, przy pozostałych informacjach, ile strojów pobrano / ile nie, albo jaki błąd wystąpił.
- Ekran ustawień (`MainActivity`, `Uniforms.summary`): „Stroje: N meczów – ostatnio dd.MM HH:mm pobrano N meczów” albo
  „… błąd pobierania: HTTP 404 / UnknownHostException – …” / „pobrany plik niepełny”; „Kolory ze sklepu NBA: X z Y kolorowych strojów,
  Z z korektą ×1,5”; „Ostatni pomiar sklepu: … (plik z dd)”.
- `assets/uniforms.txt` ma pierwszą linię `#info;data=…;sklep=…;mierzyc=…;pomiar=…` (starsze wersje ją pomijają). Generator nie zmienia
  pliku, gdy mecze i kolory się nie zmieniły (bez codziennych commitów). `_pomiar` w `kolory_sklep.json` = data i wynik ostatniego pomiaru.
- Automatyczny pomiar sklepu w GitHub Actions odrzucony: store.nba.com zwraca automatowi „Access Denied”. Mierzy Claude w przeglądarce
  (zadanie zaplanowane 1. dnia miesiąca, październik–czerwiec).
- Sprawdzić na TV: czy linie „Stroje” i „Kolory ze sklepu NBA” są widoczne i czy po dobie pojawia się „pobrano …”.

## 4.02 – 20.12.2026: bez tablicy w przerwie przy faulach technicznych
- Michał (Atlanta – Orlando): przy przepychankach z wieloma technicznymi wjeżdżała tablica statystyk przerwy. Teraz tablica nie wjeżdża,
  gdy w tym samym zatrzymaniu gry co przerwa (przed nią albo tuż po niej, przy niezmienionym zegarze meczu, także po syrenie / przed
  wznowieniem kwarty) jest faul techniczny (Technical, Double Technical; bez 3 s obrony). `Pbp.techAtGap`, w nagraniu wpis `boardSkipTech`.
- Zasady przerw bez zmian (Michał): długa przerwa → panel czeka na wznowienie, krótka → bez panelu.
- Sprawdzone na nagraniu Magic @ Hawks (20.12, 4.01): tablica „PRZERWA · 4. kw. 5:36” wjechała przy challenge'u Magic + technicznym Cartera
  (ten sam zegar 5:36, przerwa 3:06) – 4.02 ją blokuje. Przy 4:54 (podwójne techniczne, wyrzucenie) przerwa 2:49 < 2:55, tablicy nie było i nie będzie.
- Sprawdzić: mecz z technicznymi przy przerwie – brak tablicy, panel jak dotąd; zwykłe przerwy – tablica jak wcześniej.

## 4.01 – 20.12.2026: pasek Material/szkło bez uskoku tła
- Michał (zdjęcie z TV, Material): na styku tła pod pastylką drużyny i tła pod statystykami widoczny uskok. Tło było z dwóch kawałków
  (pod plakietką i pod tekstem). Teraz jedno tło całego paska rysuje `PillRow` (do prawej krawędzi widocznego tekstu, razem z plakietką
  przy wsuwaniu); plakietka ma już tylko kolorową pastylkę. Dotyczy Material, Material z lustrem i szkła. Nic więcej nie zmieniono.
- Sprawdzić: brak uskoku; animacja wejścia/wyjścia paska w A/B (tło rozwija się z tekstem).

## 4.00 – 19.12.2026: style „Material z lustrem” i „szkło”
- Michał: cztery wyglądy z podglądu tablicy zostają (dotychczasowy, Material, kontrast, Material z lustrem), szkło (wariant 1 z trendy-3.92) jako piąty.
  „Styl”: 0 dotychczasowy, 1 Material, 2 kontrast, 3 Material z lustrem (Material + plakietki z lustrem), 4 szkło. `Tv.style()` zwraca rodzaj (3→1, 4→3).
- Szkło: półprzezroczysta biel z jaśniejszą górą (22%→6%→12%), jasna obwódka i połysk na górnej krawędzi, pastylki i karty z rogami 16–22 dp,
  plakietki jak zabarwione szkło, numery #FFE39A, wyraźny cień pod tekstem. Bez rozmycia tła (Android 10 na TV go nie ma – dopiero Android 12).
  Tablica w przerwie: szklana karta na ciemnym podbiciu 65% (dla czytelności).
- Ustawienie „Lustro na plakietkach” zostaje (jak w stylu / tak / nie); w szkle „jak w stylu” = szklane plakietki.
- Sprawdzić: czytelność szkła na jasnym parkiecie (najsłabsza z wariantów), tablica w szkle.

## 3.99 – 19.12.2026: tablica w przerwie wg stylu, wybór lustra, Material 85%
- Tablica statystyk (przerwa i koniec meczu) zgodna ze stylem: dotychczasowy bez zmian; Material – ciemna karta (#1D1B20, 93%) z rogami 22 dp,
  wiersze w zaokrąglonych pasach, nagłówki drużyn jako pastylki, Roboto Condensed, biały tekst; kontrast – czarna nieprzezroczysta karta,
  kanciaste nagłówki, tekst o stopień grubszy (600), jaśniejszy tekst pomocniczy. W Material/kontrast bez przyciemnienia całego ekranu.
- Nowe ustawienie „Lustro na plakietkach”: jak w stylu (domyślnie; lustro tylko w dotychczasowym) / tak (w każdym stylu) / nie (płaskie).
  Dotyczy plakietek na pasku, w składach i na tablicach (`Tv.mirror`, `Tv.teamBadge`).
- Material: nowe ustawienie „Material – krycie tła” (składy i pasek) 50–100% co 5, domyślnie 85% (wcześniej stałe 93%). Tablica w przerwie: 93%.
- Sprawdzić: tablica w przerwie w Material i kontraście (czy 19 wierszy mieści się na ekranie z kartą), lustro w Material/kontraście.

## 3.98 – 19.12.2026: Material – numer przy zmianie zawodnika zostaje jasny
- Michał: przy podświetleniu zmiany (pomarańcz) numer w ciemnej pastylce zmieniał kolor na ciemny i był nieczytelny.
  Teraz numer z własnym tłem (pastylka Material) nie zmienia koloru; nazwisko, punkty i faule jak dotąd. Nic więcej nie zmieniono.
- Sprawdzić: zmiana zawodnika w Material – numer czytelny przez całe podświetlenie.

## 3.97 – 19.12.2026: bez „poświaty” po zniknięciu paska (zestaw B)
- Michał: przy chowaniu animowanego paska zostawała poświata. Przyczyna: cień (elevation 4 dp) liczony z obrysu całego paska –
  tekst się zwijał, plakietka chowała, a cień prostokąta zostawał do usunięcia okna. Teraz cień gaśnie (120 ms) na początku chowania,
  a pasek chowany przed upływem 560 ms w ogóle cienia nie dostaje (`Belka.tvHideEvent`, `hidingRows`). Nic więcej nie zmieniono.
- Sprawdzić: czy po zniknięciu paska nic nie zostaje; czy cień przy wyświetlaniu jest jak wcześniej.

## 3.96 – 18.12.2026: Material – biały tekst
- Michał: przygaszony tekst Material (#E6E0E9) słabo widoczny na TV. Pasek i nazwiska w składach teraz czysta biel jak w dotychczasowym (`Tv.nameColor`).
  Cienia pod tekstem w Material nadal brak (Michał: nie pasuje do tego stylu). Nic więcej nie zmieniono.
- Sprawdzić: czytelność paska Material na TV.

## 3.95 – 17.12.2026: pastylka drużyny w Material – tylko szersza
- Michał: 3.94 zmieniła za dużo (chodziło tylko o to, by skrót nie dochodził do zaokrąglenia). Wysokość i czcionka jak w 3.93;
  z każdej strony pastylki odstęp = promień zaokrąglenia + szerokość litery „L” (liczona dla bieżącej czcionki).
- Sprawdzić: czy skrót (np. LAL) ma po bokach prosty odcinek przed zaokrągleniem.

## 3.94 – 17.12.2026: większa pastylka drużyny w stylu Material
- Michał: w Material pastylka ze skrótem drużyny na pasku wydarzeń trochę większa. Odstęp od krawędzi 2,5 dp (było 4), szersza (+3 dp z każdej strony), skrót o 8% większy.
- Sprawdzić: czy pastylka nie wygląda na ściśniętą w pasku 36 dp.

## (bez nowego APK) – 20.12.2026: kolory strojów ze sklepu NBA, zapas ×1,5
- Michał: kolory co sezon ze zdjęć strojów w sklepie NBA; dla reszty wrócić do ×1,5 (reguła ×1,2 z 17.12 wycofana).
- Nowy plik `tools/stroje/kolory_sklep.json` (kolor tła per strój); `generuj_stroje.py` bierze kolor z niego, a gdy stroju brak –
  dawną korektę z grafiki LockerVision (białe f4f4f4, kolorowe ×1,5 jasności i ×1,1 nasycenia, czarne bez zmian).
- Na start 17 strojów zmierzonych 17.12 (m.in. MIA Statement #8a1426, CHI/HOU/WAS Icon, LAL Statement). Do zmierzenia jeszcze ok. 23 kolorowe i 2 szare.
- Sprawdzić na TV: Miami Statement (teraz czerwone, nie bordowe), czerwone Icon.

## (bez nowego APK) – 17.12.2026: nowa korekta kolorów strojów
- Michał zapytał, skąd jasność ×1,5 w `tools/stroje/generuj_stroje.py`: była dobrana na oko (od 3.55, bez pomiaru).
- Pomiar 19 strojów ze zdjęć sklepu NBA (podgląd: podglad-tv/kolory-strojow.png/html). Nowa reguła `norm()`: kolorowe (nasycenie ≥ 0,3,
  jasność > 0,25) jasność ×1,2 i nasycenie ×1,15; białe f4f4f4; szare/srebrne ×1,5; ciemne bez zmian; kolor numeru jak dawniej.
  Śr. odchyłka od sklepu ΔE 14,4 → 10,5 (przepalone czerwienie HOU/PHI/WAS i niebieskie wyraźnie bliżej).
- Przeliczone `assets/uniforms.txt` – belka pobierze je sama (raz na dobę), bez instalacji APK.
- Sprawdzić na TV: kolory plakietek, zwłaszcza Memphis Statement i złoty Lakers (teraz trochę bledsze) oraz ciemne granaty (mogą dostać obwódkę).

## 3.93 – 17.12.2026: ustawienie „Styl” (dotychczasowy / Material / kontrast)
- Michał wybrał z podglądu 7 trendów (podglad-tv/trendy-3.92.*) warianty 2 i 7 jako OPCJĘ, obok dotychczasowego wyglądu.
  Nowe ustawienie „Styl” (`Prefs.style`, `Tv.mat/hc/teamBadge/panel/numColor`), niezależne od „Animacja” (bez/A/B).
  - **Material**: pasek jako ciemna pastylka (#1D1B20, 93%), w niej płaska plakietka w kolorze stroju; kolumny składów z rogami 14 dp,
    nagłówek-pastylka, numery w pastylkach w ciemnym odcieniu stroju; bez chipów przy statystykach, bez wyróżniania akcji na pasku.
  - **Kontrast**: czarne, nieprzezroczyste tło, płaska plakietka, bez białych obwódek i kresek, numery żółte #FFD400, tekst paska o stopień grubszy,
    bez żółtego wyróżnienia na pasku.
  - W obu: bez linii w kolorze stroju z zestawu B i bez cienia pod napisami; podświetlenie zmiany zawodnika bez zmian (#EE6730).
  - Tablice w przerwie i po meczu bez zmian; belka pozioma dostaje tylko tło i plakietkę stylu.
- Sprawdzić na TV: czytelność obu stylów na jasnym parkiecie, wysokość paska w Material (36 dp), czy nic nie jest ucinane.

## 3.92 – 17.12.2026: wynik kwartami w przerwie (do chwili przerwy)
- Michał: tablica w przerwie z wynikiem kwartami jak na koniec meczu, ale tylko do chwili przerwy.
  `Pbp.qScore` (wynik kwartami narastająco po każdej akcji, z scoreValue), `Pbp.lineAt(g, team)`; kwarty rozegrane + bieżąca, na końcu suma.
- Sprawdzić: czy suma w przerwie zgadza się z wynikiem w transmisji w tej chwili (nic z przyszłości), przerwy w trakcie kwarty (bieżąca kwarta niepełna).

## 3.91 – 17.12.2026: plakietki bez jasnej linii, tablica w przerwie jak na koniec meczu
- Michał wybrał „bez jasnej linii”: `Uniforms.bevelBadge` bez białej kreski u góry (lustro 25%/15% i ciemna linia u dołu zostają).
- Nagłówki drużyn na tablicach (przerwa i koniec meczu) w tym samym stylu co plakietka na belce (wcześniej płaskie `Uniforms.badge`).
- Tablica w przerwie: kolejność wierszy jak `finalRows`, tryb compact. Liczone z przebiegu (Pbp.tstat, TS = 21): nowe faule techniczne,
  najwyższe prowadzenie, zmiany prowadzenia; pokazane też (liczone wcześniej, ukryte) punkty spod kosza (z położenia rzutu) i po stratach.
  Pominięte: punkty z kontry (brak w przebiegu); wynik kwartami doszedł w 3.92. Usunięte: punkty rezerwowych (nie ma ich na tablicy końcowej).
- Sprawdzić: liczby w przerwie vs tablica końcowa ESPN (zwłaszcza spod kosza, po stratach, zmiany prowadzenia), czy 19 wierszy mieści się na ekranie.

## 3.90 – 17.12.2026: słabsze lustro na plakietkach
- Michał: kolor plakietki (np. bordowe Miami w stroju Statement) wyraźnie inny niż płaskie tło tablic w przerwie.
  Lustro w `Uniforms.bevelBadge`: góra 25% bieli (było 38%), dół 15% ciemniej (było 20%); krawędzie bez zmian.
  Podgląd wariantów: podglad-tv/lustro-warianty.html/png (odrzucone: ramka i faktura „jak w transmisji”).
- Sprawdzić na TV: czy kolor na belce jest bliższy tłu z przerwy, a fazowanie nadal widoczne.

## 3.89 – 16.12.2026: „SAS: BONUS” zamiast „TEAM: BONUS”
- Michał: przy karze zamiast „TEAM: BONUS” skrót drużyny PRZECIWNEJ (tej, która rzuca wolne), np. faul CLE w karze → „SAS: BONUS”.
  Przed karą bez zmian: „TEAM: n” (faule drużyny faulującej). Skrót z ESPN (header → competitors → team.abbreviation), jak na plakietkach.
- Sprawdzić: napis przy 5. faulu w kwarcie / 2. faulu w ostatnich 2 min.

## 3.88 – 15.12.2026: fałszywa „zmiana” z niepełnego panelu, Guide w trakcie meczu
- Nagranie Pelicans @ Lakers (3.87): po 2. przerwie w 1. kwarcie pierwszy odczyt panelu miał tylko 5 zawodników
  (lista jeszcze się dorysowywała), a nie został uznany za niepełny. Następny, pełny odczyt („dopisani” zawodnicy
  z punktami) wyglądał jak akcja → punkt odniesienia ok. 1 min za wcześnie: belka i pasek wyprzedzały obraz,
  a po Guide cofały się (składy przeskakiwały). Teraz różnica tylko w dopisanych zawodnikach = nowy punkt wyjścia
  (`Live.onlyAdded`, wpis `baseline` w nagraniu), nie akcja.
- Guide w trakcie meczu: panel tuż po otwarciu bywa pusty → belka uznawała to za studio przed meczem
  („panel czeka na rzut sędziowski”), zamykała i otwierała panel jeszcze raz. Teraz, gdy na belce już coś było,
  czeka do 3 s, aż panel się wczyta (`Live.afterOpen`).
- Michał na TV (16.12): „zdecydowanie lepiej”.
- Sprawdzić: po przerwach i po Guide – czy w nagraniu są wpisy `baseline` zamiast fałszywego `change`, czy panel otwiera się raz.

## 3.87 – 13.12.2026: podświetlenie zmiany w kolorze piłki
- Michał: przy czarnych strojach obu drużyn podświetlenie zmiany (kolor stroju) było niewidoczne. Teraz przez 10 s tło
  jednakowe dla obu drużyn w kolorze piłki #EE6730, numer/nazwisko/punkty/faule prawie czarne (#141414); potem normalny wygląd.
- Kod: `EntriesView.SUB_BG/SUB_TXT` (belka pozioma i pionowa), `BarView.subHighlight`.
- Sprawdzić na TV: czy pomarańcz jest wyraźny i tekst czytelny (piątka w pionie i na belce).

## 3.86 – 13.12.2026: typ faulu na pasku, BONUS
- Pasek (po angielsku): zwykłe faule (osobisty, przy rzucie, loose ball, take foul, clear path…) „FOUL”; „OFFENSIVE FOUL” (też szarża),
  „FLAGRANT 1/2”, „DOUBLE FOUL”; techniczne „TECHNICAL | n TF” (n = techniczne zawodnika w meczu), 3 s w obronie „TECHNICAL (DEF. 3 SEC)” bez licznika.
- PF zawodnika = faule do 6 (osobiste, w ataku, szarża, flagrant, podwójne); techniczne nie.
- TEAM wg Rule 12-B; od faulu karanego rzutami wolnymi (ponad 4 w kwarcie / 3 w dogrywce albo 2. faul drużyny w ostatnich 2:00) do końca kwarty
  zamiast liczby „TEAM: BONUS”. Michał zmienił zdanie z 3.85 (chce BONUS – własne wyliczenie z przepisów, nie dana ESPN).
- Znacznik fauli w zdarzeniach paska: trzecie pole "F" (challenge ukrywa też techniczne z tego momentu).
- Sprawdzić: BONUS przy 5. faulu drużyny w kwarcie i przy 2. faulu w ostatnich 2 min; czy długie napisy mieszczą się w pasku.

## 3.85 – 13.12.2026: szarża i podwójny faul w licznikach fauli
- Błąd: ESPN zapisuje szarżę jako typ „Offensive Charge” (bez słowa Foul) – belka jej nie widziała (brak paska, PF zawodnika za niski).
  Teraz: faul zawodnika z paskiem „FOUL | n PF”, bez TEAM (jak Offensive Foul).
- „Double Personal Foul”: PF obu zawodnikom, pasek dla obu, bez TEAM (Rule 12-B VI). W próbce z 1.12 nie wystąpił – zapobiegawczo.
- Typy fauli ESPN (1.12.2026): Personal, Shooting, Loose Ball, Personal Take, Transition Take, Flagrant Foul Type 1 → TEAM;
  Offensive Foul, Offensive Charge → tylko PF; Technical, Double Technical, Defensive 3-Seconds Technical → pomijane;
  „Offensive Foul Turnover” to strata (nie drugi faul).
- Napis BONUS: Michał nie chce (13.12).
- Sprawdzić: przy szarży pojawia się pasek FOUL bez TEAM, PF zawodnika zgodny z ESPN.

## 3.84 – 12.12.2026: podświetlenie zmiany zawodnika 10 s
- Podświetlenie wchodzącego zawodnika (A/B) wydłużone z 5 do 10 s (`EntriesView.SUB_MS`), ostatnia sekunda gaśnie.

## 3.83 – 12.12.2026: naprawione podświetlenie zmian, większy cień
- Błąd 3.79–3.82: podświetlenie zmiany zawodnika nie działało – w trybie na żywo lista składu to sama piątka na boisku, więc
  wchodzący nie był wcale w poprzedniej liście, a kod szukał go jako „poprzednio poza boiskiem”. Teraz: każdy nowy w piątce = zmiana.
- Uwaga: podświetlenie tylko przy zwykłym biegu meczu; po synchronizacji (anchor → shownIdx = -2) nie ma podświetlenia.
- Cień tekstu paska w A/B: 3,5 dp / 2 dp (było 2,5 / 1,5).
- Potwierdzone przez Michała na TV (12.12, 22:48): podświetlenie zmian działa.

## 3.82 – 12.12.2026: wyraźniejszy cień tekstu paska w A/B
- Cień tekstu paska wydarzeń w A/B: rozmycie 2,5 dp, przesunięcie 1,5 dp (było 1 px / 1 dp – na ciemnym tle niewidoczny). Tryb bez animacji bez zmian.
- Sprawdzić: czy cień widać i czy tekst nie wygląda na rozmyty.

## 3.81 – 12.12.2026: grubsza czcionka paska w A/B (jak na podglądzie)
- Na TV tekst paska był cieńszy niż na podglądzie (system nie ma Roboto Condensed w grubości 500). Teraz Roboto Condensed
  dołączona do aplikacji (`assets/fonts/RobotoCondensed.ttf`, czcionka zmienna, licencja OFL obok): tekst 500 (ustawienie
  „półgruba”; zwykła 400, gruba 700), nazwisko 700, skrót drużyny 800 – jak na podglądzie. APK ok. 330 KB.
- Belka składów bez zmian (Michał: tam jest ok). `Tv.barFont/barText`.
- Sprawdzić: grubość tekstu paska na TV, czy nic nie jest ucinane przy długich nazwiskach.

## 3.80 – 12.12.2026: poprawki po obejrzeniu 3.79
- Pasek wydarzeń na dole podniesiony o 1% wysokości ekranu (wszystkie tryby; na górze bez zmian; belka składów bez zmian).
- B: w składach w pionie usunięta linia pod skrótem drużyny (w B nie ma żadnej, w bez/A zostaje czerwona).
- Sprawdzić: położenie paska na dole, wygląd kolumn w B.

## 3.79 – 12.12.2026: ustawienie „Animacja” (bez / A / B)
- Podgląd wariantów: pliki projektu `podglad-tv/` (HTML, PNG, `animacja-pion.mp4`). Michał wybrał jako OPCJĘ w ustawieniach:
  - **bez animacji** (domyślnie) – jak 3.78;
  - **A** – belka/kolumny wsuwają się zza krawędzi (w pionie każda kolumna ze swojej strony), pasek wydarzeń: plakietka wysuwa się,
    tekst się rozwija; wyjście odwrotnie; czcionka Roboto Condensed (`sans-serif-condensed`, cyfry `tnum`), tekst ×1,1 (pasek) / ×1,08 (składy);
  - **B** – A + linia 2 dp w kolorze stroju (pod tekstem paska, nad wierszami belki / pod nagłówkiem kolumny zamiast czerwonej)
    + cień (elevation) i rogi 3 dp na pasku i belce.
  - W A i B: zawodnik wchodzący na boisko wsuwa się i jest podświetlony 5 s w kolorze stroju (tylko przy zwykłym biegu meczu,
    nie po synchronizacji/przeskoku; pełna wymiana piątki naraz bez podświetlenia).
- Odrzucone przez Michała: nazwiska wersalikami (za dużo miejsca), podświetlanie zmiany statystyk na pasku, marginesy 5%.
- Kod: `Tv.java` (animacje, czcionka, cień), `Prefs.anim`, `Belka.showEvent/tvHideEvent/tvSlideBar/markSubs`, `BarView.subHighlight`,
  `EntriesView.subGlow`, `Uniforms.withAccent`. Tablice statystyk w przerwie bez zmian.
- Sprawdzić na TV: płynność animacji, czy cień w B nie jest ucięty, podświetlenie zmian (piątka w pionie i na belce), długie nazwiska.

## 3.78 – 12.12.2026: wygląd „fazowanej tabliczki”
- Michał wybrał z 4 wariantów 3D (podgląd: plik projektu `podglad-3d/pasek-3d.png`) wariant 3: jaśniejsza góra, ciemniejszy dół,
  jasna linia na górnej krawędzi, ciemna na dolnej, cień pod napisami. Pasek wydarzeń zostaje w jednej linii, rogi 3 dp.
- Ten sam styl na belce ze składami (poziomej: każdy wiersz osobną tabliczką, bez linii między wierszami; pionowej: kolumny i nagłówki).
- Kolor plakietki nadal z koloru stroju na dany mecz (LockerVision) – fazowanie tylko go rozjaśnia u góry i przyciemnia u dołu.
- Tablice statystyk w przerwie bez zmian. Kod: `Uniforms.bevelBadge/bevelDark`.
- Michał nie chciał zmian z 3.76/3.77: `Live.java` przywrócony do 3.75. 3.78 = 3.75 + tylko wygląd
  (rzut sędziowski bez przesunięcia z ustawień, jak w 3.75).
- Sprawdzić: czytelność na TV (jasne stroje, np. białe/złote plakietki) i czy nic nie jest ucięte.

## (bez zmiany kodu) – 12.12.2026: wzory belek wyników 2026/27
- Szukano zrzutów belek lokalnych i krajowych z sezonu 2026/27. Potwierdzone z tego sezonu tylko materiały
  prasowe (Prime Vision 23.10, ESPN 22.10); ESPN i NBC zostają przy pakietach z 2025/26, lokalne stacje
  w dużej części nowe (DAZN + naziemne, własna produkcja), brak jeszcze zrzutów w sieci.
- Raport z linkami: plik projektu `screeny-belek/belki-2026-27.md`. Obrazów nie zapisano (sieć sesji blokuje hosty).
- Sprawdzić: zrobić własne zrzuty belek z League Pass na TV, jeśli mają być wzorem.

## 3.77 – 11.12.2026
- Michał: przed 3.63 (przesunięcie −2 s działało też przy rzucie sędziowskim) pasek był równo z akcjami.
  Przywrócone: rzut sędziowski + przesunięcie z ustawień, panel zamyka się od razu. Wycofana dokładna
  synchronizacja na 1. akcji z 3.76 (panel zasłaniał początek meczu).
- Sprawdzić: nagranie od początku meczu – czy pasek trafia w czas w 1. fragmencie.

## 3.76 – 11.12.2026
- Problem: po starcie meczu panel zamykał się we właściwym momencie, ale pasek i statystyki były wyraźnie spóźnione
  (nagrania Jazz @ Lakers, 3.75). Przyczyna: synchronizacja na rzucie sędziowskim była jedynym punktem odniesienia
  aż do 1. przerwy – czas liczony od wpisu „Jump Ball” w ESPN, bez przesunięcia z ustawień.
- Zmiana: po rzucie sędziowskim panel zostaje otwarty i czeka na pierwszą akcję (synchronizacja dokładna,
  jak po zwykłym otwarciu panelu); po 90 s bez akcji zostaje synchronizacja zgrubna.
- Dodano `tools/build_apt.sh` (budowanie APK bez Android SDK). APK 3.76 podpisane NOWYM kluczem
  (stary `nbatv.keystore` niedostępny) – jednorazowa reinstalacja.
- Sprawdzić: nagranie od początku meczu – czy wpis `tipRefine`, potem `anchor` na 1. akcji i czy pasek trafia w czas.
