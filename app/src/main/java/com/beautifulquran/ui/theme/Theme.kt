package com.beautifulquran.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.beautifulquran.data.ThemeMode

// "Paper" light palette
private val PaperBackground = Color(0xFFFAF3E8)
private val PaperSurface = Color(0xFFFFFBF2)
private val PaperSurfaceHigh = Color(0xFFF2E7D5)
private val Ink = Color(0xFF1C1B18)
private val InkMuted = Color(0xFF6E6858)
private val DeepGreen = Color(0xFF0E5C4A)
private val DeepGreenDim = Color(0xFF9BB8AF)
private val DeepGreenPale = Color(0xFFD7E8E1)
private val DeepGreenFaint = Color(0xFFE8F3EE)

// "Night prayer" dark palette.
// The sheet is a warm charcoal, not a blue-grey: it carries the same parchment
// ink the paper theme does, and a sheet that reads cool under warm ink is two
// materials rather than one. Lightness is untouched from the blue-cast values
// these replace — only the cast changed.
private val NightBackground = Color(0xFF0C0B09)
private val NightSurface = Color(0xFF141310)
private val NightSurfaceHigh = Color(0xFF1E1C18)
private val NightInk = Color(0xFFF3ECDF)
private val NightInkMuted = Color(0xFFCBC4B3)
private val NightGreen = Color(0xFF88C0AC)

// "Royal green" dark palette
private val RoyalGreenBackground = Color(0xFF062C24)
private val RoyalGreenSurface = Color(0xFF0A382E)
private val RoyalGreenSurfaceHigh = Color(0xFF10483B)
private val RoyalInk = Color(0xFFF8F2E4)
private val RoyalInkMuted = Color(0xFFD0CAB8)
private val RoyalGreenAccent = Color(0xFF8CC6B1)

// The entrance cover's parchment is not a theme ink: it is set on fixed leather
// and keeps the value it has always had.
private val Parchment = Color(0xFFE8E2D5)

/**
 * How dark a mark sits on the sheet — the app's one ladder of ink weights.
 *
 * Weight is hierarchy here, so a rung has to mean the same thing on cream as it
 * does on charcoal. Writing that as an alpha does not survive the change of
 * polarity: the same `onSurface.copy(alpha = 0.55f)` that reads as quiet
 * metadata on paper all but disappears on Nightfall, because contrast against a
 * near-black sheet falls away far faster than against a bright one. So each
 * rung is pinned to a **perceptual** target instead — APCA lightness contrast,
 * which unlike a WCAG ratio scores light-on-dark and dark-on-light differently
 * — and the alpha that reaches it is solved separately for every theme. Those
 * solved alphas are the numbers below; `ColorSystemTest` re-derives them and
 * fails if a rung drifts off its target.
 *
 * Rungs down to [quiet] carry words. [furniture] and below never do — they are
 * rules, grounds and icon strokes, and they sit under the floor where type
 * stays readable. Putting a label in [furniture] is the mistake this ladder
 * exists to make visible.
 *
 * The ladder fades warm: the upper rungs are cut from `onSurface`, the lower
 * ones from the warmer `onSurfaceVariant`, so ink going quiet goes brown the
 * way ink on paper does rather than simply going grey.
 */
@androidx.compose.runtime.Immutable
data class QuranInk(
    /** The revelation. The darkest thing on the sheet, full strength. */
    val scripture: Color,
    /** Titles, chapter names, the one word a screen is about. */
    val strong: Color,
    /** Translation and prose set to be read at length. */
    val body: Color,
    /** Supporting text, and controls the listener actually reaches for. */
    val secondary: Color,
    /** Subtitles, and gold's text weight. */
    val tertiary: Color,
    /** Metadata: a chapter's gloss and ayah count, a citation. */
    val muted: Color,
    /** Running head, folio, controls that choose rather than do. The quietest
     *  rung that may still carry a word. */
    val quiet: Color,
    /** Icon strokes and rules that carry meaning. Not for type. */
    val furniture: Color,
    /** Hairlines, tooled grounds, ornament. Not for type. */
    val hairline: Color,
    /** Tints and washes barely off the paper. Not for type. */
    val wash: Color,
)

