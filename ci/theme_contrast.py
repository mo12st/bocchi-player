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

# The identity palette: Midnight Ink, Electric Coral, violet and cyan.
D = dict(primary=hexc("FF5B76"), onPrimary=hexc("1A1017"), pc=hexc("4A1F2E"), opc=hexc("FFD9DF"),
         bg=hexc("171522"), surface=hexc("201D2E"), sv=hexc("241F33"), onS=hexc("F3F0F7"), onSV=hexc("9A93B0"))
L = dict(primary=hexc("C42F4A"), onPrimary=(1, 1, 1), pc=hexc("FFDDE3"), opc=hexc("3A0A15"),
         bg=hexc("F7F5FA"), surface=(1, 1, 1), sv=hexc("EFEBF5"), onS=hexc("171522"), onSV=hexc("5A5468"))

FIXED = {
 "CLASSIC": {
  "dark": dict(primary="7B6CFF", onPrimary="0B0A1F", pc="241F52", opc="D9D3FF", bg="0E1015", surface="161922", sv="1E222C", onS="F2F3F7", onSV="9AA1B2", outline="313746", outlineV="232833"),
  "light": dict(primary="4B3FD0", onPrimary="FFFFFF", pc="E4E1FF", opc="160F4D", bg="F7F7FB", surface="FFFFFF", sv="EFEFF6", onS="12141A", onSV="5B6070", outline="DCDEE8", outlineV="E9EAF1")},
 "SPOTIFY": {
  "dark": dict(primary="1ED760", onPrimary="04140A", pc="124D28", opc="BDF7CF", bg="121212", surface="181818", sv="252525", onS="FFFFFF", onSV="B3B3B3", outline="3E3E3E", outlineV="2A2A2A"),
  "light": dict(primary="12803B", onPrimary="FFFFFF", pc="D3F5DF", opc="06361A", bg="FFFFFF", surface="FFFFFF", sv="F1F1F1", onS="121212", onSV="595959", outline="D6D6D6", outlineV="E8E8E8")},
 "APPLE": {
  "dark": dict(primary="FF5C70", onPrimary="2B0007", pc="5E0F1C", opc="FFD9DE", bg="000000", surface="1C1C1E", sv="2C2C2E", onS="FFFFFF", onSV="A1A1A6", outline="3A3A3C", outlineV="2C2C2E"),
  "light": dict(primary="D1213B", onPrimary="FFFFFF", pc="FFE0E4", opc="5C0612", bg="FFFFFF", surface="FFFFFF", sv="F2F2F7", onS="1C1C1E", onSV="636366", outline="D1D1D6", outlineV="E5E5EA")},
 "YTMUSIC": {
  "dark": dict(primary="FF4D4D", onPrimary="2A0505", pc="5A1414", opc="FFDAD6", bg="030303", surface="0F0F0F", sv="212121", onS="FFFFFF", onSV="AAAAAA", outline="3D3D3D", outlineV="282828"),
  "light": dict(primary="CC0000", onPrimary="FFFFFF", pc="FFDAD6", opc="410002", bg="FFFFFF", surface="FFFFFF", sv="F2F2F2", onS="0F0F0F", onSV="606060", outline="D3D3D3", outlineV="E5E5E5")},
 "VINYL": {
  "dark": dict(primary="E3A857", onPrimary="1A1008", pc="4D3418", opc="F6E0BC", bg="16100B", surface="1F1710", sv="2D2217", onS="F4E8D4", onSV="B9A07F", outline="4A3A2A", outlineV="342818"),
  "light": dict(primary="8A4A10", onPrimary="FFFFFF", pc="F3DDB8", opc="2E1A06", bg="F4EBD9", surface="FAF4E7", sv="EADDC3", onS="2A1C10", onSV="665139", outline="CDB997", outlineV="E0D3B7")},
 "IPOD": {
  "dark": dict(primary="6AA2FF", onPrimary="061B3F", pc="1D3E78", opc="D6E4FF", bg="17191D", surface="1F2227", sv="2C3037", onS="F1F3F6", onSV="A6ACB8", outline="454B56", outlineV="30353D"),
  "light": dict(primary="2B66CF", onPrimary="FFFFFF", pc="D8E5FB", opc="0A2455", bg="FFFFFF", surface="F7F7F8", sv="E4E6EA", onS="111317", onSV="555B66", outline="BFC4CC", outlineV="D9DCE1")},
}

def fixed(theme, dark):
    p = FIXED[theme]["dark" if dark else "light"]
    return dict(primary=hexc(p["primary"]), onPrimary=hexc(p["onPrimary"]), pc=hexc(p["pc"]), opc=hexc(p["opc"]),
                bg=hexc(p["bg"]), surface=hexc(p["surface"]), sv=hexc(p["sv"]), onS=hexc(p["onS"]), onSV=hexc(p["onSV"]))

def light_accent(h):
    v = .55
    while v > .2:
        c = hsv(h, .85, v)
        if 1.05 / (lum(c) + .05) >= 4.8: return c
        v -= .01
    return hsv(h, .85, .2)

def scheme(theme, dark, custom=265):
    if theme in FIXED: return fixed(theme, dark)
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
cases = [(t, d, 265) for t in ("BOCCHI", "CLASSIC", "AMOLED", "OCEAN", "FOREST", "ROSE", "SUNSET", "SPOTIFY", "APPLE", "YTMUSIC", "VINYL", "IPOD") for d in (True, False)]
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
