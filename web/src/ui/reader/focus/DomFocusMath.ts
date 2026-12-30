/** Browser-only word-band constraint; Android delegates this to BringIntoView. */
export function wordBandDeltaPx(
  wordTopPx: number,
  wordBottomPx: number,
  viewportHeightPx: number,
  topGuardPx: number,
  bandTopMarginPx: number,
  bandBottomMarginPx: number,
): number {
  // An unlaid word reports an empty rectangle; it is not a target above the page.
  if (wordBottomPx <= wordTopPx) return 0
  const bandTop = topGuardPx + bandTopMarginPx
  const bandBottom = viewportHeightPx - bandBottomMarginPx
  if (wordTopPx < bandTop) return wordTopPx - bandTop
  if (wordBottomPx > bandBottom) return wordBottomPx - bandBottom
  return 0
}
