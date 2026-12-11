# Staged import of an Android Wi-Fi envelope

**Proposed implementation, 2026-12-09.** This is the receiver design for [phase 2](WIFI-SYNC-NEXT-GENERATION.md). The implementation checkpoints below record which collections use staged reads. The first rollout targets canonical Android Wi-Fi full exchange in both directions. File restore, selective import, Desktop compatibility and export retain their respective owners.

## First data families

Start with `orientationAssessmentRevisions` and `orientationAssessments` together. They exercise a forward reference, embedded assessment JSON, semantic validation, a local freshness comparison and a post-write check. Both 8 December backup/recovery files examined had the following shape. Sizes below are per file, measured by compact UTF-8 serialization of individual rows, excluding separators.

| Collection | Rows | Sum of row bytes | Largest row |
| --- | ---: | ---: | ---: |
| Assessment revisions | 4,825 | 3,196,076 | 1,634 |
| Current assessments | 4,652 | 2,524,467 | 1,316 |

An indexed SQLite lookup found a revision with the matching owner for every current assessment in both files, and no repeated revision IDs. This checks the proposed lookup against real data. It does not establish semantic equality, a heap saving, or the maximum supported row size. The [Orientation domain contract](../../architecture/orientation-workspace-refactor/DOMAIN-CONTRACT.md) and existing validators remain authoritative.

## Storage and ownership

1. Receive the existing size-limited wire file in private cache. Close the writer and retain the same immutable file until the merge finishes. Allocate a private SQLite index for this import session only. Neither file belongs to the live Room schema or to a backup. Stage metadata is `SEMANTIC_NOT_HIERARCHY`; no domain identity or hierarchy authority moves.
2. Index fields by decoded wire name and record their presence, JSON type and count so absent, null and empty retain their current meanings. Index array elements by `(field, ordinal)` and half-open byte offsets into the original UTF-8 file. Use 64-bit offsets. Keep only the scalar projections required for joins, such as revision ID, owner, current revision reference and ordinal. Index lookup keys separately. Retain duplicates and wire order until the responsible domain rule decides their meaning. Primary-key replacement during staging could hide a conflict.
3. Bound the wire file, record and token bytes, nesting depth, field and row counts, total index space, and each decode/write batch in both rows and bytes. Check span lengths before calling Gson or decoding an embedded JSON string. Bounds also cover unrecognized fields, singleton objects and property names. Avoid storing complete records in Android SQLite cursor cells. Choose rollout limits using actual supported payloads, including large single notes, and fixtures at each limit. The two measured row maxima are unsuitable as production limits.
4. Build and seal the index before live writes. Keep one owner for the spool, index and open cursors. Release them on success, failure and cancellation. On restart reclaim abandoned sessions without touching active transfers. Account for simultaneous spools, SQLite journals and scratch space together, reserve space for the live Room journal, and handle disk-full at every write. A partially built index is disposable. No Android Room connection needs an attached staging database.

## Reading and validating

- Frame values from the raw byte stream with a bounded buffer. Offsets exclude enclosing separators and whitespace. Respect JSON string escapes, multibyte UTF-8, and buffer boundaries. The framer locates spans; the existing codecs and admission rules interpret them. Require complete, well-formed input and end of document. Process sequential passes or indexed lookups; never rescan the envelope for each referenced ID.
- Preserve raw admission before decoding defaults. Cover duplicate bundle fields, the two version aliases, conversion marker/base and history in any order, the complete Day Themes group, assignment documents, stable record guards and nested legacy recurrence markers, including those in unknown fields. Use the existing non-envelope resolver only where it is allowed today. A malformed canonical envelope or a resource-limit failure is final for that transfer.
- Give the merge a source that exposes field presence, ordered records and bounded lookups. For the first rollout, field ownership is explicit: only the two selected collections come from the staged reader. Remaining collections may still use a DTO decoded while skipping those two arrays. Never hand that partial DTO to an old whole-bundle validator or writer as though the arrays were absent or empty. Route presence, emptiness checks and all consumers of those families through the source first. Avoid a temporary second full decode for comparison in production.
- First validate incoming closure using the incoming records alone wherever the existing validator requires an endpoint in the payload. For each current assessment, find the revision it names and check its owner, evaluation state and every axis value and origin with the shared semantic rules. Use the existing assessment codec for embedded revision JSON. Validate each revision against the historical kind established by conversion evidence or the current kind, as appropriate. A local revision cannot fill a hole in required wire closure. Reuse shared value predicates in the in-memory and staged paths, with parity tests for error codes and duplicate handling. Preserve the existing distinction between a lookup that selects the last record and one requiring exactly one.

