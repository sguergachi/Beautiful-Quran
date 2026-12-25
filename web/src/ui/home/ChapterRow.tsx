import type { Surah } from '../../data/models'
import { VerseBookmarkRibbon } from '../../render/VerseBookmarkRibbon'
import { useHoldToPin } from './useHoldToPin'

/**
 * One chapter row, in order or pinned on the band (Android `SurahRow`).
 * A click opens it; holding it pins or unpins it ([useHoldToPin]).
 * [holdable] is off while searching: results list pinned chapters in place,
 * off the band, where a hold could show nothing of what it would do.
 */
export function ChapterRow({
  surah,
  rowKey,
  pinned,
  onBand,
  drying,
  holdable,
  placeAyah = null,
  placeUnfurlSignal = 0,
  onPrepare,
  onOpen,
  onToggle,
}: {
  surah: Surah
  rowKey: string
  /** Pinned: holding fills paper back over the band, and unpins. */
  pinned: boolean
  /** Set on the band atop the list (search lists a pinned chapter in place). */
  onBand: boolean
  /** Just pinned or unpinned: travels above the rest, its wet ink drying. */
  drying: boolean
  holdable: boolean
  /** The last-heard ayah when this row owns the reading place: it carries
   * the green place ribbon in its lane (Android `SurahRow.currentAyah`). */
  placeAyah?: number | null
  /** Replays the place ribbon's unfurl (returning from the reader). */
  placeUnfurlSignal?: number
  onPrepare: () => void
  onOpen: () => void
  onToggle: () => void
}) {
  const { holding, holdProps } = useHoldToPin({ pinned, holdable, onTap: onOpen, onToggle })

  return (
    <li
      className="surah-item"
      data-pinned={pinned || undefined}
      data-band={onBand || undefined}
      data-holding={holding || undefined}
      data-drying={drying || undefined}
    >
      <span className="pin-fill" aria-hidden="true" />
      {placeAyah != null ? (
        <span className="surah-place-ribbon" aria-hidden="true">
          <VerseBookmarkRibbon
            bookmarked={false}
            placeMarked
            focused={false}
            side="left"
            interactive={false}
            animateOnTap={false}
            topInset={0}
            bottomGap={0}
            edgeInset={7.5}
            unfurlSignal={placeUnfurlSignal}
            onToggle={() => false}
            decorative
          />
        </span>
      ) : null}
      <button
        type="button"
        className="surah-row"
        data-row-key={rowKey}
        onPointerEnter={onPrepare}
        onFocus={onPrepare}
        {...holdProps}
        onPointerDown={(event) => {
          onPrepare()
          holdProps.onPointerDown(event)
        }}
      >
        {placeAyah != null ? (
          <span className="visually-hidden">Current place, ayah {placeAyah}. </span>
        ) : null}
        {pinned ? <span className="visually-hidden">Pinned. </span> : null}
        <span className="surah-num">{surah.id}</span>
        <span className="surah-names">
          <span className="en">{surah.nameTransliteration}</span>
          <span className="meta">
            {surah.nameTranslation} · {surah.ayahCount} ayahs
          </span>
        </span>
        <span className="surah-ar">{surah.nameArabic}</span>
      </button>
    </li>
  )
}
