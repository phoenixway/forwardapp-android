# Next-generation Android Wi-Fi sync

Status **PROPOSED**. This is a working plan for the next generation of sync. The current backup, restore, merge and Planning contracts remain authoritative until each replacement passes its acceptance gate.

## Incident and baseline

On 2026-11-28 and 2026-12-07, A1 exhausted its 256 MiB Java heap during synchronization. The two devices' full JSON backups were about 17–18 MB on disk. The logs confirm heap exhaustion. They do not identify the largest allocation or the peak for a successful exchange. The separately observed Day Theme carry conflict is covered by the [same-day Planning merge contract](ANDROID-SAME-DAY-PLANNING-MERGE.md).

The current Android peer exchange downloads a full backup, merges it, then sends the merged full state back. The process-local coordinator serializes outgoing exchanges. Incoming export and import handlers can still run alongside the outgoing work. See [current sync lifecycle and diagnostics](SYNC-DIAGNOSTICS.md).

The code review identified these sources of memory pressure:

- `MergeRepository.applyServerChanges` builds full local snapshots before and after merging for diagnostic logging. The loader also runs bootstrap and cutover prerequisites.
- Android envelope decoding in `SyncFileService` can invoke the Desktop resolver even when the Android backup will be selected. `SubjectConversionSnapshotAdapter` builds a complete JSON tree on read and write.
- Wi-Fi handlers hold full request or response strings. The exporter assembles a full `SnapshotBundle`; the merger can hold the decoded bundle and indexes of local records at the same time.
- The timestamp `deltaSince` path still reads the full local snapshot. The manual push dirty acknowledgement is global and cannot represent delivery to each peer.

## Constraints

- Keep the existing database and canonical domain owners. This plan changes transport and resource handling. Cursors, session metadata and receipts are `SEMANTIC_NOT_HIERARCHY`.
- Preserve existing identity, conflict, deletion, recurrence and cross-table reference rules. An incomplete or rejected exchange leaves the live database unchanged. A successful acknowledgement means the receiver committed the data.
- Keep backup/restore and Wi-Fi sync compatible during rollout. Negotiate protocol support before using new endpoints. Keep file export and selective import behavior under their existing contracts.
- Keep keys, payload content and record IDs out of portable diagnostics for this feature. Track phase, duration, byte and row counts, memory samples and safe failure codes. Use private files, enforce size and storage limits, and clean up on cancellation or process restart.

## 1. Reduce allocations in the existing exchange

1. Extract the required initialization from the full-snapshot reads around merge. Keep the existing bootstrap and cutover prerequisites in their proper order. Replace those two reads with bounded counts and timings.
2. Dispatch recognized canonical Android envelopes before trying Desktop compatibility decoding. Keep the raw-field, legacy recurrence and conversion guards. Measure what the remaining tree adapter costs before changing it.
3. Share admission for memory-intensive local stages across incoming and outgoing requests. Release it before waiting for a remote request or acknowledgement. An outbound coordinator may own an exchange across requests, but it must never hold the local memory slot across those waits. Verify cancellation and simultaneous A → B and B → A.

**Exit gate.** Existing Wi-Fi peers interoperate using the same JSON format. Targeted tests cover import routing, preserved guards, bootstrap ordering and simultaneous requests. Capture comparable heap samples on A1 with the same workload before and after the change. This phase reduces peak memory without establishing a general memory bound.

### Implementation checkpoint

Commit `403198905` removes diagnostic snapshot reads, directly dispatches
canonical Android envelopes, and serializes local Wi-Fi snapshot work across
incoming requests and outgoing full exchange. The server receives HTTP bodies
and sends responses outside that admission boundary. The protocol still uses
full JSON strings on the wire. The tree adapter and bounded streaming remain
in scope for the next slice.

