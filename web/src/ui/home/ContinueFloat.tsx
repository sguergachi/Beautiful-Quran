import { useEffect } from 'react'
import type { Surah } from '../../data/models'
import { VerseBookmarkRibbon } from '../../render/VerseBookmarkRibbon'

/**
 * The reading place floats at the foot of Chapters whenever it exists
 * (Android `ContinuePill`). The chapter row keeps its own place ribbon, but
 * the pill never docks away: the way back to listening stays within reach
 * while the list scrolls.
 */
export function ContinueFloat({
  surah,
  ayah,
  eligible,
  onOpen,
  onPrepare,
  onFloatChange,
}: {
  surah: Surah | null
  ayah: number
  /** A place exists, search is off, Chapters is on top, the transport is down. */
  eligible: boolean
  onOpen: () => void
  onPrepare: () => void
  /** The pill holds paper at the list's foot, so the list reserves its seat. */
  onFloatChange: (holding: boolean) => void
}) {
  const shown = eligible && surah != null
  useEffect(() => onFloatChange(shown), [shown, onFloatChange])

  if (!surah) return null
  return (
    <div className="continue-float" data-shown={shown || undefined} inert={!shown || undefined}>
      <ContinuePillBody surah={surah} ayah={ayah} onClick={onOpen} onPrepare={onPrepare} />
    </div>
  )
}

/** The pill's face: place ribbon, gold number, CONTINUE over the name and
 * place, Arabic name — the chapter row's order on the green wash. */
export function ContinuePillBody({
  surah,
  ayah,
  onClick,
  onPrepare,
}: {
  surah: Surah
  ayah: number
  onClick?: () => void
  onPrepare?: () => void
}) {
  const Tag = onClick ? 'button' : 'div'
  return (
    <Tag
      {...(onClick ? { type: 'button' as const } : {})}
      className="continue"
      aria-label={onClick ? `Continue listening: ${surah.nameTransliteration}, ayah ${ayah}` : undefined}
      onPointerEnter={onPrepare}
      onPointerDown={onPrepare}
      onFocus={onPrepare}
      onClick={onClick}
    >
      <span className="continue-ribbon" aria-hidden="true">
        <VerseBookmarkRibbon
          bookmarked={false}
          placeMarked
          focused={false}
          side="left"
          interactive={false}
          topInset={0}
          bottomGap={0}
          edgeInset={7.5}
          onToggle={() => false}
          decorative
        />
      </span>
      <span className="continue-number" aria-hidden="true">
        {surah.id}
      </span>
      <span className="continue-copy" aria-hidden="true">
        <span className="continue-label">Continue</span>
        <span className="continue-target">
          <span className="continue-name">{surah.nameTransliteration}</span>
          <span className="continue-ayah"> · Ayah {ayah}</span>
        </span>
      </span>
      <span className="continue-ar" lang="ar" dir="rtl" aria-hidden="true">
        {surah.nameArabic}
      </span>
    </Tag>
  )
}
