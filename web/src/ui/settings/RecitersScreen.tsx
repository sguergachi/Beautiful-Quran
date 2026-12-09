import { useCallback, useEffect, useState, useSyncExternalStore, type ReactNode } from 'react'
import type { Reciter, Surah } from '../../data/models'
import {
  actionIsFetch,
  allChaptersLabels,
  closedVoiceAction,
  chaptersDetail,
  chaptersHeadline,
  chaptersProgressFraction,
  chapterActionLabel,
  chapterComplete,
  chapterFactLine,
  chapterKey,
  chapterOffersDelete,
  chapterProgressFactLine,
  chapterProgressFraction,
  chapterTrailingLabels,
  downloadPercent,
  formatUsage,
  isReciterBusy,
  isReciterPaused,
  recitationDownloads,
  reciterBytes,
  reciterDownloadLabel,
  reciterProgressLabel,
  type ChapterDownload,
  type RecitationUsage,
  type ReciterDownloads,
} from '../../playback/recitationDownloads'
import { BackChevron } from '../kit/BackChevron'
import { DisclosureChevron } from '../kit/DisclosureChevron'
import { ReciterChoices, type ReciterChoicesProps } from './ReciterChoices'

type Pending =
  | { kind: 'all' }
  | { kind: 'reciter'; reciterId: number }
  | { kind: 'chapter'; reciterId: number; surahId: number }

const samePending = (a: Pending | null, b: Pending) => JSON.stringify(a) === JSON.stringify(b)

/**
 * Android `RecitersPage`: every voice, and what of each is on this device.
 * Choose a reciter, star the ones Settings keeps, and fetch or let go of their
 * chapters — per reciter, per chapter, or all at once (#952). Each voice names
 * its style, audio quality and source. Confirmations happen in place on the
 * paper (Keep / Delete), never a dialog.
 */
