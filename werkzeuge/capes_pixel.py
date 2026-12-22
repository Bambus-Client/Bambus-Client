"""Bambus Client – Umhänge als Pixel-Art.

Gezeichnet wird auf 40 x 64 Pixeln (vierfache Vanilla-Auflösung) mit wenigen festen Farben: keine Verläufe,
kein Leuchten, keine Kantenglättung. Je Umhang entstehen:
  <id>.png       1280 x 640, Minecraft-Cape-Layout (64 x 32 Raster), jeder gezeichnete Pixel 5 x 5 groß
  <id>_anim.png  200 x 320, nahtlos kachelbare Animations-Ebene (läuft im Spiel in ganzen Pixeln)
Die Laufrichtung der Animation steht in Kosmetik.CAPE_ANIMATION.

Aufruf: python3 capes_pixel.py <zielordner> [id ...]"""
import math
import os
import random
import sys

from PIL import Image, ImageDraw

B, H = 40, 64          # Pixel je Seite
GROB = 5               # Größe eines gezeichneten Pixels in der Textur
SC = 4                 # gezeichnete Pixel je Minecraft-Pixel
BAYER = ((0, 8, 2, 10), (12, 4, 14, 6), (3, 11, 1, 9), (15, 7, 13, 5))


def rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


class Bild:
    """Kleine Leinwand mit harten Pixeln."""

    def __init__(self, grund=None, b=B, h=H):
        self.i = Image.new("RGBA", (b, h), rgb(grund) if grund else (0, 0, 0, 0))
        self.z = ImageDraw.Draw(self.i)
        self.z.fontmode = "1"
        self.b, self.h = b, h

    def p(self, x, y, f):
        if 0 <= x < self.b and 0 <= y < self.h:
            self.i.putpixel((x, y), rgb(f))

    def punkte(self, f, *orte):
        for x, y in orte:
            self.p(x, y, f)

    def r(self, x, y, b, h, f):
        self.z.rectangle((x, y, x + b - 1, y + h - 1), fill=rgb(f))

    def l(self, f, *orte):
        self.z.line(orte, fill=rgb(f))

    def v(self, f, *orte):
        self.z.polygon(orte, fill=rgb(f))

    def kreis(self, mx, my, r, f, wenn=None):
        """Kreis um die Pixelmitte; {wenn(x, y)} lässt nur einen Teil stehen."""
        for y in range(math.floor(my - r), math.ceil(my + r) + 1):
            for x in range(math.floor(mx - r), math.ceil(mx + r) + 1):
                if (x - mx) ** 2 + (y - my) ** 2 <= r * r and (wenn is None or wenn(x, y)):
                    self.p(x, y, f)

    def bild(self, x, y, farben, *zeilen, spiegel=False):
        """Von Hand gesetzte Pixel: ein Zeichen je Pixel, Leerzeichen und Punkt = frei."""
        for j, zeile in enumerate(zeilen):
            for i, c in enumerate(reversed(zeile) if spiegel else zeile):
                if c not in " .":
                    self.p(x + i, y + j, farben[c])

    def raster(self, y0, y1, oben, unten):
        """Übergang zweier Farben als Punktraster."""
        for y in range(y0, y1):
            for x in range(self.b):
                self.p(x, y, unten if BAYER[y % 4][x % 4] < (y - y0 + 0.5) / (y1 - y0) * 16 else oben)


# ==================================================================== Motive

