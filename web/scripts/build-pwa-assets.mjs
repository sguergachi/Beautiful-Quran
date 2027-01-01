// The web's icons (installed app, tab, product page) and iOS launch pages, drawn from the Android
// launcher mark (app/src/main/res/drawable/ic_launcher_foreground.xml).
// Run by hand when the mark changes (needs rsvg-convert and magick): node scripts/build-pwa-assets.mjs
import { execFileSync } from 'node:child_process'
import { rmSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const out = (name) => fileURLToPath(new URL(`../public/${name}`, import.meta.url))
const GREEN = '#0E5C4A'
/** Android `cover_leather`: the system splash is the board the reader opens on. */
const LEATHER = '#0A382E'

const star = (fill) => `<path fill="${fill}" d="M33 33h42v42H33z"/><path fill="${fill}" d="M54 24.3 83.7 54 54 83.7 24.3 54z"/>`
const mark = `${star('#C9A227')}<circle cx="54" cy="54" r="16" fill="${GREEN}"/><circle cx="54" cy="54" r="10" fill="#FAF6EF"/>`
/** Alpha only, for themed icons: the ring is cut out of the star. */
const monochrome = `<mask id="m"><rect width="108" height="108" fill="#fff"/><circle cx="54" cy="54" r="16" fill="#000"/><circle cx="54" cy="54" r="10" fill="#fff"/></mask><g mask="url(#m)">${star('#fff')}</g>`
// The star's points stay inside the maskable safe circle (40% of the width).
const icon = (body, viewBox = '15 15 78 78') =>
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${viewBox}">${body}</svg>`
const onGreen = icon(`<rect x="0" y="0" width="108" height="108" fill="${GREEN}"/>${mark}`)
// Adaptive launchers crop to ~66% of the canvas; keep the star inside that
// window even when Chrome maps the maskable icon onto an adaptive layer.
const maskable = icon(
  `<rect x="0" y="0" width="108" height="108" fill="${GREEN}"/>${mark}`,
  '4.5 4.5 99 99',
)

function png(svg, width, height, file) {
  execFileSync('rsvg-convert', ['-w', String(width), '-h', String(height), '-o', out(file)], { input: svg })
}

png(onGreen, 192, 192, 'icons/app-192.png')
png(onGreen, 512, 512, 'icons/app-512.png')
png(maskable, 512, 512, 'icons/app-maskable-512.png')
png(onGreen, 180, 180, 'icons/apple-touch-180.png')
png(icon(monochrome), 512, 512, 'icons/monochrome-512.png')

// The tab's icon and the product page's (scripts/stage_site.mjs copies these three).
writeFileSync(out('favicon.svg'), onGreen.replace('<svg ', '<svg role="img" aria-label="Beautiful Quran" ') + '\n')
png(onGreen, 180, 180, 'apple-touch-icon.png')
const sizes = [16, 32, 48].map((size) => (png(onGreen, size, size, `favicon-${size}.png`), out(`favicon-${size}.png`)))
execFileSync('magick', [...sizes, out('favicon.ico')])
for (const file of sizes) rmSync(file)

/** iPhone and iPad screens in points, with their pixel ratio. */
const SCREENS = [
  [440, 956, 3], [430, 932, 3], [428, 926, 3], [420, 912, 3], [414, 896, 3], [414, 896, 2],
  [414, 736, 3], [402, 874, 3], [393, 852, 3], [390, 844, 3], [375, 812, 3], [375, 667, 2],
  [1032, 1376, 2], [1024, 1366, 2], [834, 1210, 2], [834, 1194, 2], [820, 1180, 2],
  [810, 1080, 2], [768, 1024, 2], [744, 1133, 2],
]

const links = SCREENS.map(([w, h, ratio]) => {
  const width = w * ratio
  const height = h * ratio
  const size = 128 * ratio
  const file = `splash/${width}x${height}.png`
  png(`<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}"><rect width="100%" height="100%" fill="${LEATHER}"/><svg x="${(width - size) / 2}" y="${(height - size) / 2}" width="${size}" height="${size}" viewBox="15 15 78 78">${mark}</svg></svg>`, width, height, file)
  return `    <link rel="apple-touch-startup-image" media="(device-width: ${w}px) and (device-height: ${h}px) and (-webkit-device-pixel-ratio: ${ratio}) and (orientation: portrait)" href="%BASE_URL%${file}" />`
})
console.log(links.join('\n'))
