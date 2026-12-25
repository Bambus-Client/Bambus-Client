"""Bambus Client – die großen 3D-Flügel als Pixel-Art, jeder mit eigener Form.

Gezeichnet wird auf 128 x 64 Pixeln mit wenigen festen Farben. Schulter links (x = 0), Spitze rechts;
der linke Flügel wird im Spiel gespiegelt. Je Flügel entstehen (512 x 256, jeder Pixel 4 x 4 groß):
  <id>_hinten.png  hintere Ebene
  <id>_vorne.png   vordere Ebene (liegt im Spiel davor und dahinter, das gibt Tiefe)
  <id>.png         beides zusammen (Vorschau, Launcher)
Die Vorderkante (KANTE) muss zu Kosmetik.FORMEN in der Mod passen.
Danach flügel_block.py für die Bilder im Blockbench-Stil aufrufen.

Aufruf: python3 werkzeuge/flügel_pixel.py <zielordner> [id ...]"""
import math
import os
import random
import sys

import numpy as np
from PIL import Image

from capes_pixel import BAYER, Bild, rgb

W, H, GROB = 128, 64, 4

KANTE = {
    "engel": ((0, 47), (10, 32), (24, 17), (40, 8), (58, 4), (76, 5), (92, 11)),
    "seraph": ((0, 32), (40, 27), (84, 25), (127, 30)),
    "phoenix": ((0, 40), (30, 27), (70, 22), (127, 20)),
    "aurora": ((0, 36), (127, 28)),
    "nachtschwinge": ((0, 30), (12, 15), (28, 6), (48, 3), (76, 6), (96, 13)),
    "kristall": ((0, 36), (127, 24)),
    "sakura": ((0, 34), (14, 23), (34, 14), (60, 8), (88, 6), (114, 9)),
    "bambus": ((0, 38), (40, 26), (127, 9)),
    "drache": ((0, 38), (12, 26), (26, 13), (38, 6), (127, 15)),
    "cyber": ((0, 38), (14, 24), (30, 11), (78, 8)),
    "schmetterling": ((0, 38), (30, 22), (60, 11), (100, 6)),
}


def leer():
    return Bild(b=W, h=H)


def kante(name, x):
    return float(np.interp(x, *zip(*KANTE[name])))


# ==================================================================== Formen

def bogen(p0, p1, p2, n=48):
    """Quadratische Bézier-Kurve als Punktliste."""
    t = np.linspace(0, 1, n)[:, None]
    return (1 - t) ** 2 * np.array(p0, float) + 2 * t * (1 - t) * np.array(p1, float) + t * t * np.array(p2, float)


YY, XX = np.mgrid[0:H, 0:W].astype(float)


def feld(linie):
    """Je Pixel: Weg s entlang der Linie (0 bis 1) und Abstand (negativ = oben/außen)."""
    linie = np.asarray(linie, float)
    a, d = linie[:-1], np.diff(linie, axis=0)
    laenge = np.hypot(d[:, 0], d[:, 1])
    weg = np.concatenate(([0], np.cumsum(laenge)))
    rx, ry = XX[..., None] - a[:, 0], YY[..., None] - a[:, 1]
    t = np.clip((rx * d[:, 0] + ry * d[:, 1]) / np.maximum(laenge ** 2, 1e-9), 0, 1)
    abstand = np.hypot(rx - t * d[:, 0], ry - t * d[:, 1])
    i = abstand.argmin(axis=2)[..., None]
    nimm = lambda f: np.take_along_axis(f, i, 2)[..., 0]
    s = (weg[:-1][i[..., 0]] + nimm(t) * laenge[i[..., 0]]) / weg[-1]
    return s, np.copysign(nimm(abstand), nimm(ry * d[:, 0] - rx * d[:, 1]))


def streifen(bild, linie, breite, farbe, umriss=None):
    """
    Fläche entlang einer Linie. {breite(s)} = halbe Breite, {farbe(s, u, x, y)} = Farbe (None = Loch);
    s läuft von 0 bis 1 über die Länge, u von -1 (oben/außen) bis 1 über die Breite.
    """
    s, abstand = feld(linie)
    halb = np.vectorize(breite)(s)
    flaeche(bild, np.abs(abstand) <= halb, lambda x, y: farbe(s[y, x], abstand[y, x] / max(halb[y, x], 1e-6), x, y), umriss)


