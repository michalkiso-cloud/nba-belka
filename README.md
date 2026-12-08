# NBA Belka

Nakładka na Google TV (Sony BRAVIA XR-65X94K) do oglądania meczów NBA w League Pass **bez spoilerów**.

- Składy obu drużyn (numer + nazwisko); w trybie na żywo aktualna piątka na boisku.
- Pasek zdarzeń: kosze (PTS, AST/REB od 5, FG/3P/FT ze skutecznością, rekord sezonu/kariery), faule (z faulami drużyny), opcjonalnie pudła.
- Tablica statystyk zespołów w przerwach i pełne statystyki ESPN na koniec meczu.
- Kolory skrótów drużyn według strojów w danym meczu (LockerVision, sezon 2026-27).

## Jak działa synchronizacja

Aplikacja NBA nie udostępnia czasu meczu. NBA Belka czyta panel „Stats” (nakładka EaseLive, zgrana z obrazem)
przez usługę ułatwień dostępu. Moment, w którym zmienia się statystyka w panelu, dopasowuje do przebiegu meczu
z ESPN (`site.api.espn.com … /summary`) i dalej prowadzi mecz według godzin akcji z ESPN.

- Przed meczem: szuka rzutu sędziowskiego (przewija nagranie, aż w panelu pojawią się składy).
- Długie przerwy (≥ 2 min bez wpisu w ESPN): tablica statystyk na 20 s, potem panel czeka na wznowienie.
- Przycisk **Guide**: krótko = gra ruszyła (zegar meczu startuje), przytrzymanie = cofnij.
- W razie wątpliwości zostaje w tyle (nigdy nie wyprzedza obrazu).

## Pliki

| Plik | Co robi |
|---|---|
| `Live.java` | tryb na żywo: synchronizacja, przerwy, szukanie rzutu sędziowskiego, Guide |
| `Pbp.java` | przebieg meczu z ESPN → stan po każdej akcji, zdarzenia na pasek, statystyki drużyn |
| `PanelA11y.java` | odczyt i klikanie panelu Stats (ułatwienia dostępu) |
| `GuideKeys.java` | osobna usługa ułatwień dostępu: przycisk Guide |
| `Belka.java`, `BarView.java`, `EntriesView.java` | nakładki na ekranie (składy, pasek, tablice) |
| `BelkaService.java` | śledzenie odtwarzacza League Pass (dostęp do powiadomień) |
| `Espn.java` | terminarz i składy z ESPN |
| `Records.java` | rekordy sezonu/kariery z dziennika meczów ESPN |
| `Uniforms.java` + `assets/uniforms.txt` | kolory strojów w każdym meczu |
| `Recorder.java` | zapis przebiegu do nagrań (tryb do analizy) |
| `Keys.java` | „naciskanie” pilota przez Termux (RUN_COMMAND → adb) |
| `A11yFix.java`, `BootReceiver.java` | przywracanie usług po restarcie TV |
| `tools/analiza/odtworz.py` | odtwarzanie nagrań na tle przebiegu ESPN |
| `tools/stroje/` | rozpiska strojów, kolory z grafik i skrypt `generuj_stroje.py` |
| `tools/sondy/` | wcześniejsze aplikacje testowe (Media Test, M3 Probe, A11y Probe) |

## Budowanie

Bez Gradle'a: `bash build.sh NBA-Belka.apk` (aapt2, javac `--release 8`, d8 z build-tools 35, zipalign, apksigner).
Potrzebne Android SDK (`$HOME/android/sdk`, platforma API 33) i klucz `$HOME/android/nbatv.keystore`
(alias `nbatv`). **Klucz nie jest w repozytorium** – bez tego samego klucza nowej wersji nie da się
zainstalować na starą (`install -r`), trzeba by najpierw odinstalować.

## Instalacja na TV (z telefonu, Termux)

```
adb connect 192.168.1.46:5555
adb -s 192.168.1.46:5555 install -r "$(ls -t /sdcard/Download/NBA-Belka*.apk | head -1)"
adb -s 192.168.1.46:5555 shell pm grant pl.nbaclutch.belka android.permission.WRITE_SECURE_SETTINGS
adb -s 192.168.1.46:5555 shell pm grant pl.nbaclutch.belka com.termux.permission.RUN_COMMAND
adb -s 192.168.1.46:5555 shell settings put secure enabled_accessibility_services pl.nbaclutch.belka/pl.nbaclutch.belka.PanelA11y:pl.nbaclutch.belka/pl.nbaclutch.belka.GuideKeys
adb -s 192.168.1.46:5555 shell settings put secure accessibility_enabled 1
```

Na TV w Termuxie: `allow-external-apps=true` w `~/.termux/termux.properties`.

## Nagrania do analizy

W aplikacji: „Zapisuj przebieg: tak”. Każdy mecz zapisuje się do
`/sdcard/Android/data/pl.nbaclutch.belka/files/nagrania/<gość>_<gospodarz>_<RRRRMMDD>_<GGMM>.jsonl` (np. `lal_okc_20261208_1906.jsonl`; numer meczu ESPN w pierwszej linii)
(pozycja nagrania, odczyty panelu, synchronizacje, przerwy, Guide, pasek – bez obrazu i bez wyniku).

Pobranie na telefon:

```
adb -s 192.168.1.46:5555 pull /sdcard/Android/data/pl.nbaclutch.belka/files/nagrania /sdcard/Download/
```

Analiza: `python3 tools/analiza/odtworz.py nagranie.jsonl` – oś czasu i rozjazdy przy każdym ponownym zaczepieniu.

## Aktualizacja strojów

Nowa rozpiska z LockerVision (plik tekstowy jak `tools/stroje/rozpiska_2026-27.txt`):

```
python3 tools/stroje/generuj_stroje.py "" nowa_rozpiska.txt
```

Nowe stroje (spoza obecnych grafik): podać katalog z grafikami jako pierwszy argument.

## Automatyczna aktualizacja strojów

- `.github/workflows/stroje.yml` – co poniedziałek (6:17 UTC) GitHub Actions otwiera LockerVision w Chromium
  (`tools/stroje/aktualizuj_lv.py`), uzupełnia rozpiskę, dla nowych strojów wylicza kolory z grafik
  i tworzy `assets/uniforms.txt`. Można też uruchomić ręcznie (Actions → stroje-lockervision → Run workflow).
- NBA Belka raz na dobę pobiera `assets/uniforms.txt` z GitHuba (wymaga publicznego repozytorium);
  bez tego używa pliku wbudowanego w APK.
