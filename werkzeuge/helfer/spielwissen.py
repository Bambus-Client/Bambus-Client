#!/usr/bin/env python3
"""Baut die Wissensdatei des Bambus-Helfers (Drop-Raten, Truhen, Tauschhandel, Werte …) aus den Spieldaten.

Aufruf: spielwissen.py <spieldaten> <code.json> <de_de.json> <ziel.txt>
  spieldaten  entpacktes Minecraft-Jar (Ordner mit data/ und assets/)
  code.json   Werte aus dem Programmcode, erzeugt mit SpielwerteAusgabe.java
Eigene Texte (Verhalten, Wirkung, Fundorte) stehen in texte.txt neben diesem Skript.

Alle Wahrscheinlichkeiten werden aus den Beutetabellen exakt ausgerechnet, nicht ausgewürfelt.
Zeilen der Zieldatei: ein Buchstabe für die Art, dann Felder mit Tabulator (siehe schreibe_…).
"""
import json, sys, glob, os, re
from math import comb
from collections import defaultdict
from fractions import Fraction as F

DATEN, CODE, DE, ZIEL = sys.argv[1:5]
MC = os.path.join(DATEN, 'data/minecraft')
code = json.load(open(CODE)); de = json.load(open(DE, encoding='utf-8'))
en = json.load(open(os.path.join(DATEN, 'assets/minecraft/lang/en_us.json'), encoding='utf-8'))
zeilen = []


def ohne(s): return s.split(':', 1)[1] if s.startswith('minecraft:') else s.replace('#minecraft:', '#')
def lade(pfad): return json.load(open(os.path.join(MC, pfad), encoding='utf-8'))
def namen(ordner): return sorted(f[len(os.path.join(MC, ordner)) + 1:-5] for f in glob.glob(os.path.join(MC, ordner, '**/*.json'), recursive=True))
def zeile(art, *felder): zeilen.append('\t'.join([art] + [str(f) for f in felder]))


def tag(name, art='item'):
    """Alle Einträge einer Gruppe, auch verschachtelt."""
    aus = []
    for v in lade(f'tags/{art}/{ohne(name).lstrip("#")}.json')['values']:
        v = v if isinstance(v, str) else v['id']
        aus += tag(v, art) if v.startswith('#') else [ohne(v)]
    return aus


# ------------------------------------------------------------------ Rechnen mit Anzahl-Verteilungen {Anzahl: Wahrscheinlichkeit}

def falte(a, b):
    aus = defaultdict(F)
    for x, p in a.items():
        for y, q in b.items(): aus[x + y] += p * q
    return dict(aus)

def binom(n, p):
    d = {0: F(1)}
    for _ in range(n): d = falte(d, {0: 1 - p, 1: p})
    return d

def zahl(z):
    """Zahlenangabe des Spiels als Verteilung ganzer Zahlen."""
    if isinstance(z, (int, float)): return {int(z): F(1)}
    t = ohne(z.get('type', 'minecraft:uniform'))
    if t == 'constant': return {int(z['value']): F(1)}
    if t == 'uniform':
        a, b = int(z['min']), int(z['max'])
        return {i: F(1, b - a + 1) for i in range(a, b + 1)}
    if t == 'binomial': return binom(int(z['n']), F(str(z['p'])))
    raise ValueError(z)

def bruch(x): return F(str(round(x, 9)))

def stufen_zuschlag(z, stufe):
    """Plünderung: gleichverteilte Kommazahl mal Stufe, gerundet."""
    if stufe == 0: return {0: F(1)}
    if isinstance(z, (int, float)): return {round(z * stufe): F(1)}
    a, b = bruch(z['min']) * stufe, bruch(z['max']) * stufe
    aus = {}
    for i in range(int(a), int(b) + 2):
        u, o = max(a, i - F(1, 2)), min(b, i + F(1, 2))
        if o > u: aus[i] = (o - u) / (b - a)
    return aus


class Lage:
    """Umstände, unter denen eine Beutetabelle ausgewertet wird."""
    def __init__(self, pluenderung=0, glueck=0, behutsam=False, schere=False, besonders=()):
        self.pluenderung, self.glueck, self.behutsam, self.schere = pluenderung, glueck, behutsam, schere
        self.besonders, self.offen, self.reif = set(besonders), set(), None
        self.stapel = {}                # Gegenstand → (wenigste, meiste) Stück bei einem Fund