def flaeche(bild, maske, farbe, umriss=None):
    rand = np.pad(maske, 1)
    innen = rand[:-2, 1:-1] & rand[2:, 1:-1] & rand[1:-1, :-2] & rand[1:-1, 2:]
    for y, x in zip(*np.nonzero(maske)):
        f = umriss if umriss and not innen[y, x] else farbe(x, y)
        if f:
            bild.p(int(x), int(y), f)


def vieleck(punkte):
    m = leer()
    m.v("#ffffff", *[(round(x), round(y)) for x, y in punkte])
    return np.array(m.i)[..., 3] > 0


def stufe(farben, wert, x, y):
    """Farbe einer Reihe; zwischen zwei Farben wird gerastert."""
    w = min(max(wert, 0), 0.9999) * (len(farben) - 1)
    i = int(w)
    return farben[i + (BAYER[y % 4][x % 4] / 16 < w - i)]


def feder(bild, von, bis, dicke, farben, umriss, kruemmung=0.0, spitze=None):
    """Einzelne Feder: heller Kiel, eine Licht- und eine Schattenseite, runde Spitze."""
    hell, mitte, dunkel = farben
    dx, dy = bis[0] - von[0], bis[1] - von[1]
    knick = ((von[0] + bis[0]) / 2 + dy * kruemmung, (von[1] + bis[1]) / 2 - dx * kruemmung)

    def farbe(s, u, x, y):
        if spitze and s > .8:
            return spitze[0] if u < .2 else spitze[1]
        return hell if u < -.25 else mitte if u < .45 else dunkel
    streifen(bild, bogen(von, knick, bis), lambda s: dicke * min(1, .45 + 2 * s) * math.sqrt(max(0, 1 - max(0, (s - .8) / .2) ** 2)) + .3,
             farbe, umriss)


def linie(bild, punkte, dicke, farben, umriss=None, ende=.5):
    """Ast, Knochen oder Metallarm: oben hell, unten dunkel, zur Spitze dünner."""
    streifen(bild, punkte, lambda s: dicke * (1 - (1 - ende) * s),
             lambda s, u, x, y: farben[0] if u < -.2 else farben[1] if u < .5 else farben[2], umriss)


# ==================================================================== Flügel

def engel():
    """Hoch aufgestellter Schwanenflügel mit langen, weichen Federn."""
    h, v = leer(), leer()
    weiss, rand = ("#ffffff", "#e8eefa", "#bccbe6"), "#8296bd"
    hand = [(124, 27), (120, 36), (113, 44), (105, 51), (96, 56), (86, 60), (76, 62)]
    for i, ziel in reversed(list(enumerate(hand))):
        x = 88 - i * 5
        feder(h, (x, kante("engel", x) + 1), ziel, 4.4, weiss, rand, .1)
    arm = [(66, 62), (56, 61), (46, 60), (37, 60), (28, 60), (20, 61), (12, 62), (5, 62)]
    for i, ziel in enumerate(arm):
        x = 52 - i * 7
        feder(h, (x, kante("engel", x) + 1), ziel, 4.4, weiss, rand, .06)
    for reihe, (laenge, dicke) in enumerate(((21, 3.7), (12, 3.2))):
        for i in range(14):
            x = 86 - i * 6.4 - reihe * 2
            w = math.radians(48 + 50 * i / 13)
            y = kante("engel", x)
            feder(v, (x, y), (x + math.cos(w) * laenge, y + math.sin(w) * laenge), dicke, weiss, "#9fb1d3", .05)
    return h, v


