"""Bambus Client 3.3 – Umhänge in HD für den wehenden Umhang-Renderer.

Je Umhang entstehen:
  <id>.png       1280 x 640, Minecraft-Cape-Layout (64 x 32 Raster, 20-fach):
                 Außenseite (1,1)-(11,17), Innenseite (12,1)-(22,17), Kanten, Elytra-Bereich
  <id>_anim.png  200 x 320, nahtlos kachelbare Animations-Ebene (wird im Spiel verschoben)
Die Laufrichtung der Animation steht in Kosmetik.CAPES (animX / animY).

Aufruf: python3 capes_hd.py <zielordner> [id ...]"""
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import os, sys

W, H = 320, 512
S = 2
OUT = sys.argv[1] if len(sys.argv) > 1 else "capes"
NUR = set(sys.argv[2:])
os.makedirs(OUT, exist_ok=True)
rng = np.random.default_rng(11)

def grid(s=S):
    ys, xs = np.mgrid[0:H * s, 0:W * s] + 0.5
    return xs / s, ys / s

def mix(a, b, t):
    t = np.clip(t, 0, 1)
    if np.ndim(t): t = t[..., None]
    return np.asarray(a, float) * (1 - t) + np.asarray(b, float) * t

def hexc(h):
    h = h.lstrip("#"); return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)]) / 255

def periodic_noise(h, w, sy, sx, seed):
    """Glattes Rauschen (Strukturgröße sy x sx Pixel), nahtlos an allen Rändern."""
    r = np.random.default_rng(seed).normal(size=(h, w))
    fy = np.fft.fftfreq(h)[:, None]; fx = np.fft.fftfreq(w)[None, :]
    f = np.exp(-0.5 * ((fy * sy * 2.5) ** 2 + (fx * sx * 2.5) ** 2))
    n = np.real(np.fft.ifft2(np.fft.fft2(r) * f))
    return (n - n.min()) / (n.max() - n.min())

def down(img):
    return img.reshape(H, S, W, S, -1).mean(axis=(1, 3))

ERGEBNIS = {}
def save(rgb, name, alpha=None):
    a = np.ones(rgb.shape[:2]) if alpha is None else alpha
    out = np.dstack([np.clip(rgb, 0, 1), np.clip(a, 0, 1)])
    ERGEBNIS[name] = Image.fromarray((out * 255 + 0.5).astype(np.uint8), "RGBA")

def border(rgb, x, y, c_out, c_in, w=7):
    d = np.minimum(np.minimum(x, W - x), np.minimum(y, H - y))
    band = d < w
    t = d / w
    col = mix(c_out, c_in, t)
    col = col * (1 + 0.25 * np.exp(-((t - 0.35) / 0.12) ** 2))[..., None]   # Glanzlinie
    rgb[band] = col[band]
    inner = (d >= w) & (d < w + 2)
    rgb[inner] *= 0.45
    # Ziernaht: kurze Stiche parallel zur Borte, darunter ein weicher Schatten
    entlang = np.where(np.minimum(x, W - x) < np.minimum(y, H - y), y, x)
    naht = np.exp(-((d - w - 6) / 0.9) ** 2) * (np.mod(entlang, 11) < 7)
    rgb = rgb * (1 - 0.35 * np.exp(-((d - w - 7.4) / 1.6) ** 2) * (d > w))[..., None]
    return mix(rgb, np.asarray(c_out) * 0.9, naht * 0.75)

# ---------------- gemeinsame Helfer der gezeichneten Motive ----------------
def flaechen(polygone):
    """Zeichnet Vielecke [(Punkte, Farbe 0..1, Deckkraft)] kantengeglättet; liefert (Farbe, Deckkraft) in Rastergröße."""
    q = 2 * S
    bild = Image.new("RGBA", (W * q, H * q), (0, 0, 0, 0))
    for punkte, farbe, deck in polygone:
        lage = Image.new("RGBA", bild.size, (0, 0, 0, 0)) if deck < 1 else bild
        f = tuple(int(255 * v) for v in np.clip(farbe, 0, 1)) + (int(255 * deck),)
        ImageDraw.Draw(lage).polygon([(px * q, py * q) for px, py in punkte], fill=f)
        if lage is not bild:
            bild = Image.alpha_composite(bild, lage)
    a = np.array(bild.resize((W * S, H * S), Image.BOX)) / 255
    return a[..., :3], a[..., 3]

def auflegen(rgb, lage, k=1.0):
    farbe, deck = lage
    return rgb * (1 - deck[..., None] * k) + farbe * deck[..., None] * k

def weich(a, r):
    return np.array(Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(r * S))) / 255

def sterne(x, y, seed, anzahl, gross, oben=1.0):
    """Sternenhimmel: viele kleine Punkte und einige große Sterne mit Strahlenkreuz."""
    r = np.random.default_rng(seed)
    out = np.zeros(x.shape + (3,))
    toene = [hexc(c) for c in ("#ffffff", "#cfe0ff", "#ffe6c0", "#e6d0ff")]
    for i in range(anzahl + gross):
        cx, cy = r.uniform(6, W - 6), r.uniform(6, H * oben)
        rad = r.uniform(0.5, 1.1) if i < anzahl else r.uniform(1.3, 2.2)
        kraft = r.uniform(0.25, 0.9) if i < anzahl else 1.0
        rand = int(rad * 16) if i >= anzahl else 5
        y0, y1 = max(0, int((cy - rand) * S)), int((cy + rand) * S)
        x0, x1 = max(0, int((cx - rand) * S)), int((cx + rand) * S)
        dx, dy = x[y0:y1, x0:x1] - cx, y[y0:y1, x0:x1] - cy
        g = np.exp(-(dx * dx + dy * dy) / (rad * rad)) * kraft
        if i >= anzahl:
            g = g + 0.7 * (np.exp(-np.abs(dx) / 0.8 - np.abs(dy) / (rad * 3.6)) + np.exp(-np.abs(dy) / 0.8 - np.abs(dx) / (rad * 3.6)))
        out[y0:y1, x0:x1] += g[..., None] * toene[int(r.integers(4))]
    return out

def emblem_maske(cx, cy, groesse):
    """Bambus-Zeichen: ein Halm mit Knoten und drei Blättern, als weiche Maske."""
    q, k = 2 * S, groesse / 60
    bild = Image.new("L", (W * q, H * q)); z = ImageDraw.Draw(bild)
    o = lambda px, py: ((cx + px * k) * q, (cy + py * k) * q)
    for y0, y1 in ((-30, -13), (-10, 8), (11, 30)):
        z.rounded_rectangle([*o(-9, y0), *o(-1, y1)], radius=2 * k * q, fill=255)
    for bx, by, w, lang in ((1, -10, -38, 32), (1, -8, 4, 30), (1, 12, -20, 27)):
        a = np.radians(w); ux, uy = np.cos(a), np.sin(a)
        ts = np.linspace(0, 1, 24)
        breite = 5.4 * np.sin(np.pi * ts) ** 0.8
        oben = [o(bx + ux * lang * t - uy * b, by + uy * lang * t + ux * b) for t, b in zip(ts, breite)]
        unten = [o(bx + ux * lang * t + uy * b, by + uy * lang * t - ux * b) for t, b in zip(ts, breite)]
        z.polygon(oben + unten[::-1], fill=255)
    return np.array(bild.resize((W * S, H * S), Image.BOX)) / 255