val LocalQuranInk = staticCompositionLocalOf { LightInkLadder }

/**
 * The theme the screen is wearing. During a change this trails the setting
 * until the dissolve covers the screen (`ThemeDissolve`), so a mark that shows
 * the current theme reads this and crosses with everything else.
 */
val LocalThemeMode = staticCompositionLocalOf { ThemeMode.SYSTEM }

/**
 * The app's own half of the theme, reached the way [MaterialTheme] is.
 *
 * `QuranTheme.ink.muted` inside any composable; hoist it into a local first if
 * the colour is needed inside a draw or measure lambda, which is not composable.
 */
object QuranTheme {
    val ink: QuranInk
        @Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalQuranInk.current

    val accents: QuranAccents
        @Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalQuranAccents.current
}

/**
 * Accent colors that sit outside the Material scheme.
 * Gold is never flat: [goldBright]/[goldDeep] are the gilding gradient stops,
 * and [embossDark]/[embossLight] are the relief shadows for ornament pressed
 * into the paper (light from the upper-left).
 */
data class QuranAccents(
    val gold: Color,
    /** Gold that has to carry a word rather than illuminate one — chapter
     * numbers, result counts, a corrected query. [gold] is set for illumination
     * and at label sizes it falls under the ink ladder's text floor on cream;
     * this is the same hue solved to the [QuranInk.tertiary] weight instead, so
     * gold can label something without becoming unreadable on paper. */
    val goldInk: Color,
    val goldBright: Color,
    val goldDeep: Color,
    /** The app's green at the ink ladder's [QuranInk.secondary] weight — an
     * Arabic chapter name, a link. The scheme's `primary` is the green's
     * identity and is set for fills, where it may be as strong as its sheet
     * allows; these two are the green set to be *read*, and like every rung
     * they are solved per theme so the same label does not read boldly on cream
     * and faintly at night. */
    val greenInk: Color,
    /** The green at [QuranInk.muted] weight — a section label over a band. */
    val greenQuiet: Color,
    /**
     * The ground a band is tinted with: the *paper*, carrying a hint of the
     * green — not a green.
     *
     * Solved as the sheet under a tenth of [ColorScheme.primary], which is what
     * the call sites used to write inline. It is the one green that must not be
     * solved to a contrast target the way the others are: hold its chroma fixed
     * and match a lightness, and what comes out at a band's lightness is a
     * saturated mint. Its chroma belongs to the paper it tints.
     */
    val greenWash: Color,
    val embossDark: Color,
    val embossLight: Color,
    /** Warm ink for words the reciter is repeating — a second, orange fade that
     * dissolves back to normal ink once the recitation moves past the repeat. */
    val repeatInk: Color,
    /** Ruby ribbon of a saved verse — the bookmark's ink, drawn inside each
     * ayah block. Deliberately a
     * third hue, distinct from [gold] (selection/ornament) and [repeatInk]
     * (recitation), so "my marks" never reads as navigation or playback. */
    val bookmarkRibbon: Color,
    /** Dark maroon inky red for the reader's annotation prose. */
    val annotationInk: Color,
    /** Freshly laid ink's white-gold sheen — the first-gloss glint a newly
     * read word wears for a breath before drying to plain recited ink
     * (InkEngine.glinting). Null on themes without the effect; Nightfall and
     * Royal Green share the accent. */
    val glintInk: Color? = null,
)

val LocalQuranAccents = staticCompositionLocalOf { LightAccents }

/**
 * The fresh-ink glint's white gold — Nightfall's [QuranAccents.glintInk]: a
 * breath brighter than the page's own ink, so fresh ink glints on the night
 * page without shouting. The developer labs show the glint with it off the
 * reading page, where the theme may have no glint of its own.
 */
val GlintWhiteGold = Color(0xFFFFF0C7)