def seraph():
    """Sechs Schwingen: drei schmale Flügel je Seite, elfenbein mit Gold."""
    h, v = leer(), leer()
    elfen, gold, rand = ("#fff9e2", "#f6e2ab", "#dcb566"), ("#fff0a0", "#ffc83f", "#cf8c1c"), "#8a5a16"

    def schwinge(wurzel, knick, ende, hinten, n, laenge):
        arm = bogen(wurzel, knick, ende)
        for i in range(n):
            t = i / (n - 1)
            von = arm[int((.12 + .88 * t) * 47)]
            bis = [hinten[0][k] * (1 - t) + hinten[1][k] * t for k in (0, 1)]
            bis[1] += math.sin(math.pi * t) * hinten[2]
            feder(h, von, bis, 3.3, elfen, rand, .08, ("#ffc83f", "#cf8c1c"))
        for i in range(n):
            t = i / (n - 1)
            von = arm[int((.05 + .9 * t) * 47)]
            bis = np.array([hinten[0][k] * (1 - t) + hinten[1][k] * t for k in (0, 1)]) - von
            feder(v, von, von + bis / np.hypot(*bis) * laenge, 2.6, gold, rand)
        linie(v, arm, 1.8, ("#fff6c4", "#ffd75e", "#b9811f"), rand)

    schwinge((1, 34), (8, 48), (30, 52), ((3, 54), (66, 62), 4), 8, 8)
    schwinge((1, 32), (40, 22), (86, 26), ((18, 46), (126, 34), 5), 12, 9)
    schwinge((1, 30), (12, 6), (52, 4), ((16, 26), (92, 5), 5), 10, 8)
    return h, v


def phoenix():
    """Reines Feuer: Flammenzungen, die nach oben schlagen, innen weißglühend."""
    h, v = leer(), leer()
    zungen = [((24, 6), 6), ((50, 2), 7), ((82, 2), 8), ((112, 5), 8), ((126, 22), 8), ((114, 40), 8), ((90, 52), 8), ((62, 60), 7), ((32, 62), 6)]
    hitze = np.full((H, W), -1.0)
    for bis, dicke in zungen:
        wurzel = np.array((2 + .16 * bis[0], 38 + (bis[1] - 34) * .22))
        knick = (wurzel + bis) / 2 + (4, 9)                       # Spitzen züngeln nach oben
        s, abstand = feld(bogen(wurzel, knick, bis))
        halb = dicke * np.where(s < .35, .8 + .57 * s, 1 - (np.maximum(0, s - .35) / .65) ** 1.3) + .2
        glut = (1 - np.abs(abstand) / halb) * .55 + (1 - s) * .62
        hitze = np.where(np.abs(abstand) <= halb, np.maximum(hitze, glut), hitze)
    farben = ("#b3201c", "#dd3a18", "#f8681a", "#ff9a26", "#ffc93c", "#ffec7a", "#fffbdc")
    flaeche(h, hitze >= 0, lambda x, y: stufe(farben, hitze[y, x] * .82, x, y), "#7a1420")
    flaeche(v, hitze > .62, lambda x, y: stufe(farben, hitze[y, x] * .82, x, y))
    for x, y in ((66, 5), (98, 13), (121, 12), (123, 36), (104, 56), (78, 61), (38, 1)):   # Funken
        h.r(x, y, 2, 2, "#ffb52e")
    return h, v


def aurora():
    """Polarlicht: fünf wehende Lichtbänder ohne Federn."""
    h, v = leer(), leer()
    baender = (("#e6d4ff", "#b57bff", "#7a46e0", "#4a2aa8"), ("#c8e2ff", "#5cb2ff", "#2f74e6", "#2348ac"),
               ("#c9fbff", "#3fe0ee", "#1fa5cf", "#17689e"), ("#d6ffe6", "#46f0b0", "#1cbf94", "#137a76"),
               ("#eaffc9", "#9af25c", "#48c455", "#1f8252"))
    for i, farben in enumerate(baender):
        ende_x, ende_y = (100, 118, 126, 112, 84)[i], (5, 14, 29, 45, 58)[i]
        t = np.linspace(0, 1, 80)
        x = ende_x * t
        y = 36 + (ende_y - 36) * t ** .9 + np.sin(t * 8.5 + i * 1.1) * 4.6 * np.minimum(1, t * 2.5)
        streifen(h if i % 2 else v, np.stack([x, y], 1),
                 lambda s: 1.3 + 5 * math.sin(math.pi * min(1, s * 1.02 + .02)) ** .7 * (1 - .25 * s),
                 lambda s, u, px, py, f=farben: stufe(f, (u + 1) / 2 + (.12 if px % 5 == 0 else 0), px, py))
    return h, v