## Atomic promotion

The staged canonical import owns one outer Room transaction. Today `MergeLocalDataSourceImpl.applySnapshotBundle` wraps the whole apply only for particular Planning or tombstone inputs, and `MergeRepository.applyServerChanges` prepares canonical state on either side. Do not compose independently committed family imports.

1. Perform wire-only checks before taking the live writer. Inside the live transaction run required preparation, read local candidates, apply winners, reconcile, and validate the resulting local graph. Keep preparation and post-merge preparation in their existing relative order. Audit their writes and non-database side effects before enabling this route; defer externally visible side effects until commit. A concurrent local edit between staging and promotion must participate in the winner comparison.
2. Read candidate local rows in bounded key batches. Preserve the current compare-by-version-then-updatedAt rule, including the same-version tombstone guard for current assessments and the existing revision rule. Preserve comparisons against the **original local candidate** if an incoming ID repeats across batches; an earlier page written by this transfer must not silently become the new baseline. Keep the existing write order of revisions, scoring overrides and current assessments.
3. Page the affected scoring and conversion closure checks, including the established-state path in `CanonicalScoringAuthorityActivator`. Retain all current checks on CUT_OVER mappings, including deleted or wrong-owner current revisions, and validate untouched mappings wherever the current contract requires it. A late conflict must roll back every family, bootstrap change and projection in this transaction. No HTTP wait inside the transaction or local merge admission slot.
4. Preserve the incoming POST's cancellation boundary during apply. A cancelled GET-side merge must finish with either a committed transaction or a rollback. Discard partial staging before promotion. Report success only after commit. A lost response after commit is ambiguous for existing peers.

## Receipts require a protocol change

Ship staged decoding on the current envelope independently of replay receipts. Today's server access key authorizes access to the receiver. An IP address or a sender-supplied ID under that shared key cannot establish which paired device sent a transfer.

For a negotiated protocol, bind the sender identity to a pairing credential, assign a database generation and freeze the exact outbound file, transfer ID and digest across retries. In the same live transaction as promotion, enforce uniqueness on authenticated sender, sender generation and transfer ID and store the digest and committed result. A matching retry returns that result. A different digest for the same key fails. Scope receipts to the receiving database generation and reset that generation on restore or replacement. Agree a retry horizon or checkpoint floor before pruning receipts or frozen outbound files; an expired retry must renegotiate a full baseline. Treat each import direction of the round trip separately. Lost acknowledgements, simultaneous retries, and restored sender/receiver databases need protocol tests before advertising this capability.

## Delivery gates

| Slice | Deliverable and check |
| --- | --- |
| 1. Bounded envelope framing | In the sync module add a byte-span reader with injectable limits and a callback sink. Start with synthetic fixtures matching `WifiSnapshotEnvelopeReaderTest`. Check exact extracted bytes, multibyte text, escapes across buffer boundaries, nested unknown fields, trailing or truncated data, and limits at and one past each boundary. Stream a large array into a counting sink without retaining all offsets in memory. Leave production routing untouched. |
| 2. Session index and admission | Stream spans into private SQLite, seal, reopen read-only and perform indexed lookups across pages. Compare existing and new wire admission on late markers, null/empty fields, aliases, malformed conversions and legacy markers. Test low disk, cancellation, concurrent sessions and abandoned files. |
| 3. First live promotion | Move both assessment families and their consumers together. Compare resulting rows, revisions, tombstones and rejection outcomes on separate identical Room databases. Test shuffled fields, cross-page references and duplicates, historical kind, a concurrent local edit, scoring activation and a late invalid reference after other writes. Verify complete rollback and successful retry. Exercise both GET-side and POST-side imports. |
| 4. Measure and extend | Repeat the same workload on A1 and A2 in both roles. Record build, rows, spool/index size, maximum decoded batch bytes, elapsed time and sampled process heap per phase. Scale selected collections separately from the rest and check that their maximum resident batch stays flat. Treat total process heap as a sample, not proof of bounded allocation. Inventory every remaining DTO collection, full-table validation and export read before claiming a whole-exchange bound. |