def stoff(bild, staerke=1.0):
    """Legt Faltenwurf und feine Webstruktur über ein fertiges Motiv (Array h x w x 3)."""
    h, w = bild.shape[:2]
    ys, xs = np.mgrid[0:h, 0:w]
    u, v = xs / w, ys / h
    falten = 0.6 * np.sin(u * 15 + 0.9 * np.sin(v * 2.2)) + 0.4 * np.sin(u * 27 + 1.7 + 0.7 * v)
    licht = 1 + staerke * (0.10 * falten * (0.25 + 0.75 * v) + 0.05 * (1 - 2 * v))
    weben = 1 + staerke * 0.018 * (np.where((xs + ys) % 4 < 2, 1, -1))
    return np.clip(bild * (licht * weben)[..., None], 0, 1)

def futter(innen, kante):
    """Innenseite: gestepptes Rautenmuster mit Bambus-Zeichen und schmaler Borte."""
    x, y = grid()
    rgb = np.asarray(innen) * (1.55 - 0.55 * y / H)[..., None]
    a, b = np.mod((x - W / 2) + (y - H / 2), 40) - 20, np.mod((x - W / 2) - (y - H / 2), 40) - 20
    naht = np.maximum(np.exp(-((np.abs(a) - 20) / 1.1) ** 2), np.exp(-((np.abs(b) - 20) / 1.1) ** 2))
    polster = np.cos(a / 20 * np.pi / 2) * np.cos(b / 20 * np.pi / 2)
    rgb = rgb * (0.72 + 0.55 * polster)[..., None]
    rgb = mix(rgb, np.asarray(kante) * 0.45, naht * 0.55)
    rand = np.minimum(np.minimum(x, W - x), np.minimum(y, H - y))
    cx, cy = W / 2, H * 0.36
    kreis = np.hypot(x - cx, y - cy)
    rgb = mix(rgb, np.asarray(innen) * 1.1, np.clip(62 - kreis, 0, 1))
    rgb = mix(rgb, np.asarray(kante), np.exp(-((kreis - 62) / 1.8) ** 2) * 0.9)
    rgb = mix(rgb, np.asarray(kante), emblem_maske(cx, cy, 84) * 0.95)
    rgb = mix(rgb, np.asarray(kante) * 0.75, np.clip(6 - rand, 0, 1))
    return down(rgb)

def gross_rauschen(sy, sx, seed):
    return np.array(Image.fromarray(periodic_noise(H, W, sy, sx, seed).astype(np.float32)).resize((W * S, H * S), Image.BICUBIC))

def leaf(rgb, x, y, base, ang, L, Wd, c1, c2):
    a = np.radians(ang); dx, dy = np.cos(a), np.sin(a)
    rx, ry = x - base[0], y - base[1]
    s = (rx * dx + ry * dy) / L; d = -rx * dy + ry * dx
    sc = np.clip(s, 0, 1)
    w = Wd * np.sin(np.pi * sc) ** 0.8 * (1 - 0.3 * sc)
    m = (s > 0) & (s < 1) & (np.abs(d) < w)
    if not m.any(): return
    u = d / np.maximum(w, 1e-6)
    col = mix(c1, c2, 0.3 + 0.7 * sc)
    sh = 1 - 0.25 * u - 0.1 * u ** 2
    sh = np.where(np.abs(d) < 0.6, 1.25, sh)
    rgb[m] = (col * sh[..., None])[m]

# ---------------- Bambuswald ----------------
def bambus():
    x, y = grid()
    top, bot = hexc("#1b4a26"), hexc("#06140b")
    rgb = mix(top, bot, (y / H) ** 0.8)
    glow = np.exp(-(((x - W * 0.5) / 120) ** 2 + ((y + 40) / 260) ** 2))
    rgb = rgb + glow[..., None] * hexc("#3d8a3a") * 0.55
    # Lichtstrahlen
    ray = (np.sin((x - W / 2) / (y + 80) * 9) * 0.5 + 0.5) ** 6 * np.exp(-y / 300)
    rgb = rgb + ray[..., None] * hexc("#9be36b") * 0.12
    stalks = [  # x, Breite, Tiefe(0 hinten .. 1 vorn), Neigung
        (40, 16, 0.15, 0.03), (250, 14, 0.1, -0.02), (120, 18, 0.35, -0.015), (205, 20, 0.4, 0.02),
        (70, 28, 0.75, 0.01), (265, 30, 0.8, -0.01), (165, 34, 1.0, 0.0)]
    for sx, sw, depth, lean in stalks:
        cx = sx + lean * (y - H / 2)
        u = (x - cx) / (sw / 2)
        m = np.abs(u) < 1
        light = mix(hexc("#1f4a20"), hexc("#a7d65a"), 0.25 + 0.75 * depth)
        dark = light * 0.35
        col = mix(light, dark, (u + 1) / 2 * 0.9)
        col = col + 0.35 * np.exp(-((u + 0.45) / 0.18) ** 2)[..., None] * light   # Glanz
        seg = 60 + 30 * depth
        ph = (y + sx * 3) % seg
        node = ph < 4
        col = np.where(node[..., None], dark * 0.8, col)
        col = col + (np.abs(ph - 5) < 1.2)[..., None] * light * 0.35
        rgb[m] = col[m]
        # Blätter an einigen Knoten
        for k in range(int(H / seg) + 1):
            ny = k * seg - (sx * 3) % seg
            if ny < 20 or ny > H - 30 or (k + int(sx)) % 2: continue
            side = 1 if (k + int(sx / 10)) % 3 else -1
            nx = sx + lean * (ny - H / 2)
            for j, (ang, L) in enumerate(((-25, 70), (5, 80), (35, 62))):
                a = (ang if side > 0 else 180 - ang)
                leaf(rgb, x, y, (nx + side * sw * 0.4, ny), a + 18 * side, L * (0.6 + 0.5 * depth), 7 + 5 * depth,
                     mix(hexc("#174018"), hexc("#3f8a2c"), depth), mix(hexc("#3f8a2c"), hexc("#c8ee7a"), depth))
    vign = 1 - 0.45 * (((x - W / 2) / (W * 0.7)) ** 2 + ((y - H / 2) / (H * 0.75)) ** 2)
    rgb = rgb * vign[..., None]
    rgb = border(rgb, x, y, hexc("#e8ff9a"), hexc("#5f9a2a"))
    save(down(rgb), "bambus")
    # Animation: Glühwürmchen-Schimmer, kachelbar in y (steigt auf)
    n = periodic_noise(H, W, 7, 7, 5)
    sp = np.clip((n - 0.72) / 0.2, 0, 1) ** 2
    an = np.zeros((H, W, 3)) + hexc("#d8ff8a")
    save(an, "bambus_anim", alpha=sp * 0.9)