The focused import, merge, exchange and carry-conflict tests passed in
[GitHub Actions run 48033308404](https://github.com/phoenixway/forwardapp-android/actions/runs/48033308404).
A1 peak heap measurement and simultaneous exchange on physical devices are pending.

## 2. Make the full exchange memory-bounded

1. Under a coherent database read snapshot, export tables in deterministic, bounded key batches into a private transfer file. Close the database transaction before starting network transmission. Serve the immutable file as a stream. The file or staged manifest records the format, sizes and integrity checks.
2. Stream incoming data through a bounded reader or private spool. Replace the whole-tree conversion adapter on the new path while preserving marker/base presence and conversion validation. Enforce limits on decoded bytes, individual records, total records and staging space before promotion. A streamed HTTP response alone does not bound memory if decoding or merge still builds an entire snapshot.
3. Validate the prospective graph using staged queries and bounded reads, including dependencies that refer to stored rows or arrive later in the same transfer. Apply all accepted changes to live tables in one Room transaction. Bound working sets in both validation and promotion. Reject unsupported formats, invalid identities and incompatible revisions before committing anything.
4. Store the receiver's committed transfer receipt atomically with the merge. Key it by authenticated peer, sender database generation and transfer ID, and bind it to the payload identity. A retry with the same ID and payload returns the stored receipt. Reuse of the ID with different data is rejected. Cancellation or process death discards incomplete staging or leaves it eligible for bounded cleanup.

**Exit gate.** Two upgraded devices complete a first exchange with the observed 17–18 MB fixture and a larger synthetic fixture. A1 stays within its 256 MiB heap with measured headroom. Verify simultaneous starts, corrupt and truncated transfers, cancellation, low disk space, process death, and lost acknowledgement after commit. Compare the resulting canonical records and tombstones against the existing merge contract. Validate legacy peer behavior separately.

### Streaming transport checkpoint

The existing full Wi-Fi GET and POST now stream JSON through private cache
files and cap each transfer at 128 MiB. Requests retain the existing
authentication and wire format. The exchange removes partial and completed
spools when their owner finishes and reclaims stale spools on subsequent
allocation. The writer emits semantic conversion markers without a full JSON
tree. Canonical Wi-Fi input checks raw shape and conversion metadata record by
record, then decodes directly from the file into the canonical DTO. Legacy
non-envelope input retains its compatibility resolver.

At this checkpoint the database exporter still built a complete snapshot and
merge held the decoded DTO and local indexes. SQL-backed staging, a measured memory
bound and atomic transfer receipts remain open. Incremental delivery depends
on that work.

Host checks passed for the wire and conversion guards
([48080709133](https://github.com/phoenixway/forwardapp-android/actions/runs/48080709133))
and for actual HTTP transport, spool cleanup, import and application merge
([48081135845](https://github.com/phoenixway/forwardapp-android/actions/runs/48081135845)).
Physical two-device interoperability and heap measurements are pending.

### Day occurrence merge checkpoint

For tasks and priorities, Room now looks up recurrence aliases and priority
revisions using projections for the incoming keys. Task writes load the
matching local records in batches of up to 200 IDs. Both families write in
batches within the existing merge transaction. Goal and activity references
are checked by ID, including retained tombstones. Recurrence alias filtering,
cross-zone rejection, and Realizes revision checks still apply.

These changes shrink the local working set for two collections. The incoming
snapshot, Day theme reconciliation and other merge collections still use their
existing in-memory paths. The export, SQL-backed staging and transfer receipt
work remain open.

On the host, 17 Room tests passed, including a conflict in a second task batch
that rolls back earlier task and priority batches, followed by a successful
retry ([48084275672](https://github.com/phoenixway/forwardapp-android/actions/runs/48084275672),
Room XML reports). The seven legacy remap and Context log scenarios passed
after moving their fixture from mocked transactions to Room
([48086855886](https://github.com/phoenixway/forwardapp-android/actions/runs/48086855886)).
Peak heap on A1 remains unmeasured.

### Day export checkpoint

Full Wi-Fi GET and return POST use the same paged writer. Day plans, tasks and
priorities are read by primary key in pages of up to 100 rows, including
tombstones. These pages and the rest of the snapshot are read in one Room
transaction. The transaction ends before the server or client starts
transmitting the private file. Rows use the existing canonical mappers, and
the envelope retains the existing conversion-generation marker and base
version. File backups, restore input and the timestamp delta keep their
existing paths.

The three Day arrays no longer need to be materialized in an export DTO.
Other full-export collections still use the existing in-memory builder.
The paged export's parity with the previous envelope, backup readers and
the HTTP transfer passed in [48130632978](https://github.com/phoenixway/forwardapp-android/actions/runs/48130632978).
The full exchange memory bound remains open. On 2026-12-09, A1 completed a
manual exchange using version 4.0.1.61111934-exp. The external
`dumpsys meminfo` samples showed a highest Dalvik Heap Alloc of 78.1 MiB at
14:35:50, just before the logged start of the return export. The sampled
peak has no precise phase attribution and is not directly comparable to the
new in-app sampler. Repeat the exchange in both directions with the same data
and compare the per-phase durations and samples before selecting the next
optimization.

### Import profiling checkpoint

One physical run on build 61131383 on both phones took 139.7 seconds on the
A1 initiator. Merge took 48.2 seconds on A1 and 75.0 seconds on A2. The
highest sampled process Java heap was 149.2 MiB during merge on A1 and
140.2 MiB during decode on A2. The paired reports contain one round trip
initiated by A1. Repeat with A2 as initiator before comparing either phone
across both roles.

Diagnostics split merge into preparation, validation and planning, Room
writes, projection and relationship checks, recurrence reconciliation, and
post-merge preparation. Merge reconciliation now discovers the days for
incoming task series with an ID projection and reads only live recurring
tasks for each affected day. The decoded input and the broader merge still
use the existing SnapshotBundle path. This work measures where the cost
lands and conserves memory in the recurrence read path. SQLite staging and
atomic transfer receipts remain to be implemented.

The [staged Android import design](WIFI-STAGED-IMPORT.md) specifies the
private SQLite index, single live Room transaction, and receiver tests.
Start with byte framing, then stage current assessments and their revisions
together. Negotiated transfer receipts are a separate rollout.

## 3. Make routine sync incremental per peer

The [incremental delivery contract](WIFI-INCREMENTAL-DELIVERY.md) specifies
the directional state, baseline, failure recovery and implementation gates.
Its first slice is a testable protocol model independent of Room and HTTP.

1. Introduce a monotonic change sequence within each sender database generation. Index both local writes and accepted remote changes for onward relay. Capture tombstones and exact record revisions. Select a frozen upper bound at the start of each outgoing batch so writes during a transfer remain visible to a later exchange.
2. Keep independent directional checkpoints for each stable paired device identity and database generation. Persist the receiver's applied range with the merge and advance the sender's checkpoint only after a matching committed receipt. Device addresses are connection details; a Wi-Fi IP change does not reset delivery history.
3. Close every change batch over required dependencies and reuse the staged merge and receipt path. A normal up-to-date exchange sends no domain records. A peer with a new database generation or a checkpoint older than retained changes uses the bounded full exchange. Define retention and resync behavior before enabling pruning.

**Exit gate.** First sync establishes a checkpoint. A single later edit transfers a bounded change set, and an idle retry transfers no domain records. Verify A → B → C with A offline after the first hop, independent delivery to B and C, simultaneous edits, deletion replay, restore/reset, and writes during an exchange. Measure repeat-sync latency and peak Java heap on both phones.

## Rollout and evidence

- Ship and measure phase 1 separately. Then enable the new full exchange only for peers that advertise support. Enable incremental exchange after the full path and generation-reset behavior pass.
- Start with synthetic fixtures in CI. Run physical acceptance on A1 and A2, both directions, after a cold start and with automatic sync enabled. Record build IDs, dataset size, phase timings, peak heap measurement method, and outcome. Keep private backups outside the repository.
- Choose the protocol envelope, numeric limits, stable device identity and journal retention during implementation. Record the decisions before enabling the corresponding protocol. Advance the project's current-state documentation as each phase ships.