private val LightColors: ColorScheme = lightColorScheme(
    primary = DeepGreen,
    onPrimary = Color.White,
    primaryContainer = DeepGreenPale,
    onPrimaryContainer = Color(0xFF06382D),
    inversePrimary = Color(0xFF7FB8A4),
    secondary = DeepGreen,
    onSecondary = Color.White,
    secondaryContainer = DeepGreenFaint,
    onSecondaryContainer = Color(0xFF073E32),
    tertiary = Color(0xFF2F6F5B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0EFE9),
    onTertiaryContainer = Color(0xFF0A3E32),
    background = PaperBackground,
    onBackground = Ink,
    surface = PaperSurface,
    onSurface = Ink,
    surfaceVariant = PaperSurfaceHigh,
    onSurfaceVariant = InkMuted,
    surfaceTint = DeepGreen,
    inverseSurface = Color(0xFF32302A),
    inverseOnSurface = Color(0xFFF5ECDC),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFFC0B49E),
    outlineVariant = Color(0xFFDACCB6),
    scrim = Color.Black,
    surfaceBright = PaperSurface,
    surfaceDim = Color(0xFFE8DCC5),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCF5E9),
    surfaceContainer = PaperSurfaceHigh,
    surfaceContainerHigh = Color(0xFFEDE1CC),
    surfaceContainerHighest = Color(0xFFE8DCC5),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = NightGreen,
    onPrimary = Color(0xFF06382D),
    primaryContainer = Color(0xFF2B2822),
    onPrimaryContainer = Color(0xFFE7E4DC),
    inversePrimary = DeepGreen,
    secondary = NightGreen,
    onSecondary = NightBackground,
    secondaryContainer = Color(0xFF272420),
    onSecondaryContainer = Color(0xFFE3E0D8),
    tertiary = Color(0xFFC6C3BA),
    onTertiary = Color(0xFF232220),
    tertiaryContainer = Color(0xFF32302A),
    onTertiaryContainer = Color(0xFFE9E7DF),
    background = NightBackground,
    onBackground = NightInk,
    surface = NightSurface,
    onSurface = NightInk,
    surfaceVariant = NightSurfaceHigh,
    onSurfaceVariant = NightInkMuted,
    surfaceTint = NightGreen,
    inverseSurface = NightInk,
    inverseOnSurface = Color(0xFF2F332B),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFF817D74),
    outlineVariant = Color(0xFF625E57),
    scrim = Color.Black,
    surfaceBright = Color(0xFF37332C),
    surfaceDim = NightBackground,
    surfaceContainerLowest = Color(0xFF070604),
    surfaceContainerLow = Color(0xFF11100D),
    surfaceContainer = NightSurfaceHigh,
    surfaceContainerHigh = Color(0xFF2A2721),
    surfaceContainerHighest = Color(0xFF37332C),
)

private val RoyalGreenColors: ColorScheme = darkColorScheme(
    primary = RoyalGreenAccent,
    onPrimary = Color(0xFF06382D),
    primaryContainer = Color(0xFF0E5C4A),
    onPrimaryContainer = Color(0xFFD7E8E1),
    inversePrimary = DeepGreen,
    secondary = RoyalGreenAccent,
    onSecondary = RoyalGreenBackground,
    secondaryContainer = Color(0xFF244E43),
    onSecondaryContainer = Color(0xFFD7E8E1),
    tertiary = Color(0xFF9BC9B8),
    onTertiary = Color(0xFF0B332A),
    tertiaryContainer = Color(0xFF21493E),
    onTertiaryContainer = Color(0xFFE0EFE9),
    background = RoyalGreenBackground,
    onBackground = RoyalInk,
    surface = RoyalGreenSurface,
    onSurface = RoyalInk,
    surfaceVariant = RoyalGreenSurfaceHigh,
    onSurfaceVariant = RoyalInkMuted,
    surfaceTint = RoyalGreenAccent,
    inverseSurface = RoyalInk,
    inverseOnSurface = Color(0xFF2F332B),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFF608C80),
    outlineVariant = Color(0xFF3C6F61),
    scrim = Color.Black,
    surfaceBright = Color(0xFF1C5E4E),
    surfaceDim = RoyalGreenBackground,
    surfaceContainerLowest = Color(0xFF04221C),
    surfaceContainerLow = Color(0xFF083229),
    surfaceContainer = RoyalGreenSurfaceHigh,
    surfaceContainerHigh = Color(0xFF155242),
    surfaceContainerHighest = Color(0xFF1A5D4B),
)

