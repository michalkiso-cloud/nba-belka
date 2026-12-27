#!/usr/bin/env python3
"""
Tworzy assets/uniforms.txt (kolory strojów w każdym meczu) dla NBA Belki.

Wejście:
  - rozpiska z LockerVision (format jak rozpiska_2026-27.txt: 9 pól oddzielonych |,
    pola 8 i 9 to ścieżki grafik strojów gości i gospodarzy, np. .../ATL_icon-edition.jpg)
  - colors.json: kolory wyciągnięte z grafik (tło koszulki 'bg' i kolor numeru 'fg')

Użycie:
  python3 generuj_stroje.py [obrazy_katalog] [rozpiska.txt] [wyjście]
Bez argumentów: używa colors.json z tego folderu (bez ponownego czytania grafik).
Z katalogiem grafik: najpierw wylicza colors.json na nowo (potrzebny Pillow).
"""
import colorsys, datetime, glob, json, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
NBA2ESPN = {'GSW': 'GS', 'NOP': 'NO', 'NYK': 'NY', 'SAS': 'SA', 'UTA': 'UTAH', 'WAS': 'WSH'}


def colors_from_image(path):
    """Kolor tułowia koszulki (mediana) i kolor numeru (piksele różne od tła) z jednej grafiki."""
    from PIL import Image
    def med(px):
        n = len(px) // 2
        return tuple(sorted(p[i] for p in px)[n] for i in range(3))
    def dist(a, b):
        return sum((x - y) ** 2 for x, y in zip(a, b)) ** .5
    im = Image.open(path).convert('RGB'); W, H = im.size
    body = im.crop((int(W * .45), int(H * .40), int(W * .55), int(H * .46))).resize((40, 24))
    c = med(list(body.getdata()))
    num = im.crop((int(W * .43), int(H * .30), int(W * .57), int(H * .37))).resize((56, 28))
    px = [p for p in num.getdata() if dist(p, c) > 90]
    acc = med(px) if len(px) > 30 else None
    return {'bg': '%02x%02x%02x' % c, 'fg': ('%02x%02x%02x' % acc) if acc else None}


def extract(img_dir):
    out = {}
    for f in sorted(glob.glob(os.path.join(img_dir, '*', '*.jpg'))):
        out[os.path.basename(f)[:-4]] = colors_from_image(f)
    return out


def norm(h, fg=False):
    """Grafiki są w cieniu: białe → f4f4f4, kolorowe jaśniej (×1,5), czarne bez zmian.
    Wartość dobrana na oko (3.55). Dokładne kolory kolorowych strojów są w kolory_sklep.json (pomiar ze zdjęć
    sklepu NBA) – ta korekta działa tylko dla strojów, których tam nie ma (np. nowych w trakcie sezonu)."""
    r, g, b = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    H, S, V = colorsys.rgb_to_hsv(r, g, b)
    if S < 0.12 and V > 0.55:
        return 'f4f4f4'
    V = min(1, V * 1.5) if V > 0.15 else V
    if not fg:
        S = min(1, S * 1.1)
    r, g, b = colorsys.hsv_to_rgb(H, S, V)
    return '%02x%02x%02x' % (int(r * 255), int(g * 255), int(b * 255))


def mierzyc(h):
    """Strój kolorowy albo srebrny/szary – tylko do licznika w aplikacji („X z Y kolorowych strojów, Z z korektą ×1,5”).

    Mierzymy w sklepie wszystkie stroje (od sezonu 2027-28 także białe i czarne); każdy zmierzony kolor ma
    pierwszeństwo. Białe i ciemne bez pomiaru i tak nie dostają korekty ×1,5, więc licznik ich nie obejmuje.
    """
    r, g, b = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    H, S, V = colorsys.rgb_to_hsv(r, g, b)
    return (S >= 0.3 and V > 0.25) or (S < 0.12 and 0.15 < V <= 0.55)


def sklep():
    """Kolory tła zmierzone ze zdjęć produktów w sklepie NBA (store.nba.com): {strój: 'rrggbb'}."""
    f = os.path.join(HERE, 'kolory_sklep.json')
    if not os.path.exists(f):
        return {}
    return {k: v['bg'] for k, v in json.load(open(f, encoding='utf-8')).items() if not k.startswith('_')}


