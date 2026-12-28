type Props = {
  expanded: boolean
  pointsLeftWhenCollapsed?: boolean
  /** A row that opens in place below itself: down to open, up to fold. */
  unfolds?: boolean
  className?: string
}

/** Disclosure cue: sideways toward hidden content, down when it is visible. */
export function DisclosureChevron({ expanded, pointsLeftWhenCollapsed = false, unfolds = false, className }: Props) {
  const path = unfolds && expanded
    ? 'm7 14 5-5 5 5'
    : unfolds || expanded
    ? 'm7 10 5 5 5-5'
    : pointsLeftWhenCollapsed ? 'm14 7-5 5 5 5' : 'm10 7 5 5-5 5'

  return (
    <svg
      className={className}
      viewBox="0 0 24 24"
      width="20"
      height="20"
      fill="none"
      stroke="currentColor"
      strokeLinecap="round"
      strokeLinejoin="round"
      strokeWidth="1.8"
      aria-hidden="true"
    >
      <path d={path} />
    </svg>
  )
}