def merkmal(c):
    """Kurzname für besondere Umstände (Tod durch Skelett, Blitz …)."""
    s = json.dumps(c)
    for wort, kurz in (('#minecraft:skeletons', 'skelett'), ('minecraft:fireball', 'feuerball'), ('is_lightning', 'blitz'), ('is_captain', 'hauptmann'),
                       ('frog/variant', 'frosch'), ('"minecraft:frog"', 'frosch'), ('camel_husk', 'reiter'), ('zombie_horse', 'reiter'), ('is_baby', 'reiter'),
                       ('in_open_water', 'offen'), ('fishing_hook', 'offen')):
        if wort in s: return kurz
    return None

def bedingung(c, l):
    """Wahrscheinlichkeit, dass eine Bedingung zutrifft."""
    t = ohne(c['condition'])
    if t == 'killed_by_player': return F(1)
    if t == 'random_chance':
        return bruch(c['chance'])
    if t == 'random_chance_with_enchanted_bonus':
        if l.pluenderung == 0: return bruch(c['unenchanted_chance'])
        e = c['enchanted_chance']
        return bruch(e) if isinstance(e, (int, float)) else min(F(1), bruch(e['base']) + bruch(e['per_level_above_first']) * (l.pluenderung - 1))
    if t == 'table_bonus': return bruch(c['chances'][min(l.glueck, len(c['chances']) - 1)])
    if t == 'survives_explosion': return F(1)
    if t == 'inverted': return 1 - bedingung(c['term'], l)
    if t == 'any_of':
        nein = F(1)
        for x in c['terms']: nein *= 1 - bedingung(x, l)
        return 1 - nein
    if t == 'match_tool':
        s = json.dumps(c)
        return F(int('silk_touch' in s and l.behutsam or 'shears' in s and l.schere))
    if t == 'block_state_property':
        p = c.get('properties', {})
        if 'age' in p: return F(int(str(p['age']) == str(l.reif)))
        return F(int(not ('type' in p and p['type'] == 'double')))
    if t in ('entity_properties', 'damage_source_properties', 'location_check'):
        s = json.dumps(c)
        if '"minecraft:slime"' in s: return F(1)          # kleinster Schleim bzw. größere Magmawürfel – nur die geben etwas
        if '"sheep/color"' in s or 'sheep/color' in s: return F(int('white' in s))
        m = merkmal(c)
        if m is None: return F(0)
        l.offen.add(m)
        return F(int(m in l.besonders))
    raise ValueError(t)

def bedingungen(x, l):
    p = F(1)
    for c in x.get('conditions', []): p *= bedingung(c, l)
    return p

def gegenstand(e, funktionen):
    """Schlüssel für die Ausgabe: Id, dazu * für verzaubert bzw. =Trank."""
    n = ohne(e['name'])
    for f in funktionen:
        t = ohne(f['function'])
        if t in ('enchant_randomly', 'enchant_with_levels', 'set_enchantments') and n != 'enchanted_book' and n != 'book': n = n.rstrip('*') + '*'
        if t in ('enchant_randomly', 'enchant_with_levels') and n == 'book': n = 'enchanted_book'
        if t == 'set_potion': n += '=' + ohne(f['id'])
    return n

