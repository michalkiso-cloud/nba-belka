#!/usr/bin/env python3
"""
Odtwarza nagranie NBA Belki (plik .jsonl z /sdcard/Android/data/pl.nbaclutch.belka/files/nagrania/)
na tle przebiegu meczu z ESPN i pokazuje:
  - oś czasu: pozycja w nagraniu → co NBA Belka zrobiła (synchronizacja, przerwy, Guide, pasek),
  - rozjazdy: przy każdym ponownym zaczepieniu – o ile sekund poprzednia synchronizacja
    przewidywała tę akcję za wcześnie (−) albo za późno (+) w nagraniu.

Użycie:
  python3 odtworz.py nagranie.jsonl [summary.json]
Bez summary.json pobiera przebieg z ESPN (site.api.espn.com) po identyfikatorze meczu z nagrania.
Nie wypisuje wyniku meczu.
"""
import json, sys, urllib.request
from datetime import datetime


def mmss(ms):
    if ms is None or ms < 0:
        return '  –  '
    s = int(ms // 1000)
    return f'{s // 3600}:{s // 60 % 60:02d}:{s % 60:02d}'


def load_plays(game_id, path=None):
    if path:
        d = json.load(open(path))
    else:
        url = f'https://site.api.espn.com/apis/site/v2/sports/basketball/nba/summary?event={game_id}'
        d = json.load(urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})))
    plays = {}
    for i, p in enumerate(d.get('plays', [])):
        try:
            w = datetime.fromisoformat(p['wallclock'].replace('Z', '+00:00')).timestamp() * 1000
        except Exception:
            w = None
        plays[p['id']] = {'i': i, 'per': p['period']['number'], 'clock': p['clock']['displayValue'],
                          'type': p['type']['text'].replace('\n', ' '), 'text': p.get('text', ''), 'wall': w}
    return plays


def main():
    if len(sys.argv) < 2:
        print(__doc__); return
    ev = [json.loads(l) for l in open(sys.argv[1], encoding='utf-8') if l.strip()]
    head = ev[0] if ev and ev[0].get('type') == 'start' else {}
    gid = head.get('gameId')
    print(f"Mecz {head.get('game', '?')} (ESPN {gid}), NBA Belka {head.get('version', '?')}")
    print(f"Ustawienia: opóźnienie {head.get('offsetS')} s, synchronizacja po {head.get('anchorN')}. akcji, "
          f"tylko punkty: {head.get('ptsOnly')}, szukanie rzutu sędziowskiego: {head.get('skipStudio')}\n")
    plays = load_plays(gid, sys.argv[2] if len(sys.argv) > 2 else None)

    prev = None          # poprzednie zaczepienie: (wall, atPos, playId)
    drift = []
    last_status = None
    for e in ev[1:]:
        t, pos = e.get('type'), e.get('pos')
        line = None
        if t == 'anchor':
            p = plays.get(e.get('playId'), {})
            desc = f"{p.get('per', '?')}Q {p.get('clock', '?'):>5}  {p.get('type', '')}: {p.get('text', '')[:60]}"
            if prev and p.get('wall') and prev[0]:
                predicted = prev[1] + (p['wall'] - prev[0])
                err = (predicted - e['atPos']) / 1000.0
                drift.append((err, e.get('status', '')))
                desc += f"   [rozjazd poprzedniej synchronizacji: {err:+.1f} s]"
            line = f"ZACZEPIENIE w {mmss(e['atPos'])}  → {desc}"
            prev = (p.get('wall'), e['atPos'], e.get('playId'))
        elif t == 'change':
            line = f"zmiana w panelu ({e.get('team')}), wykryta w {mmss(e.get('detectPos'))}, okienko {e.get('ageMs', 0) / 1000:.1f} s"
        elif t in ('syncStart', 'syncFail', 'breakStart', 'refineEnd', 'guideShort', 'guideLong', 'panelClose', 'sessionEnd'):
            names = {'syncStart': 'start synchronizacji', 'syncFail': 'synchronizacja nieudana', 'breakStart': 'PRZERWA',
                     'refineEnd': 'koniec dokładnej synchronizacji', 'guideShort': 'Guide – wznowienie',
                     'guideLong': 'Guide – cofnij', 'panelClose': 'panel zamknięty', 'sessionEnd': 'koniec oglądania'}
            line = names[t] + (f" ({e.get('status')})" if e.get('status') else '')
        elif t == 'probe':
            line = f"szukanie: {mmss(e.get('seekTo'))} → {'składy są' if e.get('full') else 'pusto'}"
        elif t == 'jump':
            line = f"przewinięcie o {e.get('ms', 0) / 1000:+.0f} s"
        elif t == 'ticker':
            line = f"   pasek: {e.get('team')}  {e.get('text')}"
        elif t == 'board':
            line = f"   tablica: {e.get('title')}"
        elif t == 'key':
            line = f"   pilot: klawisz {e.get('code')}"
        elif t == 'tick' and e.get('status') != last_status:
            last_status = e.get('status')
            line = f"   stan: {last_status}"
        if line:
            print(f"{mmss(pos)}  {line}")

    if drift:
        errs = [d for d, _ in drift]
        print(f"\nRozjazdy przy ponownych zaczepieniach ({len(errs)}): "
              + ', '.join(f'{x:+.1f}' for x in errs))
        print("(+) = NBA Belka pokazywała akcje za późno, (−) = za wcześnie. "
              "Po wyciętej przerwie duży plus oznacza po prostu długość wycięcia.")


if __name__ == '__main__':
    main()
