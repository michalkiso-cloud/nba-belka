"""Sonda: jak strona LockerVision pobiera terminarz (do jednorazowego sprawdzenia)."""
import json, asyncio
from playwright.async_api import async_playwright

async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        pg = await b.new_page()
        seen = []
        async def on_resp(r):
            ct = r.headers.get('content-type', '')
            if 'json' in ct:
                try:
                    body = await r.text()
                except Exception:
                    body = ''
                seen.append((r.request.method, r.url.split('?')[0], r.status, body[:600]))
        pg.on('response', on_resp)
        r = await pg.goto('https://lockervision.nba.com/schedule', wait_until='domcontentloaded', timeout=90000)
        print('STATUS', r.status if r else None, await pg.title())
        await pg.wait_for_timeout(20000)
        print('TITLE2', await pg.title())
        for m, u, s, body in seen:
            print('JSON', m, s, u)
            print('   ', body.replace('\n', ' ')[:600])
        txt = await pg.inner_text('body')
        print('TEXT', txt[:1500].replace('\n', ' | '))
        await b.close()

asyncio.run(main())
