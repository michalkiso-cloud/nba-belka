#!/usr/bin/env python3
"""
Codzienna aktualizacja strojów z LockerVision (GitHub Actions, .github/workflows/stroje.yml).
Kolorów ze sklepu NBA tu nie mierzymy – sklep blokuje automaty; robi to zadanie zaplanowane w Chrome Michała.

Otwiera stronę https://lockervision.nba.com/schedule w zwykłej przeglądarce (Chromium, Playwright)
i zapisuje terminarz strojów, który strona sama pobiera przy wyświetlaniu (ok. 3 tygodnie wstecz
i naprzód). Następnie:
  1. podmienia/dopisuje te mecze w rozpisce (rozpiska_2026-27.txt, po numerze meczu NBA),
  2. dla strojów, których jeszcze nie znamy, pobiera grafikę i wylicza kolory (colors.json),
  3. tworzy na nowo assets/uniforms.txt (generuj_stroje.py).

Użycie: python3 aktualizuj_lv.py
"""
import asyncio, datetime, json, os, re, sys, tempfile, urllib.parse, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import generuj_stroje as gen  # noqa: E402

PLAN = os.path.join(HERE, 'rozpiska_2026-27.txt')
COLORS = os.path.join(HERE, 'colors.json')
UA = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36'


async def fetch_schedule():
    from playwright.async_api import async_playwright
    days = {}
    async with async_playwright() as p:
        b = await p.chromium.launch()
        pg = await b.new_page()

        async def on_resp(r):
            if '/api/FilterGames' in r.url or '/api/GetGames' in r.url:
                try:
                    j = await r.json()
                except Exception:
                    return
                for d in (j if isinstance(j, list) else [j]):
                    if d and d.get('gameDate'):
                        days[d['gameDate']] = d
        pg.on('response', on_resp)
        await pg.goto('https://lockervision.nba.com/schedule', wait_until='domcontentloaded', timeout=90000)
        await pg.wait_for_timeout(15000)
        # dalsze tygodnie: przycisk „Next” w pasku dat (jak przy zwykłym przeglądaniu)
        for _ in range(3):
            nxt = pg.get_by_text('Next', exact=True)
            if await nxt.count() == 0:
                break
            try:
                await nxt.first.click()
            except Exception:
                break
            await pg.wait_for_timeout(5000)
        await b.close()
    return days


def ed_slug(ed):
    return ed.strip().lower().replace(' ', '-')


def tri(img_url):
    return os.path.basename(urllib.parse.unquote(img_url or '')).split('_')[0].upper()


def to_line(day, g):
    date = datetime.datetime.strptime(day, '%m/%d/%Y').strftime('%Y-%m-%d')
    t = re.match(r'(\d+):(\d+)\s*(AM|PM)', g.get('gameTime') or '')
    hm = ''
    if t:
        h = int(t.group(1)) % 12 + (12 if t.group(3) == 'PM' else 0)
        hm = '%02d:%s' % (h, t.group(2))
    at, ht = tri(g['awayTeamUniformImg']), tri(g['homeTeamUniformImg'])
    aslug = re.sub(r'[^a-z0-9]+', '-', g['awayTeam'].lower()).strip('-')
    hslug = re.sub(r'[^a-z0-9]+', '-', g['homeTeam'].lower()).strip('-')
    akey, hkey = f"{at}_{ed_slug(g['awayTeamEdition'])}", f"{ht}_{ed_slug(g['homeTeamEdition'])}"
    line = ' | '.join([date, hm, g['gameId'], g['awayTeam'], g['awayTeamEdition'], g['homeTeam'],
                       g['homeTeamEdition'], f'{aslug}/{akey}.jpg', f'{hslug}/{hkey}.jpg'])
    return line, {akey: g['awayTeamUniformImg'], hkey: g['homeTeamUniformImg']}


def download(url, path):
    u = urllib.parse.quote(url, safe=':/?=&%')
    req = urllib.request.Request(u, headers={'User-Agent': UA})
    with urllib.request.urlopen(req, timeout=30) as r, open(path, 'wb') as f:
        f.write(r.read())


def main():
    days = asyncio.run(fetch_schedule())
    games = [(d, g) for d, v in days.items() for g in (v.get('games') or []) if not g.get('isSponserAd')]
    if not games:
        print('LockerVision nie zwrócił meczów – nic nie zmieniam.')
        return 1
    new_lines, images = {}, {}
    for d, g in games:
        ln, imgs = to_line(d, g)
        new_lines[g['gameId']] = ln
        images.update(imgs)

    # 1. rozpiska: podmiana po numerze meczu, nowe na koniec, posortowane po dacie
    head, rows = [], {}
    for ln in open(PLAN, encoding='utf-8'):
        p = [x.strip() for x in ln.rstrip('\n').split('|')]
        if len(p) == 9 and p[0][:4].isdigit():
            rows[p[2]] = ln.rstrip('\n')
        else:
            head.append(ln.rstrip('\n'))
    changed = [k for k, v in new_lines.items() if rows.get(k) != v]
    if not changed:
        print(f'Mecze z LockerVision: {len(new_lines)} – bez zmian.')
        return 0
    rows.update(new_lines)
    head = [re.sub(r'^Stan harmonogramu na .*', 'Stan harmonogramu na ' +
                   datetime.date.today().strftime('%Y-%m-%d') + ' (aktualizacja automatyczna)', h) for h in head]
    body = sorted(rows.values(), key=lambda s: (s.split('|')[0].strip(), s.split('|')[1].strip()))
    open(PLAN, 'w', encoding='utf-8').write('\n'.join(head + body) + '\n')

    # 2. nowe stroje → kolory z grafiki
    raw = json.load(open(COLORS))
    added = []
    with tempfile.TemporaryDirectory() as tmp:
        for key, url in images.items():
            if key in raw or not url:
                continue
            f = os.path.join(tmp, key + '.jpg')
            try:
                download(url, f)
                raw[key] = gen.colors_from_image(f)
                added.append(key)
            except Exception as e:
                print('Nie udało się pobrać grafiki', key, e)
    if added:
        json.dump(raw, open(COLORS, 'w'), indent=0)

    # 3. uniforms.txt
    sys.argv = [sys.argv[0]]
    gen.main()
    print(f'Mecze z LockerVision: {len(new_lines)} (zmienione/nowe: {len(changed)}), nowe stroje: {added or "brak"}')
    return 0


if __name__ == '__main__':
    sys.exit(main())
