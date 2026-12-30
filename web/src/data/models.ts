/** Shared data models — mirrors Android `data/model/Models.kt`. */

import type { TranslationEdition } from './settings'

export interface Surah {
  id: number
  nameArabic: string
  nameTransliteration: string
  nameTranslation: string
  revelationPlace: string
  ayahCount: number
}

/**
 * A riwāya: the Quran as one transmitter passed it on. Each is another spelling
 * of the same word slots, so timings, glosses, roots and pages serve them all.
 */
export type Riwaya = 'hafs' | 'duri'

const RIWAYA_LABELS: Record<Riwaya, string> = { hafs: 'Hafs', duri: 'ad-Duri' }

export interface Word {
  position: number
  /** As the reading on the page writes it; empty where the word before covers this slot too. */
  arabic: string
  /** The slot's Hafs word, where the reading writes it otherwise. */
  hafs?: string
  translation: string
  /** The slot's English as Hafs says it, where [translation] is the reading's own. */
  hafsTranslation?: string
  transliteration: string
}

export interface Ayah {
  surahId: number
  number: number
  text: string
  /** Always Saheeh International, which the English Mushaf's pages and word alignment are bound to. */
  translation: string
  /** The translation the reader chose, where that is another. */
  rendering?: string
  /** Madinah Mushaf page where this ayah's first word appears (0 = unknown). */
  page: number
  words: Word[]
}

export interface Reciter {
  id: number
  slug: string
  name: string
  style: string
  hasTimings: boolean
  /** Each verse is a byte range of a whole-surah recording (`audio_clips`), not an EveryAyah file. */
  rangeSourced?: boolean
  /** Where the recording is published, as the reader would name the site (default everyayah.com). */
  sourceHost?: string
  /** What they recite, and so the text the reader shows with them (default hafs). */
  riwaya?: Riwaya
}

/** The recording's MP3 bitrate. Every catalogue slug states it, and the files were measured to match (2026-12-07). */
export function reciterBitrateKbps(reciter: Reciter): number | null {
  const match = /(\d+)kbps/.exec(reciter.slug)
  return match ? Number(match[1]) : null
}

/** A voice's facts under its name: style and riwāya (Android `reciterVoiceLine`). */
export function reciterVoiceLine(reciter: Reciter): string {
  return `${reciter.style} · ${RIWAYA_LABELS[reciter.riwaya ?? 'hafs']}`
}

/** All of a voice's facts in one line: style, riwāya, audio quality, and its source (Android `reciterAudioLine`). */
export function reciterAudioLine(reciter: Reciter): string {
  const kbps = reciterBitrateKbps(reciter)
  return [reciterVoiceLine(reciter), kbps != null ? `${kbps} kbps` : null, reciter.sourceHost ?? 'everyayah.com']
    .filter(Boolean)
    .join(' · ')
}

/** `https://download.quranicaudio.com/…` → `quranicaudio.com`: the site, not its CDN. */
export function audioSourceHost(url: string): string {
  return url.replace(/^[a-z]+:\/\//, '').split('/')[0].split('.').slice(-2).join('.')
}

/** Host of a range-sourced reciter's per-verse URLs; never resolves (see playback/verseClips.ts). */
export const VERSE_CLIP_HOST = 'verse-clips.invalid'

export function audioUrl(reciter: Reciter, surah: number, ayah: number): string {
  const s = String(surah).padStart(3, '0')
  const a = String(ayah).padStart(3, '0')
  const host = reciter.rangeSourced ? VERSE_CLIP_HOST : 'everyayah.com'
  return `https://${host}/data/${reciter.slug}/${s}${a}.mp3`
}

export function basmalahAudioUrl(reciter: Reciter): string {
  return audioUrl(reciter, 1, 1)
}

/** One highlighted span: word [position] is active from [startMs] until [endMs]. */
export interface Segment {
  position: number
  startMs: number
  endMs: number
}

export interface SurahContent {
  surah: Surah
  ayahs: Ayah[]
  /** Whose [rendering] the verses carry: the chosen one once it is downloaded. */
  renderedBy?: TranslationEdition
}

export interface WordMorphology {
  surahId: number
  ayahNumber: number
  position: number
  root: string
  lemma: string
  pos: string
  features: string
}

export interface RootOccurrence {
  surahId: number
  ayahNumber: number
  position: number
  arabic: string
  translation: string
  surahNameTransliteration: string
}

export interface RootSummary {
  root: string
  occurrenceCount: number
  occurrences: RootOccurrence[]
  lemmas: RootLemmaSummary[]
}

/** One exact QAC lemma/POS analysis found under a root. */
export interface RootLemmaSummary {
  lemma: string
  pos: string
  occurrenceCount: number
  /** Most common word-by-word English rendering of this form; may be ''. */
  gloss: string
}

/** The next verse's first word, which the reciter runs a verse's last word into. [meetingMs] is the held
 * sound they meet on at the end of this verse's file, already that word's first letter (Android `meetingMs`). */
export interface RunsOnInto { ayah: number; arabic: string; meetingMs?: [number, number] }

/** The word currently being recited — mirrors Android `ActiveWord`. */
export interface ActiveWord {
  ayah: number
  wordPosition: number
  durationMs: number
  /** Source-clock utterance start and voiced duration (before the breath gap). */
  startMs?: number
  spokenMs?: number
  isRepeat: boolean
  highWater: number
  repeatStart: number
  /**
   * Bumps on a genuine backward seek so the ink wash restarts even when the
   * same word stays Active (tap the current word to play it from the start).
   */
  activation?: number
  /** Next timing owner and its karaoke hold at 1x (short-word ink lead-in). */
  nextWordPosition?: number | null
  nextDurationMs?: number | null
  /** The verse is over and its pause is running: every word is read, none Active
   * (Android `ActiveWord.finished`). */
  finished?: boolean
  /** On a verse's last word, the next verse's first when the reciter joins the two
   * and that verse plays on at once (Android `ActiveWord.runsOnFrom`). */
  runsOnInto?: RunsOnInto
}