// The ladder, rung by rung. The alpha on each line is the one that lands that
// theme's ink on the rung's perceptual target; the targets themselves live in
// `ColorSystemTest.LADDER`, which is what keeps these honest.
private val LightInkLadder = QuranInk(
    scripture = Ink,
    strong = Ink.copy(alpha = 0.863f),
    body = Ink.copy(alpha = 0.741f),
    secondary = Ink.copy(alpha = 0.655f),
    tertiary = InkMuted.copy(alpha = 0.860f),
    muted = InkMuted.copy(alpha = 0.709f),
    quiet = InkMuted.copy(alpha = 0.608f),
    furniture = InkMuted.copy(alpha = 0.446f),
    hairline = InkMuted.copy(alpha = 0.277f),
    wash = InkMuted.copy(alpha = 0.126f),
)

private val NightInkLadder = QuranInk(
    scripture = NightInk,
    strong = NightInk.copy(alpha = 0.960f),
    body = NightInk.copy(alpha = 0.890f),
    secondary = NightInk.copy(alpha = 0.829f),
    tertiary = NightInkMuted.copy(alpha = 0.916f),
    muted = NightInkMuted.copy(alpha = 0.819f),
    quiet = NightInkMuted.copy(alpha = 0.743f),
    furniture = NightInkMuted.copy(alpha = 0.614f),
    hairline = NightInkMuted.copy(alpha = 0.453f),
    wash = NightInkMuted.copy(alpha = 0.280f),
)

private val RoyalInkLadder = QuranInk(
    scripture = RoyalInk,
    strong = RoyalInk.copy(alpha = 0.952f),
    body = RoyalInk.copy(alpha = 0.876f),
    secondary = RoyalInk.copy(alpha = 0.811f),
    tertiary = RoyalInkMuted.copy(alpha = 0.903f),
    muted = RoyalInkMuted.copy(alpha = 0.800f),
    quiet = RoyalInkMuted.copy(alpha = 0.718f),
    furniture = RoyalInkMuted.copy(alpha = 0.573f),
    hairline = RoyalInkMuted.copy(alpha = 0.402f),
    wash = RoyalInkMuted.copy(alpha = 0.212f),
)

// ---------------------------------------------------------------------------
// The Settings sheet — its own stock of paper.
//
// Every sheet in the stack used to be cut from one paper, so mid-turn nothing
// said whether the page arriving was Settings or a chapter. Settings and the
// pages behind it are now a second stock one step off the reading paper: a
// shade deeper on cream, a shade lighter on the two dark sheets, which is the
// direction a sheet lying on top of the stack goes in each.
//
// A rung is a weight against the sheet it sits on, so the ladder is solved
// again for this paper — the reading ladder on it comes out about five points
// light at the bottom of the cream theme, which is the quiet rung going under
// the floor where type stays readable. `ColorSystemTest` holds these the same
// way it holds the reading ladders.
// ---------------------------------------------------------------------------

private val PaperSettings = PaperSurfaceHigh
private val NightSettings = NightSurfaceHigh
private val RoyalGreenSettings = RoyalGreenSurface

private val LightSettingsInk = QuranInk(
    scripture = Ink,
    strong = Ink.copy(alpha = 0.979f),
    body = Ink.copy(alpha = 0.810f),
    secondary = Ink.copy(alpha = 0.708f),
    tertiary = InkMuted.copy(alpha = 0.959f),
    muted = InkMuted.copy(alpha = 0.791f),
    quiet = InkMuted.copy(alpha = 0.677f),
    furniture = InkMuted.copy(alpha = 0.493f),
    hairline = InkMuted.copy(alpha = 0.308f),
    wash = InkMuted.copy(alpha = 0.140f),
)

private val NightSettingsInk = QuranInk(
    scripture = NightInk,
    strong = NightInk.copy(alpha = 0.967f),
    body = NightInk.copy(alpha = 0.889f),
    secondary = NightInk.copy(alpha = 0.826f),
    tertiary = NightInkMuted.copy(alpha = 0.920f),
    muted = NightInkMuted.copy(alpha = 0.814f),
    quiet = NightInkMuted.copy(alpha = 0.732f),
    furniture = NightInkMuted.copy(alpha = 0.591f),
    hairline = NightInkMuted.copy(alpha = 0.418f),
    wash = NightInkMuted.copy(alpha = 0.230f),
)