# ---------------- Polarlicht ----------------
def polarlicht():
    x, y = grid()
    rgb = mix(hexc("#03061a"), hexc("#1b0f3c"), (y / H) ** 1.2)
    # Sterne
    st = np.zeros((H, W)); idx = rng.integers(0, H * W, 420)
    st.flat[idx] = rng.random(420) ** 3
    st = np.kron(st, np.ones((S, S)))
    rgb = rgb + st[..., None] * 1.2
    for cxs, cys in rng.integers(20, [W - 20, int(H * 0.6)], (6, 2)):
        g = np.exp(-(((x - cxs) ** 2 + (y - cys) ** 2) / 6))
        cr = np.exp(-np.abs(x - cxs) / 1.2) * np.exp(-np.abs(y - cys) / 12) + np.exp(-np.abs(y - cys) / 1.2) * np.exp(-np.abs(x - cxs) / 12)
        rgb = rgb + (g + 0.5 * cr)[..., None] * np.array([0.9, 0.95, 1.0])
    # Polarlicht-Bänder
    streak = periodic_noise(H, W, 90, 5, 3)
    streak = np.kron(streak, np.ones((S, S)))
    for c0, amp, f, ph, w, ca, cb in ((150, 40, 0.018, 0.5, 38, "#36ffb2", "#00c8ff"),
                                      (250, 30, 0.024, 2.0, 30, "#7dff6a", "#36ffb2"),
                                      (90, 25, 0.03, 4.0, 22, "#ff5ad8", "#8a5cff")):
        cy = c0 + amp * np.sin(x * f + ph)
        dy = y - cy
        curtain = np.where(dy > 0, np.exp(-(dy / (w * 2.2)) ** 2), np.exp(-(dy / (w * 0.35)) ** 2))
        inten = curtain * (0.35 + 0.9 * streak)
        col = mix(hexc(ca), hexc(cb), np.clip(-dy / w * 0.5 + 0.5, 0, 1))
        rgb = 1 - (1 - rgb) * (1 - (col * inten[..., None]) * 0.8)        # Screen-Mischung
    # Berg- und Wald-Silhouette unten
    ridge = H - 95 - 35 * np.sin(x * 0.02 + 1) - 18 * np.sin(x * 0.07)
    rgb = np.where((y > ridge)[..., None], hexc("#0a0b22") * 1.3, rgb)
    for tx in range(-10, W + 20, 16):
        th = 40 + (tx * 37 % 30); tb = H - 20 - (tx * 13 % 14)
        m = (y < tb) & (y > tb - th) & (np.abs(x - tx) < (y - (tb - th)) / th * 9)
        rgb[m] = hexc("#04040f")
    rgb = np.where((y > H - 24)[..., None], hexc("#04040f"), rgb)
    rgb = border(rgb, x, y, hexc("#e9f0ff"), hexc("#6a72a8"))
    save(down(rgb), "polarlicht")
    # Animation: wandernde Lichtvorhänge, kachelbar in x
    n = periodic_noise(H, W, 70, 9, 9)
    ys = np.arange(H)[:, None] / H
    alpha = n ** 2.2 * np.exp(-((ys - 0.35) / 0.25) ** 2) * 0.85
    an = mix(hexc("#5affc0"), hexc("#ff7ae6"), np.clip((0.3 - ys) * 3, 0, 1) * np.ones((1, W)))
    save(an, "polarlicht_anim", alpha=alpha)

# ---------------- Glut ----------------
def fire_pal(t):
    stops = [(0, "#0a0204"), (0.25, "#5a0a0a"), (0.5, "#c3260a"), (0.7, "#ff7a12"), (0.88, "#ffd34a"), (1.0, "#fff6d0")]
    out = np.zeros(t.shape + (3,))
    for (a, ca), (b, cb) in zip(stops[:-1], stops[1:]):
        m = (t >= a) & (t <= b)
        out[m] = mix(hexc(ca), hexc(cb), (t[m] - a) / (b - a))
    return out

def glut():
    x, y = grid()
    yy = y / H
    welle = (gross_rauschen(46, 40, 24) - 0.5) * 90
    # drei Flammenschichten hintereinander: jede mit eigenen Zungen, nach vorn heller
    rgb = mix(hexc("#0a0205"), hexc("#3a0806"), yy ** 1.4)
    rgb = rgb + (np.exp(-((y - H * 0.95) / 230) ** 2))[..., None] * hexc("#ff5a12") * 0.35
    for hoehe, br, ph, unten, oben, kante in ((0.30, 58, 0.3, "#a01808", "#4a0808", "#d83a10"),
                                              (0.47, 47, 2.1, "#f0560c", "#a81a08", "#ff9a2c"),
                                              (0.66, 39, 4.0, "#ffc23c", "#f0560c", "#ffe9a0")):
        xs = x + welle * np.clip(1.25 - yy, 0, 1) * 0.62
        k = np.floor(xs / br + ph)
        u = np.mod(xs / br + ph, 1) - 0.5
        spitze = (hoehe + 0.13 * np.sin(k * 2.4 + ph) + 0.06 * np.sin(k * 5.1)) * H          # jede Zunge anders hoch
        t = np.clip((y - spitze) / 170, 0, 4)
        rand = 0.52 * np.clip(t, 0, 1) ** 0.8 - np.abs(u)
        m = np.clip(rand * br / 1.4, 0, 1)
        col = mix(hexc(oben), hexc(unten), np.clip((y - spitze) / (H * 0.36), 0, 1))
        col = col + (np.exp(-(rand * br / 5) ** 2))[..., None] * hexc(kante) * 0.55
        rgb = mix(rgb, col, m)
    kern = np.clip((yy - 0.86) / 0.14, 0, 1)
    rgb = mix(rgb, hexc("#fff0b8"), kern * 0.55)
    r = np.random.default_rng(29)
    for _ in range(70):                                      # aufsteigende Funken
        cx, cy = r.uniform(14, W - 14), H * r.uniform(0.04, 0.6)
        rad = r.uniform(0.8, 2.4) * (0.5 + cy / H)
        g = np.exp(-(((x - cx) / rad) ** 2 + ((y - cy) / (rad * 1.7)) ** 2)) + 0.22 * np.exp(-((x - cx) ** 2 + (y - cy) ** 2) / (rad * 5) ** 2)
        rgb = rgb + g[..., None] * hexc("#ffb040")
    rgb = border(rgb, x, y, hexc("#ffe28a"), hexc("#7a2a08"))
    save(down(rgb), "glut")
    # Animation: aufsteigende Flammen, kachelbar in y
    n = periodic_noise(H, W, 30, 11, 31)
    ys = np.arange(H)[:, None] / H
    alpha = np.clip((n - 0.45) * 2.2, 0, 1) ** 1.5 * 0.5
    an = fire_pal(np.clip(0.6 + 0.4 * n, 0, 1))
    save(an, "glut_anim", alpha=alpha * 0.9)

