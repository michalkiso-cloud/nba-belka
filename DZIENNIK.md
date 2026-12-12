# Dziennik zmian NBA Belki (krótko: wersja, co zmieniono, co sprawdzić)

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
