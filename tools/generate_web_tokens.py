#!/usr/bin/env python3
"""Write the web's design tokens from Android's theme.

The palette, ink ladders, accents, Settings paper, cover leather and type roles
live in `ui/theme/Theme.kt` and `Type.kt`, and the shipped ink feel in
`InkKnobs.kt` / `InkPolicy.kt`. This reads them and writes

  web/src/ui/theme/tokens.css   custom properties, imported by styles.css
  web/src/ui/theme/tokens.ts    the few values script needs for every theme at once

Usage:
  python3 tools/generate_web_tokens.py           # rewrite both
  python3 tools/generate_web_tokens.py --check   # fail if either is stale
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
THEME = ROOT / "app/src/main/java/com/beautifulquran/ui/theme/Theme.kt"
TYPE = ROOT / "app/src/main/java/com/beautifulquran/ui/theme/Type.kt"
DOMAIN = ROOT / "shared/src/commonMain/kotlin/com/beautifulquran/domain"
FONTS = ROOT / "web/public/fonts.css"
OUT = ROOT / "web/src/ui/theme"
NOTE = "Generated from Android's Theme.kt and Type.kt by tools/generate_web_tokens.py. Do not edit."

SCHEME = {"paper": "background", "paper-surface": "surface", "paper-high": "surfaceVariant",
          "ink": "onSurface", "ink-muted": "onSurfaceVariant",
          "accent": "primary", "on-accent": "onPrimary", "accent-container": "primaryContainer"}
RUNGS = ["strong", "body", "secondary", "tertiary", "muted", "quiet", "furniture", "hairline", "wash"]
ACCENTS = {"gold": "gold", "gold-ink": "goldInk", "gold-bright": "goldBright", "gold-deep": "goldDeep",
           "green-ink": "greenInk", "green-quiet": "greenQuiet", "green-wash": "greenWash",
           "emboss-dark": "embossDark", "emboss-light": "embossLight",
           "repeat": "repeatInk", "bookmark": "bookmarkRibbon", "annotation": "annotationInk"}
ROLES = ["headlineMedium", "titleLarge", "titleMedium", "bodyLarge", "bodyMedium", "labelMedium", "labelSmall"]


def find(pattern: str, text: str, what: str) -> str:
    m = re.search(pattern, text, re.S | re.M)
    if not m:
        raise SystemExit(f"generate_web_tokens: cannot find {what}")
    return m.group(1)


def number(value: float) -> str:
    return f"{round(value, 3):g}"


class Theme:
    def __init__(self) -> None:
        self.text = re.sub(r"//.*", "", THEME.read_text(encoding="utf-8"))

    def color(self, expr: str) -> str:
        """A colour expression as CSS: a literal, a named val, or either with an alpha."""
        expr = expr.strip()
        if m := re.fullmatch(r"(\w+)\.copy\(alpha = ([\d.]+)f\)", expr):
            base = self.color(m[1])
            r, g, b = (int(base[i:i + 2], 16) for i in (1, 3, 5))
            return f"rgb({r} {g} {b} / {number(float(m[2]))})"
        if m := re.fullmatch(r"Color\(0x([0-9A-Fa-f]{2})([0-9A-Fa-f]{6})\)", expr):
            alpha, rgb = int(m[1], 16), m[2].lower()
            if alpha == 255:
                return f"#{rgb}"
            r, g, b = (int(rgb[i:i + 2], 16) for i in (0, 2, 4))
            return f"rgba({r}, {g}, {b}, {number(alpha / 255)})"
        if expr == "Color.White":
            return "#ffffff"
        if not re.fullmatch(r"\w+", expr):
            raise SystemExit(f"generate_web_tokens: cannot read colour {expr!r}")
        return self.color(find(rf"^(?:private )?val {expr} = ([^\n]+)$", self.text, expr))

    def fields(self, name: str) -> dict[str, str]:
        """The named arguments of `val name = Constructor(...)`."""
        body = find(rf"^private val {name}(?:: \w+)? = \w+\(\n(.*?)^\)", self.text, name)
        return dict(re.findall(r"^\s*(\w+) = (.+?),?\s*$", body, re.M))

    def scheme(self, name: str) -> dict[str, str]:
        f = self.fields(name)
        return {k: self.color(f[v]) for k, v in SCHEME.items()}

    def ladder(self, name: str) -> dict[str, str]:
        f = self.fields(name)
        return {f"ink-rung-{r}": self.color(f[r]) for r in RUNGS}

    def accents(self, name: str, glint: bool = True) -> dict[str, str]:
        f = self.fields(name)
        out = {k: self.color(f[v]) for k, v in ACCENTS.items()}
        if glint and "glintInk" in f:
            out["glint"] = self.color(f["glintInk"])
        return out

    def sheet(self, name: str) -> dict[str, str]:
        paper, ink = find(rf"^private val {name} = QuranSheet\(([^)]+)\)", self.text, name).split(",")
        return {"paper": self.color(paper), **self.ladder(ink.strip())}


def type_tokens() -> dict[str, str]:
    text = TYPE.read_text(encoding="utf-8")
    out: dict[str, str] = {}
    scale = find(r"^private val ClassicQuranTypography = Typography\(\n(.*?)^\)", text, "the type scale")
    for role in ROLES:
        body = find(rf"^    {role} = TextStyle\(\n(.*?)^    \)", scale, role)
        name = "type-" + re.sub(r"[A-Z]", lambda m: "-" + m[0].lower(), role)
        out[f"{name}-size"] = find(r"fontSize = ([\d.]+)\.sp", body, f"{role} size") + "px"
        out[f"{name}-line"] = find(r"lineHeight = ([\d.]+)\.sp", body, f"{role} leading") + "px"
    for token, const in (("prose", "PROSE"), ("title", "TITLE"), ("small-caps", "SMALL_CAPS")):
        out[f"features-{token}"] = find(rf'const val JUNICODE_{const} = "([^"]+)"', text, const)
    # Sizes are Garamond's; the font file's own size-adjust sets Junicode to them.
    size = float(find(r"const val JUNICODE_SIZE = ([\d.]+)f", text, "JUNICODE_SIZE"))
    adjusts = {float(v) for v in re.findall(r"size-adjust: ([\d.]+)%", FONTS.read_text(encoding="utf-8"))}
    if adjusts != {round(size * 100, 3)}:
        raise SystemExit(f"generate_web_tokens: fonts.css size-adjust {adjusts} is not JUNICODE_SIZE ({size})")
    return out


def ink_tokens() -> dict[str, str]:
    alpha = float(find(r"val upcomingAlpha: Float get\(\) = ([\d.]+)f",
                       (DOMAIN / "InkKnobs.kt").read_text(encoding="utf-8"), "upcomingAlpha"))
    recede = find(r"const val CHROME_RECEDE_MS = (\d+)",
                  (DOMAIN / "InkPolicy.kt").read_text(encoding="utf-8"), "CHROME_RECEDE_MS")
    return {"upcoming-alpha": f"{alpha:g}", "upcoming-cover": f"{1 - alpha:.4f}", "chrome-recede-ms": f"{recede}ms"}


def render() -> dict[Path, str]:
    t = Theme()
    light = {**t.scheme("LightColors"), **t.ladder("LightInkLadder"), **t.accents("LightAccents")}
    night = {**t.scheme("DarkColors"), **t.ladder("NightInkLadder")}
    royal = {**t.scheme("RoyalGreenColors"), **t.ladder("RoyalInkLadder")}
    cover = {f"cover-{k}": t.color(v) for k, v in
             (("leather", "CoverLeatherCenter"), ("leather-edge", "CoverLeatherEdge"), ("parchment", "CoverParchment"))}
    guide = {"guide-paper": royal["paper"], "guide-ink": royal["ink"], "guide-ink-body": royal["ink-rung-body"]}
    settings = ".sheet[data-name='settings']"
    blocks = [
        ("Paper. Also what no theme changes: the cover, the teaching guides, type and ink.", ":root",
         {**light, **cover, **guide, **type_tokens(), **ink_tokens()}),
        ("Nightfall", "[data-theme='dark']", {**night, **t.accents("DarkAccents")}),
        ("Royal Green", "[data-theme='royal_green']", {**royal, **t.accents("RoyalGreenAccents")}),
        ("Settings is its own stock of paper, with the ink ladder solved again for it (`SettingsPaper`).",
         settings, t.sheet("LightSettingsSheet")),
        ("", f"[data-theme='dark'] {settings}", t.sheet("NightSettingsSheet")),
        ("", f"[data-theme='royal_green'] {settings}", t.sheet("RoyalSettingsSheet")),
        ("Overlays on the reader contrast with it: Royal Green, or Nightfall over Royal Green itself\n"
         " * (`contrastingOverlayColorScheme`). Their accents are Royal Green's either way.", ".ink-bleed",
         {**royal, **t.accents("RoyalGreenAccents", glint=False)}),
        ("", "[data-theme='royal_green'] .ink-bleed", night),
    ]
    css = f"/* {NOTE} */\n"
    for note, selector, tokens in blocks:
        css += "\n" + (f"/* {note} */\n" if note else "") + f"{selector} {{\n"
        css += "".join(f"  --{k}: {v};\n" for k, v in tokens.items()) + "}\n"
    themes = {"light": (light, "LightAccents"), "dark": (night, "DarkAccents"), "royal_green": (royal, "RoyalGreenAccents")}
    ts = f"/** {NOTE} */\n\n/** Each theme's paper and gold, for what shows a theme other than the current one. */\n"
    ts += "export const THEME_TOKENS = {\n"
    for name, (scheme, accents) in themes.items():
        ts += f"  {name}: {{ paper: '{scheme['paper']}', gold: '{t.accents(accents)['gold']}' }},\n"
    ts += f"}} as const\n\nexport const COVER_LEATHER_EDGE = '{cover['cover-leather-edge']}'\n"
    return {OUT / "tokens.css": css, OUT / "tokens.ts": ts}


def main() -> int:
    check = "--check" in sys.argv
    stale = [p for p, text in render().items()
             if not p.exists() or p.read_text(encoding="utf-8") != text]
    if check and stale:
        for p in stale:
            print(f"{p.relative_to(ROOT)} is stale; run python3 tools/generate_web_tokens.py", file=sys.stderr)
        return 1
    if not check:
        for p, text in render().items():
            p.write_text(text, encoding="utf-8")
    print("web tokens ok" if check else "wrote web/src/ui/theme/tokens.{css,ts}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
