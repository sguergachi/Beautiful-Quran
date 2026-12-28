type Props = {
  className?: string
}

/** A section that opens in place (Android's expand convention): down to open, up to fold. */
export function DisclosureChevron({ expanded, className }: Props & { expanded: boolean }) {
  return <Chevron path={expanded ? 'm7 14 5-5 5 5' : 'm7 10 5 5 5-5'} className={className} />
}

/** A row that leads to another page. */
export function ForwardChevron({ className }: Props) {
  return <Chevron path="m10 7 5 5-5 5" className={className} />
}

function Chevron({ path, className }: Props & { path: string }) {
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