# ---------------- Neon-Platine ----------------
def neon():
    x, y = grid()
    r = np.random.default_rng(41)
    rgb = mix(hexc("#06201a"), hexc("#02090a"), y / H)
    NE = hexc("#3dff8a")
    cx, cy, halb = W / 2, H * 0.40, 48
    q = 2 * S
    spuren, augen = Image.new("L", (W * q, H * q)), []
    z = ImageDraw.Draw(spuren)
    def bahn(punkte, hell):
        z.line([(a * q, b * q) for a, b in punkte], fill=int(255 * hell), width=int(2.2 * q), joint="curve")
        augen.append((punkte[-1], hell))
    # Leiterbahnen laufen geordnet vom Chip weg: gerade, ein 45°-Knick, gerade weiter
    for i in range(10):
        o = (i - 4.5) * 9
        seite = 1 if o > 0 else -1
        for richtung in (-1, 1):
            start = cy + richtung * (halb + 9)
            lang = 26 + 9 * (4.5 - abs(i - 4.5)) + 6
            versatz = seite * (8 + abs(o) * 1.3)
            platz = cy - 34 if richtung < 0 else H - cy - 34
            ende = r.uniform(0.62, 1.0) * platz
            bahn([(cx + o, start), (cx + o, start + richtung * lang), (cx + o + versatz, start + richtung * (lang + abs(versatz))),
                  (cx + o + versatz, cy + richtung * ende)], r.uniform(0.55, 1))
    for i in range(8):
        o = (i - 3.5) * 11
        for richtung in (-1, 1):
            start = cx + richtung * (halb + 9)
            lang = 6 + 5 * (3.5 - abs(i - 3.5))
            versatz = o * 0.9
            bahn([(start, cy + o), (start + richtung * lang, cy + o), (start + richtung * (lang + abs(versatz)), cy + o + versatz),
                  (cx + richtung * r.uniform(118, 138), cy + o + versatz)], r.uniform(0.55, 1))
    for (px, py), hell in augen:                             # Lötaugen an den Enden
        z.ellipse([(px - 5) * q, (py - 5) * q, (px + 5) * q, (py + 5) * q], fill=int(255 * hell))
        z.ellipse([(px - 2.2) * q, (py - 2.2) * q, (px + 2.2) * q, (py + 2.2) * q], fill=0)
    spur = np.array(spuren.resize((W * S, H * S), Image.BOX)) / 255
    rgb = rgb + NE * (spur * 0.85 + weich(spur, 4) * 0.55 + weich(spur, 16) * 0.8)[..., None]
    # Chip mit Bambus-Zeichen
    ax, ay = np.abs(x - cx), np.abs(y - cy)
    pins = (((np.abs(ay - halb - 4) < 5) & (ax < 45) & (np.mod(x - cx + 4.5 + 45, 9) < 4.5))
            | ((np.abs(ax - halb - 4) < 5) & (ay < 44) & (np.mod(y - cy + 44, 11) < 5.5)))
    rgb[pins] = hexc("#c9d8cd")
    chip = (ax < halb) & (ay < halb)
    rgb[chip] = mix(hexc("#1a2421"), hexc("#070c0b"), (x + y - cx - cy + 2 * halb) / (4 * halb))[chip]
    rgb[chip & ((ax > halb - 2) | (ay > halb - 2))] = NE * 0.7
    emblem = emblem_maske(cx, cy, 58)
    rgb = mix(rgb, NE * 1.1, emblem) + (NE * 0.55) * weich(emblem, 7)[..., None]
    rgb = border(rgb, x, y, NE, hexc("#0f5a30"))
    save(down(rgb), "neon")
    ys = np.arange(H)[:, None] / H
    band = np.exp(-((np.mod(ys, 1.0) - 0.5) / 0.06) ** 2) * np.ones((1, W))
    save(np.zeros((H, W, 3)) + NE, "neon_anim", alpha=band * 0.4)

# ---------------- Cyber ----------------
def cyber():
    x, y = grid()
    CY, PK = hexc("#00e5ff"), hexc("#ff2bd6")
    rgb = mix(hexc("#04101e"), hexc("#0a0418"), y / H)
    # Sechseck-Gitter
    q = (2 / 3 * x) / 22; rr = (-1 / 3 * x + np.sqrt(3) / 3 * y) / 22
    cz = -q - rr
    rq, rr2, rz = np.round(q), np.round(rr), np.round(cz)
    dq, dr, dz = np.abs(rq - q), np.abs(rr2 - rr), np.abs(rz - cz)
    edge = np.maximum(np.maximum(dq, dr), dz)
    hexl = np.exp(-((edge - 0.5) / 0.03) ** 2)
    fade = np.clip(1 - y / H * 1.1, 0.15, 1)
    rgb = rgb + CY * (hexl * 0.35 * fade)[..., None]
    # Diagonale Streifen unten
    st = (np.mod(x + y, 26) < 9) & (y > H * 0.78)
    rgb[st] = rgb[st] * 0.5 + PK * 0.45
    # HUD-Kreis mit Dreieck
    cx, cy = W / 2, H * 0.38
    rd = np.hypot(x - cx, y - cy)
    ring = np.exp(-((rd - 70) / 2.2) ** 2) + 0.6 * np.exp(-((rd - 82) / 1.2) ** 2) * (np.mod(np.degrees(np.arctan2(y - cy, x - cx)) + 360, 30) < 18)
    tri = (y - cy < 40) & (y - cy > -46 + 0) & (np.abs(x - cx) < (y - cy + 46) * 0.62)
    tri_in = (y - cy < 30) & (np.abs(x - cx) < (y - cy + 30) * 0.62)
    rgb = rgb + CY * ring[..., None]
    rgb[tri & ~tri_in] = CY * 1.1
    rgb[tri_in] = rgb[tri_in] * 0.6 + PK * 0.25
    halo = np.exp(-((rd - 60) / 40) ** 2) * 0.25
    rgb = rgb + CY * halo[..., None]
    # Eck-Klammern
    for sx, sy in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        bx, by = W / 2 + sx * (W / 2 - 26), H / 2 + sy * (H / 2 - 26)
        k = ((np.abs(y - by) < 2) & (np.abs(x - (bx - sx * 14)) < 14)) | ((np.abs(x - bx) < 2) & (np.abs(y - (by - sy * 14)) < 14))
        rgb[k] = CY
    rgb = border(rgb, x, y, CY, hexc("#0a3a5a"))
    save(down(rgb), "cyber")
    ys = np.arange(H)[:, None]
    lines = ((np.mod(ys, 8) < 2) * 0.25 + np.exp(-((np.mod(ys / H, 1) - 0.5) / 0.03) ** 2) * 0.6) * np.ones((1, W))
    save(np.zeros((H, W, 3)) + CY, "cyber_anim", alpha=lines * 0.6)

