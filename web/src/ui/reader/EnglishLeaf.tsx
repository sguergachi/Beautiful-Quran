import { Fragment, memo, useLayoutEffect, useMemo, useRef, type CSSProperties, type ReactNode, type RefObject } from 'react'
import { QuranRepository } from '../../data/repository'
import type { EnglishLeafText, VerseNumberScript } from '../../data/settings'
import { suppliedWords } from '../../render/suppliedWords'
import { useWordInteraction } from '../../render/useWordInteraction'
import {
  ENGLISH_LEADING_EM, ENGLISH_MIN_LEADING_EM, englishHandPx, englishLeadingEm, englishReferenceBlock,
  type EnglishFragment, type EnglishLeafBlock,
} from '../../shared/EnglishBook'
import { formatAyahNumberMark } from '../../util/digits'
import { EnglishLeafPainter } from './englishLeafInk'
import { getTuning, upcomingAlpha } from './InkEngine'
import { leafFlashWords, leafWordPosition } from './leafBook'
import { MushafChapterBand } from './MushafChapterBand'
import type { MushafSearchFlash } from './mushafSearchFlash'
import { SearchHitFlash, searchHitBreathMs } from './SearchHitFlash'

export type VerseInkState = 'active' | 'upcoming' | 'plain'

/** Android `ENGLISH_LEAF_PROBE_FONT_PX`: any size works, and this one lands in two steps. */
const PROBE_PX = 40
/** A last line at least this full is set to the measure. */
const FULL_LINE = 0.82
/** The book's hand for each well it has been set in: one hand for every leaf of a size. */
const hands = new Map<string, number>()
// A size solved in a fallback face is not this book's.
if (typeof document !== 'undefined') document.fonts?.addEventListener('loadingdone', () => hands.clear())

/** The size at which a leaf's worth of prose fills [well] (Android `englishBookHandPx`). */
function handFor(root: HTMLElement, width: number, well: number): number {
  const key = `${width}x${well}:${window.devicePixelRatio}`
  const known = hands.get(key)
  if (known) return known
  const probe = document.createElement('p')
  probe.className = 'mushaf-english-prose'
  probe.textContent = englishReferenceBlock()
  probe.style.cssText = `position:absolute;visibility:hidden;width:${width}px;line-height:${ENGLISH_LEADING_EM}`
  root.append(probe)
  // The limits on the hand are in device pixels.
  const dpr = window.devicePixelRatio || 1
  let hand = PROBE_PX
  for (let i = 0; i < 2; i++) {
    probe.style.fontSize = `${hand}px`
    hand = englishHandPx(hand * dpr, probe.offsetHeight * dpr, well * dpr) / dpr
  }
  probe.remove()
  if (hands.size > 32) hands.clear()
  hands.set(key, hand)
  return hand
}

/**
 * Sets the leaf: the book's one hand, and the leading that brings this leaf flush to its foot
 * (or leaves a chapter's last leaf short). The book is cut by count, so a leaf can still come
 * out a line too long at the tightest leading; only then is its hand set down to fit.
 */
function setEnglishLeaf(root: HTMLElement) {
  const content = root.firstElementChild
  const width = root.clientWidth
  const well = root.clientHeight
  if (!(content instanceof HTMLElement) || width <= 0 || well <= 0) return
  let hand = handFor(root, width, well)
  root.style.setProperty('--english-basmalah', '1em')
  const basmalah = content.querySelector<HTMLElement>('.mushaf-basmalah > span')
  if (basmalah) {
    // One line, in a smaller hand where the leaf is narrow (Android `englishBasmalahPx`).
    root.style.setProperty('--english-hand', `${hand}px`)
    const share = Math.min(1, width * 0.98 / Math.max(1, basmalah.offsetWidth))
    root.style.setProperty('--english-basmalah', `${share.toFixed(4)}em`)
  }
  const set = (size: number, leading: number) => {
    root.style.setProperty('--english-hand', `${size.toFixed(3)}px`)
    root.style.setProperty('--english-leading', leading.toFixed(4))
    return content.offsetHeight
  }
  for (let attempt = 0; attempt < 5; attempt++) {
    const height = set(hand, ENGLISH_LEADING_EM)
    let prose = 0
    for (const block of content.querySelectorAll<HTMLElement>('.mushaf-english-prose')) prose += block.offsetHeight
    const lines = prose / (ENGLISH_LEADING_EM * hand)
    const leading = englishLeadingEm(height, well, lines * hand)
    const closed = set(hand, leading)
    if (closed <= well + 1 || leading > ENGLISH_MIN_LEADING_EM + 0.001 && closed <= well + hand * 0.25) break
    hand *= Math.max(0.9, Math.sqrt(well / closed)) * 0.995
  }
  // The paragraphs are the last leaf's own elements: one may still be drawn out as it was there.
  for (const block of content.querySelectorAll<HTMLElement>('.mushaf-english-prose')) block.style.removeProperty('text-align-last')
  // A paragraph the next leaf goes on with has no last line here, so that line is drawn out
  // too; but a leaf cut by count can end on two or three words, and those are left as they fall.
  const prose = content.lastElementChild
  if (!(prose instanceof HTMLElement) || prose.dataset.runsOn == null) return
  prose.style.textAlignLast = 'left'
  const ends = prose.lastElementChild?.getClientRects()
  const last = ends?.[ends.length - 1]
  const box = prose.getBoundingClientRect()
  const full = last != null && box.width > 0 && (last.right - box.left) / box.width >= FULL_LINE
  prose.style.textAlignLast = full ? 'justify' : 'left'
}