private val RoyalSettingsInk = QuranInk(
    scripture = RoyalInk,
    strong = RoyalInk.copy(alpha = 0.967f),
    body = RoyalInk.copy(alpha = 0.885f),
    secondary = RoyalInk.copy(alpha = 0.822f),
    tertiary = RoyalInkMuted.copy(alpha = 0.924f),
    muted = RoyalInkMuted.copy(alpha = 0.810f),
    quiet = RoyalInkMuted.copy(alpha = 0.728f),
    furniture = RoyalInkMuted.copy(alpha = 0.575f),
    hairline = RoyalInkMuted.copy(alpha = 0.395f),
    wash = RoyalInkMuted.copy(alpha = 0.199f),
)

/** A sheet of the stack that is not the reading paper: its stock, and the ink ladder solved on it. */
@androidx.compose.runtime.Immutable
class QuranSheet(val paper: Color, val ink: QuranInk)

private val LightSettingsSheet = QuranSheet(PaperSettings, LightSettingsInk)
private val NightSettingsSheet = QuranSheet(NightSettings, NightSettingsInk)
private val RoyalSettingsSheet = QuranSheet(RoyalGreenSettings, RoyalSettingsInk)

val LocalSettingsSheet = staticCompositionLocalOf { LightSettingsSheet }

/**
 * The paper the Quran is read on, whatever sheet the caller is standing on —
 * for a miniature of the reader set on the Settings stock, where
 * `colorScheme.background` is no longer that paper.
 */
val LocalReadingPaper = staticCompositionLocalOf { PaperBackground }

/**
 * Sets [content] on the Settings stock: `colorScheme.background` becomes that
 * paper, so every fade and dissolve that takes the sheet's colour follows it,
 * and the ink ladder is the one solved against it. The sheet itself is laid
 * here: a page that paints no ground of its own (Customize) would otherwise
 * show the reading paper through, with only its edge fades in this stock.
 */
@Composable
fun SettingsPaper(content: @Composable () -> Unit) {
    val sheet = LocalSettingsSheet.current
    androidx.compose.runtime.CompositionLocalProvider(LocalQuranInk provides sheet.ink) {
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(background = sheet.paper),
            typography = MaterialTheme.typography,
        ) {
            Box(Modifier.fillMaxSize().background(sheet.paper)) { content() }
        }
    }
}

private val LightAccents = QuranAccents(
    gold = Color(0xFFA8831D),
    goldInk = Color(0xFF9F7B0B),
    goldBright = Color(0xFFC9AE67),
    goldDeep = Color(0xFF7A5B05),
    greenInk = Color(0xFF2B725F),
    greenQuiet = Color(0xFF5F9C8A),
    greenWash = Color(0xFFE2E4D8),
    embossDark = Color(0x24000000),
    embossLight = Color(0x59FFFFFF),
    // Terracotta, tuned in the Paper ink study: wet it is this; the paper ink
    // dries it only slightly paler (docs/PAPER_INK.md). Web follows in its port.
    repeatInk = Color(0xFFC25F3B),
    // Deep ruby: saturated enough to sit as ink on warm paper without glowing.
    bookmarkRibbon = Color(0xFFB3122F),
    // Dark maroon inky red — dried red ink on warm paper, not pale rose.
    annotationInk = Color(0xFF6B2838),
)

private val DarkAccents = QuranAccents(
    gold = Color(0xFFCAA547),
    goldInk = Color(0xFFD2AD4F),
    goldBright = Color(0xFFECD189),
    goldDeep = Color(0xFF9A7B32),
    greenInk = Color(0xFF8FD3BC),
    greenQuiet = Color(0xFF72AF9A),
    greenWash = Color(0xFF181D19),
    embossDark = Color(0x66000000),
    embossLight = Color(0x1FFFFFFF),
    // Deep saturated orange — reads as warm ink on charcoal/green, not a pale
    // peach wash. Strength is further tunable via InkEngine.Tuning.repeatInkAlpha.
    // Lifted to the ink ladder's tertiary weight: at the old value this warning
    // that the reciter is repeating a word was a third weaker at night than on
    // paper, which is backwards for a signal the reader has to catch.
    repeatInk = Color(0xFFFF8948),
    // Lighter, less-saturated ruby so it lifts off near-black and deep green
    // instead of muddying into the surface.
    bookmarkRibbon = Color(0xFFFF6672),
    annotationInk = Color(0xFFF0A5B1),
    glintInk = GlintWhiteGold,
)