def nachtschwinge():
    """Sieben breite, überlappende Sichelklingen, schwarz mit violetter Schneide und Sternen."""
    h, v = leer(), leer()
    zufall = random.Random(4)
    klingen = [((86, 9), (124, 16), (125, 50)), ((72, 6), (110, 22), (108, 59)), ((57, 5), (94, 27), (88, 62)),
               ((43, 6), (76, 31), (67, 63)), ((29, 9), (58, 35), (46, 62)), ((17, 17), (40, 38), (26, 61)), ((6, 25), (22, 42), (8, 59))]
    for von, knick, bis in klingen:
        def farbe(s, u, x, y):
            if u < -.72:
                return "#c77dff" if s > .25 else "#7b3fc4"
            if u < -.45:
                return "#5a2a9c"
            return "#1b1230" if u < .5 else "#110a20"
        streifen(h, bogen(von, knick, bis), lambda s: 10.5 * (1 - s) ** .7 * min(1, .75 + s) + .3, farbe, "#07040f")
    for _ in range(60):
        x, y = zufall.randrange(6, 112), zufall.randrange(8, 54)
        if h.i.getpixel((x, y))[:3] == rgb("#1b1230")[:3]:
            h.p(x, y, zufall.choice(("#ffffff", "#e2c4ff", "#8f6cd8")))
    for i in range(9):   # kurze Panzerfedern an der Vorderkante
        x = 88 - i * 10
        y = kante("nachtschwinge", x)
        feder(v, (x, y), (x + 9 - i * .7, y + 11), 3.8, ("#4b2c7d", "#2c1a4e", "#1b1230"), "#07040f", .1)
    return h, v


def kristall():
    """Wenige große Eiskristalle mit geschliffenen Flächen, strahlenförmig."""
    h, v = leer(), leer()
    hell, mitte, dunkel, tief, rand = "#e9fcff", "#8fe3ff", "#3fa9ea", "#2069b8", "#123f7c"

    def kristallspitze(bild, von, bis, dicke):
        von, bis = np.array(von, float), np.array(bis, float)
        r = (bis - von) / np.hypot(*(bis - von))
        q = np.array([-r[1], r[0]]) * dicke
        if q[1] > 0:
            q = -q                           # q zeigt nach oben: dort liegt das Licht
        hals, bauch = von + r * 5, von + (bis - von) * .7
        innen = q * .25
        ganz = [von, hals + q * .8, bauch + q, bis, bauch - q, hals - q * .8]
        flaeche(bild, vieleck(ganz), lambda x, y: mitte)
        for ecken, f in (([hals + q * .8, bauch + q, bauch + innen, hals + innen], hell),
                         ([bauch + q, bis, bauch + innen], mitte),
                         ([hals + innen, bauch + innen, bauch - q, hals - q * .8], dunkel),
                         ([bauch + innen, bis, bauch - q], tief)):
            flaeche(bild, vieleck(ecken), lambda x, y, f=f: f)
        kontur = [tuple(np.round(p).astype(int)) for p in ganz + [von]]
        bild.l(rand, *[(int(a), int(b)) for a, b in kontur])
        a, b = np.round(hals + q * .45).astype(int), np.round(bauch + q * .55).astype(int)
        bild.l("#ffffff", (int(a[0]), int(a[1])), (int((a[0] + b[0]) / 2), int((a[1] + b[1]) / 2)))

    for von, bis, dicke in (((10, 26), (56, 1), 4), ((20, 27), (98, 5), 4.5), ((22, 38), (120, 44), 4.5), ((12, 46), (58, 62), 4)):
        kristallspitze(h, von, bis, dicke)
    for von, bis, dicke in (((3, 32), (26, 2), 5), ((14, 32), (82, 8), 6.5), ((12, 36), (126, 24), 8.5), ((10, 41), (94, 58), 6.5), ((3, 42), (24, 62), 5)):
        kristallspitze(v, von, bis, dicke)
    return h, v


