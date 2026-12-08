"""Sonda: jakie dane strona LockerVision pobiera sama przy zwykłym przeglądaniu."""
import json, asyncio
from playwright.async_api import async_playwright

async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        pg = await b.new_page()
        got = []
        async def on_resp(r):
            if '/api/FilterGames' in r.url or '/api/GetGames' in r.url:
                try: got.append((r.url.split('?')[1] if '?' in r.url else '', await r.json()))
                except Exception: pass
        pg.on('response', on_resp)
        await pg.goto('https://lockervision.nba.com/schedule', wait_until='domcontentloaded', timeout=90000)
        await pg.wait_for_timeout(15000)
        for q, j in got:
            keys = [k for k in q.split('&') if not k.lower().startswith('ref')]
            days = j if isinstance(j, list) else [j]
            ds = [d['gameDate'] for d in days]
            n = sum(len(d.get('games') or []) for d in days)
            print('RESP', keys, 'dni', len(ds), ds[:1], ds[-1:], 'meczów', n)
        g = None
        for q, j in got:
            days = j if isinstance(j, list) else [j]
            for d in days:
                if d.get('games'): g = d['games'][0]; break
            if g: break
        print('GAMEKEYS', json.dumps({k: (v if not isinstance(v, str) or len(v) < 80 else v[:80]) for k, v in g.items()}) if g else None)
        await b.close()

asyncio.run(main())
