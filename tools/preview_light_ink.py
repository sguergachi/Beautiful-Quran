"""Render light ink (docs/LIGHT_INK.md) with the production shader.

  python tools/preview_light_ink.py OUTPUT_DIR     # needs skia-python, uharfbuzz, numpy, scipy

Writes looks-<theme>.png: the plain glimmer over light ink on both glow themes, mid-wash,
lit and drying, then a repeat mid-wash and drying; and zoom-<theme>.png, the lit word enlarged.
Software paints of the shipped shader for choosing and reviewing numbers, not
Android captures. The weights mirror LightInkTuning.kt.
"""
import math
import re
import sys
from pathlib import Path

import numpy as np
import skia
import uharfbuzz as hb
from scipy.ndimage import distance_transform_edt, gaussian_filter

import shared_kotlin
from paper_ink_outline import outline_distance

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'app/src/main'
SHADER = (MAIN / 'assets/light-ink/ink.agsl').read_text().replace('layout(color) ', '')
KOTLIN = shared_kotlin.source('ui/theme/lightink/LightInkTuning.kt').read_text()
ARABIC = MAIN / 'res/font/uthmanic_hafs_v22.ttf'
LEVELS = [.2, .45, 1.1, 2.6, 6.2, 15.]
WAVES = [1.113, 1., .845]
DP = 3.
FIELDS = ('warmth', 'fringe', 'spread', 'corona', 'coronaRadius', 'glass', 'film', 'front', 'cooling', 'ember', 'definition')


def looks():
    """The plain glimmer and the shipped light, read from the Kotlin so the two cannot drift."""
    shipped = KOTLIN.split('data class LightInkTuning(')[1].split('\n)\n')[0]
    return {'Off': None, 'Light ink': {
        k: float(v) for k, v in re.findall(r'(\w+): Float = ([\d.]+)f', shipped) if k in FIELDS}}


def weights(t, veil_tint, glow=5., bloom=.75, halo=.45, veil=.6):
    out = np.zeros((6, 3))

    def add(c, sigma, strength):
        i = 0
        while i < 4 and sigma > LEVELS[i + 1]:
            i += 1
        k = min(1., max(0., math.log(sigma / LEVELS[i]) / math.log(LEVELS[i + 1] / LEVELS[i])))
        out[i, c] += strength * (1 - k)
        out[i + 1, c] += strength * k
    base = glow * .57735
    for c in range(3):
        wave = 1 + (WAVES[c] - 1) * t['spread']
        add(c, base * .28 * wave, bloom * (1 - .7 * t['definition']))
        add(c, base * wave, halo)
        add(c, base * 4.5 * wave, veil * veil_tint[c])
        if t['corona'] > 0:
            s, inner = t['corona'] * halo, 1 / 1.5
            outer = t['coronaRadius'] / 1.139 * wave
            add(c, outer, s / (1 - inner ** 2))
            add(c, outer * inner, -s * inner ** 2 / (1 - inner ** 2))
    return out


def rgb(value):
    return np.array([value >> 16 & 255, value >> 8 & 255, value & 255]) / 255