The first three slices need no live database migration for staging. A durable receipt does require live schema and pairing work. Track it separately from the first on-device memory comparison.

### Framing checkpoint

Commit 8d0872c69 adds an isolated streaming byte framer for canonical
envelope arrays. It reports half-open byte spans through a callback and
enforces configurable limits on values, strings, nesting, fields and rows.
It checks JSON structure, escapes, trailing content and UTF-8 string bytes.
The production import still uses its current reader. Focused sync JVM tests
passed in GitHub Actions run 48323761136, including multibyte offsets,
escaped field names, boundaries, malformed input and 10,000 callback rows.
The next slice must index field presence and row spans, then compare admission
with the current envelope reader before activating staged import.

### Session index checkpoint

The experimental receiver frames the immutable spool into a per-import SQLite
database. Each field stores its leading JSON token, byte range and row count.
Rows are paged in wire order. A secondary index supports nonunique owner IDs
for current assessments and revision IDs for history. The caller can retrieve
all matches and inspect their original bytes. Wire admission shares the current
reader's conversion, Day Theme and legacy recurrence checks. The index reaches
its consumer after admission, close and read-only reopen. Domain validation is
still required before any future promotion.

The index uses a default 32 MiB page quota. Its disposable writer uses a single
transaction with journaling off. A directory lease covers its full lifetime and
space admission includes active leases and 16 MiB of free disk headroom.
Session cleanup covers cancellation, build failure and abandoned directories on
the next admission. The wire spool has its own owner.

The two December 8 fixtures exceed the original framing limit of 200,000 object
members. The experimental limits now admit up to four million members per file
and 65,536 nodes per individual value. The 128 MiB wire cap still applies.
Production routing and on-device measurements belong to the promotion gate.

### Promotion of assessments and revision history

Canonical Wi-Fi GET-side imports and POSTs carrying an assessment array now
prepare a sealed index. The decoder exposes both collections as read-only,
spool-backed lists inside the import session. Other fields use the existing
DTO decoder. List presence and size remain available, including empty arrays.
The semantic validator scans current and revision rows and uses indexed
lookups for referenced revisions. Current rows resolve the last matching
wire revision. Historical conversion evidence requires exactly one match.

Before writing either family, the merge compares pages of 64 incoming
freshness projections with local candidates and records winning wire ordinals
in a bit set. It replays those winners in order inside the live Room writer.
This preserves the comparison baseline for duplicate IDs across pages. Local
conversion closure walks stored rows by primary key. Scoring checks read the
current assessment and revision for each applicable mapping.

The outer transaction includes preparation, merge and final checks. Bootstrap
operations called by its writer can enter nested Room transactions without
waiting for a mutex held by a competing bootstrap waiting for Room. Day runtime
preferences live in DataStore and apply after the Room commit. A failure in
that final operation may require a retry after database changes have committed.

Remaining memory consumers include other DTO collections, cold bootstrap of a
previously uninitialized orientation database, and full export. Compare A1 and
A2 with both phones on the new build, using the same data and both initiator
directions. Record decode and merge times, peak sampled heap and outcome.