# ---------------- Galaxie ----------------
def galaxie():
    x, y = grid()
    n1, n2, n3 = gross_rauschen(60, 60, 51), gross_rauschen(25, 25, 52), gross_rauschen(9, 9, 54)
    rgb = mix(hexc("#0a0524"), hexc("#05020f"), y / H)
    # Nebel: ein violettes Band schräg über den Umhang, dazu blaue Ränder
    band = np.exp(-(((x - W * 0.5) * 0.55 + (y - H * 0.36) * 0.83 + (n1 - 0.5) * 190) / 120) ** 2)
    rgb = rgb + mix(hexc("#4a1fd0"), hexc("#e0479a"), np.clip(n2 * 1.5 - 0.3, 0, 1)) * (band * (0.25 + 0.75 * n2))[..., None] * 0.75
    rgb = rgb + hexc("#1f6bff") * (np.clip(n1 - 0.5, 0, 1) * 1.1 * (0.4 + n3))[..., None] * 0.8
    rgb = rgb + sterne(x, y, 57, 260, 9)
    # Spiralgalaxie, leicht gekippt
    cx, cy, kipp = W * 0.5, H * 0.35, np.radians(-24)
    dx, dy = x - cx, y - cy
    ex, ey = dx * np.cos(kipp) - dy * np.sin(kipp), (dx * np.sin(kipp) + dy * np.cos(kipp)) / 0.52
    rr, th = np.hypot(ex, ey) + 1e-3, np.arctan2(ey, ex)
    arm = (np.cos(2 * (th - np.log(rr / 11) * 1.75)) * 0.5 + 0.5) ** 2.2
    scheibe = np.exp(-(rr / 104) ** 1.7)
    staub = 0.45 + 0.9 * n3
    rgb = rgb * (1 - 0.55 * scheibe)[..., None]
    rgb = rgb + mix(hexc("#ffd9b0"), hexc("#7fa2ff"), rr / 95) * (scheibe * (0.16 + 1.25 * arm * staub))[..., None]
    rgb = rgb + hexc("#ff7ac0") * (scheibe * arm * np.clip(n3 - 0.62, 0, 1) * 5 * np.clip(rr / 40, 0, 1))[..., None]
    rgb = rgb + hexc("#fff1d8") * (np.exp(-(rr / 11) ** 1.4) * 1.3 + np.exp(-rr / 24) * 0.45)[..., None]
    # Ringplanet unten
    px, py, pr = W * 0.60, H * 0.79, 46
    qx, qy = x - px, y - py
    w = np.radians(-18)
    rx, ry = qx * np.cos(w) + qy * np.sin(w), (-qx * np.sin(w) + qy * np.cos(w)) / 0.26
    ring = np.hypot(rx, ry)
    ringkraft = np.clip((ring - 60) / 3, 0, 1) * np.clip((94 - ring) / 3, 0, 1) * (0.55 + 0.45 * np.sin(ring * 0.75)) * (np.abs(ring - 80) > 1.8)
    kugel = np.hypot(qx, qy)
    licht = np.clip((-qx * 0.62 - qy * 0.6) / pr * 0.75 + 0.42, 0.05, 1)
    streifen = 0.5 + 0.5 * np.sin((-qx * np.sin(w) + qy * np.cos(w)) * 0.30 + n2 * 4)
    ball = mix(hexc("#c05ae0"), hexc("#ffb48a"), streifen) * licht[..., None]
    ball = ball + (np.exp(-((kugel - pr) / 4) ** 2) * licht)[..., None] * hexc("#ffd8ff") * 0.5
    hinten = ry < 0
    ringfarbe = mix(hexc("#ffe2c0"), hexc("#b98cff"), (ring - 60) / 34)
    rgb = mix(rgb, ringfarbe, ringkraft * hinten * 0.9)
    rgb = rgb + hexc("#b06bff") * (np.exp(-((kugel - pr) / 20) ** 2) * (kugel > pr) * 0.3)[..., None]
    rgb = mix(rgb, ball, np.clip(pr - kugel, 0, 1))
    rgb = mix(rgb, ringfarbe, ringkraft * ~hinten * 0.95)
    rgb = border(rgb, x, y, hexc("#d9c4ff"), hexc("#4a2a8a"))
    save(down(rgb), "galaxie")
    n = periodic_noise(H, W, 3, 3, 53)
    sp = np.clip((n - 0.8) / 0.15, 0, 1) ** 2
    save(np.zeros((H, W, 3)) + hexc("#e8e0ff"), "galaxie_anim", alpha=sp)

# ---------------- Synthwave ----------------
def sunset():
    x, y = grid()
    hz = H * 0.62
    sky = mix(hexc("#12052e"), hexc("#7a1a7a"), y / hz)
    sky = mix(sky, hexc("#ff6a3d"), (y - hz * 0.6) / (hz * 0.4))
    rgb = sky.copy()
    cx, cy, R0 = W / 2, hz - 84, 92
    rd = np.hypot(x - cx, y - cy)
    sun = rd < R0
    scol = mix(hexc("#ffe066"), hexc("#ff2b8a"), (y - (cy - R0)) / (2 * R0))
    cut = (y > cy - 10) & (np.mod(y - cy + 10, 16) < (2 + (y - cy) / 12))
    rgb[sun & ~cut] = scol[sun & ~cut]
    rgb = rgb + hexc("#ff4fa8") * (np.exp(-((rd - R0) / 18) ** 2) * 0.35 * (rd > R0))[..., None]
    ridge = hz - 12 - 34 * np.abs(x - cx) / cx - 22 * np.abs(np.sin(x * 0.045 + 0.6)) * (0.3 + np.abs(x - cx) / cx) - 7 * np.abs(np.sin(x * 0.13))
    mnt = (y > ridge) & (y < hz)
    rgb[mnt] = hexc("#1a0630")
    ed = np.abs(y - ridge) < 1.6
    rgb[ed & (y < hz)] = hexc("#ff3dd8")
    fl = y >= hz
    rgb[fl] = mix(hexc("#1a0630"), hexc("#05010f"), (y - hz) / (H - hz))[fl]
    depth = (y - hz) / (H - hz) + 1e-3
    gx = (x - cx) / (depth * 40)
    lines = (np.abs(gx - np.round(gx)) < 0.04 / depth * 0.6) | (np.abs(np.mod(1 / depth * 2.2, 1) - 0.5) > 0.47)
    rgb[fl & lines] = hexc("#ff2bd6") * 1.1
    st = np.zeros((H, W)); idx = rng.integers(0, H * W, 220); st.flat[idx] = rng.random(220) ** 3
    st = np.kron(st, np.ones((S, S))) * (y < hz - 120)
    rgb = rgb + st[..., None]
    rgb = border(rgb, x, y, hexc("#ff7ae6"), hexc("#5a0f6a"))
    save(down(rgb), "sunset")
    n = periodic_noise(H, W, 3, 3, 61)
    ys = np.arange(H)[:, None] / H
    sp = np.clip((n - 0.78) / 0.15, 0, 1) ** 2 * (ys < 0.4)
    save(np.zeros((H, W, 3)) + hexc("#ffd0f5"), "sunset_anim", alpha=sp)