def menge(funktionen, l):
    d = {1: F(1)}
    for f in funktionen:
        t = ohne(f['function'])
        p = bedingungen(f, l) if 'conditions' in f and t != 'furnace_smelt' else F(1)
        vorher = d
        if t == 'set_count':
            neu = zahl(f['count']); d = falte(d, neu) if f.get('add') else neu
        elif t == 'enchanted_count_increase':
            d = falte({max(0, k): sum(v for q, v in d.items() if max(0, q) == max(0, k)) for k in d}, stufen_zuschlag(f['count'], l.pluenderung))
            if f.get('limit'): d = begrenze(d, None, f['limit'])
        elif t == 'apply_bonus':
            form, g = ohne(f['formula']), l.glueck
            if form == 'ore_drops':
                mal = defaultdict(F)
                for r in range(g + 2): mal[max(0, r - 1) + 1] += F(1, g + 2)
                aus = defaultdict(F)
                for k, v in d.items():
                    for m, q in mal.items(): aus[k * m] += v * q
                d = dict(aus)
            elif form == 'uniform_bonus_count':
                n = f['parameters']['bonusMultiplier'] * g + 1
                d = falte(d, {i: F(1, n) for i in range(n)})
            else: d = falte(d, binom(g + f['parameters']['extra'], bruch(f['parameters']['probability'])))
        elif t == 'limit_count':
            g = f['limit']; d = begrenze(d, g.get('min') if isinstance(g, dict) else None, g.get('max') if isinstance(g, dict) else g)
        if p != 1:
            aus = defaultdict(F)
            for k, v in d.items(): aus[k] += v * p
            for k, v in vorher.items(): aus[k] += v * (1 - p)
            d = dict(aus)
    return d

def begrenze(d, unten, oben):
    aus = defaultdict(F)
    for k, v in d.items():
        if oben is not None: k = min(k, int(oben))
        if unten is not None: k = max(k, int(unten))
        aus[k] += v
    return dict(aus)

def misch(teile):
    """[(Wahrscheinlichkeit, {Gegenstand: Verteilung})] → eine gemeinsame Beute."""
    alle = {k for _, b in teile for k in b}
    aus = {}
    for k in alle:
        d = defaultdict(F)
        for p, b in teile:
            for n, q in b.get(k, {0: F(1)}).items(): d[n] += p * q
        d[0] += 1 - sum(d.values())
        aus[k] = dict(d)
    return aus

def dazu(a, b):
    aus = dict(a)
    for k, d in b.items(): aus[k] = falte(aus[k], d) if k in aus else d
    return aus

def eintrag(e, l, mehr):
    t = ohne(e['type']); funktionen = e.get('functions', []) + mehr
    if t == 'item':
        d = defaultdict(F)
        for k, v in menge(funktionen, l).items(): d[max(0, k)] += v
        ding, n = gegenstand(e, funktionen), [k for k, v in d.items() if v and k > 0]
        if n: l.stapel[ding] = (min(n + [l.stapel.get(ding, (99, 0))[0]]), max(n + [l.stapel.get(ding, (99, 0))[1]]))
        return {ding: dict(d)}
    if t == 'empty': return {}
    if t == 'loot_table': return beute(e['value'] if isinstance(e['value'], dict) else lade('loot_table/' + ohne(e['value']) + '.json'), l, funktionen)
    if t == 'tag': return {'#' + ohne(e['name']): {1: F(1)}}
    if t == 'dynamic': return {}
    raise ValueError(t)

def erste(kinder, l, funktionen):
    """„alternatives“: der erste Eintrag, dessen Bedingungen stimmen → (Wahrscheinlichkeit, dass einer gilt; Beute)."""
    rest, teile = F(1), []
    for k in kinder:
        q = bedingungen(k, l)
        if ohne(k['type']) == 'alternatives':
            innen, b = erste(k['children'], l, funktionen); q *= innen
        else: b = eintrag(k, l, funktionen) if q else {}
        if rest * q: teile.append((rest * q, b))
        rest *= 1 - q
    return 1 - rest, misch(teile)

def beute(t, l, mehr=()):
    gesamt = {}
    mehr = list(mehr) + t.get('functions', [])
    for p in t.get('pools', []):
        gilt = bedingungen(p, l)
        if gilt == 0: continue
        funktionen = p.get('functions', []) + mehr
        wahl = []                       # (Gewicht, Beute)
        for e in p['entries']:
            if ohne(e['type']) == 'alternatives':
                wahl.append((F(e.get('weight', 1)), erste(e['children'], l, funktionen)[1]))
            else:
                q = bedingungen(e, l)
                if q == 0 and len(p['entries']) > 1: continue
                b = eintrag(e, l, funktionen)
                wahl.append((F(e.get('weight', 1)), misch([(q, b)]) if q != 1 else b))
        if not wahl: continue
        summe = sum(g for g, _ in wahl)
        einmal = misch([(g / summe, b) for g, b in wahl])
        wurf = {}
        for k, d in einmal.items():
            aus, hoch, n0 = defaultdict(F), {0: F(1)}, 0
            for n, q in sorted(zahl(p['rolls']).items()):
                while n0 < n: hoch = falte(hoch, d); n0 += 1
                for m, r in hoch.items(): aus[m] += r * q
            wurf[k] = dict(aus)
        gesamt = dazu(gesamt, misch([(gilt, wurf)]) if gilt != 1 else wurf)
    return gesamt