def halm(c, x, b, y0, y1, dunkel, mittel, hell, knoten):
    """Bambushalm mit Knoten an den Zeilen {knoten}."""
    c.r(x, y0, b, y1 - y0, mittel)
    c.r(x + b - max(1, b // 3), y0, max(1, b // 3), y1 - y0, dunkel)
    c.r(x + (1 if b > 3 else 0), y0, 1, y1 - y0, hell)
    for y in knoten:
        c.r(x - (b > 3), y, b + 2 * (b > 3), 1, hell)
        c.r(x, y + 1, b, 1, dunkel)


BLATT = ("..a........",      # Büschel aus drei Blättern, links angewachsen
         ".aba.......",
         ".abba......",
         "k.abbaaaa..",
         ".kabbbbbbaa",
         "..kabbccc..",
         "...abbc....",
         "....abbc...",
         ".....abc...",
         "......a....")


def bambus():
    c = Bild("#1f3d2b")
    for x in (3, 16, 29):   # ferne Halme, nur angedeutet
        c.r(x, 0, 3, H, "#294d35")
        for y in range((x * 5) % 13, H, 17):
            c.r(x, y, 3, 1, "#1f3d2b")
    f = {"a": "#a8c95a", "b": "#6f9c3d", "c": "#47702f", "k": "#8fb34f"}
    halm(c, 4, 6, 0, H, "#4f7a34", "#7da544", "#b4cf69", (9, 28, 47))
    halm(c, 31, 5, 0, H, "#47702f", "#6f9c3d", "#a8c95a", (3, 19, 40, 57))
    c.bild(10, 6, f, *BLATT)
    c.bild(20, 1, f, *BLATT, spiegel=True)
    c.bild(20, 38, f, *BLATT, spiegel=True)
    # Panda, der zwischen den Halmen sitzt und knabbert
    p = {"s": "#23242b", "S": "#3a3c46", "w": "#f1ece0", "g": "#cfc7b8", "d": "#a79e90", "n": "#15151a", "o": "#ffffff",
         "h": "#b4cf69", "m": "#7da544", "k": "#4f7a34"}
    c.bild(8, 23, p,
           "...sss..........sss.....",
           "..sSSss........ssSSs....",
           "..sSsswwwwwwwwwwssss....",
           "..ssswwwwwwwwwwwwwss....",
           "...swwwwwwwwwwwwwwws....",
           "...wwwwwwwwwwwwwwwww....",
           "..wwwwsswwwwwwsswwwww...",
           "..wwwssoswwwwsossswww...",
           "..wwsssnswwwwsnssswww...",
           "..wwssssswwwwssssswwg...",
           "..wwwsssswnnwssssswwg...",
           "..wwwwwwwwnnwwwwwwwgg...",
           "...wwwwwwwwwwwwwwwwg....",
           "...gwwwwwnwwnwwwwwgg....",
           "....ggwwwwnnwwwwggg.....",
           "...sssgggwwwwgggsss.....",
           "..sSsssssgggggssssss....",
           ".sSSsssswwwwwwwssssss...",
           ".sSsssswwwwwwwwwsssss...",
           ".sSssswwwwwwwwwwwssss...",
           ".ssssswwwwwwwwwwwssss...",
           "..sssswwwwwwwwwwgssss...",
           "...sssswwwwwwwwggsss....",
           "...wwwwwwwwwwwwwggg.....",
           "..ssswwwwwwwwwwwggsss...",
           ".sSSsswwwwwwwwwggsSSss..",
           "sSddSsswwwwwwwggsSddSss.",
           "sSddSssswwwwwggssSddSss.",
           "sSSSSsssggggggssssSSSss.",
           ".ssssss........sssssss..")
    for i in range(13):   # der Halm in seinen Pfoten
        x, y = 8 + i, 45 - i // 2
        c.punkte("#b4cf69", (x, y))
        c.punkte("#7da544", (x, y + 1))
        c.punkte("#4f7a34", (x, y + 2))
    c.r(13, 42, 1, 3, "#dfeaa0")
    c.r(14, 41, 4, 5, "#23242b")
    c.r(15, 41, 2, 1, "#3a3c46")
    c.r(9, 53, 22, 1, "#16301f")
    c.r(0, 58, B, 6, "#2f5a34")   # Moos
    random.seed(4)
    for x in range(B):
        c.r(x, 57 - random.choice((0, 0, 1, 1, 2)), 1, 3, "#3f7440")
        if random.random() < .3:
            c.p(x, 60 + random.randrange(4), "#4d8748")
    a = Bild()
    for x, y in ((13, 8), (28, 43)):
        a.bild(x, y, {"a": "#c9dd7c", "b": "#8fb34f"}, "a..", "bab", ".b.")
    return c, a, "#1f3d2b", "#4f7a34"


def neon():
    c = Bild("#1d5b3a")
    leiter, gold, zinn = "#3f8f5a", "#d9b24a", "#c9ccd0"
    c.r(0, 0, B, 1, "#174a2f")
    wege = [((14, 22), (14, 14), (8, 8), (8, 0)), ((17, 22), (17, 12), (13, 8), (13, 5)), ((20, 22), (20, 0)),
            ((23, 22), (23, 11), (28, 6), (28, 0)), ((26, 22), (26, 15), (34, 7), (34, 3)),
            ((14, 41), (14, 47), (5, 56), (5, 63)), ((17, 41), (17, 50), (11, 56), (11, 60)), ((20, 41), (20, 53)),
            ((23, 41), (23, 48), (29, 54), (29, 63)), ((26, 41), (26, 45), (35, 54), (35, 58)),
            ((11, 25), (4, 25), (4, 14)), ((11, 28), (0, 28)), ((11, 34), (7, 34), (3, 38), (3, 47)), ((11, 37), (9, 37), (9, 44)),
            ((29, 25), (36, 25), (36, 12)), ((29, 29), (39, 29)), ((29, 34), (32, 34), (36, 38), (36, 49)), ((29, 37), (32, 40), (32, 45))]
    for w in wege:
        c.l(leiter, *[k for o in w for k in o])
    for x, y in ((13, 5), (34, 3), (11, 60), (20, 53), (35, 58), (4, 14), (3, 47), (9, 44), (36, 12), (36, 49), (32, 45)):
        c.r(x - 1, y - 1, 3, 3, gold)
        c.p(x, y, "#14301f")
    # Chip in der Mitte
    for i in range(5):
        for x, y, b, h in ((13 + 3 * i, 21, 2, 2), (13 + 3 * i, 41, 2, 2)):
            c.r(x, y, b, h, zinn)
            c.r(x + 1, y, 1, h, "#8f949c")
    for y in (24, 27, 30, 33, 36, 39):
        c.r(10, y, 2, 2, zinn); c.r(29, y, 2, 2, zinn)
        c.r(10, y + 1, 2, 1, "#8f949c"); c.r(29, y + 1, 2, 1, "#8f949c")
    c.r(12, 23, 17, 18, "#25272c")
    c.r(12, 23, 17, 1, "#3d4047"); c.r(12, 23, 1, 18, "#3d4047"); c.r(12, 40, 17, 1, "#16171b")
    c.r(14, 25, 2, 2, "#16171b")
    c.bild(17, 27, {"a": "#8c929b"}, "aa..aaa", "aa.aaaa", "aa.aaa.", "aa.....", "...aaa.", "aa.aaaa", "aa..aaa", "aa.....", "aa.....")
    # Bauteile
    for x, y in ((24, 57), (15, 57)):   # Widerstände
        c.r(x, y, 7, 3, "#d6b98a"); c.r(x, y + 2, 7, 1, "#a98a5c")
        for i, f in enumerate(("#8a3b2a", "#2f2f33", "#c98a2b")):
            c.r(x + 1 + 2 * i, y, 1, 3, f)
        c.p(x - 1, y + 1, zinn); c.p(x + 7, y + 1, zinn)
    c.kreis(31, 17, 3.3, "#2b3a6b"); c.kreis(31, 17, 2.2, "#c9ccd0"); c.r(29, 17, 5, 1, "#8f949c")   # Elko
    c.r(5, 50, 4, 3, "#c0392b"); c.r(5, 50, 4, 1, "#e8685a"); c.r(9, 51, 1, 1, zinn)               # LED
    c.bild(2, 3, {"w": "#dfe9e0"}, "www", "w.w", "www", "w.w", "www")   # Aufdruck B1
    c.bild(2, 3, {"g": "#1d5b3a"}, "..g", "", "..g")
    a = Bild()
    for x, y in ((20, 3), (0, 28)):
        a.r(x, y, 1, 4, "#ffe9a0")
    return c, a, "#1d5b3a", "#d9b24a"


def cyber():
    c = Bild("#23262e")
    c.r(0, 0, B, H, "#23262e")
    for y in range(0, H, 8):   # Plattenfugen
        c.r(0, y, B, 1, "#1b1d24")
    c.r(6, 0, 1, H, "#1b1d24"); c.r(33, 0, 1, H, "#1b1d24")
    m = {"a": "#e9e4d8", "b": "#bdb6a6", "c": "#857e72", "k": "#15161b", "K": "#2b2e38", "v": "#36c5d8", "V": "#b8f4f2", "t": "#1b6f86",
         "r": "#d9472f", "R": "#97291f"}
    halb = ("................",          # rechte Hälfte wird gespiegelt
            ".r..........aaaa",
            ".rr.......aaaaaa",
            ".rrr.....aaaaaaa",
            "..rrr...aaaaaaar",
            "..Rrrr.aaaaaaaar",
            "...Rrraaaaaaaabr",
            "...Rrraaaaaaaabr",
            "....Rbaaaaaaaabb",
            "....bbaaaaaaaaab",
            "....bbbaaaaaaaaa",
            "...kkkkkkbbaaaaa",
            "...kttttkkkkbbbb",
            "...ktvvvttttkkkk",
            "...kktvvVVvvvtkk",
            "...bkkttvvvvvvtk",
            "...bbkkkkttttttk",
            "...cbbbbkkkkkkkk",
            "....cbbbbbbbaaab",
            "....cbbkbbbaaaak",
            "....ccbbkbbaaaak",
            ".....cbbbkbaaaak",
            ".....ccbbbbbaaab",
            "......ccbbkkkkkk",
            ".......ccbkKkKkK",
            "........cckkkkkk",
            ".........ccbbbbb",
            "...........ccccc")
    c.bild(4, 12, m, *halb)
    c.bild(20, 12, m, *halb, spiegel=True)
    for x in (9, 14, 25, 30):   # Halskabel
        c.r(x, 39, 2, 25, "#15161b"); c.r(x, 39, 1, 25, "#3a3e4a")
    c.r(14, 38, 12, 6, "#15161b"); c.r(15, 39, 10, 1, "#3a3e4a"); c.r(15, 41, 10, 1, "#3a3e4a")
    c.r(4, 45, 32, 12, "#d9472f"); c.r(4, 45, 32, 1, "#f07a5c"); c.r(4, 56, 32, 1, "#97291f")
    # Seriennummer auf dem Brustpanzer
    c.bild(8, 48, {"a": "#f1ece0"}, "aaaa..aaaaa", "...a.....a.", "...a....a..", "..a....aaa.", ".a.......a.", "aaaa..aaa..")
    for i in range(3):
        c.r(24 + 3 * i, 48, 2, 6, "#15161b")
    a = Bild()
    a.r(6, 6, 1, 3, "#36c5d8"); a.r(33, 38, 1, 3, "#36c5d8"); a.p(6, 28, "#1b6f86"); a.p(33, 14, "#1b6f86")
    return c, a, "#1b1d24", "#d9472f"


def galaxie():
    c = Bild("#191a38")
    for y in range(H):   # schräges Sternenband aus drei Tönen
        for x in range(B):
            d = abs((x - 20) * 0.75 + (y - 26)) + 2.4 * math.sin(x * 0.7) + 1.7 * math.sin(y * 0.9 + x * 0.3)
            s = BAYER[y % 4][x % 4] / 16
            if d < 7 + 4 * s:
                c.p(x, y, "#4b3a78")
            elif d < 14 + 6 * s:
                c.p(x, y, "#2d2a57")
    random.seed(12)
    for i in range(34):
        c.p(random.randrange(B), random.randrange(H), random.choice(("#8f8fc4", "#8f8fc4", "#f4ecd2", "#5f5f9a")))
    for x, y in ((7, 7), (31, 21), (4, 33)):
        c.punkte("#8f8fc4", (x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1))
        c.p(x, y, "#f4ecd2")
    # großer Ringplanet, unten angeschnitten
    mx, my, r = 23, 47, 13
    def ring(vorn):
        for w in range(720):
            for rad, f in ((21, "#e8c39e"), (20, "#c78f72"), (19, "#8b5a5f"), (17.5, "#e8c39e")):
                a = math.radians(w / 2)
                px, py = math.cos(a) * rad, math.sin(a) * rad * 0.27
                if (py > 0) == vorn:
                    c.p(round(mx + px * .95 + py * .3), round(my + py - px * .32), f)
    ring(False)
    baender = ("#f2a65e", "#e98549", "#f2a65e", "#d3643f", "#e98549", "#b84a45", "#d3643f", "#b84a45")
    for y in range(-r, r + 1):
        for x in range(-r, r + 1):
            if x * x + y * y > r * r + 4:
                continue
            q = min(7, max(0, int((y + x * .32 + 14 + (1 if (x // 3) % 3 == 0 else 0)) / 3.6)))
            schatten = (x + 5) ** 2 + (y + 5) ** 2 > 215
            tief = (x + 5) ** 2 + (y + 5) ** 2 > 290
            c.p(mx + x, my + y, "#4a2347" if tief else "#7f3348" if schatten else baender[q])
    ring(True)
    c.kreis(9, 19, 4.3, "#b9b3c9"); c.kreis(9, 19, 4.3, "#6d6890", lambda x, y: (x - 7.2) ** 2 + (y - 17.4) ** 2 > 17)   # Mond
    c.punkte("#918bab", (7, 18), (8, 18), (9, 21), (10, 16))
    a = Bild()
    for x, y in ((4, 5), (26, 38)):
        a.punkte("#f4ecd2", (x, y))
        a.punkte("#8f8fc4", (x - 1, y - 1), (x - 2, y - 2))
        a.punkte("#5f5f9a", (x - 3, y - 3), (x - 4, y - 4))
    return c, a, "#191a38", "#7f3348"


def sunset():
    c = Bild("#3b1f4f")
    stufen = (("#3b1f4f", 0), ("#6a2a5e", 11), ("#a63d62", 20), ("#dc5f55", 28), ("#f29052", 35))
    for i, (f, y) in enumerate(stufen):
        c.r(0, y, B, H - y, f)
        if i:
            c.raster(y - 3, y + 1, stufen[i - 1][0], f)
    c.kreis(21, 29, 11.4, "#ffd27a")
    c.kreis(21, 29, 11.4, "#ffb35c", lambda x, y: y > 28)
    for y, h in ((27, 1), (31, 1), (34, 2)):   # Streifen in der Sonne
        for yy in range(y, y + h):
            for x in range(B):
                if c.i.getpixel((x, yy)) in (rgb("#ffd27a"), rgb("#ffb35c")):
                    c.p(x, yy, "#dc5f55" if y < 31 else "#f29052")
    c.v("#7c2f58", 0, 40, 0, 35, 4, 32, 9, 37, 13, 35, 17, 39, 17, 41, 0, 41)       # Berge
    c.v("#7c2f58", 26, 41, 26, 39, 31, 34, 35, 37, 39, 33, 39, 41)
    c.v("#5a2550", 0, 41, 0, 39, 5, 36, 10, 41); c.v("#5a2550", 30, 41, 35, 38, 39, 40, 39, 41)
    c.r(0, 41, B, 23, "#2c1a45")                                                     # Meer
    c.r(0, 41, B, 1, "#8c3a60")
    random.seed(9)
    for y in range(42, 60):                                                          # Spiegelung der Sonne
        halb = max(2, 11 - (y - 42) // 2)
        if y % 2 == 0:
            v = random.randrange(-2, 3)
            c.r(21 - halb + v, y, 2 * halb, 1, "#f29052" if y < 48 else "#dc5f55" if y < 54 else "#a63d62")
        for _ in range(2):
            c.r(random.randrange(B), y, random.randrange(2, 5), 1, "#3f2559")
    # Palme im Vordergrund
    s = "#170f26"
    for i in range(36):
        c.r(32 - round(5 * math.sin(i / 36 * 1.5)), 63 - i, 3 if i < 14 else 2, 1, s)
    c.bild(15, 18, {"s": s},
           "......ssss........ssss..",
           "...sssssssss...sssssssss",
           "..sss.ssssssssssssss.sss",
           ".ss.s..s.sssssssss.s...s",
           ".s..s....ssssssss..ss...",
           "s........ssssssssss.s...",
           "s.......sss.ssss.sss....",
           "........ss..sssss.sss...",
           ".......ss..ss..ss..ss...",
           ".......s...s....s...s...",
           ".......s...s....ss......")
    c.v(s, 18, 63, 24, 60, 32, 58, 39, 59, 39, 63)
    a = Bild()
    for x, y in ((6, 9), (27, 14)):
        a.bild(x, y, {"a": "#f7b08a"}, "...aaa....", "aaaaaaaaaa", )
    return c, a, "#3b1f4f", "#dc5f55"


ZEICHEN = ("aaa.a.a.a.a.aaa", "aaaa.a.aa..aa..", "a.aa.aaaa..a..a", "aa..a..a..a.aaa", "aaa..aaaaa..aaa", "a.a.aaaaa.a.a..",
           "a..a..aaaa.aaaa", ".a.aaa.a..a.aaa", "aaaa.aaaa..a..a", "..a.a.aaa.a.a..", "aaa..a.a.a..a..", "a.aaaa.a.aaaa.a")


def zeichen(c, x, y, n, f):
    z = ZEICHEN[n % len(ZEICHEN)]
    c.bild(x, y, {"a": f}, *[z[i:i + 3] for i in range(0, 15, 3)])


def matrix():
    c = Bild("#0d1410")
    # Creeper-Gesicht im Code: 8 x 8 Felder, 1 = Gesicht
    gesicht = ("........", ".XX..XX.", ".XX..XX.", "...XX...", "..XXXX..", "..XXXX..", "..X..X..", "........")
    random.seed(21)
    for sp in range(10):
        for z in range(11):
            x, y = sp * 4, z * 6 - 1
            f = random.choice(("#1c3a24", "#1c3a24", "#28542f", "#16291b"))
            if 1 <= sp <= 8 and 1 <= z <= 8 and gesicht[z - 1][sp - 1] == "X":
                c.r(x, y - 1, 4, 6, random.choice(("#3f9447", "#4aa650", "#58b45a")))
                f = "#1f5a2c"
            zeichen(c, x, y, random.randrange(99), f)
    a = Bild()
    for x, y in ((0, 2), (20, 34), (36, 14)):
        for i, f in enumerate(("#1f6b2b", "#5ccc62", "#e2f7d8")):
            zeichen(a, x, y + 6 * i, x + i * 5, f)
    return c, a, "#0d1410", "#3f9447"


def polarlicht():
    c = Bild("#14213f")
    c.raster(26, 40, "#14213f", "#22406a")
    c.r(0, 40, B, 10, "#22406a")
    random.seed(5)
    for _ in range(20):
        c.p(random.randrange(B), random.randrange(30), random.choice(("#7f93bd", "#dfe7f2")))
    for x in range(B):   # zwei Vorhänge aus senkrechten Streifen
        for mitte, hoch, toene in ((13 + 5 * math.sin(x * .19 + 2.2), 9, ("#6a4a93", "#4b8f96", "#3f7f8f")),
                                   (26 + 5 * math.sin(x * .17 + .4), 13, ("#3a8f7c", "#6ccb8c", "#c3efb0"))):
            lang = hoch + (x * 7 % 5) - 2
            fuss = round(mitte)
            for i in range(lang):
                y = fuss - i
                s = BAYER[y % 4][x % 4] / 16
                if i > lang * .55 and s < (i / lang - .55) * 2.2:
                    continue
                c.p(x, y, toene[2] if i < 2 else toene[1] if i < lang * .5 else toene[0])
    c.v("#3d5b86", 0, 50, 0, 43, 6, 36, 11, 41, 17, 33, 25, 43, 31, 37, 39, 45, 39, 50)   # Berge
    c.v("#2c4670", 17, 33, 25, 43, 27, 50, 18, 50, 19, 40)
    c.v("#2c4670", 6, 36, 11, 41, 12, 50, 7, 50)
    c.punkte("#dfe7f2", (17, 33), (16, 34), (17, 34), (18, 34), (15, 35), (16, 35), (18, 35), (15, 36), (6, 36), (5, 37), (6, 37), (4, 38), (6, 38),
             (31, 37), (30, 38), (31, 38), (32, 38), (30, 39))
    c.r(0, 50, B, 14, "#c6d4e6")                                                     # Schnee
    c.v("#dfe7f2", 0, 50, 12, 48, 24, 51, 39, 48, 39, 54, 0, 55)
    c.r(0, 61, B, 3, "#9db1cf")
    def tanne(x, y, h):
        c.r(x, y, 1, h + 2, "#17302f")
        for i in range(h):
            b = 1 + (i % 4) + i // 4
            c.r(x - b, y + i, 2 * b + 1, 1, "#1d3d3a" if i % 4 != 3 else "#17302f")
            if i % 4 == 0 and i:
                c.r(x - b, y + i, b, 1, "#dfe7f2")
    tanne(5, 40, 15); tanne(35, 43, 13)
    c.r(16, 51, 11, 7, "#6b4433"); c.r(16, 53, 11, 1, "#54342a"); c.r(16, 56, 11, 1, "#54342a")   # Hütte
    c.v("#dfe7f2", 14, 51, 18, 46, 25, 46, 29, 51); c.r(14, 51, 16, 1, "#9db1cf")
    c.r(18, 53, 3, 3, "#ffcf6b"); c.r(19, 53, 1, 3, "#b5713a"); c.r(23, 53, 3, 5, "#3a231f")
    c.r(24, 42, 2, 5, "#54342a"); c.r(24, 42, 2, 1, "#dfe7f2")
    a = Bild()
    for x, y in ((3, 4), (12, 27), (22, 12), (31, 40), (36, 20), (9, 51), (26, 57)):
        a.p(x, y, "#f1f6fb")
    return c, a, "#14213f", "#6ccb8c"


def glut():
    c = Bild("#2a1c1f")
    for x, y, b in ((0, 6, 9), (22, 3, 12), (9, 14, 14), (30, 17, 10), (0, 25, 7), (33, 30, 7)):   # Rauch, zwei Töne
        c.r(x, y, b, 2, "#33242a"); c.r(x + 2, y - 1, b - 4, 1, "#33242a")
    f = {"r": "#a32d22", "o": "#dd5a23", "g": "#f59a2f", "y": "#ffd75e", "w": "#fff3bf"}
    c.bild(6, 17, f,
           "..............r.............",
           ".............rr.............",
           ".............rr.............",
           "............rrr......r......",
           "...........rrrr.............",
           "..........rrrrr.............",
           ".........rrrrrrr............",
           "....r....rrrrorr............",
           ".........rrroorrr.....r.....",
           "........rrrooorrr.....rr....",
           "........rrooooorrr....rr....",
           "...r....rrooooorrr...rrr....",
           "..rr....rroogooorrr..rrr....",
           "..rrr...rrooggooorr.rrrr....",
           "..rrr..rrrooggooorrrrorr....",
           "..rorr.rrooogggooorrroor....",
           ".rroorrrrooggggooorrooorr...",
           ".rrooorrrooggygggoorooorr...",
           ".rroooorooogyyygggoooggorr..",
           ".rroogoooogggyyygggooggorr..",
           "rrroogggoogggyyyygggoggoorr.",
           "rrooogggogggyyyyyygggggoorr.",
           "rroooggggggyyyywyyyggggoorr.",
           "rroogggyggyyyywwwyyyggggorr.",
           "rrooggyyyyyyywwwwyyyyggoorr.",
           "rrooggyyyyyywwwwwwyyygooorr.",
           ".rrooggyyyyywwwwwwyyyggorr..",
           ".rroogggyyyywwwwwyyygggorr..",
           "..rroogggyyyywwwyyygggorr...",
           "...rrooogggyyyyygggooorr....")
    h = {"d": "#3a2119", "m": "#5f3726", "l": "#86512f", "e": "#d9a566", "g": "#f59a2f"}
    c.bild(3, 46, h,
           ".........................dddddd...",
           "..dddddd..............dddmmmmmmd..",
           ".dmmmmmmddd........dddmmmmllmmed..",
           ".deemmllmmmddd..dddmmmllllmmmeed..",
           ".deeemmmlllmmmddmmmllllmmmmmdeed..",
           "..deedmmmmllllmmmlllmmmmmddd.dd...",
           "...dd.dddmmmmmmgmmmmmmddd.........",
           ".........dddmmmmmmmddd............",
           "......ddddmmmmmmmmmmmdddd.........",
           "...dddmmmmmlllddddllmmmmmdddd.....",
           "..dmmmmllllmddd..dddmmlllmmmmmdd..",
           ".deemmmmmddd........dddmmmmmmmeed.",
           ".deeemddd...............dddmmeeed.",
           "..dddd.....................ddddd..")
    for x, y, b in ((1, 58, 5), (8, 60, 7), (17, 59, 6), (25, 60, 7), (34, 58, 6), (0, 62, 8), (12, 62, 9), (29, 62, 9)):
        c.r(x, y, b, 3, "#5a545c"); c.r(x, y, b, 1, "#7d7680"); c.r(x, y + 2, b, 1, "#423d45")   # Steine
    a = Bild()
    for x, y, k in ((9, 6, "#f59a2f"), (17, 20, "#ffd75e"), (28, 11, "#f59a2f"), (23, 34, "#dd5a23"), (12, 43, "#f59a2f"), (31, 52, "#ffd75e")):
        a.p(x, y, k)
    a.r(28, 11, 1, 2, "#f59a2f"); a.r(12, 43, 1, 2, "#dd5a23")
    return c, a, "#2a1c1f", "#a32d22"


def gold():
    c = Bild("#5a1f28")   # weinroter Samt mit Stickerei in vier Goldtönen
    for y in range(0, H, 8):
        for x in range(0, B, 8):
            c.punkte("#662631", (x + 4, y + 2), (x + 3, y + 3), (x + 5, y + 3), (x + 4, y + 4), (x, y + 6), (x + 7, y + 7), (x + 1, y + 7), (x, y))
    d, m, g, w = "#7d5320", "#b98630", "#e3b84f", "#f8e6a0"
    for i, f in ((0, m), (1, g), (2, d)):   # Borte
        c.z.rectangle((i, i, B - 1 - i, H - 1 - i), outline=rgb(f))
    for x in range(6, B - 6, 4):
        c.punkte(w, (x, 1), (x + 1, 62))
    for y in range(6, H - 6, 4):
        c.punkte(w, (1, y), (38, y + 1))
    ecke = {"m": m, "g": g, "d": d}
    e = ("gggggggm", "gd.....d", "gd.ggg.", "g..gdm.", "g..mmm.", "g......", "g......", "md.....")
    for sx in (False, True):
        for sy in (False, True):
            c.bild(B - 13 if sx else 5, H - 13 if sy else 5, ecke, *[z.ljust(8, ".") for z in (e[::-1] if sy else e)], spiegel=sx)
    # Wappen: goldener Halm zwischen zwei Blattzweigen
    halm(c, 17, 6, 11, 53, m, g, w, (20, 29, 40, 49))
    c.r(17, 10, 6, 1, w); c.r(17, 53, 6, 1, d)
    b = {"a": w, "b": g, "c": m, "d": d}
    zweig = (".....aa......",      # zwei Blätter an einem kurzen Stiel
             "....abba.....",
             "...abbba.....",
             "...abbbc.....",
             "..abbbc......",
             "..abbc...aaa.",
             ".mabcaaabbbba",
             "mm.aabbbbbbc.",
             "m.abbbbbccc..",
             "...cccc......")
    b["m"] = m
    for y, links in ((12, False), (21, True), (32, False), (41, True)):
        c.bild(4 if links else 23, y, b, *zweig, spiegel=links)
    a = Bild()
    for x, y in ((9, 15), (30, 46)):
        a.punkte("#fff6cf", (x, y), (x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1))
    return c, a, "#5a1f28", "#b98630"


def eis():
    c = Bild("#5fa3cf")
    c.r(0, 0, B, 22, "#4b8bbd"); c.raster(19, 27, "#4b8bbd", "#5fa3cf"); c.raster(41, 50, "#5fa3cf", "#86c3e0"); c.r(0, 50, B, 14, "#86c3e0")
    # Eiszapfen am oberen Rand
    for x, b, l in ((0, 4, 9), (4, 3, 5), (7, 5, 14), (12, 3, 6), (15, 4, 8), (19, 3, 4), (22, 4, 10), (26, 3, 6), (29, 5, 15), (34, 3, 7), (37, 3, 11)):
        for y in range(l):
            k = max(1, round(b * (1 - y / l)))
            x0 = x + (b - k) // 2
            c.r(x0, y, k, 1, "#c9e9f3"); c.p(x0, y, "#f5fcfd")
            if k > 2: c.p(x0 + k - 1, y, "#93c6de")
    c.r(0, 0, B, 2, "#f5fcfd")
    # Schneeflocke: ein Achtel von Hand, der Rest gespiegelt
    mx, my = 20, 29
    achtel = [(i, 0) for i in range(14)] + [(4, 1), (4, 2), (5, 2), (5, 3), (8, 1), (9, 2), (10, 3), (11, 1), (12, 2), (1, 1), (2, 2), (3, 3), (4, 4), (5, 5), (6, 6), (7, 7), (8, 8),
              (6, 5), (7, 5), (8, 6)]
    def flocke(dx, dy, f):
        for x, y in achtel:
            for a, b in ((x, y), (y, x)):
                for s in (1, -1):
                    for t in (1, -1):
                        c.p(mx + a * s + dx, my + b * t + dy, f)
    flocke(1, 1, "#37719f"); flocke(0, 0, "#f5fcfd")
    c.punkte("#5fa3cf", (mx, my))
    c.v("#dcf0f6", 0, 57, 9, 53, 20, 56, 30, 52, 39, 55, 39, 63, 0, 63)               # Schneewehe
    c.v("#f5fcfd", 0, 60, 12, 57, 24, 60, 39, 57, 39, 63, 0, 63)
    # Polarfuchs, eingerollt unter seinem Schweif
    c.bild(9, 46, {"w": "#ffffff", "g": "#c3dbe6", "d": "#6f90a8", "n": "#26313d", "r": "#d9a3a8"},
           "..d.....d.............",
           ".dwd...dwd............",
           ".dwrd.drwd..dddddd....",
           ".dwwwdwwwd.dwwwwwwdd..",
           "dwwwwwwwwwdwwwwwwwwwd.",
           "dwwwwwwwwwwwwwwwwwwwwd",
           "dwnnwwwnnwwwwwwwwwwwwd",
           "dgwwwwwwwggwwwwwwwwwgd",
           ".dgwwnwwggwwwwwwwwwggd",
           "..dggwggdwwwwwwwggggd.",
           "...ddddwwwwwwggggddd..",
           ".....dwwwwwggdddd.....",
           "......dddddd..........")
    a = Bild()
    for x, y in ((4, 6), (14, 18), (25, 3), (34, 27), (8, 38), (29, 46), (19, 57)):
        a.p(x, y, "#ffffff")
    a.r(34, 27, 2, 1, "#ffffff"); a.r(4, 6, 1, 2, "#ffffff")
    return c, a, "#4b8bbd", "#c9e9f3"


def prisma():
    c = Bild("#e6dcc6")   # Leinen; Streifen wie auf alten Sporttaschen
    for y in range(H):
        for x in range(B):
            if (x * 3 + y * 5) % 17 == 0:
                c.p(x, y, "#dccfb5")
    streifen = ("#3d6f8e", "#4f9a86", "#e0b13f", "#d9772f", "#b8403a")
    for y in range(33, H):   # aus der Spitze des Kristalls, nach unten breiter
        halb = 2.5 + (y - 33) * .46
        for x in range(B):
            i = math.floor((x - 20 + halb) / (2 * halb) * 5)
            if 0 <= i < 5:
                c.p(x, y, streifen[i])
    c.r(19, 0, 3, 14, "#ffffff"); c.r(18, 0, 1, 14, "#c9bca0"); c.r(22, 0, 1, 14, "#c9bca0")
    k = {"n": "#2f2540", "a": "#f7f0fb", "b": "#d9c3ea", "c": "#b590d3", "d": "#8a63b3", "e": "#5f4289", "p": "#e79ac0", "t": "#8fc9d6"}
    c.bild(7, 11, k,
           ".......nnnnnnnnnnnnn.......",
           "......nabbbaaaaabbbcn......",
           ".....naabbbaaaaabbbccn.....",
           "....naaabbbbaaabbbbcccn....",
           "...naaaabbbbaaabbbbccccn...",
           "..naaaaabbbbbabbbbbcccccn..",
           ".naaaaaabbbbbabbbbbccccccn.",
           "naaaaaaaabbbbabbbbcccccccdn",
           "nnnnnnnnnnnnnnnnnnnnnnnnnnn",
           "nbbbbbbbnaaaaaaaaaanddddden",
           ".nbbbbbbnaaaaaaaaaandddden.",
           "..nbbbbbbnaaaaaaaandddden..",
           "...nbbbbbnpaaaaaaanddden...",
           "....nbbbbnppaaaaaandden....",
           ".....nbbbbnppaaaandden.....",
           "......nbbbnpppaaanden......",
           ".......nbbnppppaanen.......",
           "........nbbntpppnen........",
           ".........nbnttppnn.........",
           "..........nbnttnn..........",
           "...........nnttn...........",
           "............nnn............",
           ".............n.............")
    c.punkte("#ffffff", (12, 15), (13, 15), (13, 14), (14, 14))
    a = Bild()
    for x, y in ((8, 10), (30, 42)):
        a.punkte("#ffffff", (x, y), (x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1))
    return c, a, "#cbbd9f", "#5f4289"


DESIGNS = dict(bambus=bambus, neon=neon, cyber=cyber, galaxie=galaxie, sunset=sunset, matrix=matrix, polarlicht=polarlicht,
               glut=glut, gold=gold, eis=eis, prisma=prisma)


# ==================================================================== Verpacken

def ton(f, k):
    return "#%02x%02x%02x" % tuple(min(255, round(v * k)) for v in rgb(f)[:3])


def futter(stoff):
    """Innenseite: einfarbiger Stoff mit Webmuster und Saum."""
    c = Bild(ton(stoff, .82))
    for y in range(H):
        for x in range(B):
            if (x + y) % 4 == 0:
                c.p(x, y, ton(stoff, .9))
    c.z.rectangle((0, 0, B - 1, H - 1), outline=rgb(ton(stoff, .62)))
    return c.i


def verpacke(name, ziel):
    aussen, lauf, stoff, kante = DESIGNS[name]()
    t = Image.new("RGBA", (64 * SC, 32 * SC), (0, 0, 0, 0))
    z = ImageDraw.Draw(t)
    fl = lambda x, y, b, h, f: z.rectangle((x * SC, y * SC, (x + b) * SC - 1, (y + h) * SC - 1), fill=rgb(f))
    fl(1, 0, 10, 1, kante); fl(11, 0, 10, 1, ton(kante, .75))
    fl(0, 1, 1, 16, ton(kante, .9)); fl(11, 1, 1, 16, ton(kante, .9))
    t.paste(aussen.i, (SC, SC))
    t.paste(futter(stoff), (12 * SC, SC))
    # Elytra: Flügelseiten (24,2) und (36,2) je 10 x 20 – oben Stoff, darunter das Motiv
    fl(22, 0, 24, 22, stoff)
    t.paste(aussen.i, (24 * SC, 6 * SC)); t.paste(aussen.i, (36 * SC, 6 * SC))
    gross = lambda i: i.resize((i.width * GROB, i.height * GROB), Image.NEAREST)
    gross(t).save(os.path.join(ziel, name + ".png"), optimize=True)
    gross(lauf.i).save(os.path.join(ziel, name + "_anim.png"), optimize=True)


if __name__ == "__main__":
    ziel = sys.argv[1] if len(sys.argv) > 1 else "capes"
    os.makedirs(ziel, exist_ok=True)
    for name in sys.argv[2:] or DESIGNS:
        verpacke(name, ziel)
    print("fertig:", ", ".join(sys.argv[2:] or DESIGNS))