/** Royal Green's paper is a full step lighter than Nightfall's, so it cannot
 * share Nightfall's inks and still read at the same weight — each accent is
 * solved against its own sheet. */
// Royal Green's glint is its own value, and carries less gold than Nightfall's.
// Its sheet is a full step lighter, so scripture sits near the ceiling here and
// a highlight has little room above it: at Nightfall's chroma the brightest
// warm gold available lands *below* the page's own ink. Chroma is therefore
// taken as high as still clears scripture (0.046 of 0.058) rather than fixed
// and the brightness chased — fixing it the other way round is what turned
// this near-white.
private val RoyalGreenAccents = QuranAccents(
    gold = Color(0xFFD0AA4D),
    goldInk = Color(0xFFD7B255),
    goldBright = Color(0xFFF2D68F),
    goldDeep = Color(0xFFA07F38),
    greenInk = Color(0xFF95D9C1),
    greenQuiet = Color(0xFF78B49F),
    greenWash = Color(0xFF133B32),
    embossDark = Color(0x66000000),
    embossLight = Color(0x1FFFFFFF),
    // Nightfall's deep orange, not a lighter one solved to this sheet: lifted
    // to match the green's lighter paper it read as a pale peach wash.
    repeatInk = Color(0xFFFF8948),
    bookmarkRibbon = Color(0xFFFF727B),
    annotationInk = Color(0xFFF4A4B2),
    glintInk = Color(0xFFFFF4D5),
)

// ---------------------------------------------------------------------------
// Display P3 accents — only on a wide-gamut window (WideGamut.kt).
//
// A handful of accents were always pressed against the sRGB edge: the rubies
// and the paper's deep gilt. On a P3 window they take the purer pigment the
// panel can show; everywhere else — an sRGB phone, a shared image, the web — the
// sRGB values above stay exactly as they are. Nothing else moves: not the
// inks, the greens, the paper, or the dark golds.
//
// Only accents that are only ever *drawn* go wide. Compose sets a Text's
// colour through `toArgb()`, which clips it to sRGB, so a colour that also
// colours words would land there as a clipped value that is neither the P3
// pigment nor its sRGB original, beside drawn copies that are P3. That rules
// out gold (the Mushaf's ayah marks and search hits are text), goldInk and the
// dark sheets' repeatInk (the ink engine's text) until Compose text is
// colour-managed; their P3 values are in docs/DESIGN.md "Color".
// ---------------------------------------------------------------------------

private fun displayP3(red: Float, green: Float, blue: Float) =
    Color(red, green, blue, colorSpace = ColorSpaces.DisplayP3)

private val LightAccentsP3 = LightAccents.copy(
    goldDeep = displayP3(0.471f, 0.358f, 0.030f),
    bookmarkRibbon = displayP3(0.668f, 0.089f, 0.180f),
)

private val DarkAccentsP3 = DarkAccents.copy(
    bookmarkRibbon = displayP3(0.965f, 0.399f, 0.436f),
)

private val RoyalGreenAccentsP3 = RoyalGreenAccents.copy(
    bookmarkRibbon = displayP3(0.966f, 0.446f, 0.472f),
)

/** The accents [themeMode] draws with — its P3 set only when [wideGamut]. */
internal fun quranAccents(themeMode: ThemeMode, systemDark: Boolean, wideGamut: Boolean): QuranAccents {
    val dark = themeMode == ThemeMode.DARK || (themeMode == ThemeMode.SYSTEM && systemDark)
    return when {
        themeMode == ThemeMode.ROYAL_GREEN -> if (wideGamut) RoyalGreenAccentsP3 else RoyalGreenAccents
        dark -> if (wideGamut) DarkAccentsP3 else DarkAccents
        else -> if (wideGamut) LightAccentsP3 else LightAccents
    }
}