def prozent(p):
    p = float(p) * 100
    return '%.4g' % p if p < 99.995 else '100'
def chance(d): return 1 - d.get(0, F(0))
def mittel(d): return sum(k * v for k, v in d.items())
def spanne(d):
    k = [x for x, v in d.items() if v]
    return min(k), max(k)
def kurz(x): return ('%.2f' % float(x)).rstrip('0').rstrip('.')


# ------------------------------------------------------------------ Namen

def name(sprache, art, id):
    if art == 'i':                      # manche Gegenstände heißen alle gleich – dann gehört der Untertitel dazu
        plus = sprache.get('jukebox_song.minecraft.' + id[11:]) if id.startswith('music_disc_') else sprache.get(f'item.minecraft.{id}.desc') if id.endswith('_banner_pattern') else None
        if plus: return sprache['item.minecraft.' + id] + ' „' + plus.split(' - ')[-1] + '“'
        besatz = sprache.get('trim_pattern.minecraft.' + id[:-len('_armor_trim_smithing_template')]) if id.endswith('_armor_trim_smithing_template') else None
        if besatz: return besatz
        if id == 'netherite_upgrade_smithing_template': return sprache['upgrade.minecraft.netherite_upgrade']
        return sprache.get('item.minecraft.' + id) or sprache.get('block.minecraft.' + id)
    return sprache.get({'m': 'entity.minecraft.', 'z': 'enchantment.minecraft.', 'b': 'biome.minecraft.', 'e': 'effect.minecraft.', 'f': 'entity.minecraft.villager.'}[art] + id)

def schreibe_namen():
    for id in list(code['items']) + [b for b in code['blocks'] if b not in code['items']]:
        if id != 'air' and name(en, 'i', id): zeile('n', 'i', id, name(de, 'i', id) or name(en, 'i', id), name(en, 'i', id))
    for m, w in code['mobs'].items():
        if 'attr' in w and m not in ('player', 'armor_stand', 'mannequin', 'giant', 'illusioner'): zeile('n', 'm', m, name(de, 'm', m), name(en, 'm', m))
    for art, liste in (('z', namen('enchantment')), ('b', namen('worldgen/biome')), ('f', code['handel'])):
        for id in liste: zeile('n', art, id, name(de, art, id) or name(en, art, id), name(en, art, id))
    for id in sorted(k[29:] for k in en if k.startswith('item.minecraft.potion.effect.')):
        zeile('n', 'p', id, *(x.get('item.minecraft.potion.effect.' + id) for x in (de, en)))
    for id in sorted(k[17:] for k in en if re.fullmatch(r'effect\.minecraft\.[a-z_]+', k)): zeile('n', 'e', id, name(de, 'e', id), name(en, 'e', id))


# ------------------------------------------------------------------ Mobs

def schreibe_mobs():
    for m, w in code['mobs'].items():
        if 'attr' not in w: continue
        a = w['attr']
        zeile('m', m, w['art'], kurz(a['max_health']), kurz(a.get('attack_damage', 0)), kurz(a.get('armor', 0)), kurz(w['breite']), kurz(w['hoehe']), int(w['feuerfest']))
        pfad = f'loot_table/entities/{m}.json'
        if not os.path.exists(os.path.join(MC, pfad)): continue
        t = lade(pfad)
        ergebnisse = [beute(t, l) for l in (Lage(pluenderung=i) for i in range(4))]
        ls = Lage(); beute(t, ls)
        schreibe_beute(m, ergebnisse, t, '')
        for b in sorted(ls.offen - {'reiter'}):
            mit = [beute(t, Lage(pluenderung=i, besonders=[b])) for i in range(4)]
            schreibe_beute(m, [{k: d for k, d in x.items() if k not in ergebnisse[3] or chance(ergebnisse[3][k]) == 0} for x in mit], t, b)