BLUETE = ("..aa.aa..",
          ".abbabba.",
          ".abbcbba.",
          "aabccbbaa",
          "abbcgcbba",
          "aabcccbaa",
          ".abbabba.",
          ".abb.bba.",
          "..a...a..")
KNOSPE = (".aa..",
          "abba.",
          "abcba",
          ".abba",
          "..aa.")


def sakura():
    """Hängekirsche: ein Ast, von dem Blütenzweige herabhängen."""
    h, v = leer(), leer()
    zufall = random.Random(11)
    toene = ({"a": "#ff9cc4", "b": "#ffc9de", "c": "#ffe9f2", "g": "#e0457f"},
             {"a": "#f277a8", "b": "#ffa3c8", "c": "#ffd3e4", "g": "#c22e68"})
    ast = [(x, kante("sakura", x)) for x in range(0, 115, 2)]
    laengen = {8: 26, 19: 38, 30: 44, 42: 47, 54: 44, 66: 46, 78: 38, 90: 32, 101: 24, 111: 14}
    for x, laenge in laengen.items():
        y = kante("sakura", x)
        bild = h if (x // 6) % 2 else v
        zweig = [(x + math.sin(k * .55 + x) * 1.6 + k * .32, y + k * laenge / 12) for k in range(13)]
        bild.l("#6e4433", *[(round(a), round(b)) for a, b in zweig])
        for k in range(2, 13, 2):
            a, b = zweig[k]
            ton = toene[zufall.random() < .4]
            if k > 9:
                bild.bild(round(a) - 2, min(H - 5, round(b) - 1), ton, *KNOSPE, spiegel=k % 4 == 0)
            else:
                bild.bild(round(a) - 4 + zufall.choice((-2, 0, 2)), round(b) - 4, ton, *BLUETE)
    linie(v, ast, 2.6, ("#a56a4c", "#7a4a36", "#4b2a20"), "#2f1a14", .45)
    for x in (4, 25, 48, 73, 96, 109):
        v.bild(x, max(0, round(kante("sakura", x + 4)) - 6), toene[x % 2], *BLUETE)
    for x, y in ((14, 58), (88, 55), (104, 47), (118, 36), (122, 24), (36, 62)):   # fallende Blätter
        h.punkte("#ffb3d1", (x, y), (x + 1, y), (x + 1, y + 1)); h.p(x, y + 1, "#f277a8")
    return h, v


def bambus():
    """Fächer aus vier Bambusrohren mit Blattbüscheln an den Knoten."""
    h, v = leer(), leer()

    def blatt(bild, x, y, winkel, laenge):
        w = math.radians(winkel)
        ziel = (x + math.cos(w) * laenge, y + math.sin(w) * laenge)
        streifen(bild, bogen((x, y), ((x + ziel[0]) / 2, (y + ziel[1]) / 2 - 1.5), ziel),
                 lambda s: 3 * math.sin(math.pi * min(1, s * .85 + .1)) ** .8 + .2,
                 lambda s, u, px, py: "#a6e04e" if u < -.1 else "#5fb236", "#1f5a24")

    def rohr(bild, bis, dicke, abschnitt):
        von = np.array((0, 38), float)
        r = np.array(bis, float) - von
        laenge = np.hypot(*r); r /= laenge
        winkel = math.degrees(math.atan2(r[1], r[0]))
        for n in range(2, int(laenge / abschnitt) + 1):
            k = von + r * n * abschnitt
            if n * abschnitt < laenge - 2:
                blatt(bild, k[0], k[1], winkel + (38 if n % 2 else -40), 15)
        for d in (-34, 2, 36):
            blatt(bild, *(von + r * (laenge - 14)), winkel + d, 14)
        streifen(bild, [von, von + r * (laenge - 10)], lambda s: dicke,
                 lambda s, u, x, y: "#3d6b1d" if (s * (laenge - 10)) % abschnitt < 1.3 else
                 "#e0ee8c" if u < -.35 else "#a9cc4f" if u < .4 else "#6f9a34", "#2f5217")

    rohr(h, (70, 4), 2, 13); rohr(h, (118, 42), 2, 14); rohr(h, (52, 62), 2, 12)
    rohr(v, (124, 10), 2.8, 15); rohr(v, (94, 60), 2.4, 14)
    return h, v


def drache():
    """Gespannte Flughaut zwischen langen Fingerknochen, mit Krallen und Rissen."""
    h, v = leer(), leer()
    hand = np.array((38, 6), float)
    finger = [(126, 15), (120, 40), (97, 57), (66, 62), (36, 61)]
    wurzel = (3, 60)
    rand = [(0, 38), (12, 26), (26, 13), (38, 6)]
    kette = [np.array(p, float) for p in finger + [wurzel]]
    umriss = list(rand) + [finger[0]]
    for a, b in zip(kette[:-1], kette[1:]):
        for t in np.linspace(0, 1, 14)[1:]:
            p = a * (1 - t) + b * t
            zur = hand - p
            umriss.append(tuple(p + zur / np.hypot(*zur) * math.sin(math.pi * t) * .24 * np.hypot(*(b - a))))
    haut = ("#3a1250", "#5c1a63", "#8a2168", "#bd2f63", "#e24f5e")

    def hautfarbe(x, y):
        d = math.hypot(x - hand[0], y - hand[1]) / 92
        w = math.atan2(y - hand[1], x - hand[0])
        falte = math.sin(w * 30) * .09
        return stufe(haut, d + falte, x, y)
    flaeche(h, vieleck(umriss), hautfarbe, "#22082e")
    for x, y, b, hh in ((103, 36, 3, 4), (105, 40, 2, 3), (76, 47, 3, 2), (77, 49, 2, 4)):   # Risse
        h.z.rectangle((x, y, x + b - 1, y + hh - 1), fill=(0, 0, 0, 0))
    bein = ("#cfc4d6", "#8d8198", "#544a5e")
    for f in finger:
        knick = (hand + np.array(f)) / 2 + (2, -3)
        linie(v, bogen(hand, knick, f), 2.4, bein, "#221a2a", .68)
    linie(v, rand, 2.8, bein, "#221a2a", .85)
    for von, bis in (((38, 6), (44, 0)), ((36, 6), (31, 0))):   # Krallen
        streifen(v, [von, bis], lambda s: 1.9 * (1 - s) + .3, lambda s, u, x, y: "#fff3d6", "#5c4a36")
    return h, v


def cyber():
    """Maschinenflügel: Metallarm mit vier Panzerplatten und Neon-Leitungen."""
    h, v = leer(), leer()
    neon, glut = "#3dff8a", "#c8ffde"
    platten = [((4, 38), (18, 25), (30, 50), (14, 62)), ((21, 23), (37, 14), (60, 46), (38, 62)),
               ((41, 14), (59, 12), (96, 38), (70, 58)), ((63, 12), (82, 10), (126, 22), (104, 40))]
    for nr, p in enumerate(platten):
        m = vieleck(p)
        flaeche(h, m, lambda x, y: "#27313f" if (x + y) % 11 else "#1b232e", "#0a0f16")
        a, b, c, d = (np.array(q, float) for q in p)
        zu = lambda s, t: tuple(int(round(k)) for k in (a * (1 - s) + b * s) * (1 - t) + (d * (1 - s) + c * s) * t)
        h.l("#4a5a6e", zu(.1, .06), zu(.9, .06)); h.l("#4a5a6e", zu(.08, .08), zu(.08, .9))
        h.l(neon, zu(.05, .97), zu(.95, .97)); h.l(neon, zu(.95, .97), zu(.95, .5))   # leuchtende Kante
        h.l(neon, zu(.5, .15), zu(.5, .5), zu(.3, .66), zu(.3, .84))
        h.l("#1f9c5a", zu(.72, .15), zu(.72, .4))
        x, y = zu(.3, .84)
        h.r(x - 1, y - 1, 3, 3, glut)
        x, y = zu(.72, .42)
        h.r(x - 1, y - 1, 2, 2, neon)
    arm = [(x, kante("cyber", x)) for x in range(0, 79, 2)]
    linie(v, arm, 3.2, ("#93a5ba", "#5b6b80", "#333e4d"), "#0a0f16", .75)
    for x in (15, 31, 60):   # Gelenke
        y = round(kante("cyber", x))
        v.kreis(x, y, 4.2, "#0a0f16"); v.kreis(x, y, 3.2, "#5b6b80"); v.kreis(x, y, 1.9, neon); v.p(x, y, "#ffffff")
    v.v("#93a5ba", (76, 5), (92, 8), (77, 11)); v.l(neon, (79, 8), (88, 8))
    return h, v


def schmetterling():
    """Monarchfalter: großer runder Vorderflügel, tropfenförmiger Hinterflügel."""
    h, v = leer(), leer()

    def rund(punkte, n=10):
        p = [np.array(q, float) for q in punkte]
        aus = []
        for i in range(len(p)):   # Catmull-Rom: weiche, geschlossene Linie
            a, b, c, d = p[i - 1], p[i], p[(i + 1) % len(p)], p[(i + 2) % len(p)]
            for t in np.linspace(0, 1, n, endpoint=False):
                aus.append(tuple(.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3)))
        return aus

    def fluegel(bild, form, wurzel, adern, breite):
        m = vieleck(rund(form))
        saum = m.copy()
        for _ in range(breite):
            r = np.pad(saum, 1)
            saum = saum & r[:-2, 1:-1] & r[2:, 1:-1] & r[1:-1, :-2] & r[1:-1, 2:]
        weit = max(math.hypot(x - wurzel[0], y - wurzel[1]) for x, y in form)
        flaeche(bild, m, lambda x, y: stufe(("#ffd24a", "#ffae2b", "#ff8a1c", "#ee6512"),
                                            math.hypot(x - wurzel[0], y - wurzel[1]) / weit, x, y) if saum[y, x] else "#1a100c")
        for ziel in adern:
            bild.l("#1a100c", wurzel, ziel)
        ring = [p for p in rund(form, 4)]
        mx, my = np.mean([p[0] for p in ring]), np.mean([p[1] for p in ring])
        for nr, (x, y) in enumerate(ring):
            x, y = round(x + (mx - x) * .055), round(y + (my - y) * .09)
            if math.hypot(x - wurzel[0], y - wurzel[1]) > weit * .5:
                bild.r(x, y, 2 if nr % 2 else 1, 2 if nr % 2 else 1, "#fff6e0")

    fluegel(h, [(1, 40), (28, 38), (62, 35), (86, 42), (88, 54), (70, 62), (38, 62), (12, 54)], (2, 41),
            [(80, 41), (83, 53), (66, 59), (40, 60), (18, 55)], 4)
    fluegel(v, [(0, 38), (28, 21), (62, 7), (96, 1), (112, 7), (108, 22), (94, 34), (64, 41), (28, 42)], (1, 39),
            [(98, 5), (106, 12), (102, 23), (88, 34), (64, 39)], 4)
    v.l("#1a100c", (44, 18), (62, 26), (54, 40))
    return h, v


DESIGNS = dict(engel=engel, seraph=seraph, phoenix=phoenix, aurora=aurora, nachtschwinge=nachtschwinge, kristall=kristall,
               sakura=sakura, bambus=bambus, drache=drache, cyber=cyber, schmetterling=schmetterling)


def speichere(name, ziel):
    hinten, vorne = (b.i for b in DESIGNS[name]())
    ganz = hinten.copy()
    ganz.alpha_composite(vorne)
    for endung, bild in (("_hinten", hinten), ("_vorne", vorne), ("", ganz)):
        bild.resize((W * GROB, H * GROB), Image.NEAREST).save(os.path.join(ziel, name + endung + ".png"), optimize=True)


if __name__ == "__main__":
    ziel = sys.argv[1] if len(sys.argv) > 1 else "fluegel"
    os.makedirs(ziel, exist_ok=True)
    for name in sys.argv[2:] or DESIGNS:
        speichere(name, ziel)
    print("fertig:", ", ".join(sys.argv[2:] or DESIGNS))