/**
 * One leaf of the English book (Android `MushafEnglishSheet`): running prose, a verse after a
 * verse, with the chapter's panel where one opens.
 */
export function EnglishLeaf({
  blocks, kind, fitRevision, basmalah, stateOf, markWaits, still, flash, verseNumberScript, onPlayWord, onHoldWord, onPlayMark,
}: {
  blocks: readonly EnglishLeafBlock[]
  kind: EnglishLeafText
  fitRevision: number
  basmalah: (surahId: number) => ReactNode
  stateOf: (verse: { surahId: number; ayah: number }) => VerseInkState
  markWaits: (verse: { surahId: number; ayah: number }) => boolean
  still: boolean
  /** The search hit breathing in this book, if any. */
  flash: MushafSearchFlash | null
  verseNumberScript: VerseNumberScript
  onPlayWord: (surahId: number, ayah: number, position: number) => void
  onHoldWord: (surahId: number, ayah: number, position: number) => void
  onPlayMark: (surahId: number, ayah: number) => void
}) {
  const root = useRef<HTMLDivElement>(null)
  useLayoutEffect(() => {
    const el = root.current
    if (!el) return
    setEnglishLeaf(el)
    const observer = new ResizeObserver(() => setEnglishLeaf(el))
    observer.observe(el)
    return () => observer.disconnect()
  }, [blocks, fitRevision])
  // Verses are memoised on their ink; the handlers reach them through one lasting object.
  const latest = useRef({ onPlayWord, onHoldWord, onPlayMark })
  latest.current = { onPlayWord, onHoldWord, onPlayMark }
  const { recessMs, ayahMarkFadeMs } = getTuning()
  const upcoming = upcomingAlpha()
  return (
    <div
      className="mushaf-english"
      data-search-flash={flash != null || undefined}
      data-search-focus-active={flash?.focusActive || undefined}
      ref={root}
      style={{
        ['--recess-ms' as string]: `${recessMs}ms`,
        ['--ayah-mark-fade-ms' as string]: `${ayahMarkFadeMs}ms`,
        ['--upcoming-alpha' as string]: String(upcoming),
      } as CSSProperties}
    >
      <div>
        {blocks.map((block, index) => block.verses ? (
          <p
            key={index}
            className="mushaf-english-prose"
            data-runs-on={block.verses.at(-1)!.endsVerse ? undefined : true}
          >
            {block.verses.map((verse, at) => (
              <Fragment key={`${verse.surahId}:${verse.ayah}`}>
                {at > 0 ? ' ' : null}
                <EnglishVerse
                  fragment={verse}
                  kind={kind}
                  ink={stateOf(verse)}
                  markWaits={markWaits(verse)}
                  still={still}
                  flash={flash?.surahId === verse.surahId && flash.ayah === verse.ayah ? flash : null}
                  arabicNumber={verseNumberScript === 'arabic'}
                  latest={latest}
                />
              </Fragment>
            ))}
          </p>
        ) : (
          <Fragment key={index}>
            <div className="mushaf-english-chapter">
              <MushafChapterBand surah={QuranRepository.surahContent(block.surahId).surah} latin fit={fitRevision} />
            </div>
            {block.basmalah ? basmalah(block.surahId) : null}
          </Fragment>
        ))}
      </div>
    </div>
  )
}

/** The word a touch between two words of a drawn-out line means. */
function nearestWord(verse: HTMLElement | null, x: number, y: number): number {
  let best = 0
  let least = Infinity
  verse?.querySelectorAll<HTMLElement>('.mushaf-english-word').forEach((word, index) => {
    const box = word.getBoundingClientRect()
    const aside = Math.max(box.left - x, 0, x - box.right)
    const above = Math.max(box.top - y, 0, y - box.bottom)
    // Another line is never nearer than a word of this one.
    const distance = aside + above * 1000
    if (distance < least) [best, least] = [index, distance]
  })
  return best
}

/** A found word's own letters breathe orange, on the clock of [runSearchHitWash]. */
function breathe(word: HTMLElement): Animation {
  const { INHALE_MS, CREST_MS, REST_MS, BREATHS, EASING } = SearchHitFlash
  const breath = searchHitBreathMs()
  const duration = breath + REST_MS
  const easing = `cubic-bezier(${EASING.join(', ')})`
  return word.animate([
    { color: 'var(--leaf-ink)', easing },
    { color: 'var(--repeat)', offset: INHALE_MS / duration },
    { color: 'var(--repeat)', offset: (INHALE_MS + CREST_MS) / duration, easing },
    { color: 'var(--leaf-ink)', offset: breath / duration },
    { color: 'var(--leaf-ink)' },
  ], { duration, iterations: BREATHS })
}

