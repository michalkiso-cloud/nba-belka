#!/usr/bin/env python3
"""
Pomiar kolorów strojów z Channel3 (API katalogu produktów) z kontrolą zgodności z LockerVision.

Dla każdego stroju: zapytanie „<drużyna> <edycja> swingman jersey”, z wyników tylko produkty z nazwą
drużyny i edycji w tytule, kolor = średnia (Lab) głównego koloru 3–5 takich produktów (zdjęcia wersji
dziecięcych są ciemniejsze niż dorosłych – średnia to wyrównuje; test 20.12.2026 na BOS/GSW/PHI ΔE 1,6–3,2).

KONTROLA Z LOCKERVISION (żeby nie wpisać starego wzoru albo innej edycji) – kolor przyjmujemy, gdy:
  - jest bliski kolorowi przewidzianemu z grafiki LV przez z_pomiarow() (ΔE ≤ 20),
  - przy kolorowych strojach odcień zgadza się z LV (różnica ≤ 35°; LV zachowuje odcień),
  - strój ciemny w LV nie wychodzi jasny i odwrotnie.
Białe w LV zawsze f4f4f4 – sprawdzamy tylko, czy produkt Channel3 też jest jasny.
Co nie przejdzie kontroli, trafia do „_sprawdzic” w kolory_sklep.json i do raportu – te stroje
sprawdza zadanie z Chrome (zdjęcia z archiwum / sklepu EU).

City z dawnego sezonu: city_wzory.json (drużyna → „nazwa sezon” oryginału) – dopisywane do zapytania.

Użycie:
  CHANNEL3_API_KEY=... python3 channel3_pomiar.py [--tryb auto|pelny|uzupelnij|city] [--plik wyniki.tsv] [--na-sucho]
  --tryb uzupelnij: tylko stroje bez koloru w kolory_sklep.json; pelny: wszystkie; city: wszystkie City.
  --tryb auto (workflow, codziennie w dni 1–5 i 15–19): 15–19.10 pełny, dopóki nie będzie OK od 15.10;
    XI–VI uzupełniający, dopóki nie będzie OK od 1. dnia miesiąca (czyli też ponawianie po BŁĘDZIE);
    a gdy zmienił się city_wzory.json – ponownie City. Inaczej nic nie robi.
  --plik: zamiast API czyta wyniki z pliku TSV (jak z channel3-sprawdz-stroje.ps1) – do testów.
"""
import argparse, collections, datetime, json, math, os, sys, time, urllib.error, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from generuj_stroje import _lab, _hex, norm, z_pomiarow  # noqa: E402

API = 'https://api.trychannel3.com/v1/search'
EDYCJE = {'association': ('Association', ['association', 'white']), 'city': ('City', ['city']),
          'classic': ('Classic', ['classic', 'hardwood']), 'icon': ('Icon', ['icon']),
          'nba-specter': ('Specter', ['specter']), 'statement': ('Statement', ['statement'])}
PREF = ('store.nba.com', 'nike.com', 'fanatics.com')


def druzyny():
    out = {}
    for ln in open(os.path.join(HERE, 'rozpiska_2026-27.txt'), encoding='utf-8'):
        p = [x.strip() for x in ln.split('|')]
        if len(p) == 9 and p[0][:4].isdigit():
            out[p[7].split('/')[-1].split('_')[0]] = p[3]
            out[p[8].split('/')[-1].split('_')[0]] = p[5]
    return out


def de(a, b):
    return math.dist(a, b)


def szukaj(klucz_api, zapytanie):
    req = urllib.request.Request(API, data=json.dumps({'query': zapytanie, 'limit': 10}).encode(),
                                 headers={'x-api-key': klucz_api, 'Content-Type': 'application/json'})
    with urllib.request.urlopen(req, timeout=30) as r:
        prods = json.load(r).get('products', [])
    out = []
    for p in prods:
        cols = [c['hex'].lstrip('#') for c in p.get('colors') or [] if c.get('hex')]
        dom = ((p.get('offers') or [{}])[0]).get('domain', '')
        out.append({'title': p.get('title', ''), 'domain': dom, 'colors': cols})
    return out


def z_pliku(plik):
    out = collections.defaultdict(list)
    for ln in open(plik, encoding='utf-8-sig'):
        p = ln.rstrip('\r\n').split('\t')
        if len(p) >= 4:
            out[p[0]].append({'title': p[1], 'domain': p[2],
                              'colors': [x.split(':')[0].lstrip('#') for x in p[3].split(',') if x]})
    return out