def sprany(lv, zm):
    """Pomiar ze zdjęcia „sprany”: ciemny, mocny kolor wyszedł szarawy (odblask na materiale).
    Ten sam odcień co LV (±30°), ale nasycenie niższe o > 0,2 i kolor ciemny (V < 0,5) – np. PHX Icon
    zmierzony #3f3b60 zamiast fioletu Suns. Takie pomiary pomijamy i bierzemy norm() ×1,5 (Michał, 27.12.2026)."""
    (h1, s1, v1), (h2, s2, v2) = [colorsys.rgb_to_hsv(*[int(x[i:i + 2], 16) / 255 for i in (0, 2, 4)]) for x in (lv, zm)]
    dh = abs(h1 - h2) * 360
    return s1 >= 0.3 and v2 < 0.5 and s1 - s2 > 0.2 and min(dh, 360 - dh) <= 30


def _lab(h):
    """sRGB 'rrggbb' → CIE Lab (D65)."""
    c = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    c = [v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in c]
    x = (0.4124 * c[0] + 0.3576 * c[1] + 0.1805 * c[2]) / 0.9505
    y = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]
    z = (0.0193 * c[0] + 0.1192 * c[1] + 0.9505 * c[2]) / 1.089
    f = [t ** (1 / 3) if t > 0.008856 else 7.787 * t + 16 / 116 for t in (x, y, z)]
    return [116 * f[1] - 16, 500 * (f[0] - f[1]), 200 * (f[1] - f[2])]


def _hex(L):
    fy = (L[0] + 16) / 116; fx = fy + L[1] / 500; fz = fy - L[2] / 200
    x, y, z = [(t ** 3 if t ** 3 > 0.008856 else (t - 16 / 116) / 7.787) * w for t, w in ((fx, 0.9505), (fy, 1), (fz, 1.089))]
    c = [3.2406 * x - 1.5372 * y - 0.4986 * z, -0.9689 * x + 1.8758 * y + 0.0415 * z, 0.0557 * x - 0.2040 * y + 1.0570 * z]
    c = [min(1, max(0, v)) for v in c]
    c = [12.92 * v if v <= 0.0031308 else 1.055 * v ** (1 / 2.4) - 0.055 for v in c]
    return '%02x%02x%02x' % tuple(round(v * 255) for v in c)


def z_pomiarow(h, pary, k=3):
    """Kolor stroju bez pomiaru, przewidziany z par (kolor LV, kolor zmierzony) innych strojów:
    3 najbliższe w Lab stroje LV, ich średnia poprawka (ważona 1/(odległość+1)) dodana do koloru LV.
    Analiza 20.12.2026 (82 pary): śr. błąd ΔE 5,4 wobec 12,3 dla norm() ×1,5. Odcień LV jest zachowany,
    różni się jasność i nasycenie, a LV daje identyczny kolor różnym strojom (np. 4 różne granaty),
    więc żaden wzór nie odtworzy ich dokładnie – pomiar ze zdjęcia zawsze ma pierwszeństwo."""
    if len(pary) < k:
        return norm(h)
    q = _lab(h)
    d = sorted((sum((a - b) ** 2 for a, b in zip(q, lx)) ** 0.5, lx, ly) for lx, ly in pary)[:k]
    w = [1 / (e + 1) for e, _, _ in d]
    return _hex([q[j] + sum(wi * (ly[j] - lx[j]) for wi, (_, lx, ly) in zip(w, d)) / sum(w) for j in range(3)])


def lum(h):
    r, g, b = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    f = lambda c: c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4
    return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b)


def spec(cols, key):
    """tło, kolor napisu, obwódka (tylko przy bardzo ciemnych strojach)."""
    c = cols[key]; bg = c['bg']; L = lum(bg)
    txt = '10223a' if L > 0.4 else 'ffffff'
    border = ''
    if L < 0.02:
        fg = c['fg']
        border = fg if fg and lum(fg) > 0.08 else '9fb1c6'
    return bg, txt, border