# ---------------- Matrix ----------------
def zeichen_vorrat(cw, ch):
    """Spiegelverkehrte Ziffern und Buchstaben als Masken der Größe ch x cw."""
    schrift = ImageFont.truetype("/usr/share/fonts/truetype/jetbrains-mono/JetBrainsMono-Bold.ttf", int(ch * 0.92))
    vorrat = []
    for z in "0123456789ABCDEFHKLNRTXYZ<>+*=:%#":
        b = Image.new("L", (cw, ch))
        ImageDraw.Draw(b).text((cw / 2, ch / 2), z, font=schrift, fill=255, anchor="mm")
        vorrat.append(np.array(b)[:, ::-1] / 255)
    return vorrat

def zeichen_feld(r, cols, rows, cw, ch):
    vorrat = zeichen_vorrat(cw, ch)
    return np.block([[vorrat[int(r.integers(len(vorrat)))] for _ in range(cols)] for _ in range(rows)])

def matrix():
    r = np.random.default_rng(81)
    G = hexc("#39ff14")
    x, y = grid()
    rgb = mix(hexc("#021006"), hexc("#010402"), y / H)
    rgb = rgb + G * (np.exp(-(((x - W / 2) / 150) ** 2 + ((y - H * 0.4) / 240) ** 2)) * 0.10)[..., None]
    # drei Tiefen: hinten klein und dunkel, vorn groß und hell
    for cw, ch, kraft, dichte in ((9, 13, 0.35, 0.8), (14, 20, 0.7, 0.6), (24, 33, 1.0, 0.42)):
        cols, rows = W // cw + 1, H // ch + 1
        zeichen = zeichen_feld(r, cols, rows, cw * S, ch * S)[:H * S, :W * S]
        hell, kopf = np.zeros((rows, cols)), np.zeros((rows, cols))
        for i in range(cols):
            if r.random() > dichte:
                continue
            for _ in range(2):
                ende, ln = int(r.integers(2, rows)), int(r.integers(5, 14))
                for j in range(max(0, ende - ln), ende):
                    hell[j, i] = max(hell[j, i], (1 - (ende - 1 - j) / ln) ** 1.3)
                kopf[ende - 1, i] = 1
        gross = lambda a: np.kron(a, np.ones((ch * S, cw * S)))[:H * S, :W * S]
        m, k = zeichen * gross(hell) * kraft, zeichen * gross(kopf) * kraft
        rgb = rgb * (1 - 0.7 * m)[..., None] + G * (m * 0.85 + weich(m, 5) * 0.6)[..., None]
        rgb = rgb + hexc("#e6ffe0") * (k * 0.8)[..., None] + hexc("#9dff7a") * (weich(k, 6) * 1.3)[..., None]
    rgb = border(rgb, x, y, G, hexc("#0a4a10"))
    save(down(rgb), "matrix")
    cw, ch = 14, 19
    cols, rows = W // cw + 1, H // ch + 1
    zeichen = zeichen_feld(np.random.default_rng(82), cols, rows, cw, ch)[:H, :W]
    tr = np.zeros((H, W))
    for i in range(0, cols, 2):
        ph = r.random() * H; ln = 60 + r.random() * 120
        d = (ph - np.arange(H)) % H
        tr[:, i * cw:(i + 1) * cw] = (np.clip(1 - d / ln, 0, 1) ** 1.5)[:, None]
    save(np.zeros((H, W, 3)) + hexc("#7dff5a"), "matrix_anim", alpha=zeichen * tr)

# ---------------- in Minecraft-Cape-Layout packen ----------------
SC = 20

# ---------------- Goldhalm (Shop) ----------------
def gold():
    x, y = grid()
    rgb = mix(hexc("#1c1407"), hexc("#07050a"), (y / H) ** 0.9)
    glow = np.exp(-(((x - W * 0.5) / 150) ** 2 + ((y - H * 0.33) / 300) ** 2))
    rgb = rgb + glow[..., None] * hexc("#ffb43d") * 0.38
    for sx, sw, depth in ((56, 22, 0.4), (252, 26, 0.55), (158, 42, 1.0)):
        u = (x - sx) / (sw / 2)
        m = np.abs(u) < 1
        hell = mix(hexc("#6a4a12"), hexc("#ffe79a"), 0.3 + 0.7 * depth)
        dunkel = hell * 0.3
        col = mix(hell, dunkel, (u + 1) / 2 * 0.95)
        col = col + 0.5 * np.exp(-((u + 0.5) / 0.16) ** 2)[..., None] * hexc("#fff3c0")
        seg = 70 + 26 * depth
        ph = (y + sx * 3) % seg
        col = np.where((ph < 5)[..., None], dunkel * 0.9, col)
        col = col + (np.abs(ph - 6) < 1.4)[..., None] * hexc("#ffd46a") * 0.5
        rgb[m] = col[m]
        for k in range(int(H / seg) + 1):
            ny = k * seg - (sx * 3) % seg
            if ny < 30 or ny > H - 40 or (k + int(sx)) % 2:
                continue
            side = 1 if (k + int(sx / 10)) % 3 else -1
            for ang, L in ((-22, 74), (8, 84), (38, 64)):
                a = ang if side > 0 else 180 - ang
                leaf(rgb, x, y, (sx + side * sw * 0.42, ny), a + 16 * side, L * (0.6 + 0.5 * depth), 7 + 5 * depth,
                     mix(hexc("#5a3c08"), hexc("#c89a2a"), depth), mix(hexc("#c89a2a"), hexc("#fff0b0"), depth))
    band = np.exp(-((x * 0.6 + y * 0.8 - 330) / 70) ** 2)
    rgb = rgb + band[..., None] * hexc("#fff6cf") * 0.2
    vign = 1 - 0.5 * (((x - W / 2) / (W * 0.7)) ** 2 + ((y - H / 2) / (H * 0.75)) ** 2)
    rgb = rgb * vign[..., None]
    rgb = border(rgb, x, y, hexc("#fff0a8"), hexc("#9a6a12"))
    save(down(rgb), "gold")
    n = periodic_noise(H, W, 6, 6, 17)
    sp = np.clip((n - 0.74) / 0.18, 0, 1) ** 2
    save(np.zeros((H, W, 3)) + hexc("#ffe9a8"), "gold_anim", alpha=sp * 0.95)