export function RecitersScreen({
  surahs,
  onBack,
  ...choices
}: Omit<ReciterChoicesProps, 'footer' | 'open'> & { surahs: Surah[]; onBack: () => void }) {
  const { reciters } = choices
  const progress = useSyncExternalStore(recitationDownloads.subscribe, recitationDownloads.getProgress)
  const [usage, setUsage] = useState<RecitationUsage | null>(null)
  const [rows, setRows] = useState<ReciterDownloads[] | null>(null)
  const [expanded, setExpanded] = useState<Set<number>>(() => new Set())
  const [pending, setPending] = useState<Pending | null>(null)
  const [deleting, setDeleting] = useState(false)

  const refresh = useCallback(async () => {
    const [nextUsage, nextRows] = await Promise.all([
      recitationDownloads.usage(),
      recitationDownloads.catalog(reciters, surahs),
    ])
    setUsage(nextUsage)
    setRows(nextRows)
  }, [reciters, surahs])

  useEffect(() => {
    void refresh().catch(() => setRows([]))
  }, [refresh, progress.revision])

  // Listening warms the evictable cache behind our back; keep its share fresh.
  useEffect(() => {
    const id = window.setInterval(() => {
      if (document.visibilityState === 'visible') void recitationDownloads.usage().then(setUsage).catch(() => undefined)
    }, 5000)
    return () => window.clearInterval(id)
  }, [])

  const remove = (work: () => Promise<void>) => {
    if (deleting) return
    setPending(null)
    setDeleting(true)
    void work().finally(() => {
      void refresh().finally(() => setDeleting(false))
    })
  }

  const surahName = (id: number) => surahs.find((s) => s.id === id)?.nameTransliteration ?? ''
  const loaded = rows != null && usage != null

  const toggle = (reciterId: number) => {
    if (!loaded) return
    setPending(null)
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(reciterId)) next.delete(reciterId)
      else next.add(reciterId)
      return next
    })
  }

  // A tap on the voice opens its chapters (Android ReciterChoiceRow onOpen);
  // the nuqta alone chooses it.
  const open = (reciter: Reciter) => {
    const expandedNow = loaded && expanded.has(reciter.id)
    return {
      expanded: expandedNow,
      label: `${expandedNow ? 'Hide' : 'Show'} chapters of ${reciter.name}`,
      onToggle: () => toggle(reciter.id),
    }
  }

  const downloads = (reciter: Reciter) => {
    const row = rows?.find((r) => r.reciter.id === reciter.id) ?? { reciter, chapters: [] }
    const reciterId = reciter.id
    const isOpen = loaded && expanded.has(reciterId)
    const busy = isReciterBusy(progress, reciterId)
    const hasPaused = isReciterPaused(progress, reciterId)
    const downloadable = row.chapters.filter((ch) => {
      const key = chapterKey(reciterId, ch.surah.id)
      return !chapterComplete(ch) && progress.active !== key && !progress.queued.includes(key) && !progress.paused.has(key)
    })
    const confirming = samePending(pending, { kind: 'reciter', reciterId })
    const live = reciterProgressLabel(progress, reciterId, surahName)
    const fact = !loaded ? '…' : live || reciterDownloadLabel(row)
    const labels = allChaptersLabels({
      busy,
      paused: hasPaused && !busy,
      hasDownloadable: downloadable.length > 0,
      hasBytes: reciterBytes(row) > 0,
    })
    const run = (label: string) => {
      switch (label) {
        case 'Pause':
          recitationDownloads.pauseReciter(reciterId)
          break
        case 'Resume':
          recitationDownloads.resumeReciter(reciter, surahs)
          break
        case 'Delete':
          setPending({ kind: 'reciter', reciterId })
          break
        case 'Download all':
          recitationDownloads.downloadAll(reciter, downloadable.map((ch) => ch.surah))
          break
      }
    }
    // Closed, the line carries the voice's one live verb at the right edge,
    // over the chapters' verb column; open, the header has the verbs.
    const action = isOpen || !loaded ? null : closedVoiceAction(labels)
    // A voice's download line (Android ReciterDownloadLine): what of it is
    // kept, in body ink, and a green chevron; a tap on it opens the chapters
    // as a tap on the name does (that button is the one assistive tech hears).
    return (
      <>
        <div className="download-fact-row download-voice-line">
          <button
            type="button"
            className="download-voice-open"
            tabIndex={-1}
            aria-hidden="true"
            onClick={() => toggle(reciterId)}
          >
            <span className="download-fact">{fact}</span>
            <DisclosureChevron expanded={isOpen} />
          </button>
          {action ? (
            <ActionWord
              label={action}
              enabled={!deleting}
              aria-label={`${action} chapters of ${reciter.name}`}
              onClick={() => run(action)}
            />
          ) : null}
        </div>
        {isOpen ? (
          <div className="download-chapters">
            {/* The original Download manager's reciter header, over the
                chapters: what is kept and what is left, with the voice's verbs
                in the chapters' column — never on the voice line. */}
            <ListRow
              name={chaptersHeadline(row)}
              facts={chaptersDetail(row, busy, hasPaused && !busy, live)}
              live={busy || hasPaused}
              fill={chaptersProgressFraction(row)}
              verbs={
                <Verbs
                  labels={labels}
                  subject={`chapters of ${reciter.name}`}
                  confirming={confirming}
                  enabled={!deleting}
                  onAction={run}
                  onKeep={() => setPending(null)}
                  onDelete={() => remove(() => recitationDownloads.clearReciter(reciter))}
                />
              }
            />
            {row.chapters.map((chapter) => (
              <ChapterRow
                key={chapter.surah.id}
                row={chapter}
                reciter={reciter}
                progress={progress}
                confirming={samePending(pending, { kind: 'chapter', reciterId, surahId: chapter.surah.id })}
                enabled={!deleting}
                onConfirm={() => setPending({ kind: 'chapter', reciterId, surahId: chapter.surah.id })}
                onKeep={() => setPending(null)}
                onDelete={() => remove(() => recitationDownloads.clearChapter(reciter, chapter.surah))}
              />
            ))}
          </div>
        ) : null}
      </>
    )
  }

  return (
    <div className="reciters">
      <button type="button" className="back settings-back" aria-label="Back" onClick={onBack}>
        <BackChevron />
      </button>
      <h1>Reciters</h1>
      <p className="settings-caption reciters-caption">
        Choose a voice, and keep its chapters for listening offline.
      </p>
      {!loaded ? (
        <FactActionRow lead fact="Downloads" action="…" enabled={false} />
      ) : samePending(pending, { kind: 'all' }) ? (
        <ConfirmRow
          lead
          fact="Delete all downloads?"
          onKeep={() => setPending(null)}
          onDelete={() => remove(() => recitationDownloads.clearAll())}
        />
      ) : (
        <FactActionRow
          lead
          fact={formatUsage(usage!)}
          action={deleting ? "…" : usage!.listenBytes + usage!.keepBytes > 0 ? 'Delete all' : null}
          enabled={!deleting}
          onAction={() => setPending({ kind: 'all' })}
        />
      )}
      {progress.error ? <p className="settings-caption download-error">{progress.error}</p> : null}
      {/* No "All reciters" label: the title already says it. */}
      <section className="settings-section reciters-list">
        <ReciterChoices
          {...choices}
          reciters={[...reciters].sort((a, b) => a.name.localeCompare(b.name))}
          footer={downloads}
          open={open}
        />
      </section>
    </div>
  )
}

