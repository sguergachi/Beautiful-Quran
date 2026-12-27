/**
 * Play/Pause as one mark that turns into the other where it stands —
 * Android `TransportMorphs` (#996): Pause's bars close up into Play, the
 * left becoming its back and the right drawing in to its point. Nothing
 * rotates. While sound is on its way the mark keeps its Pause shape and a
 * fine ring turns round it, only after 180 ms, so short waits show nothing.
 */
export function PlayPauseGlyph({ playing, buffering }: { playing: boolean; buffering: boolean }) {
  // The mark shows what a tap does: Pause while playing, Play while paused.
  return (
    <span className="play-pause-glyph" data-show-play={!playing || undefined}>
      <svg viewBox="0 0 24 24" width="1.15em" height="1.15em" fill="currentColor" aria-hidden="true">
        <path className="pp-triangle" d="M8 5.14v13.72L19 12 8 5.14z" />
        <path className="pp-bar pp-bar-left" d="M7 5h3.5v14H7V5z" />
        <path className="pp-bar pp-bar-right" d="M13.5 5H17v14h-3.5V5z" />
      </svg>
      {buffering ? (
        <svg
          viewBox="0 0 24 24"
          width="1.15em"
          height="1.15em"
          fill="none"
          stroke="currentColor"
          strokeWidth="2"
          strokeLinecap="round"
          aria-hidden="true"
          className="play-buffer-ring"
        >
          <circle cx="12" cy="12" r="9" opacity="0.2" />
          <path d="M12 3a9 9 0 0 1 9 9" />
        </svg>
      ) : null}
    </span>
  )
}
