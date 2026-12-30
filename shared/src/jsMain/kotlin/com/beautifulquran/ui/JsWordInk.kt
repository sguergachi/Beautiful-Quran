@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.ui

import com.beautifulquran.domain.InkKnobs
import com.beautifulquran.domain.TajweedPacing
import com.beautifulquran.domain.newObject
import com.beautifulquran.ui.reader.PaperInkDeposit
import com.beautifulquran.ui.reader.PaperInkEvaporation
import com.beautifulquran.ui.reader.paperInkDeposit
import com.beautifulquran.ui.theme.glintGlowAlpha
import com.beautifulquran.ui.theme.glintLetterLight
import com.beautifulquran.ui.theme.glintLightLevel
import com.beautifulquran.ui.theme.lightink.LightInkPass
import com.beautifulquran.ui.theme.lightink.LightInkShape
import com.beautifulquran.ui.theme.lightink.LightInkTextures
import com.beautifulquran.ui.theme.lightink.lightInkRepeatOklab
import com.beautifulquran.ui.theme.paperink.PaperInkSubstrate
import com.beautifulquran.ui.theme.paperink.PaperInkTextures
import com.beautifulquran.ui.theme.paperink.paperInkFibreOffsetX
import com.beautifulquran.ui.theme.paperink.paperInkFibreOffsetY
import com.beautifulquran.ui.theme.paperink.paperInkFibreSpot
import com.beautifulquran.ui.theme.paperink.paperInkPoolingWeight

/*
 * The word inks for the web: Android's own geometry, built in a worker, and the
 * numbers its shaders take. The drawing itself is web/src/render/ink.
 */

private inline fun objectOf(set: (dynamic) -> Unit): dynamic {
    val o: dynamic = newObject()
    set(o)
    return o
}

/** ARGB pixels as the RGBA bytes WebGL reads, in place (every browser is little-endian). */
private fun rgba(pixels: IntArray): IntArray {
    for (i in pixels.indices) {
        val v = pixels[i]
        pixels[i] = (v and 0xFF00FF00.toInt()) or ((v ushr 16) and 0xFF) or ((v and 0xFF) shl 16)
    }
    return pixels
}

/** The letters a word's ink paces across, as offsets into [text]. */
@JsExport
fun inkLetterOffsets(text: String, rtl: Boolean): IntArray =
    if (rtl) TajweedPacing.letterOffsets(text)
    else text.indices.filter { text[it].isLetterOrDigit() }.toIntArray()

/** `{ scale, padX, padY, aa, tile }`: how a paper ink word is drawn for [paperInkTextures], and the paper tile's edge. */
@JsExport
fun paperInkShape(): dynamic = objectOf {
    it.scale = PaperInkTextures.SCALE
    it.padX = PaperInkTextures.PAD_X.toDouble()
    it.padY = PaperInkTextures.PAD_Y.toDouble()
    it.aa = PaperInkTextures.AA.toDouble()
    it.tile = PaperInkSubstrate.TILE
}

/** `{ field, normals, letterDuration, unit }`, or null for a word with no ink. */
@JsExport
fun paperInkTextures(
    mask: ByteArray, coverage: ByteArray, width: Int, height: Int,
    centers: FloatArray, baseline: Double, rtl: Boolean, fontPx: Double, letterCount: Int,
): dynamic {
    val built = PaperInkTextures.build(
        mask, coverage, width, height, centers, baseline.toFloat(), rtl, fontPx.toFloat(), letterCount,
    ) ?: return null
    return objectOf {
        it.field = rgba(built.field)
        it.normals = rgba(built.normals)
        it.letterDuration = built.letterDuration.toDouble()
        it.unit = built.unit.toDouble()
    }
}

/** The page's paper, one byte a pixel. */
@JsExport
fun paperInkPaper(): ByteArray = PaperInkSubstrate.tile()

/** Where in the paper the word at [placement] lies, as x and y in the tile's own px. */
@JsExport
fun paperInkFibreOffset(placement: Int): FloatArray =
    paperInkFibreSpot(placement).let { floatArrayOf(paperInkFibreOffsetX(it), paperInkFibreOffsetY(it)) }

@JsExport
fun paperInkWeight(pooling: Double, fontPx: Double, density: Double): Double =
    paperInkPoolingWeight(pooling.toFloat(), fontPx.toFloat(), density.toFloat()).toDouble()

private fun depositObject(d: PaperInkDeposit): dynamic = objectOf {
    it.progress = d.progress.toDouble()
    it.wet = d.wet.toDouble()
    it.repeatPass = d.repeatPass.toDouble()
    it.repeatTint = d.repeatTint.toDouble()
    it.retained = d.retained.toDouble()
    it.underProgress = d.underProgress.toDouble()
    it.underWet = d.underWet.toDouble()
}

/** [PaperInkEvaporation] over the deposits [paperInkDeposit] works out. */
@JsExport
class JsPaperInkDeposits(upcoming: Boolean, read: Boolean) {
    private val history = PaperInkEvaporation(upcoming, read)

    fun transition(upcoming: Boolean, read: Boolean) = history.transition(upcoming, read)

    fun isEvaporating(remaining: Double): Boolean = history.isEvaporating(remaining.toFloat())