def nur_spieler(t, ding):
    """Fällt der Gegenstand nur, wenn ein Spieler tötet?"""
    def drin(x): return ding.split('=')[0].rstrip('*').lstrip('#') in json.dumps(x)
    pools = [p for p in t['pools'] if drin(p)]
    return bool(pools) and all('killed_by_player' in json.dumps(p.get('conditions', [])) + json.dumps([e.get('conditions', []) for e in p['entries'] if drin(e)]) for p in pools)

def schreibe_beute(m, stufen, t, besonders):
    for k, d in sorted(stufen[0].items(), key=lambda x: -float(chance(stufen[3].get(x[0], x[1])))):
        if chance(stufen[3][k]) == 0: continue
        tief = min(x for x, v in stufen[0][k].items() if v)
        hoch = max(x for x, v in stufen[0][k].items() if v)
        zeile('d', m, '#wool' if m == 'sheep' and k == 'white_wool' else k, tief, max(1, hoch), spanne(stufen[3][k])[1], *(prozent(chance(s[k])) for s in stufen), *(kurz(mittel(s[k])) for s in stufen),
              besonders or ('spieler' if nur_spieler(t, k) else ''))


# ------------------------------------------------------------------ Truhen, Angeln, Tauschen, Geschenke …

def schreibe_tabellen(texte):
    for schluessel, art, *_ in texte:
        l = Lage(besonders=['offen'])
        ls = beute(lade('loot_table/' + schluessel + '.json'), l)
        for k, d in sorted(ls.items(), key=lambda x: (-chance(x[1]), x[0])):
            zeile('k', schluessel, k, *l.stapel.get(k, (1, 1)), prozent(chance(d)), kurz(mittel(d)))


# ------------------------------------------------------------------ Blöcke und Gegenstände

def schreibe_bloecke():
    werkzeug = {}
    for w in ('pickaxe', 'axe', 'shovel', 'hoe'):
        for b in tag('mineable/' + w, 'block'): werkzeug.setdefault(b, w)
    stufe = {}
    for s in ('stone', 'iron', 'diamond'):
        for b in tag(f'needs_{s}_tool', 'block'): stufe[b] = s
    for b, w in code['blocks'].items():
        if b in ('air', 'cave_air', 'void_air'): continue
        zeile('x', b, kurz(w['haerte']), kurz(w['spreng']), w['lichtMax'], werkzeug.get(b, ''), stufe.get(b, ''), int(w['werkzeug']), w.get('entzuend', 0), w['item'])
    for b in namen('loot_table/blocks'):
        t = lade(f'loot_table/blocks/{b}.json')
        alter = [int(x) for x in re.findall(r'"age": "(\d+)"', json.dumps(t))]
        def lage(**k):
            l = Lage(**k); l.reif = max(alter) if alter else None; return l
        try: s = [beute(t, lage(glueck=i)) for i in range(4)]
        except ValueError as e:
            print('übersprungen:', b, e); continue
        behutsam, schere = beute(t, lage(behutsam=True)), beute(t, lage(schere=True))
        gleich = all(set(x) == {b} and x[b] == {1: F(1)} for x in s)
        if gleich: continue
        ding = code['blocks'].get(b, {}).get('item')
        nur = 'behutsam' if ding in behutsam and ding not in {k for k, d in s[0].items() if chance(d)} else 'schere' if ding in schere and ding not in {k for k, d in s[0].items() if chance(d)} else ''
        zeile('y', b, nur)
        def stufe_von(i, k): return s[i].get(k, {0: F(1)})
        for k in sorted({k for x in s for k in x}, key=lambda k: (-chance(stufe_von(3, k)), k)):
            d = stufe_von(0, k)
            if not any(chance(stufe_von(i, k)) for i in range(4)): continue
            u, o = spanne({n: v for n, v in d.items() if n > 0} or {1: F(1)})
            zeile('z', b, k, u, o, *(prozent(chance(stufe_von(i, k))) for i in range(4)), *(kurz(mittel(stufe_von(i, k))) for i in range(4)))

