# Quran Foundation Content Sync proxy

This is a small Cloudflare Worker, deployed from this repository by Cloudflare's
Git integration with `npx wrangler deploy`. It is not a content host or a
general-purpose proxy: it accepts only the three Content Sync resources the
reader requires, holds a short-lived OAuth token in Worker memory, and streams
the response directly to the device's local cache. Three English tafsirs and six
English translations go out in parts from their own synced copies, below.

## One-time Cloudflare setup

In **Workers & Pages → beautiful-quran → Settings → Variables and Secrets**,
add these **secrets** to the deployed Worker:

| Name | Value |
| --- | --- |
| `QF_CLIENT_ID` | The Quran Foundation Production client ID |
| `QF_CLIENT_SECRET` | The current Quran Foundation Production client secret |

Add these ordinary variables (or rely on their safe defaults):

| Name | Value |
| --- | --- |
| `QF_ENV` | `production` |
| `ALLOWED_ORIGIN` | `https://sguergachi.github.io` |

These non-secret production values are also pinned in `wrangler.jsonc`, so Git
preview deployments cannot silently fall back to Prelive. Only the credentials
belong in Cloudflare's secret store.

After Cloudflare deploys `master`, visit `https://<your-worker>/healthz`. A
successful response is `{ "ok": true, "environment": "production" }`. This
does not call QF and never exposes credentials.

Do **not** place either secret in GitHub Actions, repository variables,
GitHub Pages, Android, or the web bundle. The Worker is the only secret holder.
Wrangler preserves existing Worker secrets that are absent from this file when
it deploys the merged `master` branch. Branch-preview versions are not app
endpoints and may not inherit those production bindings; never configure a
client build to use a preview URL.

## Client contract

The follow-up Android and web clients will use only authenticated Production
endpoints exposed by this allowlist: Content Sync for `mushafs:1`, English word
translations `59`, and word transliterations `60`; those three snapshot
routes; and five fixed verse lookups used to repair known ambiguities in the
transliteration snapshot. The clients validate all 77,428 canonical words and every QCF
page-font run before advancing the opaque sync checkpoint.

`GET /api/texts/tafsirs/169` lists the parts of a work, in order, as
`{parts: [{hash, first}]}`: `first` is the first verse (1..6236) it holds, and
`GET /api/texts/tafsirs/169/<hash>` is that part's rows. The works are `tafsirs:168`,
`169`, `817` and `translations:19`, `22`, `84`, `85`, `95`, `203`. Each has a
`QfTexts` Durable Object holding its Content Sync copy, synced daily by the cron and
on demand when older. A part is named by its content and never changes, so a device
asks only for those it lacks; `404 text_part_gone` means the work moved on and the
list is to be read again. If QF refuses or withdraws a work its copy is deleted here and
answers `403`; that never revokes the words, but a refusal of the words empties these too.

`GET /api/readings/duri/1`..`4` returns the English of the words ad-Duri recites
otherwise than Hafs, from QF's Qira'at API and with its own `qiraat.read` token
(docs/QF_CONTENT_SYNC.md, "English of another reading").

The Worker stores no other Quran content beyond those readings, held in memory for an hour,
and the timing views. It also keeps the short-lived OAuth access tokens in memory, retries one `401`, returns `no-store`,
and never returns an upstream error body. Rotate the Cloudflare secret whenever
the QF secret is rotated; do not commit either value.
