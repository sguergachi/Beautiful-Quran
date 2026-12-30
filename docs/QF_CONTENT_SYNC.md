# Quran Foundation authenticated content integration

Beautiful Quran is an independent, free, ad-free, open-source Quran reader.
Quran Foundation (QF) has issued Production content credentials for the app.
The credentials live only in Cloudflare's encrypted Worker secret store; they
must never be added to Git, GitHub Actions, Android, or the web bundle.

Official references:

- [Developer Terms](https://api-docs.quran.foundation/legal/developer-terms/)
- [Developer Privacy Requirements](https://api-docs.quran.foundation/legal/developer-privacy/)
- [Manual authentication](https://api-docs.quran.foundation/docs/quickstart/manual-authentication/)
- [Content Sync client flow](https://api-docs.quran.foundation/docs/tutorials/content-sync/client-flow/)
- [Offline cache patterns](https://api-docs.quran.foundation/docs/tutorials/content-sync/offline-cache-patterns/)

## Public application URLs

| Field | Value |
|---|---|
| Client URL | `https://sguergachi.github.io/Beautiful-Quran/` |
| Logo URL | `https://sguergachi.github.io/Beautiful-Quran/app/apple-touch-icon.png` |
| Privacy Policy | `https://sguergachi.github.io/Beautiful-Quran/privacy.html` |
| Terms of Service | `https://sguergachi.github.io/Beautiful-Quran/terms.html` |
| Source | `https://github.com/sguergachi/Beautiful-Quran` |
| Contact | `sguergachi@gmail.com` and GitHub Issues |

## Production data flow

```text
Android / web
  -> HTTPS to beautiful-quran.sguergachi.workers.dev
     -> OAuth2 client credentials held only by Cloudflare
     -> QF authenticated Production Content API
        -> Content Sync: mushafs:1
                         word_by_word_translations:59
                         word_by_word_transliterations:60
        -> five fixed by-verse transliteration supplements
  -> atomic device cache + opaque sync checkpoint

tafsirs and translations, once the reader asks for one
  -> Worker Durable Object: its own Content Sync copy of each, refreshed daily
                         tafsirs:169, 168, 817
                         translations:19, 22, 84, 85, 95, 203
  -> cut into parts named by their content
  -> GET /api/texts/<group>/<id> (the list), then each part the device does not have
  -> a device file per work, saved part by part

private timing backend (for app versions before quran-v81.db; the current app bundles its own timings)
  -> authenticated Content Sync: chapter_recitations:2,3,5,6,7,9
  -> maintained raw snapshots (private KV)
  -> Python canonical normalization + per-row acoustic verdicts
  -> immutable reviewed timing views (private KV)
  -> Durable Object: source checkpoints, accepted views, revocation
  -> GET /api/timings/<appReciterId> -> separate atomic device timing cache

offline build
  -> canonical Quran text + our own word timings for every voice
  -> bundled quran.db (no QF reader fields or timing rows)
```

The Worker is a credential boundary and private timing content service. Word/QCF
responses pass through to the device cache. Timing snapshots and reviewed views
are privately retained, with a separate small control store for checkpoints and
withdrawal. It stores no user data or device cache. It caches the short-lived
OAuth token in memory, retries one rejected token once, streams `no-store`
responses, and allows only the exact paths above. Browser requests are additionally restricted
to the GitHub Pages origin. No account, reading position, bookmark, note, search
query, analytics identifier, or device identifier is sent to the Worker or QF.

The Production transliteration snapshot currently has three missing QCF word
owners and one triplicated owner. Five small authenticated by-verse responses
(`1:1`, `2:181`, `8:6`, `9:1`, `36:52`) supply the authoritative values for
those affected verses. These ordinary API responses are purged if the cache
passes one week; the three Content Sync resources retain their permitted
offline-sync state.

## Offline cache contract

The implementation follows QF's recommended separate sync-state and cached-row
tables, with a unique `(resource group, resource ID, record type, record key)`
identity.

1. A new device bootstraps the exact three-resource filter, follows QF-provided
   relative cursors, fetches required snapshots, and fetches the five verse
   supplements.
2. The client joins QF rows to the 77,428 canonical word positions. Nine known
   canonical/QCF token-boundary differences are explicit and fail closed if QF
   changes their topology.
3. Before publication, the client verifies all canonical words, all 6,236
   verses, the 604-page QCF layout, and every contiguous page-font codepoint.
4. Android spools large snapshots to temporary cache files, parses one record
   at a time into SQLite, and materializes a typed 77,428-row reader view in the
   same transaction. The files are deleted after success or failure. Rows,
   supplements, reader view, and the final opaque checkpoint commit atomically;
   a failed request, parse, validation, or write preserves the prior cache.
   That transaction can run for most of a minute on a new install, so the
   database keeps a write-ahead log: a chapter opened meanwhile reads the last
   committed state (on a first fill, none) instead of waiting for the commit.
5. A normal refresh starts at day six, leaving a retry margin before the
   seven-day limit. A current cache makes zero requests on launch. Network
   restoration retries a failed update automatically. Every failed update gets
   four bounded backoff attempts; a later launch, network-restoration event,
   reader entry, or manual refresh starts a new bounded episode. A successful
   first fill keeps the entrance cover over the empty Mushaf; a failed fill
   releases the app so offline scrolling and settings remain usable while the
   next retry or connectivity event repairs the leaf. Only that first fill (or
   an expired cache) holds the cover: a refresh that is merely due runs behind
   the open book.
6. At day seven, QF-derived reader fields are withheld until a successful sync.
   Non-Content-Sync supplement rows are also removed from persistent storage.
7. A rejected sync checkpoint (HTTP 400, 404, or 410) discards no readable data immediately: the client
   obtains a fresh bootstrap, replaces cached resources inside the commit
   transaction, validates, and only then advances the checkpoint.
   Snapshot and supplement failures use ordinary backoff, not bootstrap.
   A catch-up longer than ten pages (50 edits each) bootstraps the same way:
   QF edited 5,500 glosses at once on 2026-12-27, 111 pages, and checkpoints
   from before it could never finish a sync.
8. Android derived views (Mushaf catalog, search index, English glosses and
   page translations) share an invalidation generation. Builds run outside
   the publication lock; if a refresh overtakes a build, its result is discarded
   and rebuilt before it can be returned or cached.

The initial exchange currently uses nine requests: one sync, three snapshots,
and five supplements. An unchanged refresh uses six: one incremental sync and
five supplements. QF invalidations add only the affected resource snapshots;
row changes use QF's native upsert/delete deltas. Identical supplement rows are
detected without rebuilding the reader view or repaginating the book. English
pagination is keyed by an SHA-256 digest of the exact prose, so an actual QF
gloss change can never reuse page breaks measured for older words. Refresh and
expiry timers are keyed by both checkpoint and commit time, so even a reused QF
token advances both deadlines. Developer Mode displays live progress, current
phase, update/refresh/expiry times, errors, calls this launch, and calls made by
the last successful refresh. Android shows a toast only after the atomic commit
succeeds.

## Tafsir and translations

Ibn Kathir (abridged), Ma'arif al-Quran and Tazkirul Quran, in English, are Content
Sync resources `tafsirs:169`, `168` and `817`. The English translations are
`translations:19` (Pickthall), `22` (Yusuf Ali), `84` (Taqi Usmani), `85` (Abdel
Haleem), `95` (Maududi) and `203` (Hilali & Khan). That is every English one our access
offers, beside Saheeh International, which is bundled.

- **Only what is asked for.** `Settings.wantsText` (web `wantsText`) says what the reader
  has asked for: the translation and tafsir in use, and those in `keptTexts`, which Settings →
  Translations & tafsir, the choosers and the tafsir page add to. Both are saved, so a
  download cut short goes on at the next launch or connection. A copy already on the
  device keeps up to date, in use or not. Deleting one empties its file.
- **Downloaded once, in parts.** The Worker keeps the Content Sync copy of each work and cuts
  it into parts of about 50 KB compressed (`worker/src/texts.mjs`; Ibn Kathir is 62). A device
  reads the list and fetches the parts it does not have, starting with the one holding the
  verse on screen and going outward as the reader moves (`partsNearest` in `:shared`; `near`
  on both platforms). Every part is saved as it lands, so what was fetched to read now is the
  offline copy, and a download cut short goes on with what is missing.
- **A part is named by its content**, so it is never fetched twice: a later copy brings only
  the parts whose name is new. If the work changes during a download the Worker answers `404`
  for a part it no longer has, and the device reads the list again and keeps what still counts.
- **What shows meanwhile.** A first tafsir is read as it arrives. A translation shows only
  when all of it is here, so two translators are never mixed on a page, and a newer copy
  replaces the old one in one step.
- **Why through our Worker.** QF allows an offline copy through Content Sync alone, not from its
  regular API, and allows an app's own backend to hold that copy and serve its devices as long as they
  refresh from it at least every seven days when connected.
- **One repository for all.** `QfTextRepository` (web `QfTextCache`) downloads, retries and
  reports `TextStatus`; `TafsirRepository` and `TranslationRepository` read their rows.
- **Its own file.** `noBackupFilesDir/qf-tafsir-cache.db` and `qf-translation-<id>-cache.db` on
  Android (`TextStore`), IndexedDB `beautiful-quran-qf-tafsir-v1` and
  `beautiful-quran-qf-translation-<id>-v1` on web (tafsirs after the first add their id). It waits
  for the reader's words to settle first, so it never holds the entrance.
- **Size.** Ibn Kathir is about 3.6 MB compressed and 12.6 MB of text, Ma'arif
  al-Quran 4 and 11.6, Tazkirul Quran 0.7 and 2.1. A translation is under 1 MB of text.
- **Age.** It refreshes at day six like the words. It has no non-Content-Sync
  rows, so an overdue copy stays readable offline until the next sync.
- **Purge.** Confirmed QF access rejection of the words, or of the work itself, removes it. A
  refusal of one of these alone removes only that one: the Worker never lets it reach the
  revocation latch that empties every reader's Mushaf.
- **Credit.** The source is named on every passage and in Acknowledgements.
- Rows name a verse range (`start_verse_id`..`end_verse_id`); rows with no text
  belong to a passage held by another verse and are skipped. A translation's rows are one
  verse each. Its footnotes are not shown, so their numbers are taken out, and a space the
  source lost between two clauses is put back (`translationText`).
- **`Ayah.translation` stays Saheeh International.** The English Mushaf's pages, the word
  alignment, the pause after a verse and Home search are bound to it. The reader's choice
  is `Ayah.rendering`: under the verses, on the tafsir page, in shares and bookmarks, and
  found by search within a surah.

## English of another reading

A reciter who does not recite Hafs says some words that mean something else. For
those the Worker serves `GET /api/readings/duri/1`..`4`:

- `worker/src/duriEnglish.mjs` is the list, placed by hand: which words of which
  Qira'at API phrase belong to which of our word slots. It holds places and a hash
  of each phrase, none of QF's words. An edited phrase no longer matches its hash
  and its slots go back to the usual English until someone looks again.
- `worker/src/readings.mjs` asks QF for the chapters of one part
  (`qiraat/matrix/by_chapter`) and returns `[surah, ayah, position, english]` rows.
  Each Worker instance remembers an answer for an hour.
- It uses its own token, with the scope `qiraat.read`. A refusal there never
  reaches the revocation latch below, so it cannot empty anyone's Mushaf.
- The apps ask only when such a reciter is chosen, and keep the answer apart from
  the Mushaf (`noBackupFilesDir/qf-readings`, `localStorage`). It is renewed from
  day six, deleted after day seven, and deleted at once on a refusal or a revocation.
  Without it the reader shows the usual English.

To add a word, find the phrase and its reading id in the API, count its words from
0, and take `phraseHash` of the whole phrase.

## Implemented compliance controls

- [x] Production QF client credentials are stored only as Cloudflare secrets.
- [x] Clients contain only the public Worker URL and never receive an OAuth
  access token, client ID, or client secret.
- [x] Only the read-only `content` and `qiraat.read` scopes and a fixed endpoint
  allowlist are used; there is no QF user login or user-data scope.
- [x] QF content is displayed only in the reader and is not sold, sublicensed,
  exposed as raw data, indexed, used for advertising, or used to train models.
- [x] `quran.db`, the APK, Git source, and the Pages artifact contain no QF word
  gloss, transliteration, QCF glyph, QCF page/line, span, ayah-page values or tafsir.
- [x] Android stores QF rows in `noBackupFilesDir/qf-content-cache.db`; web uses
  IndexedDB. Neither cache is committed or included in a release artifact.
- [x] Content Sync checkpoints, idempotent mutations, relative paths, snapshot
  replacement, transaction rollback, invalidation, and resync are implemented.
- [x] Explicit QF access rejection is propagated as a cache-purge signal; both
  clients delete all retained QF rows and the checkpoint immediately.
- [x] The six-day refresh and seven-day withholding/purge behavior is automatic.
- [x] Public Privacy Policy and Terms identify QF and the Cloudflare processor.
- [x] Worker and client tests verify allowlists, secret non-disclosure, token
  retry, API-call accounting, offline behavior, atomic rollback, topology, and
  QCF glyph-run integrity.

## Release and maintenance checklist

- [ ] Merge the Worker/client change and verify the stable Production Worker
  returns `{"ok":true,"environment":"production"}`.
- [x] On a 192 MB-heap clean Android emulator, complete one live Production
  bootstrap, validate 77,429 words / 6,236 verses / 604 pages, open the reader,
  then process-cold relaunch in 1.4 seconds with zero API calls.
- [ ] Repeat the clean-bootstrap and relaunch check in a clean browser profile.
  Evidence so far (2026-09-07): the production web client module was driven
  end to end against the deployed Worker with the Pages `Origin` header — clean
  bootstrap validated 77,429 words / 6,236 verses / 604 pages in 9 calls, and a
  cold relaunch read the checkpoint with 0 calls. This needed a web mapper fix
  (untranslated QF rows outside the reader alignment are now skipped, matching
  Android's long-standing behavior). The literal Pages-origin browser pass still
  wants a post-merge run: localhost can never clear the Worker's origin gate.
- [x] Force an Android refresh and confirm the stored checkpoint is used,
  unchanged content remains readable, and the call counter reports six.
- [ ] Force a browser refresh and confirm the stored checkpoint is used,
  unchanged content remains readable, and the call counter reports six.
  Evidence so far (2026-09-07): same harness as above — forced refresh of
  unchanged content used 6 calls with the checkpoint intact. Same Pages-origin
  caveat as the browser bootstrap item.
- [ ] Watch QF's update/deprecation notices and migrate within the announced
  window. Re-run the full-corpus mapper whenever resource schemas change.
- [ ] Rotate the Cloudflare secret immediately after any suspected exposure and
  update the Worker without recording the value in an issue, log, or screenshot.
- [ ] On voluntary termination, deploy the revocation response before disabling
  the Worker so installed clients purge their QF caches; access rejection from
  QF already triggers the same immediate purge automatically.
- [ ] Retain architecture and redacted operational evidence needed for a QF
  compliance audit; report any suspected API security incident within 24 hours.

## Runtime repeat timing (older app versions)

The current Android and web apps bundle our own timings for all voices and never
call `/api/timings`. This section, the backend and `tools/sync_qf_timings.py`
serve versions installed before that switch, and can be retired with them.
Those versions hold 2:72 in 11 words, one of them broken in two, so this private
build keeps the split (`split_2_72` in `build_db.py`); the shipped text has 10.

App IDs `1,2,3,4,5,7` correspond to QF chapter-recitation IDs `7,6,2,9,3,5`.
Each device downloads a complete reciter through `/api/timings/<appReciterId>`.
The response contains schema/reciter/audio identity, the `everyayah-ms` clock,
assembled source hash, native snapshot sequence and last successful source-sync
time, normalizer fingerprint, ordered occurrences, audio onsets, explicit withheld
verse keys, and a SHA-256 of compact JSON `{rows,withheldVerseKeys}`.
Clients validate the complete 6,236-verse contract before atomic publication;
they never clean or repair source timings.

The backend maintains each native source daily using an independent opaque
Content Sync checkpoint. It follows native pages, obtains a full replacement for
any row/snapshot change or rejected checkpoint, and advances only after storage
succeeds. The source copy and accepted canonical view are separate. A changed
source returns `503 qf_timing_review_required` until the maintainer completes
normalization and acoustic review. Successful unchanged incremental checks
advance source freshness with the same canonical revision. A full snapshot after
invalidation or checkpoint recovery still needs the maintenance command, even
when its assembled timing content is unchanged. Provider outages retain the previous
permitted copy without inventing a successful check.

SQLite-backed Durable Object control state serializes checkpoints, accepted
manifests, tombstones, and global revocation. KV holds only large immutable
source/view payloads; its eventual consistency never decides access or freshness.
Every accepted manifest names its exact current source and content revision.
An overtaken publication fails with 409. Source refreshes and streamed responses
are fenced against concurrent withdrawal or access rejection.

Timing copies refresh after six days. A first online download is required;
afterward they remain available through outages beyond seven days. Resource
withdrawal returns `410 qf_timing_resource_deleted` and removes that voice.
`403 qf_access_revoked` purges all QF timing and word/QCF copies. Android keeps
timings in `noBackupFilesDir`; web uses a separate IndexedDB store. Accepted
generation changes invalidate active reader preparations and Lab defaults.
Ink Lab also purges affected timing windows, candidate traces, and recording
analysis, including while hidden; in-flight analysis cannot publish an older
generation. Decoded recitation audio and timing-independent voice references
remain cached.
The Worker emits the purge signal only for confirmed credential rejection,
a content 401 after token retry, or QF's documented authorization-error JSON.
Throttling and edge blocks return a temporary failure. Sync checkpoint errors
retain HTTP 400/404 and `410 resync_required` so word/QCF clients can recover by bootstrapping;
snapshot and supplement failures do not trigger that recovery.

Release assets exclude all 37,411 QF timing rows;
`data/qf-timing-transition.json` pins their digest and that of the corpus shipped. The original v65 database remains a private
review reference. It is never uploaded as a runtime resource or release asset.

The normalized runtime packs retain 312 complete rows from that legacy-derived
v65 reference where a new candidate is ambiguous or conflicts with a reviewed
correction. These values are previous baseline corrections, rather than a claim
that every returned boundary is identical to the current authenticated source.
Current source checkpoints remain maintained, and withdrawal/revocation applies
to these retained corrections just as it does to the rest of each timing cache.

### Maintain and publish reviewed views

`tools/sync_qf_timings.py` requests a native refresh, downloads private snapshots,
runs the existing canonical pipeline into a private database, validates the full
timing clock/coverage, and exports immutable view payloads. `--publish` uploads
the payloads before accepting exact-source manifests. Keep the work directory
outside the checkout with mode 0700 and the maintenance key file at mode 0600.
The key permits only timing maintenance; QF credentials stay in Cloudflare.

`--publish` uploads with a Cloudflare API token saved once at
`~/.config/beautiful-quran/cloudflare-api-token` (mode 0600, beside the
maintenance key; `--cloudflare-token-file` or `CLOUDFLARE_API_TOKEN` override
it). Create it from the **Edit Cloudflare Workers** template: a read-only token
lists KV but fails on the bulk put. Wrangler's OAuth login is not used because it
expires and cannot refresh without a browser. The command checks the token before
the build, so a missing one fails in seconds.

```bash
python3 tools/sync_qf_timings.py \
  --key-file ~/.config/beautiful-quran/timing-maintenance.key \
  --work-dir ~/.local/share/beautiful-quran/timings/runtime \
  --timing-baseline /path/to/private/reviewed-v65.db \
  --source-cache /path/to/existing/tools/.cache \
  --wrangler /path/to/installed/wrangler/bin/wrangler.js \
  --publish
```

Unknown assembled source hashes fail closed. Review and pin their complete
canonical delta with two independent acoustic models before publication;
rejected/ambiguous candidates retain exact reviewed baseline rows. Independent
voices added after the reviewed baseline (the own-aligned reciters, 20 onward)
are not compared with it: they are never runtime-published, and the release
database's delta gate reviews them. Until December 2026 they made this command
fail on the first such row; every voice the baseline holds is still reviewed. No raw timing
snapshot, canonical pack, opaque checkpoint, maintenance key, or QF credential
belongs in Git or release artifacts. The
[transition report](QF_TIMING_PARITY.md) and source-profile ledger contain only
hashes, verse identities, and review metadata.

Review holds emit metadata-only `qf_timing_review_required` Worker logs when
they begin and on maintenance checks after 24 hours. The pending age survives
Worker restarts and clears on accepted publication. The operator target is to
run the maintenance command within 24 hours; a changed source needs acoustic
review before it can publish, so this is an operational target, not a guaranteed
turnaround. If content hashes are unchanged, the existing pinned pipeline and
ledger allow the command to re-accept it without a new acoustic review. Ordinary
provider outages and unconfirmed edge errors preserve caches; only confirmed
QF authorization rejection triggers the destructive shared revocation latch.

The v65 reference is the baseline for this first transition. For a later source
transition, retain the latest accepted private database and rebase the source
profile and acoustic ledger onto that generation before publishing. Keep each
accepted database, source snapshot, and review summary together outside Git.

Resource deletion remains tombstoned until a reviewed replacement is accepted.
Shared access rejection latches revocation and purges the private source/view
store; scheduled cleanup retries removal of uploads that KV exposes late. After
QF access has been restored, the operator can add `--regrant` to the maintenance
command. Recovery refuses to proceed while a purge is incomplete, then requires
fresh native sources and reviewed packs. Recovery is never automatic.

### Rendering assets

The Developer Terms updated 2026-10-04 separately permit integrated app
caching or bundling of font files and Mushaf images obtained through QF APIs
or documented CDN URLs, with an active Developer Console account and QF
credit. Content Sync itself supplies neither font files nor images. Check the
asset's source and these conditions rather than treating the timing dataset
and rendering assets as one permission question.

Written permission to redistribute a prepackaged legacy timing dataset has not
been obtained. The runtime transition removes that dataset from release assets.