class Word:
    def __init__(self, text, size_dp):
        size = size_dp * DP
        face = hb.Face(hb.Blob.from_file_path(str(ARABIC)))
        shaped, buffer = hb.Font(face), hb.Buffer()
        buffer.add_str(text)
        buffer.guess_segment_properties()
        hb.shape(shaped, buffer)
        font = skia.Font(skia.Typeface.MakeFromFile(str(ARABIC)), size)
        unit, x, path = size / face.upem, 0., skia.Path()
        for glyph, at in zip(buffer.glyph_infos, buffer.glyph_positions):
            outline = font.getPath(glyph.codepoint)
            if outline is not None:
                path.addPath(outline, x + at.x_offset * unit, -at.y_offset * unit)
            x += at.x_advance * unit
        b = path.getBounds()
        self.pad = 46 * DP
        probe = skia.Surface(int(b.width() + 80), int(b.height() + 80))
        canvas = probe.getCanvas()
        canvas.clear(0)
        canvas.translate(-b.left() + 40, -b.top() + 40)
        canvas.drawPath(path, skia.Paint(AntiAlias=True, Color=skia.ColorWHITE))
        a = probe.makeImageSnapshot().toarray()[:, :, 3] / 255.
        ys, xs = np.nonzero(a)
        a = a[ys.min():ys.max() + 1, xs.min():xs.max() + 1]
        self.h, self.w = a.shape
        full = np.pad(a, int(self.pad))
        cell = int(DP)
        full = full[:full.shape[0] // cell * cell, :full.shape[1] // cell * cell]
        self.height, self.width = full.shape
        small = full.reshape(full.shape[0] // cell, cell, full.shape[1] // cell, cell).mean((1, 3))
        fine = [self.outline(full)] + [gaussian_filter(full, s * DP) for s in LEVELS[1:3]]
        coarse = [gaussian_filter(small, s) for s in LEVELS[3:]]
        self.peaks = [1.] + [max(x.max(), 1e-6) for x in fine[1:] + coarse]
        self.fine, self.coarse = self.image(fine, self.peaks[:3]), self.image(coarse, self.peaks[3:])
        self.cover = full

    @staticmethod
    def outline(a):
        """Distance to the outline as the shader reads it (LightInkField.outline)."""
        d = outline_distance(a, 1, np.where(a >= .5, 8., -8.))
        d = np.where(a > 0, np.maximum(d, np.minimum(a - .5, 0)), d)
        return np.rint(128 + d * 16).clip(0, 255) / 255

    @staticmethod
    def image(levels, peaks):
        rgba = np.stack([np.rint(x / p * 255) for x, p in zip(levels, peaks)] + [np.full(levels[0].shape, 255.)], -1)
        return skia.Image.fromarray(np.ascontiguousarray(rgba.clip(0, 255).astype('uint8')), skia.kRGBA_8888_ColorType)


EFFECT = skia.RuntimeEffect.MakeForShader(SHADER)


def cooling(amount, layer, air):
    """What is left of each colour at [layer] of full (lightInkCooling)."""
    if air:
        return [layer ** (1 / (1 + .6 * amount)), layer, layer ** (1 + amount)]
    return [layer, layer ** (1 + .35 * amount), layer ** (1 / (1 + .45 * amount))]


def paint(word, look, page, ink, light, progress=1., layer=1., under=0., rest=.8858):
    """One word on the page: its printed ink under the wash, then the light."""
    total = word.w
    edge = total * 1.1
    head = progress * (total + edge)
    x = np.arange(word.width) + .5
    t = np.clip((head - (word.pad + word.w - x)) / edge, 0, 1)
    wash = t ** 3 * (t * (t * 6 - 15) + 10)
    read = np.maximum(wash, under)
    base = word.cover[..., None] * (.34 + .66 * read)[None, :, None]
    out = page * (1 - base) + ink * base
    # Compose's resting light, scaled in linear light.
    warmth = look['warmth'] if look and not under else 1.
    light = (1 - warmth) + light * warmth
    colour = np.clip(light, 0, 1) ** 2.2
    colour = (colour * (1. if look and under else rest)) ** (1 / 2.2)
    # A repeat burns at full strength, and its veil is its own colour.
    amber = .5 * warmth if not (look and under) else 0.
    veil = light * (1 - amber) + rgb(0xFFC98A) * amber
    tuning = look or dict.fromkeys(FIELDS, 0.) | {'coronaRadius': 9.}
    # A repeat keeps its glow close and goes back to white through gold (LightInk.Frame.flame).
    flame = bool(look and under)
    if flame:
        tuning = tuning | {'corona': 0., 'cooling': 1.}
    glow = weights(tuning, veil / light, veil=0. if flame else .6) * np.array(word.peaks)[:, None]
    builder = skia.RuntimeShaderBuilder(EFFECT)
    sampling = skia.SamplingOptions(skia.FilterMode.kLinear)
    builder.setChild('fine', word.fine.makeShader(skia.TileMode.kClamp, skia.TileMode.kClamp, sampling))
    builder.setChild('coarse', word.coarse.makeShader(skia.TileMode.kClamp, skia.TileMode.kClamp, sampling))
    values = dict(fineOrigin=[0., 0.], coarseScale=1 / DP, dp=DP, lightInk=[*map(float, colour), 1.],
                  tint=1. if flame else .88, flame=float(flame), definition=tuning['definition'], under=under, inkLayer=cooling(tuning['cooling'], layer, False),
                  airLayer=cooling(tuning['cooling'], layer, True), leading=word.pad + word.w, direction=-1., head=head, edge=edge,
                  frontShift=tuning['front'] * edge * .06 * min(1., min(progress, 1 - progress) / .08),
                  fringe=0. if flame else tuning['fringe'], glass=tuning['glass'], film=tuning['film'], filmPhase=(1 - layer) * .5)
    for i in range(6):
        values[f'glow{i}'] = [float(v) for v in glow[i]]
    for name, value in values.items():
        builder.setUniform(name, value)

    def drawn(bring):
        builder.setUniform('bring', bring)
        surface = skia.Surface(word.width, word.height)
        surface.getCanvas().clear(0)
        surface.getCanvas().drawRect(skia.Rect.MakeWH(word.width, word.height), skia.Paint(Shader=builder.makeShader()))
        return surface.makeImageSnapshot().toarray(
            colorType=skia.kRGBA_8888_ColorType, alphaType=skia.kPremul_AlphaType)[..., :3] / 255.
    return out * drawn(0.) + drawn(1.)


THEMES = {'nightfall': (0x0C0B09, 0xF3ECDF, 0xFFF0C7), 'royal': (0x062C24, 0xF8F2E4, 0xFFF4D5)}
STATES = [('washing', dict(progress=.45)), ('lit', {}), ('drying', dict(layer=.45)), 
          ('repeating', dict(progress=.45, under=1.)), ('cooling', dict(layer=.45, under=1.))]


def save(array, path):
    data = np.concatenate([np.rint(array.clip(0, 1) * 255), np.full(array.shape[:2] + (1,), 255)], -1).astype('uint8')
    skia.Image.fromarray(np.ascontiguousarray(data), skia.kRGBA_8888_ColorType).save(str(path), skia.kPNG)


def main():
    target = Path(sys.argv[1])
    target.mkdir(parents=True, exist_ok=True)
    word = Word('نُورُ', 34.)
    crop = int(word.pad - 22 * DP)
    for theme, colours in THEMES.items():
        page, ink, light = map(rgb, colours)
        # lightInkRepeat as shipped.
        repeat = rgb(0xF19356)
        rows, zooms = [], []
        for name, look in looks().items():
            row = [paint(word, look, page, ink,
                         repeat if at.get('under') else light, **at)[crop:-crop, crop:-crop] for state, at in STATES]
            rows.append(np.concatenate(row, 1))
            lit = row[1]
            zooms.append(lit.repeat(3, 0).repeat(3, 1))
        save(np.concatenate(rows, 0), target / f'looks-{theme}.png')
        zooms += [np.zeros_like(zooms[0])] * (len(zooms) % 2)
        half = len(zooms) // 2
        save(np.concatenate([np.concatenate(zooms[:half], 1), np.concatenate(zooms[half:], 1)], 0), target / f'zoom-{theme}.png')


if __name__ == '__main__':
    main()