/** Whether this window was granted wide colour (see [BeautifulQuranTheme]). */
val LocalWideGamut = staticCompositionLocalOf { false }

/** The accents a theme would draw with here — for a preview of a theme that is not the current one. */
@Composable
fun themePreviewAccents(themeMode: ThemeMode): QuranAccents =
    quranAccents(themeMode, isSystemInDarkTheme(), LocalWideGamut.current)

@Composable
fun themePreviewColors(themeMode: ThemeMode): List<Color> {
    val systemDark = isSystemInDarkTheme()
    return when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) {
            listOf(NightBackground, NightSurfaceHigh, NightGreen, NightInk)
        } else {
            listOf(PaperBackground, PaperSurfaceHigh, DeepGreen, Ink)
        }
        ThemeMode.LIGHT -> listOf(PaperBackground, PaperSurfaceHigh, DeepGreen, Ink)
        ThemeMode.DARK -> listOf(NightBackground, NightSurfaceHigh, NightGreen, NightInk)
        ThemeMode.ROYAL_GREEN ->
            listOf(RoyalGreenBackground, RoyalGreenSurfaceHigh, RoyalGreenAccent, RoyalInk)
    }
}

/** Contrasting overlay palette for ink-bleed surfaces (repeat, lab, root viewer
 * overlays on the reader): always Royal Green so they read as a distinct
 * surface — except under the Royal Green theme itself, where Nightfall
 * provides the contrast instead. */
@Composable
fun contrastingOverlayColorScheme(themeMode: ThemeMode): ColorScheme =
    when (themeMode) {
        ThemeMode.ROYAL_GREEN -> DarkColors
        else -> RoyalGreenColors
    }

/** The ink ladder belonging to a [contrastingOverlayColorScheme]. An overlay
 * swaps the whole sheet out from under its content, so it has to swap the
 * ladder too — the reader's own rungs are solved against the reader's paper
 * and land on the wrong weights here. */
@Composable
fun contrastingOverlayInk(themeMode: ThemeMode): QuranInk =
    when (themeMode) {
        ThemeMode.ROYAL_GREEN -> NightInkLadder
        else -> RoyalInkLadder
    }

/** The accents belonging to a [contrastingOverlayColorScheme]. */
@Composable
fun contrastingOverlayAccents(): QuranAccents = TimingsLabAccents

/** Fixed royal-green ink surface for contextual teaching blooms. */
@Composable
fun royalGreenOverlayColorScheme(): ColorScheme = RoyalGreenColors

/** The ladder that goes with [royalGreenOverlayColorScheme]. */
@Composable
fun royalGreenOverlayInk(): QuranInk = RoyalInkLadder

/**
 * Hosts a contextual teaching bloom on the fixed royal-green surface. The
 * overlay swaps the sheet out from under its content, so it swaps the ink
 * ladder too: the sheet's rungs are solved against the sheet's paper and land
 * on the wrong weights here. Typography is the sheet's own.
 */
@Composable
fun RoyalGreenOverlay(content: @Composable () -> Unit) {
    val typography = MaterialTheme.typography
    CompositionLocalProvider(LocalQuranInk provides royalGreenOverlayInk()) {
        MaterialTheme(colorScheme = royalGreenOverlayColorScheme(), typography = typography, content = content)
    }
}

/** These contrasting overlays are always a dark surface, so their gold/orange
 * accents use the dark set regardless of the user's theme — the reader's own
 * accents are tuned for a light page and wash out on this green/night surface. */
val TimingsLabAccents: QuranAccents = RoyalGreenAccents

/** The entrance cover is always deep-green leather regardless of theme, so
 * its gilding always uses the Royal Green set (same reasoning as
 * [TimingsLabAccents]): [CoverLeatherCenter] is that theme's own surface, and
 * since the two dark sets were split apart Nightfall's gold is solved against
 * a near-black sheet this leather is nothing like. */
val CoverAccents: QuranAccents = RoyalGreenAccents