Verification on c239187a7 passed all 38 focused app-prod tests. The Room
comparison covers duplicates across pages, late rollback after observing
writes, missing incoming revision closure, retry, and both HTTP import roles
at the file-service boundary. [CI run](https://github.com/phoenixway/forwardapp-android/actions/runs/48432727859)

### Physical measurements on 2026-12-10

Both manual round trips succeeded on build 61174150. A1 (Xiaomi) initiated
one exchange in 138.7 s. A2 (OSCAL) initiated the other in 148.0 s.

| Receiver and role | Decode seconds / MiB | Merge seconds / MiB |
| --- | ---: | ---: |
| A1 initiator | 3.03 / 135.8 | 45.10 / 138.8 |
| A2 responding to A1 | 3.57 / 125.8 | 78.32 / 131.8 |
| A2 initiator | 3.80 / 141.7 | 81.34 / 150.4 |
| A1 responding to A2 | 3.56 / 130.1 | 47.36 / 140.3 |

The prior build 61131383 has a comparable A1-initiated run only. It took
139.7 s total. A1 decode and merge peaks were 119.4 and 149.2 MiB, and A2
peaks were 140.2 and 131.5 MiB. A1 merge took 48.19 s and A2 merge 74.95 s.
The new run reduced A1 merge and A2 decode peaks. A1 decode peaked higher,
A2 merge peaked slightly higher, and round-trip time was similar.

The write substage used 36–66 s per import and projection/validation used
9–15 s. The write timing includes more than database insertion. Use finer
timings to locate the cost before optimizing the two assessment families or
staging another collection. These are process heap samples from actual sync
reports. The reports do not establish whether bootstrap ran or whether the
datasets were identical.

The diagnostics report now includes `mergeOperationMillis` and `mergeCounts`.
Operation timers distinguish orientation validation, freshness, revision
and current assessment replay, Day tasks, Planning, hierarchy admission,
Workspace refresh, scoring and conversion closure. Timers can nest.
For example, orientation validation also contributes to orientation payload
time. The broad merge step durations remain available. Counts describe
incoming rows, completed freshness lookup batches and winning wire rows,
including repeated IDs. Winner counts describe the merge plan even if the
transaction later rolls back.

### Operation measurements on build 61219167

Both exchanges succeeded on 2026-12-10. A1 initiated in 146.46 s, and A2 in
144.26 s. Backlog merge occupied 28.61–28.81 s on A1 and 50.72–50.89 s on A2,
or 74–81% of the write substage. Orientation payload processing took
4.49–7.21 s. Each import had 4,654–4,655 current assessments and 4,827–4,828
revision rows. It ran 149 freshness lookup batches. Three imports selected
no assessment or revision rows to write. The remaining import selected one
row from each collection and took 0.71 s for their combined replay.

The BACKLOG target validator was reading the entire Orientation table for
each live Orientation placement. Use the existing primary-key lookup for
this presence check. Repeat the two directions to measure the effect.

### Backlog lookup verification on build 61225239

Both directions completed successfully. Current and historical assessment row
counts were 4,655 and 4,828 in all four imports, with no assessment winners.

| Measurement | Build 61219167 | Build 61225239 |
| --- | ---: | ---: |
| A1-initiated round trip | 146.46 s | 64.60 s |
| A2-initiated round trip | 144.26 s | 67.57 s |
| A1 Workspace backlog merge | 28.61–28.81 s | 0.31–0.37 s |
| A2 Workspace backlog merge | 50.72–50.89 s | 0.38–0.48 s |
| A1 merge | 47.91–48.25 s | 18.52–18.97 s |
| A2 merge | 77.74–79.92 s | 27.59–30.50 s |

The longest remaining merge substage was projection and validation. It
took 9.2–9.3 s on A1 and 14.4–15.4 s on A2. Each merge also spent 3.5–5.4 s
validating incoming Orientation data. The maximum measured Java heap across
the four imports' decode and merge phases fell from 144.2 to 142.0 MiB.
These are sampled process peaks for two manual exchanges per build.

### Projection measurements on build 61232566

Both manual exchanges initiated by A1 on 2026-12-10 succeeded. The second
exchange followed the planned single Orientation rename. Diagnostics record
the exchange outcome and timings. Verify the name separately on A2.

| Measurement | Before the rename | After the rename |
| --- | ---: | ---: |
| A1 round trip | 66.72 s | 62.84 s |
| A1 tag association repair | 6.77 s | 6.68 s |
| A2 tag association repair | 11.74 s | 11.43 s |

Tag association repair took 75–78% of projection and validation and ran for
nearly the same time in both exchanges. `TagAssociationHandler.repairAllAssociations`
deletes all Goal association links, recomputes links for each visible Goal,
and rebuilds the Inbox association cache. Profile or compare these two
operations separately before deciding how much to optimize. Preserve
recovery of stale links and validate edits to Goal/Inbox hashtags and changes
to the effective tag owners, including reserved System Workspaces.

### A1 after the tag association change

On build 61251641, A1 recorded two successful manual round trips of 46.33 s
and 43.92 s. Its tag association repair took 601 ms and 559 ms respectively,
compared with 6.77 s and 6.68 s in the preceding A1 report. The current
exchange still processes a full snapshot in each direction. These measurements
cover A1 only. A2 timings and visual hashtag routing remain unverified.