def schreibe_gegenstaende():
    for i, w in code['items'].items():
        werte = {'st': w['stapel'], 'hb': w.get('haltbar'), 'hu': w.get('hunger'), 'sa': w.get('saettigung'), 'ed': w.get('essdauer') if 'hunger' in w else None,
                 'ad': w['attack_damage'] + 1 if 'attack_damage' in w else None, 'as': w['attack_speed'] + 4 if 'attack_speed' in w else None,
                 'ar': w.get('armor'), 'at': w.get('armor_toughness') or None, 'kb': w.get('knockback_resistance'), 'fe': 1 if w.get('feuerfest') else None,
                 'ko': w['kompost'] * 100 if 'kompost' in w else None, 'br': code['brennstoff'].get(i), 'za': w.get('zauber')}
        werte = {k: v for k, v in werte.items() if v is not None and not (k == 'st' and v == 64)}
        if werte: zeile('g', i, ' '.join(f'{k}={kurz(v)}' for k, v in werte.items()))


# ------------------------------------------------------------------ Verzauberungen, Tränke, Rezepte, Handel, Biome

def liste(x, art='item'):
    if isinstance(x, list): return [g for y in x for g in liste(y, art)]
    return tag(x, art) if x.startswith('#') else [ohne(x)]

def schreibe_verzauberungen():
    tisch, handel, schatz = tag('in_enchanting_table', 'enchantment'), tag('tradeable', 'enchantment'), tag('treasure', 'enchantment')
    for z in namen('enchantment'):
        d = lade(f'enchantment/{z}.json')
        gegen = [x for x in liste(d.get('exclusive_set', []), 'enchantment') if x != z]
        gruppe = d['supported_items'] if isinstance(d['supported_items'], str) else ''
        zeile('v', z, d['max_level'], ohne(gruppe).split('/')[-1], ' '.join(liste(d['supported_items'])), ' '.join(gegen), int(z in tisch), int(z in handel), int(z in schatz),
              d['weight'], d['anvil_cost'])

def schreibe_traenke():
    for p, w in code['potions'].items():
        zeile('p', p, ' '.join(f"{e['effect']}:{e['stufe'] + 1}:{e['dauer'] // 20}" for e in w))
    for b in code['brauen']: zeile('q', b['from'], b['ingredient'][0], b['to'])

def schreibe_rezepte():
    for r in namen('recipe'):
        d = lade(f'recipe/{r}.json'); t = ohne(d['type'])
        if t in ('smelting', 'blasting', 'smoking', 'stonecutting'):
            ding = liste(d['ingredient'])
            zeile('r', t, ohne(d['result']['id']), d['result'].get('count', 1), kurz(d.get('experience', 0)), ' '.join(ding[:6]) + (' …' if len(ding) > 6 else ''))
        elif t == 'smithing_transform':
            zeile('r', 'smithing', ohne(d['result']['id']), 1, 0, ' '.join(liste(d[k])[0] for k in ('template', 'base', 'addition')))
    for f in sorted(glob.glob(os.path.join(MC, 'tags/item/*_food.json'))):
        m = os.path.basename(f)[:-10]
        if m in code['mobs']: zeile('l', m, ' '.join(tag(m + '_food')[:12]))

def farblos(ding):
    """16 Farben eines Gegenstands sind ein Angebot: „white_wool“ → „~wool“."""
    m = re.fullmatch('(white|light_gray|gray|black|brown|red|orange|yellow|lime|green|cyan|light_blue|blue|purple|magenta|pink)_(wool|carpet|bed|banner|dye|terracotta|glazed_terracotta|candle)', ding)
    return '~' + m[2] if m else ding