function ChapterRow({
  row,
  reciter,
  progress,
  confirming,
  enabled,
  onConfirm,
  onKeep,
  onDelete,
}: {
  row: ChapterDownload
  reciter: Reciter
  progress: ReturnType<typeof recitationDownloads.getProgress>
  confirming: boolean
  enabled: boolean
  onConfirm: () => void
  onKeep: () => void
  onDelete: () => void
}) {
  const key = chapterKey(reciter.id, row.surah.id)
  const downloading = progress.active === key
  const waiting = progress.queued.includes(key)
  const pausedClock = progress.paused.get(key)
  const paused = pausedClock != null
  const pausedAyahs = pausedClock && pausedClock.ayahCount > 0 ? pausedClock.ayah : row.cached
  const percent = downloading
    ? downloadPercent(progress.ayah, progress.ayahCount)
    : paused
      ? downloadPercent(pausedAyahs, row.surah.ayahCount)
      : null
  const complete = chapterComplete(row)
  const facts =
    downloading || paused
      ? chapterProgressFactLine(downloading ? progress.ayah : pausedAyahs, row.surah.ayahCount, downloading ? percent : null)
      : chapterFactLine(row, waiting, paused)
  const action = chapterActionLabel(row, downloading, waiting, paused)
  const labels = chapterTrailingLabels(action, chapterOffersDelete(row, downloading, waiting, paused))
  const fill = chapterProgressFraction(downloading, paused, percent, complete)
  const run = (label: string) => {
    switch (label) {
      case 'Download':
        recitationDownloads.downloadChapter(reciter, row.surah)
        break
      case 'Resume':
        recitationDownloads.resumeChapter(reciter, row.surah)
        break
      case 'Pause':
        recitationDownloads.pauseChapter(reciter.id, row.surah.id)
        break
      case 'Delete':
        onConfirm()
        break
    }
  }
  return (
    <ListRow
      name={row.surah.nameTransliteration}
      facts={facts}
      live={downloading || paused || complete}
      fill={fill}
      verbs={
        <Verbs
          labels={labels}
          subject={row.surah.nameTransliteration}
          confirming={confirming}
          enabled={enabled}
          onAction={run}
          onKeep={onKeep}
          onDelete={onDelete}
        />
      }
    />
  )
}

/** One row of a voice's open list: its header, or a chapter. */
function ListRow({
  name,
  facts,
  live = false,
  fill,
  verbs,
}: {
  name: string
  facts: string
  live?: boolean
  fill: number | null
  verbs: ReactNode
}) {
  return (
    <div className="download-chapter">
      <div className="download-chapter-row">
        <div className="download-chapter-copy">
          <span className="download-chapter-name">{name}</span>
          <span className="download-chapter-facts" data-live={live || undefined}>
            {facts}
          </span>
        </div>
        <div className="download-action-slot">{verbs}</div>
      </div>
      <div className="download-hairline" aria-hidden="true">
        {fill != null && fill > 0 ? <i style={{ transform: `scaleX(${fill})` }} /> : null}
      </div>
    </div>
  )
}

/** A chapter-column verb group: the verbs, or Keep / Delete while confirming. */
function Verbs({
  labels,
  subject,
  confirming,
  enabled,
  onAction,
  onKeep,
  onDelete,
}: {
  labels: string[]
  subject: string
  confirming: boolean
  enabled: boolean
  onAction: (label: string) => void
  onKeep: () => void
  onDelete: () => void
}) {
  if (confirming) return <ConfirmActions onKeep={onKeep} onDelete={onDelete} />
  return (
    <>
      {labels.map((label) => (
        <ActionWord
          key={label}
          label={label}
          enabled={enabled}
          aria-label={`${label} ${subject}`}
          onClick={() => onAction(label)}
        />
      ))}
    </>
  )
}

function FactActionRow({
  fact,
  action = null,
  enabled = true,
  onAction,
  lead = false,
}: {
  fact: string
  action?: string | null
  enabled?: boolean
  onAction?: () => void
  lead?: boolean
}) {
  return (
    <div className={`download-fact-row${lead ? ' download-fact-row--lead' : ''}`}>
      <span className="download-fact">{fact}</span>
      {action ? <ActionWord label={action} enabled={enabled && action !== '…'} onClick={() => onAction?.()} /> : null}
    </div>
  )
}

function ConfirmRow({
  fact,
  onKeep,
  onDelete,
  lead = false,
}: {
  fact: string
  onKeep: () => void
  onDelete: () => void
  lead?: boolean
}) {
  return (
    <div className={`download-fact-row${lead ? ' download-fact-row--lead' : ''}`}>
      <span className="download-fact">{fact}</span>
      <ConfirmActions onKeep={onKeep} onDelete={onDelete} />
    </div>
  )
}

function ConfirmActions({ onKeep, onDelete }: { onKeep: () => void; onDelete: () => void }) {
  return (
    <span className="download-confirm">
      <ActionWord label="Keep" fetch onClick={onKeep} />
      <ActionWord label="Delete" fetch={false} onClick={onDelete} />
    </span>
  )
}

/** One size for every trailing verb — Download, Resume, Pause, Delete. */
function ActionWord({
  label,
  onClick,
  enabled = true,
  fetch = actionIsFetch(label),
  'aria-label': ariaLabel,
}: {
  label: string
  onClick: () => void
  enabled?: boolean
  fetch?: boolean
  'aria-label'?: string
}) {
  return (
    <button
      type="button"
      className="download-action"
      data-fetch={fetch || undefined}
      disabled={!enabled}
      aria-label={ariaLabel}
      onClick={onClick}
    >
      {label}
    </button>
  )
}
