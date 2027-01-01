import { assetUrl } from '../assetUrl'

export interface MediaSessionActions {
  play: () => void
  pause: () => void
  previous: () => void
  next: () => void
}

export interface MediaSessionTrack {
  title: string
  artist: string
  album: string
  artwork?: MediaImage[]
}

/** The app's mark: without it the lock screen shows the browser's own. */
export const LOCK_SCREEN_ARTWORK: MediaImage[] = [192, 512].map((size) => ({
  src: assetUrl(`icons/app-${size}.png`),
  sizes: `${size}x${size}`,
  type: 'image/png',
}))

type SessionPort = Pick<MediaSession, 'metadata' | 'setActionHandler'> &
  Partial<Pick<MediaSession, 'playbackState'>>
type MetadataFactory = (track: MediaSessionTrack) => MediaMetadata

export function browserMediaSession(): MediaSession | null {
  if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return null
  return navigator.mediaSession
}

/** Owns lock-screen metadata and OS transport handlers for the web player. */
export class MediaSessionBridge {
  constructor(
    private readonly actions: MediaSessionActions,
    private readonly session: SessionPort | null = browserMediaSession(),
    private readonly createMetadata: MetadataFactory = (track) => new MediaMetadata(track),
  ) {
    this.arm()
  }

  /**
   * Register the lock-screen buttons. iOS drops handlers given before the page
   * is what is playing and shows 10-second skips, so each start repeats this.
   */
  arm(): void {
    const { session, actions } = this
    if (!session) return
    session.setActionHandler('play', actions.play)
    session.setActionHandler('pause', actions.pause)
    session.setActionHandler('previoustrack', actions.previous)
    session.setActionHandler('nexttrack', actions.next)
    for (const skip of ['seekbackward', 'seekforward'] as const) {
      try {
        session.setActionHandler(skip, null)
      } catch {
        // A browser without the action has no button to take away.
      }
    }
  }

  /**
   * Declare the state where the browser has no element that tells it: the
   * silence between verses, and all of Gapless-5. Null hands it back to the
   * browser's own reading of the media element.
   */
  setPlaying(playing: boolean | null): void {
    if (!this.session || !('playbackState' in this.session)) return
    this.session.playbackState = playing == null ? 'none' : playing ? 'playing' : 'paused'
  }

  /** The session was closed: nothing is left on the lock screen. */
  clear(): void {
    if (!this.session) return
    this.session.metadata = null
    this.setPlaying(null)
  }

  update(track: MediaSessionTrack): void {
    if (!this.session) return
    this.session.metadata = this.createMetadata(track)
  }
}