def pasujace(produkty, druzyna, slowa):
    nick = 'Blazers' if druzyna.endswith('Blazers') else druzyna.split()[-1]
    ok = [p for p in produkty if p['colors'] and nick.lower() in p['title'].lower()
          and any(w in p['title'].lower() for w in slowa)]
    return sorted(ok, key=lambda p: p['domain'] not in PREF)[:5]


def zgodne(ok):
    """Średnia (Lab) głównych kolorów największej grupy produktów zgodnych ze sobą (ΔE < 15) –
    odrzuca wyniki innego sezonu/wzoru, które przeszły filtr tytułu."""
    L = [_lab(p['colors'][0]) for p in ok]
    gr = max(([y for y in L if de(x, y) < 15] for x in L), key=len)
    return _hex([sum(x[i] for x in gr) / len(gr) for i in range(3)])


def kontrola(c3, lv_bg, przewid):
    """Zwraca None, gdy kolor Channel3 zgadza się z LockerVision, albo powód odrzucenia."""
    A, P, V = _lab(c3), _lab(przewid), _lab(lv_bg)
    if de(A, P) > 35:
        return 'daleko od LV (ΔE %.0f)' % de(A, P)
    cv, ca = math.hypot(V[1], V[2]), math.hypot(A[1], A[2])
    if cv > 15 and ca > 10:
        dh = abs(math.degrees(math.atan2(V[2], V[1]) - math.atan2(A[2], A[1]))) % 360
        if min(dh, 360 - dh) > 35:
            return 'inny odcień niż LV (%.0f°)' % min(dh, 360 - dh)
    cp = math.hypot(P[1], P[2])
    if cp > 20 and ca < cp * 0.5:
        return 'szary zamiast kolorowego jak w LV'
    if (P[0] < 30) != (A[0] < 30) and abs(P[0] - A[0]) > 12:
        return 'inna jasność niż LV'
    if de(A, P) > 20 and (cv <= 15 or ca <= 10):
        return 'daleko od LV (ΔE %.0f)' % de(A, P)
    return None


