#!/usr/bin/env python3
"""
Pomiar kolorów strojów ze zdjęć produktów w sklepie NBA (store.nba.com) – uruchamiany w GitHub Actions co sezon.

Dla każdego stroju kolorowego lub srebrnego/szarego z colors.json (białe i czarne pomijamy – Michał, 20.12.2026)
wyszukuje w sklepie koszulkę Swingman danej drużyny i edycji, pobiera zdjęcie produktu i liczy dominujący
kolor tkaniny (mediana największej grupy pikseli innych niż białe tło).
Wynik: kolory_sklep_auto.json (do przejrzenia; generuj_stroje.py używa tylko kolory_sklep.json).

Użycie: python3 zmierz_sklep.py [--wszystkie]   (domyślnie tylko stroje, których brak w kolory_sklep.json)
"""
import asyncio, colorsys, io, json, os, re, sys, urllib.request
HERE = os.path.dirname(os.path.abspath(__file__))
UA = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36'


def do_zmierzenia(wszystkie):
    raw = json.load(open(os.path.join(HERE, 'colors.json')))
    znane = {}
    f = os.path.join(HERE, 'kolory_sklep.json')
    if os.path.exists(f):
        znane = json.load(open(f, encoding='utf-8'))
    out = []
    for k, v in sorted(raw.items()):
        r, g, b = [int(v['bg'][i:i + 2], 16) / 255 for i in (0, 2, 4)]
        H, S, V = colorsys.rgb_to_hsv(r, g, b)
        kolorowy = S >= 0.3 and V > 0.25
        szary = S < 0.12 and 0.15 < V <= 0.55
        if (kolorowy or szary) and (wszystkie or k not in znane):
            out.append(k)
    return out


def druzyny():
    m = {}
    for ln in open(os.path.join(HERE, 'rozpiska_2026-27.txt'), encoding='utf-8'):
        p = [x.strip() for x in ln.split('|')]
        if len(p) == 9 and p[0][:4].isdigit():
            m[os.path.basename(p[7]).split('_')[0]] = p[3]
            m[os.path.basename(p[8]).split('_')[0]] = p[5]
    return m


def edycja(k):
    e = k.split('_', 1)[1].replace('-edition', '').replace('nba-', '')
    return e.replace('-', ' ').title()          # icon → Icon, specter → Specter


def dominujacy(data):
    from PIL import Image
    im = Image.open(io.BytesIO(data)).convert('RGB')
    im.thumbnail((300, 300))
    px = [p for p in im.getdata() if not (min(p) > 225 and max(p) - min(p) < 20)]   # bez białego tła
    if len(px) < 500:
        return None, 0
    bins = {}
    for p in px:
        bins.setdefault(tuple(c // 32 for c in p), []).append(p)
    big = max(bins.values(), key=len)
    c0 = [sorted(x[i] for x in big)[len(big) // 2] for i in range(3)]
    grp = [p for p in px if sum((a - b) ** 2 for a, b in zip(p, c0)) < 40 ** 2]
    med = [sorted(x[i] for x in grp)[len(grp) // 2] for i in range(3)]
    return '%02x%02x%02x' % tuple(med), len(grp) / len(px)


async def main():
    from playwright.async_api import async_playwright
    wszystkie = '--wszystkie' in sys.argv
    lista, names = do_zmierzenia(wszystkie), druzyny()
    wynik = {}
    async with async_playwright() as p:
        b = await p.chromium.launch()
        pg = await b.new_page(user_agent=UA, viewport={'width': 1280, 'height': 1600})
        for k in (lista[:3] if '--test' in sys.argv else lista):
            team, ed = names.get(k.split('_')[0], k.split('_')[0]), edycja(k)
            q = f'{team} {ed} Edition swingman jersey'
            try:
                await pg.goto('https://store.nba.com/?query=' + urllib.request.quote(q), wait_until='domcontentloaded', timeout=60000)
                await pg.wait_for_timeout(4000)
                tiles = await pg.eval_on_selector_all('img', '''els => els.map(e => [e.alt || '', e.currentSrc || e.src || ''])''')
            except Exception as e:
                print('błąd', k, e); continue
            nick = team.split()[-1].lower()
            kand = [(a, s) for a, s in tiles if 'jersey' in a.lower() and nick in a.lower()
                    and f'{ed.lower()} edition' in a.lower() and s.startswith('http')]
            # najnowszy sezon w nazwie (np. 2026/27) na początek
            kand.sort(key=lambda t: -max([int(y) for y in re.findall(r'20(\d\d)/\d\d', t[0])] or [0]))
            if not kand:
                tyt = await pg.title()
                print('brak produktu', k, '| zapytanie:', q, '| strona:', tyt, '| obrazków:', len(tiles),
                      '|', [a for a, s in tiles if a][:3])
                continue
            alt, src = kand[0]
            src = re.sub(r'([?&])w=\d+', r'\1w=600', src)
            try:
                req = urllib.request.Request(src, headers={'User-Agent': UA})
                kolor, udz = dominujacy(urllib.request.urlopen(req, timeout=30).read())
            except Exception as e:
                print('błąd zdjęcia', k, e); continue
            print(k, kolor, f'{udz:.0%}', '|', alt)
            if kolor:
                wynik[k] = {'bg': kolor, 'udzial': round(udz, 2), 'produkt': alt, 'zdjecie': src}
        await b.close()
    json.dump(wynik, open(os.path.join(HERE, 'kolory_sklep_auto.json'), 'w', encoding='utf-8'), indent=1, ensure_ascii=False)
    print(len(wynik), 'z', len(lista), 'zmierzonych')


if __name__ == '__main__':
    asyncio.run(main())