# ---------------- Eiskristall (Shop) ----------------
def eis():
    x, y = grid()
    rgb = mix(hexc("#0d3a66"), hexc("#041022"), (y / H) ** 0.9)
    cx, cy = W / 2, H * 0.34
    rgb = rgb + hexc("#4fc8ff") * (np.exp(-(((x - cx) / 130) ** 2 + ((y - cy) / 170) ** 2)) * 0.42)[..., None]
    rgb = rgb + hexc("#bfeaff") * (np.clip(gross_rauschen(40, 40, 33) - 0.55, 0, 1) * 0.35)[..., None]
    # Eiskristalle wachsen von unten: sechskantige Säulen mit klaren Facetten
    def kristall(fuss, unten, laenge, breite, winkel, ton):
        a = np.radians(winkel); ox, oy = np.sin(a), -np.cos(a); qx, qy = -oy, ox
        p = lambda l, b: (fuss + ox * l + qx * b, unten + oy * l + qy * b)
        schulter, h = laenge - breite * 1.5, breite / 2
        hell = mix(hexc("#3f9fdc"), hexc("#d9f6ff"), ton)
        links, mitte = -h * 0.42, h * 0.34
        return [([p(0, -h), p(schulter, -h), p(schulter + h * 0.3, links), p(0, links)], hell * 0.80, 1),
                ([p(0, links), p(schulter + h * 0.3, links), p(schulter + h * 0.1, mitte), p(0, mitte)], np.minimum(hell * 1.12, 1), 1),
                ([p(0, mitte), p(schulter + h * 0.1, mitte), p(schulter - h * 0.3, h), p(0, h)], hell * 0.42, 1),
                ([p(schulter, -h), p(laenge, 0), p(schulter + h * 0.3, links)], hell * 0.95, 1),
                ([p(schulter + h * 0.3, links), p(laenge, 0), p(schulter + h * 0.1, mitte)], np.minimum(hell * 1.3, 1), 1),
                ([p(schulter + h * 0.1, mitte), p(laenge, 0), p(schulter - h * 0.3, h)], hell * 0.58, 1),
                ([p(6, links - 0.5), p(schulter + h * 0.3, links - 0.5), p(schulter + h * 0.3, links + 0.7), p(6, links + 0.7)], np.ones(3), 0.8)]
    hinten = [kristall(*k) for k in ((30, H + 6, 190, 36, -10, 0.05), (92, H + 6, 235, 40, -5, 0.12), (160, H + 6, 215, 38, 2, 0.05),
                                     (228, H + 6, 245, 42, 6, 0.12), (292, H + 6, 185, 36, 11, 0.05))]
    vorn = [kristall(*k) for k in ((58, H + 6, 150, 40, -17, 0.55), (118, H + 6, 172, 46, -7, 0.8), (198, H + 6, 184, 48, 6, 0.75),
                                   (262, H + 6, 146, 40, 16, 0.55), (22, H + 6, 92, 34, -24, 0.9), (160, H + 6, 104, 42, 0, 1.0),
                                   (300, H + 6, 90, 34, 24, 0.9), (90, H + 6, 70, 30, -12, 1.0), (232, H + 6, 76, 32, 12, 1.0))]
    rgb = auflegen(rgb, flaechen(sum(hinten, [])), 0.72)
    rgb = rgb + hexc("#5fd0ff") * (np.exp(-((y - H * 0.80) / 60) ** 2) * 0.16)[..., None]
    rgb = auflegen(rgb, flaechen(sum(vorn, [])))
    # große Schneeflocke, sechszählig
    q = 2 * S
    bild = Image.new("L", (W * q, H * q)); z = ImageDraw.Draw(bild)
    def linie(a, b, br):
        z.line([a[0] * q, a[1] * q, b[0] * q, b[1] * q], fill=255, width=int(br * q))
        for p in (a, b):
            z.ellipse([(p[0] - br / 2) * q, (p[1] - br / 2) * q, (p[0] + br / 2) * q, (p[1] + br / 2) * q], fill=255)
    R = 108
    for i in range(6):
        w = np.radians(60 * i - 90)
        ort = lambda l, d=0.0: (cx + np.cos(w) * l + np.cos(w + d) * 0, cy + np.sin(w) * l)
        linie((cx, cy), ort(R), 4.6)
        for l, zweig in ((34, 26), (58, 34), (82, 20)):
            for s in (-1, 1):
                a = ort(l)
                b = (a[0] + np.cos(w + s * np.pi / 3) * zweig, a[1] + np.sin(w + s * np.pi / 3) * zweig)
                linie(a, b, 3.4)
        v = np.radians(60 * i - 60)
        linie((cx + np.cos(w) * 20, cy + np.sin(w) * 20), (cx + np.cos(v + 0) * 20, cy + np.sin(v) * 20), 3.4)
    flocke = np.array(bild.resize((W * S, H * S), Image.BOX)) / 255
    rgb = rgb + hexc("#6fd8ff") * (weich(flocke, 9) * 0.95 + weich(flocke, 3) * 0.4)[..., None]
    rgb = mix(rgb, mix(hexc("#ffffff"), hexc("#a8e6ff"), np.hypot(x - cx, y - cy) / R), flocke)
    r = np.random.default_rng(37)
    for _ in range(46):                                      # Schneefall
        fx, fy, rad = r.uniform(16, W - 16), r.uniform(16, H * 0.8), r.uniform(0.9, 2.8)
        rgb = rgb + (np.exp(-((x - fx) ** 2 + (y - fy) ** 2) / rad ** 2) * r.uniform(0.35, 0.9))[..., None]
    rgb = border(rgb, x, y, hexc("#e6fbff"), hexc("#2a6f9a"))
    save(down(rgb), "eis")
    n2 = periodic_noise(H, W, 9, 9, 41)
    sp = np.clip((n2 - 0.8) / 0.14, 0, 1) ** 2
    save(np.zeros((H, W, 3)) + hexc("#ffffff"), "eis_anim", alpha=sp * 0.85)