const EnglishVerse = memo(function EnglishVerse({ fragment, kind, ink, markWaits, still, flash, arabicNumber, latest }: {
  fragment: EnglishFragment
  kind: EnglishLeafText
  ink: VerseInkState
  markWaits: boolean
  still: boolean
  flash: MushafSearchFlash | null
  arabicNumber: boolean
  latest: RefObject<{
    onPlayWord: (surahId: number, ayah: number, position: number) => void
    onHoldWord: (surahId: number, ayah: number, position: number) => void
    onPlayMark: (surahId: number, ayah: number) => void
  }>
}) {
  const { surahId, ayah } = fragment
  const root = useRef<HTMLSpanElement>(null)
  const painter = useRef<EnglishLeafPainter | null>(null)
  const words = useMemo(() => {
    const ranges = fragment.wordRanges
    return Array.from({ length: ranges.length / 2 }, (_, i) => fragment.text.slice(ranges[2 * i], ranges[2 * i + 1]))
  }, [fragment])

  const positions = flash?.positions
  const typed = flash?.text
  const found = useMemo(() => new Set(positions ? leafFlashWords(kind, fragment, { positions, text: typed }) : []),
    [positions, typed, kind, fragment])
  useLayoutEffect(() => {
    const breaths = Array.from(root.current?.querySelectorAll<HTMLElement>('[data-search-hit]') ?? [], breathe)
    return () => breaths.forEach((animation) => animation.cancel())
  }, [found])

  useLayoutEffect(() => () => {
    painter.current?.dispose()
    painter.current = null
  }, [fragment, kind])
  useLayoutEffect(() => {
    if (ink === 'active') {
      painter.current ??= new EnglishLeafPainter(
        Array.from(root.current?.querySelectorAll<HTMLElement>('.mushaf-english-word') ?? []),
        fragment, kind,
        QuranRepository.surahContent(surahId).ayahs.find((verse) => verse.number === ayah)?.words ?? [],
      )
      painter.current.follow(still)
      return () => painter.current?.stop()
    }
    painter.current?.release()
  }, [ink, still, fragment, kind, surahId, ayah])

  // The word under the finger, or the verse's own first here for a key.
  const touched = useRef(0)
  const position = () => leafWordPosition(kind, fragment, touched.current)
  const interaction = useWordInteraction(
    () => latest.current.onPlayWord(surahId, ayah, position()),
    () => latest.current.onHoldWord(surahId, ayah, position()),
  )
  const touch = (event: { target: EventTarget; clientX: number; clientY: number }) => {
    const word = event.target instanceof Element ? event.target.closest<HTMLElement>('.mushaf-english-word') : null
    touched.current = word ? Number(word.dataset.word) : nearestWord(root.current, event.clientX, event.clientY)
  }
  return (
    <>
      <span
        ref={root}
        role="button"
        tabIndex={0}
        className="mushaf-english-text"
        data-verse={`${surahId}:${ayah}`}
        data-ink={ink}
        {...interaction}
        onPointerDown={(event) => { touch(event); interaction.onPointerDown(event) }}
        onClick={(event) => { touch(event); interaction.onClick() }}
        onKeyDown={(event) => {
          // Arrows turn the leaf: its words are not stops for the keyboard.
          if (event.key !== 'Enter' && event.key !== ' ') return
          touched.current = 0
          interaction.onKeyDown(event)
        }}
        onContextMenu={(event) => {
          event.preventDefault()
          touch(event)
          latest.current.onHoldWord(surahId, ayah, position())
        }}
      >
        {words.map((word, i) => (
          <Fragment key={i}>
            {i > 0 ? ' ' : null}
            <span className="mushaf-english-word" data-word={i} data-search-hit={found.has(i) || undefined}>
              {suppliedWords(word)}
            </span>
          </Fragment>
        ))}
      </span>
      {fragment.endsVerse ? (
        <>
          {/* No break: a closing number never opens a line (Android's narrow no-break space).
              A span, not a button: a line may always break beside a button. */}
          {'\u202F'}
          <span
            role="button"
            tabIndex={0}
            className="mushaf-mark"
            data-state={markWaits ? 'Upcoming' : 'Plain'}
            aria-label={`Recite ayah ${ayah}`}
            onClick={(event) => {
              event.stopPropagation()
              latest.current.onPlayMark(surahId, ayah)
            }}
            onKeyDown={(event) => {
              if (event.key !== 'Enter' && event.key !== ' ') return
              event.preventDefault()
              event.stopPropagation()
              latest.current.onPlayMark(surahId, ayah)
            }}
          >
            {formatAyahNumberMark(ayah, arabicNumber, true)}
          </span>
        </>
      ) : null}
    </>
  )
})