def plan(sklep, mapa, dzis):
    """Tryb dla --tryb auto albo None (nic do zrobienia)."""
    import re
    m = re.search(r'^OK (\d\d)\.(\d\d)\.(\d{4})', str(sklep.get('_channel3', '')))
    ok = datetime.date(int(m.group(3)), int(m.group(2)), int(m.group(1))) if m else None
    if dzis.month == 10 and dzis.day >= 15:
        if not ok or ok < datetime.date(dzis.year, 10, 15):
            return 'pelny'
    elif dzis.month >= 11 or dzis.month <= 6:
        if not ok or ok < dzis.replace(day=1):
            return 'uzupelnij'
    if mapa and sklep.get('_channel3_mapa') != mapa:
        return 'city'
    return None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--tryb', default='uzupelnij', choices=['auto', 'pelny', 'uzupelnij', 'city'])
    ap.add_argument('--plik')
    ap.add_argument('--na-sucho', action='store_true')
    a = ap.parse_args()
    lv = json.load(open(os.path.join(HERE, 'colors.json')))
    f = os.path.join(HERE, 'kolory_sklep.json')
    sklep = json.load(open(f, encoding='utf-8'))
    team = druzyny()
    fm = os.path.join(HERE, 'city_wzory.json')
    wzory = json.load(open(fm, encoding='utf-8')).get('wzory', {}) if os.path.exists(fm) else {}
    mapa = json.dumps(wzory, sort_keys=True, ensure_ascii=False)
    if a.tryb == 'auto':
        a.tryb = plan(sklep, mapa, datetime.date.today())
        if not a.tryb:
            print('Channel3: nic do zrobienia (ostatnio: %s)' % sklep.get('_channel3', '-'))
            return
        print('Channel3: tryb', a.tryb)
    plik = z_pliku(a.plik) if a.plik else None
    klucz = os.environ.get('CHANNEL3_API_KEY')
    dzis = datetime.date.today().strftime('%d.%m.%Y')

    def blad(powod):  # zapisz stan BŁĄD (aplikacja pokaże ostrzeżenie), kolory zostają bez zmian
        print('BŁĄD:', powod)
        if not a.na_sucho:
            sklep['_channel3'] = 'BŁĄD %s: %s' % (dzis, powod)
            json.dump(sklep, open(f, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
        sys.exit(0)

    if not plik and not klucz:
        blad('brak klucza CHANNEL3_API_KEY w sekretach repozytorium')
    wynik, sprawdzic, zapytan, bledy = {}, {}, 0, 0
    for k in sorted(lv):
        t, e = k.split('_', 1)
        ed = e.replace('-edition', '')
        if ed not in EDYCJE or t not in team:
            continue
        if a.tryb == 'uzupelnij' and k in sklep:
            continue
        if a.tryb == 'city' and ed != 'city':
            continue
        bialy = norm(lv[k]['bg']) == 'f4f4f4'
        if bialy and a.tryb == 'uzupelnij':
            continue
        if plik is not None:
            prod = plik.get(k, [])
        else:
            zapytan += 1
            try:
                dop = (' ' + wzory[t]) if ed == 'city' and t in wzory else ''
                prod = szukaj(klucz, '%s%s %s swingman jersey' % (team[t], dop, EDYCJE[ed][0]))
            except urllib.error.HTTPError as ex:
                if ex.code in (401, 403):
                    blad('klucz odrzucony (HTTP %d) – sprawdź konto Channel3' % ex.code)
                if ex.code == 429:
                    blad('wyczerpany limit zapytań (HTTP 429)')
                bledy += 1
                sprawdzic[k] = 'błąd API: HTTP %d' % ex.code
                continue
            except Exception as ex:  # noqa: BLE001
                bledy += 1
                sprawdzic[k] = 'błąd API: %s' % type(ex).__name__
                if bledy >= 3 and bledy == zapytan:
                    blad('Channel3 nie odpowiada (%s)' % type(ex).__name__)
                continue
            time.sleep(0.4)
        ok = pasujace(prod, team[t], EDYCJE[ed][1])
        if not ok:
            sprawdzic[k] = 'brak produktu tej edycji'
            continue
        c3 = zgodne(ok)
        if bialy:
            if _lab(c3)[0] < 60:
                sprawdzic[k] = 'LV biały, Channel3 ciemny (%s)' % c3
            continue
        pary = [(_lab(v['bg']), _lab(sklep[x]['bg'])) for x, v in lv.items()
                if x != k and x in sklep and not x.startswith('_') and norm(v['bg']) != 'f4f4f4']
        przewid = z_pomiarow(lv[k]['bg'], pary)
        powod = kontrola(c3, lv[k]['bg'], przewid)
        if powod:
            sprawdzic[k] = '%s; Channel3 %s, z LV %s' % (powod, c3, przewid)
        else:
            wynik[k] = (c3, len(ok), przewid)
    if zapytan and bledy > zapytan // 2:
        blad('%d z %d zapytań nieudanych' % (bledy, zapytan))
    R = ['# Channel3 – pomiar %s (tryb %s, zapytań %d)' % (dzis, a.tryb, zapytan), '',
         '## Przyjęte (zgodne z LockerVision): %d' % len(wynik), '', '| strój | kolor | produktów | z LV |', '|---|---|---|---|']
    R += ['| %s | %s | %d | %s |' % (k.replace('-edition', ''), c, n, p) for k, (c, n, p) in wynik.items()]
    R += ['', '## Do sprawdzenia w Chrome (archiwum / sklep): %d' % len(sprawdzic), '']
    R += ['- %s: %s' % (k.replace('-edition', ''), v) for k, v in sprawdzic.items()]
    raport = '\n'.join(R) + '\n'
    print(raport)
    if a.na_sucho:
        return
    for k, (c, _, _) in wynik.items():
        sklep[k] = {'bg': c, 'zrodlo': 'channel3 %s' % dzis}
    if a.tryb == 'city':  # zostaw wpisy innych edycji z poprzedniego przebiegu
        sprawdzic = {**{k: v for k, v in sklep.get('_sprawdzic', {}).items() if '_city' not in k}, **sprawdzic}
    sklep['_sprawdzic'] = sprawdzic
    sklep['_channel3_mapa'] = mapa
    sklep['_channel3'] = 'OK %s: przyjęte %d, do sprawdzenia %d, zapytań %d' % (dzis, len(wynik), len(sprawdzic), zapytan)
    json.dump(sklep, open(f, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
    open(os.path.join(HERE, 'channel3-raport.md'), 'w', encoding='utf-8').write(raport)


if __name__ == '__main__':
    main()