# ---------------- Regenbogenfall (Shop) ----------------
def prisma():
    """Geschliffener Edelstein, der einen weißen Lichtstrahl in ein Regenbogen-Spektrum zerlegt."""
    import colorsys
    x, y = grid()
    cx, cy = W / 2, H * 0.36
    rgb = mix(hexc("#1c1040"), hexc("#070414"), (y / H) ** 0.8)
    rgb = rgb + sterne(x, y, 63, 150, 5) * 0.8
    # Spektrum: fächert unter dem Stein auf, Farben laufen stufenlos ineinander
    dx, dy = x - cx, y - (cy + 78)
    winkel, weit = np.degrees(np.arctan2(dx, np.maximum(dy, 1e-3))), np.hypot(dx, dy)
    t = (winkel + 33) / 66
    innen = np.clip((33 - np.abs(winkel)) / 5, 0, 1) * (dy > 0)
    farben = np.array([colorsys.hsv_to_rgb(h, 0.86, 1) for h in np.linspace(0.97, 0.0, 256) * 0.80])[::-1]
    spektrum = farben[np.clip(t * 255, 0, 255).astype(int)]
    streif = 0.78 + 0.22 * np.sin(winkel * 2.6) * np.sin(winkel * 0.9 + 1)
    rgb = mix(rgb, spektrum, innen * np.clip(1.12 - weit / (H * 0.82), 0, 1) * streif * np.clip(weit / 22, 0, 1) * 0.92)
    # einfallender Strahl von oben
    strahl = np.exp(-(dx / 2.2) ** 2) * (y < cy - 56)
    rgb = rgb + (strahl * 0.9 + 0.22 * np.exp(-(dx / 11) ** 2) * np.clip((cy - 40 - y) / 30, 0, 1))[..., None]
    rgb = rgb + hexc("#b9a6ff") * (np.exp(-(((x - cx) / 105) ** 2 + ((y - cy) / 120) ** 2)) * 0.6)[..., None]
    # Stein: Tafel, Krone und Pavillon mit einzeln getönten Facetten
    F = [hexc(c) for c in ("#ffffff", "#cfe6ff", "#a9c4ff", "#c8a8ff", "#ffb8ea", "#9ff0ff", "#7f8cff")]
    tafel = [(-34, -56), (0, -56), (34, -56)]
    krone = [(-54, -34), (-17, -26), (17, -26), (54, -34)]
    guertel = [(-70, -14), (-36, -6), (0, -2), (36, -6), (70, -14)]
    spitze = (0, 82)
    o = lambda p: (cx + p[0], cy + p[1])
    dreiecke = [((tafel[0], tafel[1], krone[1]), F[0]), ((tafel[1], krone[1], krone[2]), F[1]), ((tafel[1], tafel[2], krone[2]), F[2]),
                ((tafel[0], krone[0], krone[1]), F[5]), ((tafel[2], krone[2], krone[3]), F[3] * 0.92),
                ((krone[0], guertel[0], guertel[1]), F[2] * 0.85), ((krone[0], krone[1], guertel[1]), F[1] * 0.97),
                ((krone[1], guertel[1], guertel[2]), F[0]), ((krone[1], krone[2], guertel[2]), F[4]),
                ((krone[2], guertel[2], guertel[3]), F[3]), ((krone[2], krone[3], guertel[3]), F[6]),
                ((krone[3], guertel[3], guertel[4]), F[2] * 0.6),
                ((guertel[0], guertel[1], spitze), F[5] * 0.86), ((guertel[1], (-14, 22), spitze), F[0]),
                ((guertel[1], guertel[2], (-14, 22)), F[2]), ((guertel[2], (-14, 22), (14, 22)), F[1]),
                (((-14, 22), (14, 22), spitze), F[4] * 0.95), ((guertel[2], guertel[3], (14, 22)), F[3] * 0.85),
                ((guertel[3], (14, 22), spitze), F[6] * 0.9), ((guertel[3], guertel[4], spitze), F[6] * 0.55)]
    rgb = auflegen(rgb, flaechen([([o(p) for p in ecken], f, 1) for ecken, f in dreiecke]))
    q = 2 * S
    kanten = Image.new("L", (W * q, H * q)); z = ImageDraw.Draw(kanten)
    for ecken, _ in dreiecke:
        z.line([(px * q, py * q) for px, py in [o(p) for p in ecken] + [o(ecken[0])]], fill=255, width=int(1.1 * q))
    k = np.array(kanten.resize((W * S, H * S), Image.BOX)) / 255
    rgb = rgb + (k * 0.45 + weich(k, 8) * 0.35)[..., None]
    for fx, fy, gr in ((cx - 34, cy - 56, 15), (cx + 54, cy - 34, 10), (cx, cy + 82, 13)):       # Glanzsterne
        a, b = np.abs(x - fx), np.abs(y - fy)
        rgb = rgb + (np.exp(-a / 1.1 - b / gr) + np.exp(-b / 1.1 - a / gr))[..., None] * 1.1
    rgb = border(rgb, x, y, hexc("#ffffff"), hexc("#5a3fa0"))
    save(down(rgb), "prisma")
    n = periodic_noise(H, W, 4, 4, 53)
    sp = np.clip((n - 0.72) / 0.2, 0, 1) ** 2
    ys = np.arange(H)[:, None] / H
    regen = np.dstack([np.clip(1.4 - np.abs(ys * 6 - k), 0, 1) * np.ones((1, W)) for k in (1.2, 2.6, 4.0)])
    save(np.clip(regen * 0.5 + 0.5, 0, 1), "prisma_anim", alpha=sp * 0.8)

DESIGNS = dict(bambus=(bambus, "#0e2a16", "#7fc243"), neon=(neon, "#04120a", "#3dff8a"), cyber=(cyber, "#06101e", "#00e5ff"),
               galaxie=(galaxie, "#0c0620", "#b48cff"), sunset=(sunset, "#1a0630", "#ff5ad8"), matrix=(matrix, "#010a03", "#39ff14"),
               polarlicht=(polarlicht, "#0a0a24", "#c8d4ff"), glut=(glut, "#2a0604", "#ffb040"),
               gold=(gold, "#2a1e06", "#ffd46a"), eis=(eis, "#07203a", "#9fe8ff"), prisma=(prisma, "#0b0714", "#cfd8ff"))

def pack(name, innen, kante):
    front = Image.fromarray((stoff(np.array(ERGEBNIS[name].convert("RGB")) / 255) * 255).astype(np.uint8))
    out = Image.new("RGBA", (64 * SC, 32 * SC), (0, 0, 0, 0))
    out.paste(front.resize((10 * SC, 16 * SC), Image.LANCZOS), (1 * SC, 1 * SC))
    ic, kc = hexc(innen), hexc(kante)
    inner = Image.fromarray((stoff(futter(ic, kc), 0.8) * 255).astype(np.uint8))
    out.paste(inner.resize((10 * SC, 16 * SC), Image.LANCZOS), (12 * SC, 1 * SC))
    def fl(w, h, c, k=1.0):
        return Image.fromarray((np.clip(np.ones((h, w, 1)) * c * k, 0, 1) * 255).astype(np.uint8)[..., :3], "RGB")
    out.paste(fl(SC, 16 * SC, kc, 0.8), (0, SC)); out.paste(fl(SC, 16 * SC, kc, 0.8), (11 * SC, SC))
    out.paste(fl(10 * SC, SC, kc, 0.9), (SC, 0)); out.paste(fl(10 * SC, SC, kc, 0.7), (11 * SC, 0))
    # Elytra-Bereich (22,0)-(46,22): Design, damit auch die Elytra passt
    out.paste(front.resize((24 * SC, 22 * SC), Image.LANCZOS), (22 * SC, 0))
    out.save(os.path.join(OUT, name + ".png"), optimize=True)
    an = ERGEBNIS[name + "_anim"].resize((10 * SC, 16 * SC), Image.BOX)
    an.save(os.path.join(OUT, name + "_anim.png"), optimize=True)
    front.resize((320, 512)).save(os.path.join(OUT, "_vorschau_" + name + ".png"))

for name, (f, innen, kante) in DESIGNS.items():
    if not NUR or name in NUR:
        f()
        pack(name, innen, kante)
print("fertig:", sorted(os.listdir(OUT)))