def schreibe_handel():
    def ding(x): return x['item'] + ('=' + x['potion'] if 'potion' in x else ''), x['n']
    def angebot(o):
        a = o['art']
        if a == 'EmeraldForItems': return [(*ding(o['itemStack']), '', 0, 'emerald', o['emeraldAmount'], '')]
        if a == 'ItemsForEmeralds': return [('emerald', o['emeraldCost'], '', 0, *ding(o['itemStack']), 'verzaubert' if o.get('enchantmentProvider') else '')]
        if a == 'EnchantBookForEmeralds': return [('emerald', '5–64', 'book', 1, 'enchanted_book', 1, 'buch')]
        if a == 'EnchantedItemForEmeralds': return [('emerald', f"{o['baseEmeraldCost'] + 5}–{min(64, o['baseEmeraldCost'] + 19)}", '', 0, *ding(o['itemStack']), 'verzaubert')]
        if a == 'SuspiciousStewForEmerald': return [('emerald', 1, '', 0, 'suspicious_stew', 1, '')]
        if a == 'ItemsAndEmeraldsToItems': return [('emerald', o['emeraldCost'], *ding(o['fromItem']), *ding(o['toItem']), 'verzaubert' if o.get('enchantmentProvider') else '')]
        if a == 'TippedArrowForItemsAndEmeralds': return [('emerald', o['emeraldCost'], o['fromItem'], o['fromCount'], 'tipped_arrow', o['toCount'], '')]
        if a == 'TreasureMapForEmeralds': return [('emerald', o['emeraldCost'], 'compass', 1, '=' + o['displayName'], 1, '')]
        if a == 'DyedArmorForEmeralds': return [('emerald', o['value'], '', 0, o['item'], 1, 'gefaerbt')]
        if a == 'EmeraldsForVillagerTypeItem': return [('oak_boat', o['cost'], '', 0, 'emerald', 1, 'boot')]
        raise ValueError(a)
    karten = set()
    doerfer = sorted({t for st in code['handel'].values() for l in st.values() for o in l if o['art'] == 'TypeSpecificTrade' for t in o['trades']})
    for f, stufen in code['handel'].items():
        for s in sorted(stufen, key=int):
            je_dorf = {}                # Dorfart → alle dort möglichen Angebote; ein Dorfbewohner bekommt je Stufe zwei davon
            for t in doerfer:
                da = [o['trades'].get(t) if o['art'] == 'TypeSpecificTrade' else o for o in stufen[s]]
                je_dorf[t] = [((farblos(a[0]), *a[1:4], farblos(a[4]), *a[5:]), o.get('maxUses', 12)) for o in da if o for a in angebot(o)]
            for a in dict.fromkeys(x for l in je_dorf.values() for x in l):
                wo, chancen = [], []
                for t, l in je_dorf.items():
                    n, m = len(l), l.count(a)
                    if m: wo.append(t); chancen.append(1 - F(comb(n - m, 2), comb(n, 2)) if n > 2 else F(1))
                if str(a[0][4]).startswith('='): karten.add(a[0][4][1:])
                u, o = prozent(min(chancen)), prozent(max(chancen))
                zeile('h', f, s, u if u == o else u + '–' + o, *a[0], a[1], '' if len(wo) == len(doerfer) else ' '.join(wo))
    for g in code['wanderer']:
        l = [((farblos(a[0]), *a[1:4], farblos(a[4]), *a[5:]), o.get('maxUses', 12)) for o in g['l'] for a in angebot(o)]
        for a in dict.fromkeys(l):
            zeile('h', 'wandering_trader', 0, prozent(1 - F(comb(len(l) - l.count(a), g['n']), comb(len(l), g['n']))), *a[0], a[1], '')
    for k in sorted(karten): zeile('n', 'k', k, de.get(k, en[k]), en[k])

def schreibe_biome():
    for b in namen('worldgen/biome'):
        d = lade(f'worldgen/biome/{b}.json')
        for art, l in d['spawners'].items():
            summe = sum(s['weight'] for s in l)
            for s in sorted(l, key=lambda s: -s['weight']):
                zeile('b', b, art, ohne(s['type']), prozent(F(s['weight'], summe)), s['minCount'], s['maxCount'])


def main():
    texte = [z.rstrip('\n').split('\t') for z in open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'texte.txt'), encoding='utf-8') if z.strip() and not z.startswith('# ')]
    schreibe_namen(); schreibe_mobs()
    schreibe_tabellen([z[1:] for z in texte if z[0] == 'T'])
    schreibe_bloecke(); schreibe_gegenstaende(); schreibe_verzauberungen(); schreibe_traenke(); schreibe_rezepte(); schreibe_handel(); schreibe_biome()
    for z in texte: zeile(*z)
    open(ZIEL, 'w', encoding='utf-8', newline='\n').write('\n'.join(zeilen) + '\n')
    print(len(zeilen), 'Zeilen,', os.path.getsize(ZIEL) // 1024, 'KB')


main()