/** The entrance cover's leather — fixed, not themed: a bound mushaf keeps its
 * own boards whatever paper the reader prefers inside. Center/edge stops of
 * the leather's radial shading, and the parchment its title is inked in. */
val CoverLeatherCenter = Color(0xFF0A382E)
val CoverLeatherEdge = Color(0xFF031C15)
val CoverParchment = Parchment

@Composable
fun BeautifulQuranTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    typeface: com.beautifulquran.data.BookTypeface = com.beautifulquran.data.BookTypeface.JUNICODE,
    scrollArabicFace: com.beautifulquran.data.ScrollArabicFace = com.beautifulquran.data.ScrollArabicFace.HAFS,
    /** True only on a window [applyWideGamutIfFree] confirmed in wide-colour mode. */
    wideGamut: Boolean = false,
    /** What SYSTEM means here; the root passes the one its dissolve is showing. */
    systemDark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val accents = quranAccents(themeMode, systemDark, wideGamut)
    val ink = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) NightInkLadder else LightInkLadder
        ThemeMode.LIGHT -> LightInkLadder
        ThemeMode.DARK -> NightInkLadder
        ThemeMode.ROYAL_GREEN -> RoyalInkLadder
    }
    val colors = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) DarkColors else LightColors
        ThemeMode.LIGHT -> LightColors
        ThemeMode.DARK -> DarkColors
        ThemeMode.ROYAL_GREEN -> RoyalGreenColors
    }
    val night = themeMode == ThemeMode.DARK || (themeMode == ThemeMode.SYSTEM && systemDark)
    val settingsSheet = when {
        themeMode == ThemeMode.ROYAL_GREEN -> RoyalSettingsSheet
        night -> NightSettingsSheet
        else -> LightSettingsSheet
    }
    // Light ink on dark paper (Nightfall, Royal Green) runs a touch lighter.
    val darkPaper = night || themeMode == ThemeMode.ROYAL_GREEN
    val typePalette = quranTypePalette(typeface, darkPaper)
    androidx.compose.runtime.CompositionLocalProvider(
        LocalThemeMode provides themeMode,
        LocalQuranAccents provides accents,
        LocalWideGamut provides wideGamut,
        LocalQuranInk provides ink,
        LocalSettingsSheet provides settingsSheet,
        LocalReadingPaper provides colors.background,
        LocalQuranTypePalette provides typePalette,
        LocalScrollArabicType provides scrollArabicType(scrollArabicFace),
    ) {
        MaterialTheme(colorScheme = colors, typography = QuranTypography) {
            // Taps never ripple (docs/DESIGN.md). Every control taps through
            // quietClickable / QuietButton; this keeps any Material component
            // that slips through — a lab's menu item, a slider thumb — quiet too.
            // MaterialTheme does not re-provide it, so nested overlays keep it.
            CompositionLocalProvider(LocalRippleConfiguration provides null, content = content)
        }
    }
}

/** Every theme's three parts in one place, for `ColorSystemTest`, which holds
 * the palette to the perceptual targets it was solved against. */
internal fun quranThemeParts(
    themeMode: ThemeMode,
    systemDark: Boolean = false,
): Triple<ColorScheme, QuranInk, QuranAccents> = when (themeMode) {
    ThemeMode.SYSTEM ->
        if (systemDark) Triple(DarkColors, NightInkLadder, DarkAccents)
        else Triple(LightColors, LightInkLadder, LightAccents)
    ThemeMode.LIGHT -> Triple(LightColors, LightInkLadder, LightAccents)
    ThemeMode.DARK -> Triple(DarkColors, NightInkLadder, DarkAccents)
    ThemeMode.ROYAL_GREEN -> Triple(RoyalGreenColors, RoyalInkLadder, RoyalGreenAccents)
}

/** The Settings stock for each theme, for `ColorSystemTest`. */
internal fun settingsSheetFor(themeMode: ThemeMode, systemDark: Boolean = false): QuranSheet =
    when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) NightSettingsSheet else LightSettingsSheet
        ThemeMode.LIGHT -> LightSettingsSheet
        ThemeMode.DARK -> NightSettingsSheet
        ThemeMode.ROYAL_GREEN -> RoyalSettingsSheet
    }
