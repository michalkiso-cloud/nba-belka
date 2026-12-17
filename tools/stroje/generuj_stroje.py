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
import colorsys, glob, json, os, sys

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
    """Korekta koloru z grafiki LockerVision (17.12.2026, pomiar 19 strojów ze zdjęć sklepu NBA):
    białe → f4f4f4; szare/srebrne (małe nasycenie) jasność ×1,5; kolorowe (nasycenie ≥ 0,3, jasność > 0,25)
    jasność ×1,2 i nasycenie ×1,15; ciemne bez zmian. Kolor numeru (fg) jak dawniej ×1,5. Śr. odchyłka od sklepu ΔE ok. 10,5 (było 14,4 przy ×1,5).
    Odstają nadal stroje, które LockerVision renderuje za ciemno (np. MIA Statement) – patrz USTALENIA.md."""
    r, g, b = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    H, S, V = colorsys.rgb_to_hsv(r, g, b)
    if S < 0.12 and V > 0.55:
        return 'f4f4f4'
    if fg:  # kolor numeru (obwódka przy czarnych strojach) – bez zmian względem 3.55
        V = min(1, V * 1.5) if V > 0.15 else V
    elif S >= 0.3 and V > 0.25:
        V = min(1, V * 1.2)
        S = min(1, S * 1.15)
    elif S < 0.12 and V > 0.15:
        V = min(1, V * 1.5)
    r, g, b = colorsys.hsv_to_rgb(H, S, V)
    return '%02x%02x%02x' % (int(r * 255), int(g * 255), int(b * 255))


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
    cols = {k: {'bg': norm(v['bg']), 'fg': norm(v['fg'], True) if v['fg'] else None} for k, v in raw.items()}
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
    open(out, 'w').write('\n'.join(lines) + '\n')
    print(len(lines), 'meczów zapisano do', out)
    if missing:
        print('Brak grafik dla strojów:', ', '.join(sorted(missing)))


if __name__ == '__main__':
    main()
