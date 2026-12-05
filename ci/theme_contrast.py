"""WCAG contrast of every colour theme's key pairs. Mirrors colorSchemeFor in Theme.kt."""
import colorsys, sys

def hsv(h, s, v):
    r, g, b = colorsys.hsv_to_rgb((h % 360) / 360.0, s, v)
    return (r, g, b)
def hexc(x):
    return tuple(int(x[i:i + 2], 16) / 255 for i in (0, 2, 4))
def lum(c):
    f = lambda u: u / 12.92 if u <= 0.03928 else ((u + 0.055) / 1.055) ** 2.4
    r, g, b = map(f, c)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
def cr(a, b):
    la, lb = sorted((lum(a), lum(b)), reverse=True)
    return (la + 0.05) / (lb + 0.05)

D = dict(primary=hexc("7B6CFF"), onPrimary=hexc("0B0A1F"), pc=hexc("241F52"), opc=hexc("D9D3FF"),
         bg=hexc("0E1015"), surface=hexc("161922"), sv=hexc("1E222C"), onS=hexc("F2F3F7"), onSV=hexc("9AA1B2"))
L = dict(primary=hexc("4B3FD0"), onPrimary=(1, 1, 1), pc=hexc("E4E1FF"), opc=hexc("160F4D"),
         bg=hexc("F7F7FB"), surface=(1, 1, 1), sv=hexc("EFEFF6"), onS=hexc("12141A"), onSV=hexc("5B6070"))

def light_accent(h):
    v = .55
    while v > .2:
        c = hsv(h, .85, v)
        if 1.05 / (lum(c) + .05) >= 4.8: return c
        v -= .01
    return hsv(h, .85, .2)

def scheme(theme, dark, custom=265):
    base = dict(D if dark else L)
    hues = dict(OCEAN=192, FOREST=140, ROSE=338, SUNSET=24, CUSTOM=custom)
    if dark and theme == "AMOLED":
        base.update(bg=(0, 0, 0), surface=hexc("0A0A0C"), sv=hexc("16171C")); return base
    if theme not in hues: return base
    h = hues[theme]; tinted = theme != "CUSTOM"
    if dark:
        base.update(primary=hsv(h, .55, 1), onPrimary=hsv(h, .6, .10), pc=hsv(h, .6, .32), opc=hsv(h, .15, 1))
        if tinted: base.update(bg=hsv(h, .30, .07), surface=hsv(h, .28, .10), sv=hsv(h, .24, .15))
    else:
        base.update(primary=light_accent(h), onPrimary=(1, 1, 1), pc=hsv(h, .14, 1), opc=hsv(h, .90, .22))
        if tinted: base.update(bg=hsv(h, .03, .98), sv=hsv(h, .05, .95))
    return base

pairs = [("onPrimary/primary", "onPrimary", "primary", 4.5), ("onPC/pc", "opc", "pc", 4.5),
         ("text/bg", "onS", "bg", 4.5), ("text/surface", "onS", "surface", 4.5),
         ("text/card", "onS", "sv", 4.5), ("muted/bg", "onSV", "bg", 4.5), ("muted/card", "onSV", "sv", 4.5),
         ("accent/bg", "primary", "bg", 3.0), ("accent/card", "primary", "sv", 3.0)]
bad = 0
hues = [0, 30, 60, 90, 120, 150, 180, 210, 240, 270, 300, 330]
cases = [(t, d, 265) for t in ("BOCCHI", "AMOLED", "OCEAN", "FOREST", "ROSE", "SUNSET") for d in (True, False)]
cases += [("CUSTOM", d, h) for h in hues for d in (True, False)]
for t, d, h in cases:
    s = scheme(t, d, h)
    for name, a, b, need in pairs:
        r = cr(s[a], s[b])
        if r < need:
            bad += 1
            print(f"FAIL {t}{'' if t != 'CUSTOM' else h} {'dark' if d else 'light'} {name} {r:.2f} < {need}")
    if "-v" in sys.argv:
        print(t, h if t == "CUSTOM" else "", "dark" if d else "light", " ".join(f"{n}={cr(s[a], s[b]):.1f}" for n, a, b, _ in pairs))
print("TOTAL", bad)