def main():
    img_dir = sys.argv[1] if len(sys.argv) > 1 else None
    plan = sys.argv[2] if len(sys.argv) > 2 else os.path.join(HERE, 'rozpiska_2026-27.txt')
    out = sys.argv[3] if len(sys.argv) > 3 else os.path.join(HERE, '..', '..', 'assets', 'uniforms.txt')
    raw = extract(img_dir) if img_dir else json.load(open(os.path.join(HERE, 'colors.json')))
    if img_dir:
        json.dump(raw, open(os.path.join(HERE, 'colors.json'), 'w'), indent=0)
    shop = sklep()
    odrz = {k for k, v in raw.items() if k in shop and sprany(v['bg'], shop[k])}
    for k in sorted(odrz):
        print('pomiar odrzucony (sprany):', k, raw[k]['bg'], '->', shop[k], '; zamiast tego ×1,5:', norm(raw[k]['bg']))
    shop = {k: v for k, v in shop.items() if k not in odrz}
    # białe zawsze czysta biel f4f4f4, także gdy pomiar sklepu wyszedł lekko niebieskawy (decyzja Michała 20.12.2026)
    # bez pomiaru: przewidywanie z par LV→zdjęcie (z_pomiarow), a gdy par za mało – dawne norm() ×1,5
    pary = [(_lab(v['bg']), _lab(shop[k])) for k, v in raw.items() if k in shop and norm(v['bg']) != 'f4f4f4']
    cols = {k: {'bg': 'f4f4f4' if norm(v['bg']) == 'f4f4f4' else (shop.get(k) or (norm(v['bg']) if k in odrz else z_pomiarow(v['bg'], pary))), 'fg': norm(v['fg'], True) if v['fg'] else None} for k, v in raw.items()}
    json.dump(cols, open(os.path.join(HERE, 'colors_norm.json'), 'w'), indent=0)
    lines, missing = [], set()
    for ln in open(plan, encoding='utf-8'):
        p = [x.strip() for x in ln.split('|')]
        if len(p) != 9 or not p[0][:4].isdigit():
            continue
        a = os.path.basename(p[7])[:-4]; h = os.path.basename(p[8])[:-4]
        if a not in cols or h not in cols:
            missing.add(a if a not in cols else h); continue
        at, ht = a.split('_')[0], h.split('_')[0]
        lines.append('|'.join([p[0], NBA2ESPN.get(at, at), NBA2ESPN.get(ht, ht), *spec(cols, a), *spec(cols, h),
                               p[4].replace(' Edition', ''), p[6].replace(' Edition', '')]))
    # nagłówek dla aplikacji (ekran ustawień): ile kolorowych strojów ma kolor ze sklepu NBA
    kol = [k for k, v in raw.items() if mierzyc(v['bg'])]
    ks = os.path.join(HERE, 'kolory_sklep.json')
    meta = json.load(open(ks, encoding='utf-8')) if os.path.exists(ks) else {}
    info = '#info;data=%s;sklep=%d;mierzyc=%d;pomiar=%s' % (
        datetime.date.today().isoformat(), sum(1 for k in kol if k in shop), len(kol), str(meta.get('_pomiar', '')).replace(';', ','))
    if meta.get('_channel3'):  # stan pomiaru z Channel3 (OK/BŁĄD) – aplikacja ostrzega o błędzie
        info += ';c3=' + str(meta['_channel3']).replace(';', ',')
    body = '\n'.join(lines) + '\n'
    if os.path.exists(out):  # bez zmian w meczach i kolorach → zostaw plik (i datę), żeby nie było codziennych commitów
        old = open(out).read().split('\n', 1)
        if len(old) == 2 and old[0].startswith('#info;') and old[1] == body and \
                old[0].split(';', 2)[2] == info.split(';', 2)[2]:
            print('uniforms.txt bez zmian'); return
    open(out, 'w').write(info + '\n' + body)
    print(len(lines), 'meczów zapisano do', out)
    if missing:
        print('Brak grafik dla strojów:', ', '.join(sorted(missing)))


if __name__ == '__main__':
    main()