    fun sample(
        upcoming: Boolean, repeating: Boolean, rewindHoldsOrange: Boolean,
        sweep: Double, wet: Double, repeatSweep: Double, repeatAlpha: Double, underWet: Double,
        ahead: Double, joined: Double?, joinedWet: Double, remaining: Double,
    ): dynamic = depositObject(history.sample(paperInkDeposit(
        upcoming, repeating, rewindHoldsOrange, sweep.toFloat(), wet.toFloat(), repeatSweep.toFloat(),
        repeatAlpha.toFloat(), underWet.toFloat(), ahead.toFloat(), joined?.toFloat(), joinedWet.toFloat(),
    ), remaining.toFloat()))
}

/** `{ coarsePadDp, blurRoomDp }`: the room a light ink word needs round its ink. */
@JsExport
fun lightInkRoom(): dynamic = objectOf {
    it.coarsePadDp = LightInkTextures.COARSE_PAD_DP.toDouble()
    it.blurRoomDp = LightInkTextures.BLUR_ROOM_DP.toDouble()
}

private var scratch: LightInkTextures.Scratch? = null

/** `{ fine, coarse, shape }`, or null for a word with no ink; `shape` goes to [JsLightInkPass]. */
@JsExport
fun lightInkTextures(mask: ByteArray, width: Int, height: Int, finePad: Int, density: Double): dynamic {
    val size = width * height
    val room = scratch?.takeIf { it.size >= size } ?: LightInkTextures.Scratch(size).also { scratch = it }
    val built = LightInkTextures.build(mask, width, height, finePad, density.toFloat(), room) ?: return null
    val shape = newObject()
    shape.peaks = built.shape.peaks
    shape.finePad = finePad
    shape.coarsePad = built.shape.coarsePad.toDouble()
    shape.cell = built.shape.cell.toDouble()
    shape.coarseWidth = built.shape.coarseWidth
    shape.coarseHeight = built.shape.coarseHeight
    shape.rims = built.shape.rims
    return objectOf {
        it.fine = rgba(built.fine.copyOf(size))
        it.coarse = rgba(built.coarse)
        it.shape = shape
    }
}

/** One word's light, as the shader's numbers ([LightInkPass]), over the shape its textures came with. */
@JsExport
class JsLightInkPass(shape: dynamic) {
    private val shape = LightInkShape(
        shape.peaks.unsafeCast<FloatArray>(), shape.finePad as Int, (shape.coarsePad as Double).toFloat(),
        (shape.cell as Double).toFloat(), shape.coarseWidth as Int, shape.coarseHeight as Int,
        shape.rims.unsafeCast<Array<FloatArray>>(),
    )
    private val pass = LightInkPass()

    fun lay(
        flame: Boolean, layer: Double, glowRadiusDp: Double, bloomAlpha: Double, haloAlpha: Double, veilAlpha: Double,
        veilTint: FloatArray, rtl: Boolean, start: Double, edge: Double, head: Double, progress: Double,
    ): Boolean = pass.lay(
        shape, InkKnobs.lightInk, flame, layer.toFloat(), glowRadiusDp.toFloat(), bloomAlpha.toFloat(), haloAlpha.toFloat(),
        veilAlpha.toFloat(), veilTint, rtl, start.toFloat(), edge.toFloat(), head.toFloat(), progress.toFloat(),
    )

    val glow: FloatArray get() = pass.glow
    val inkLayer: FloatArray get() = pass.inkLayer
    val airLayer: FloatArray get() = pass.airLayer
    val frontShift: Double get() = pass.frontShift.toDouble()
}

@JsExport
fun inkLightLevel(glow: Double, brightness: Double): Double = glintLightLevel(
    glow.toFloat(), brightness.toFloat(), InkKnobs.tarjiLightRise, InkKnobs.tarjiLightFall).toDouble()

@JsExport
fun inkLetterLight(level: Double, rest: Double): Double = glintLetterLight(level.toFloat(), rest.toFloat()).toDouble()

@JsExport
fun inkGlowAlpha(resting: Double, level: Double, rest: Double, most: Double): Double = glintGlowAlpha(
    resting.toFloat(), level.toFloat(), InkKnobs.tarjiGlowGain, rest.toFloat(), most.toFloat()).toDouble()

/** The word inks' shipped dials, with Light ink's own among them. */
@JsExport
fun inkLook(): dynamic = objectOf {
    val k = InkKnobs
    it.repeatInkAlpha = k.repeatInkAlpha.toDouble()
    it.glintTintAlpha = k.glintTintAlpha.toDouble()
    it.glintGlowAlpha = k.glintGlowAlpha.toDouble()
    it.glintGlowRadius = k.glintGlowRadius.toDouble()
    it.glintBloomAlpha = k.glintBloomAlpha.toDouble()
    it.glintVeilAlpha = k.glintVeilAlpha.toDouble()
    it.glintVeilWarmth = k.glintVeilWarmth.toDouble()
    it.glintRestLight = k.glintRestLight.toDouble()
    it.tarjiLightSmoothMs = k.tarjiLightSmoothMs.toDouble()
    it.paperInkPooling = k.paperInkPooling.toDouble()
    it.paperInkReflection = k.paperInkReflection.toDouble()
    it.paperInkLeadFade = k.paperInkLeadFade.toDouble()
    it.paperInkFlowing = k.paperInkFlowing
    it.paperInkFibreFringe = k.paperInkFibreFringe
    val l = k.lightInk
    it.warmth = l.warmth.toDouble()
    it.repeatOklab = lightInkRepeatOklab(l)
    it.definition = l.definition.toDouble()
    it.fringe = l.fringe.toDouble()
    it.glass = l.glass.toDouble()
    it.film = l.film.toDouble()
    it.filmDry = LightInkPass.FILM_DRY.toDouble()
    it.ember = l.ember.toDouble()
}
