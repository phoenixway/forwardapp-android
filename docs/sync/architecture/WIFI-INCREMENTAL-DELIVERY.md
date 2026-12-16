# Incremental delivery between Android peers

**Proposed protocol.** This is the design for phase 3 of the
[next-generation Wi-Fi plan](WIFI-SYNC-NEXT-GENERATION.md). Production still
uses the full exchange. The goal is to let an unchanged pair exchange only
control messages, and to deliver later changes, including deletions, to each
paired device independently.

## Boundaries in the current code

| Boundary | Consequence for implementation |
| --- | --- |
| `exchangeFullSnapshotWithPeer` downloads, merges and returns a freshly exported full file. Both roles release local snapshot admission before network I/O. | Preserve that separation for incremental file preparation and promotion. Keep the current exchange for older peers. |
| `WifiAutoSyncSettingsStore` synthesizes the primary peer ID as `primary`; additional IDs and addresses identify local settings entries. `WifiSyncServer` validates the same server key for callers of its existing routes. | A saved address, slot, display name or claimed device ID cannot identify the owner of a delivery cursor. |
| The existing `/export?deltaSince=` selects by timestamp. `SyncLocalDataSourceImpl.acknowledge` acknowledges a local selection. | Neither mechanism proves what a particular receiver committed. Preserve their existing callers. |
| The staged import puts preparation, winners and final checks in one Room transaction. Day runtime settings are applied through DataStore after commit. | A Room receipt can attest only to the effects committed with it. Handle the settings obligation explicitly before reporting the whole operation complete. |
| `SnapshotRestoreLocalDataSourceImpl` clears application tables inside the replacement transaction. | Create the fresh generation in that transaction after replacement. Failure must restore the old generation and cursors with the old data. |

New delivery metadata is device-local, classified `SEMANTIC_NOT_HIERARCHY`,
and excluded from SnapshotBundle, backup and peer replication. Neither
hierarchy migration lane is involved. Each existing domain owner retains its
identity, conflict, tombstone and reference rules.

## Identity and direction

Use a distinct authenticated pairing for each pair of installations.
Bind its credentials to both endpoints during explicit pairing. Authenticate
control messages, manifests and receipts under that binding. Provisioning
and credential rotation need their own implementation review before enabling
the capability. Continue using the existing full exchange for existing
configurations until a verified binding is available. A change of IP can
reuse the binding after authentication. Replacing a peer or revoking its
binding invalidates its delivery state.

Each database has a locally generated opaque **generation**, stable across
restart and app update. A replacement restore, reset, or recreated database
gets a fresh generation. A direction is identified by binding, sender
generation, receiver generation and negotiated coverage version. A→B and
B→A have separate checkpoints even within the same foreground sync. Both
parties verify these fields at promotion or ACK time too, because restore or
re-pairing can race a request. An obsolete response cannot advance the new
direction.

## One transfer in flight per direction

The sender owns its last acknowledged sequence. The receiver owns its last
contiguous applied sequence and the receipt for the latest committed
transfer. Allow at most one outstanding transfer per direction across
manual, automatic, incoming-triggered and restarted exchanges.

1. **Establish a baseline.** For a new direction, freeze a full mergeable
   baseline and the sender's sequence high-water mark in the same consistent
   read. Apply with normal merge rules, preserving receiver-only edits. Commit
   its receipt and initial applied sequence atomically. The reverse direction
   establishes its own baseline. A legacy full round trip has no such receipt.
2. **Offer.** Once baselined, read journal entries after the acknowledged
   sequence, in commit order. Choose the end of a bounded, contiguous range
   at a whole domain transaction boundary. Freeze the dependency-closed body,
   the range `(from, through]`, direction, transfer ID and content digest
   before sending. Generate a fresh transfer ID for every new manifest in
   the epoch. Persist the outstanding manifest and retain its exact
   bytes across restart. A write after the read snapshot remains eligible for
   the following range. When both ends agree on the cursor and the high-water
   mark equals it, finish that direction without an export, import or repair.
3. **Apply.** Validate the binding, generations, coverage, body digest, limits
   and dependency closure. Inside the live Room transaction, recheck the
   current direction and cursor. For a fresh delta require `from == applied`
   and `through > from`. Commit domain winners, journal entries for effective
   changes, the new applied cursor and receipt together. Two racing deliveries
   serialize at this check. Ignore absent families in a delta; a present empty
   collection has only its explicitly negotiated meaning.
4. **Confirm.** An exact replay of the latest committed transfer returns the
   stored receipt without repeating domain writes. Reusing that latest ID
   with a different manifest field or digest is a conflict. Older deliveries
   are rejected by their range or epoch. The sender compares the entire receipt to
   its outstanding manifest before atomically advancing its cursor and
   dropping the manifest. Unlink the file after commit. A timeout, error,
   cancellation or crash leaves the pending transfer eligible for recovery.
5. **Recover.** On reconnect, first reconcile the outstanding manifest with
   the authenticated receiver's last receipt. This also recovers an ACK when
   the sender has lost the file but the receiver already committed it. If the
   receiver has not applied it, resend the identical file. If that file is
   gone or the cursor predates retained history, explicitly start a new full
   baseline under a fresh direction epoch agreed by both endpoints. Check
   this epoch on every transfer and receipt so delayed pre-baseline traffic
   cannot overwrite progress. Never reconstruct a new body under an old ID.

A lost ACK from A→B does not consume B→C's changes. B records effective
incoming winners in its own local sequence so it can relay them with A
offline. Compare canonical replicated values before journaling. Reapplying
an identical winner or changing only local ACK/projection fields must create
no outgoing change. This makes a return echo finite.

## Change capture, closure and deletion

A sequence orders committed changes **within one database generation**.
Keep existing per-family revisions for winner selection. Journal local
commands, accepted imports (including legacy/manual ingress) and
materialization wherever they change an exported canonical value. Capture
the replicated key, operation and exact revision transactionally. A journal
key alone cannot reproduce an older payload after another edit. For
coalescing, read final winners and dependencies at the same frozen snapshot
as the upper bound. If paging stops below that snapshot's high-water mark,
use retained revision images/dependency versions as of the selected cut, or
choose a coherent full baseline. Never send later values under an earlier cut.

Before enablement, inventory every field exported by Android, its owner and
all write paths, its deletion representation, required parents/relations and
wire presence semantics. Include changed aggregate membership/removals,
settings stored outside Room, recurring task/priority realizations,
assessment history and conversion evidence. Derived projections may be
rebuilt by their current owner. A family with untracked writes makes a
global “nothing changed” answer unsafe. During partial rollout run capture
in shadow mode with full delivery, or negotiate an independently complete
scope with a separately correct path for everything outside it.

Every delete needs replayable evidence: retain the versioned tombstone or
the owning aggregate's explicit versioned removal. Absence from a partial
batch never implies deletion. Journal retention can use the minimum ACK of
participating directions. A bounded retention policy may move a slow peer
to baseline-required before pruning journal history. A baseline must still
carry the deletion evidence necessary to prevent an old offline copy from
resurrecting the record. Keep domain tombstones until a separate retirement
contract proves safe rejoin. Oversized indivisible closures use the full path
within its own limits or fail without advancing the cursor.

The preference capture prototype implements a retained suffix with per-peer
rebaseline and frozen transfer recovery. Its budgets, tests and deletion
boundary are in the [retention checkpoint](WIFI-CHANGE-CAPTURE-CENSUS.md#bounded-history-and-offline-peers).

For transported Day runtime settings, either persist an idempotent replayable
settings operation alongside the Room commit and complete it before returning
the final receipt, or keep that family outside the incremental scope with a
verified independent exchange. A retry after process death must finish any
pending operation before returning success. The sender needs reliable change
capture for those settings as well. Retain full routing until the chosen
approach passes crash recovery and parity tests.

## Implementation and proof

1. **First slice: executable protocol contract in the sync module.** Model
   directional identity (including epoch), baseline, frozen manifest, applied
   receipt and sender ACK as pure Kotlin transitions. Start with synthetic
   sequences and digests. Test duplicate/lost ACK, same ID with changed
   bytes, gap/overlap, old-generation ACK, fresh epoch, empty round and
   independent progress for B and C. No schema migration or live routing is
   needed to test these rules. The model lives in
   `WifiDeliveryCheckpoint.kt` and its cases in `WifiDeliveryCheckpointTest`.
2. **Capture and pairing prerequisites.** Extend the
   [export and write-path census](WIFI-CHANGE-CAPTURE-CENSUS.md).
   Implement shadow capture for one complete family with real Room tests
   for local writes, remote winners, no-op replay, deletion, rollback and
   snapshot cuts during concurrent writes. Verify peer binding, generation
   rotation on successful restore, and survival of the old generation on
   failed restore. Compare shadow output against full exchange.
3. **Durable baseline and retry.** Reuse staged admission and normal merge.
   Persist one frozen outgoing manifest and the applied receipt per direction.
   Inject failure before commit, after commit before response, after ACK before
   file cleanup, and after Room commit before the settings write. Verify
   restart and simultaneous opposite-direction exchanges. Negotiate support
   explicitly; an auth failure cannot trigger a silent downgrade.
4. **Enable incremental exchange after coverage and parity.** Compare full
   and incremental outcomes on identical starting databases. Verify A→B→C
   with A offline, offline deletion followed by rejoin, restore mid-flight,
   both phones editing, mixed-version peers and bounded resource usage. An
   idle round must send zero domain records and invoke no snapshot merge.
   A single edit must send only its transaction and required closure.
   Record control/body bytes, rows, end-to-end time and sampled heap.

## Durable restart prototype

`WifiDeliveryStore` provides local SQLite persistence for an explicitly
registered test direction. The live app schema and exchange routes do not
install it. Binding, role, ordered generations, coverage and epoch must match
the registered direction. Pairing and epoch changes belong to negotiation.

On the sender, a Room transaction inserts the frozen bytes in 64 KiB pieces
and saves their manifest only after checking the digest. The chunks are local
storage for one pending transfer per binding. The existing 128 MiB transfer
limit applies. To retry, the store reconstructs and verifies the exact bytes
in an owned spool. Its local read transaction finishes before transmission.
A matching receipt advances the cursor and deletes the pending metadata and
bytes together. A failed or mismatched acknowledgement leaves them available.

On the receiver, the store copies the incoming spool to private staging
while verifying its digest. Under the Room writer it rechecks the direction,
compares the manifest to the durable receipt and either replays that receipt
or commits the new receipt with the domain changes. The exchange coordinator
must call this entry point outside any existing transaction, and the apply
callback must restrict writes to the same Room database. A retry can return
the committed receipt after the original response is lost. Pending DataStore
operations require the separate completion contract described above.

The restart fixture first confirms a baseline, freezes a later Workspace
preference update and then edits the source again. It closes and reopens
both database files and recreates both stores. One scenario discards the
receiver response after commit. Another aborts the receipt update inside
the transaction after the domain writer has run. A durable promotion counter
detects repeated application even when domain freshness would mask the
duplicate. Recovery sends the pending bytes twice and checks both receipts,
the final cursor and body cleanup across a further reopen.

All three file-backed Room cases passed on `001cfc3bb`, including corrupt
replay, freeze rollback and rejection of nested receipt publication. These
tests reopen both databases within the JVM. Physical Android process death
and network exchange remain separate acceptance scenarios.
[CI run](https://github.com/phoenixway/forwardapp-android/actions/runs/48748845697)

## Restore during an outstanding transfer

The store reads the local generation from the capture owner inside the
same Room transaction as registration, staging, promotion or ACK. Reading a
pending body also rechecks the direction before extracting bytes. A stale
ACK returns false and leaves the active direction and pending bytes intact.
A response or body already in transit still carries its original direction.

JSON replacement clears delivery rows, receipts and body chunks with the
domain data. Successful replacement seeds a fresh local generation. Late
failure rolls back the generation, cursor, receipt and exact pending bytes
together. The receiver's former receipt and the sender's former bytes are
never reconstructed from a restored domain row.

For an explicitly negotiated test pair, registration on the surviving
endpoint compares its stored direction with the expected predecessor.
Installing a fresh epoch clears that direction's progress and any outgoing
body atomically. Retrying the same installation preserves progress already
made. A competing request based on a superseded predecessor fails. The
restored endpoint starts with an empty slot and requires its actual local
generation. Each direction establishes its own mergeable baseline. A
surviving endpoint learns about remote replacement during negotiation. Even
an ACK processed there before negotiation belongs only to the old epoch.

The integration fixture exercises two file-backed Room databases. Both
already contain the tested Workspace owners. It drives the Android JSON
Restore entry point with the existing preference fixture and exchanges
preference baselines in both directions before sending another delta.
Authenticated network negotiation and other domain families have separate
rollout gates.

The three new Restore scenarios and six file-backed regression cases
passed on `c09a26f9e` with zero skips.
[Room verification](https://github.com/phoenixway/forwardapp-android/actions/runs/48754432621)

## Authenticated epoch negotiation prototype

The existing Android `/status` returns a text message after checking the
receiver-wide Wi-Fi key. The existing v1 QR carries its address and that key.
The prototype gives an explicitly confirmed pair a separate control channel.
The current UI and foreground sync coordinator still use the existing full
exchange. They do not advertise incremental delivery.

Each participant generates a per-pair EC signing identity in Android Keystore.
The provisioning API exports the public X.509 certificate. It requires
out-of-band confirmation of the other endpoint's certificate before storing
the pin in device-local preferences. Identity replacement requires a fresh
pairing. The binding is derived from both certificate fingerprints in sorted
order, so it survives address changes and JSON database Restore. Keystore
private keys stay on the device. [Android Keystore](https://developer.android.com/privacy-and-security/keystore)

The control exchange wraps a connected socket in TLS 1.2 or 1.3, requires
client authentication and checks the peer's leaf certificate against the
confirmed certificate before processing application messages. Both peers
must support framing version 1 and the preference delivery capability.
One direction is negotiated per connection. An unpaired configuration can
use its existing full exchange. A configured pairing with a missing key,
failed handshake, unsupported capability or network error stops the
negotiation. The caller must keep its pairing selection across retries.
[Android SSLSocket](https://developer.android.com/reference/javax/net/ssl/SSLSocket)

The initiator sends its generation, current sending direction and optional
epoch requiring rebaseline. The responder returns its generation and current
receiving direction. Both compute the successor from the binding, ordered
generations, coverage and the initiator's previous epoch. The receiver
commits first, verifies its previous state in the Room writer and replies
with the accepted epoch. The initiator installs only after that confirmation.
If the receiver committed alone, the next connection derives the same target.
A retry of an agreed direction preserves its cursor and pending transfer.
Unexplained divergence within the same generations fails closed.

The harness supplies a connected socket and confirmed peer certificates.
The Android provisioning UI, listener admission for multiple pairs, key
revocation and production listener integration are future boundaries.
Incremental admission still requires complete change coverage.

The app-prod JUnit report for `23b49695d` records three passing cases with
no skips. The tests use real TLS loopback sockets, temporary JVM certificates
and file-backed Room databases. On-device Android Keystore provisioning is
pending physical validation.
[Negotiation tests](https://github.com/phoenixway/forwardapp-android/actions/runs/48756815562)

## One frozen transfer on the negotiated connection

The prototype can complete one request and receipt on the socket used to
negotiate its direction. Both participants select this mode (bit 1, value
`2`, alongside the preference capability). Negotiation-only callers still
use the original exchange. A mode mismatch closes the connection before
either endpoint installs an epoch.

After confirmation the initiator selects the pending manifest in Room for
that direction. It reconstructs the exact frozen bytes into a private spool
and releases the transaction before sending them. The data frame starts
with ASCII `FAB1`, followed by the epoch, transfer ID, exclusive start
(`-1` for baseline), inclusive end and lowercase SHA-256. A signed 64-bit
byte count and exactly that many body bytes follow. Integers are big-endian
and strings use Java DataOutput modified UTF with a two-byte length. The
authenticated negotiation already supplies the binding, generations and
coverage. The receiver rejects a mismatched epoch. Body size is bounded by
the existing Wi-Fi spool limit (one byte through 128 MiB).

The receiver streams into a private temporary file and checks its digest
before Room admission. Promotion and receipt share a transaction. Once it
commits, the receiver replies with `FAR1` and the committed manifest
fields, omitting the body length and body. Only a matching receipt can
advance the sender and release its pending bytes. A lost reply leaves the
sender able to retry after reopening. The receiver checks the bytes again
and returns its durable receipt on replay. One socket carries exactly one
exchange. Closing either end releases the socket and local spools.

## Preparing a preference transfer from capture

For an explicitly installed preference journal and a negotiated sending
direction, `WifiDeliveryStore.preparePreferences` reads the sender's acknowledged
sequence and the journal head in a single Room writer transaction. A pending
manifest takes precedence over new edits and journal eviction. Its ID, bytes
and upper sequence stay available for retry until acknowledged.

For the first transfer the sender streams all preference rows into a JSON
array, including an empty array for an empty baseline. Subsequent transfers
include the last captured image of each changed Workspace between the
acknowledged sequence (exclusive) and head (inclusive), in Workspace ID order.
The transaction persists the exact UTF-8 bytes in chunks together with their
SHA-256 and manifest. Writes committed after this cut are eligible for the
following transfer. Failure during preparation rolls back the pending state
and chunks. Network I/O starts after the transaction commits.

With no newer local change the sender can skip preparing a body. A gap in
retained history requires epoch negotiation. An uncovered physical deletion
requires versioned deletion evidence. Only a received matching receipt can
advance the sender's acknowledged sequence. The checkpoint round below compares this local cut with the durable receiving cursor.

The journal installer and authenticated socket harness remain opt-in test
fixtures. Production provisioning and complete change coverage are still
required for rollout.

## Receiver checkpoint at the start of a preference round

Both endpoints select checkpoint mode (mode bits `6` in addition to the
preference capability). The prior negotiation-only and body-only modes remain
available. After both endpoints install the agreed direction, the receiver
reads its last committed receipt from Room and sends `FAC1`. A one-byte
flag of zero precedes the epoch for an empty checkpoint. A flag of one
precedes a full `FAR1` receipt. Both forms must match the negotiated epoch.

In one Room transaction the sender compares the peer's checkpoint, its own
pending manifest and its journal cut. It replies with `FAD1` and one byte:

| Code | Sender decision |
| --- | --- |
| 1 | Send one frozen body and wait for its committed receipt. |
| 2 | Recover an existing transfer using the peer's exact receipt. |
| 3 | Confirm idle at the shared sequence after a baseline. |
| 4 | A fresh negotiated baseline is required. |
| 5 | Versioned deletion evidence is required. |

For decisions 2–5 the receiver rechecks its offered checkpoint and replies
with `FAK1`. The sender consumes this confirmation before clearing a matching
pending manifest or reporting an idle result. A reused transfer ID with
different manifest contents fails. Conflicting cursors require rebaseline.
A missing completion reply leaves recovery retryable. Recovery does not
reconstruct a body or invoke the merge callback and succeeds even when the
sender's body chunks are gone. Later local edits remain eligible for the
next round. Before reporting idle, the sender rechecks its generation,
journal head, pending slot and acknowledged cursor. Idle covers only the
negotiated direction and preference family.

## Relay and reverse delivery of Workspace preferences

`WifiPreferenceRelayRoomTest` exercises three file-backed Room databases
over TLS loopback. Each database has its own generation, journal and spool
directory. B has separate pairings with A and C. All three already contain
the same Workspace owner.

After the four directed baselines, A edits the preference. B commits the
incoming delta and the connection closes before A receives its receipt.
With A's database closed, B reopens and sends the winning row from its own
journal to C. A's range (1, 2] and B's range (2, 3] are deliberately
different. The return transfer C→B carries the same winner once and leaves
B's journal head unchanged. The following rounds in both directions are idle.

C then edits the same preference. B accepts the newer revision and retains
its receipt for A's earlier transfer. When A rejoins, it recovers that
receipt and receives C's edit via B. The test compares the full transported
preference on all three databases, checks that return traffic produces no
further revisions and confirms idle rounds for all four directions.

## Concurrent offline preference edits and manual resolution

Workspace preferences use whole-row revisions. A higher version wins; on equal
versions a higher update time wins. The full Android snapshot importer and
the authenticated preference round use the same Room admission rule. Equal
version, equal time and equal transported values are an idempotent replay.

If the revision and time match but the transported rows differ, the receiver
keeps its effective preference and durably records the alternative in the same
transaction as the merge. Retry deduplicates identical alternatives. Multiple
peers can contribute distinct choices. A receipt for such a transfer confirms
durable admission, including the alternative. An idle direction may still
have a local conflict awaiting a user decision.

Room 209 adds a local conflict table with a cascading reference to the
Workspace preference. Backup and incremental export continue to transport
the effective preference only. Successful replacement clears local decisions
in progress. A fresh edit or accepted newer revision supersedes alternatives
for the older revision. The main screen announces pending choices and links
to Device Sync, where a user can inspect all variants, postpone, or explicitly
choose one. The writer checks the displayed local row and complete candidate
set again in its transaction. A valid choice creates a new dirty revision
even when the selected values were already active locally. The next exchange
can then converge to that revision.

Earlier incremental prototype cursors could acknowledge differing tied rows
without preserving alternatives. Preference coverage version 2 requires a
fresh baseline on each upgraded direction. Its capability bit is 8, distinct
from the former bit 1, so a mixed prototype pairing cannot report this
coverage. Full Android sync already revisits the effective rows on each round.

## Preference round measurement on the host JVM

The file-backed two-peer fixture seeds 128 Workspace owners on each peer
and 128 preference rows on the sender. After the baseline it alternates
three idle rounds with three single checkbox edits on different Workspaces.
Every round uses the existing TLS loopback exchange and a new connection.

| Round | Control bytes, both directions | Body bytes | Received rows | Merge calls | End-to-end time | Sampled process heap peak |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Initial baseline | 703 | 19,713 | 128 | 1 | 302 ms | 123.2 MiB |
| Idle, three rounds | 741 each | 0 | 0 | 0 | 90–93 ms | 124.4–128.4 MiB |
| One edit, three rounds | 1,125 each | 154 each | 1 each | 1 each | 139–145 ms | 126.4–129.3 MiB |

Both endpoints report bytes written to their application streams, including
direction negotiation and receipt frames. The body count comes from the
verified file passed to merge. Control bytes exclude that body and TLS/TCP
overhead. The fixture checks the complete set of received Workspace IDs,
delivery result and merge invocation count. The timer spans the connection,
handshake, transfer and completion at both endpoints. Heap samples cover
the shared Robolectric JVM, at the boundaries and approximately every 10 ms;
they include other live objects and both peers. These figures describe this
CI fixture, with no latency or heap threshold for Android phones.

Two Compose tests also exercise the home notice's Review action and the
Ukrainian conflict dialog at a 360 dp width. They verify postponement,
reopening with no preselected variant, and submission of the chosen complete
row. Physical device acceptance requires an APK containing manual resolution.
[JUnit reports, including per-round readings](https://github.com/phoenixway/forwardapp-android/actions/runs/48965010196)

## Planned coverage for standalone Workspace owners and preferences

Room 210 tracks preference images. A direction with preference coverage version 2
can be idle while a Workspace was created, renamed or deleted. Introducing
owners requires a new coverage version and a fresh mergeable baseline for
each direction after reconciling pending delivery under the previous epoch.

* **Authority.** The Workspace row owns identity, provenance, properties
  and the versioned lifecycle flag. Preference rows are keyed by Workspace
  ID. Both are SEMANTIC_NOT_HIERARCHY. Canonical V2 H1 owns placement.
  Use the current topology-neutral Workspace projection and exclude the
  local acknowledgement timestamp when detecting replicated changes.
  Context-backed and reserved system identities require their existing
  lifecycle and bootstrap contracts.
* **First contact.** Freeze owners (including retained tombstones) and
  preferences at one transaction boundary. Validate provenance and IDs,
  apply owner winners before preferences and commit the complete operation
  with its receipt. Omitted preferences preserve local values. An orphan
  rejects the transaction. Both directions merge their initial snapshots.
* **Later changes.** Capture owner-only edits, accepted remote winners and
  preference changes at a common committed cut. Emit the effective owner
  evidence needed by each changed preference. Relay through B from its own
  committed state. A replay or a local ACK alone creates no journal entry.
* **Deletion.** A retained higher-revision owner tombstone survives journal
  pruning and travels in the next baseline to an offline C. The preference
  can remain stored and is hidden by the live-owner query. A physical
  cascade with no durable ownership evidence cannot authorize a remote
  delete. Hold the cursor for that scope.
* **Closure.** Standalone creation can also create a primary H1 occurrence.
  The deletion command retires appearances, bindings, capabilities, tags,
  direction links and owned content. Capture the actual changed records
  atomically and include their versioned lifecycle evidence. Running the
  local delete command on the receiver could remove receiver-only edits.
  Keep these operations on full delivery while their closure is uncovered.
* **Divergence.** The Android full and indexed merge paths require a
  reviewed choice for opposite standalone owner lifecycle states unless an
  exact resolution already covers the pair. A higher revision or newer
  timestamp alone cannot establish that an edit observed a deletion.
  The scoped receiver can apply this rule when the complete lifecycle
  evidence on both sides fits the negotiated coverage.

The Room contract test exercises the current owner and preference ingress
with three databases, an empty receiver, a retained newer owner tombstone,
a stale replay and A closed before the last delivery. The test supplies
owner rows directly. Command-level lifecycle capture, cross-family closure
and on-wire negotiation of the expanded scope require separate coverage.

The owner relay case and five preference capture regressions passed on
`bd9e1cda5`. [Filtered app-prod CI](https://github.com/phoenixway/forwardapp-android/actions/runs/48969006163)

### Workspace dependency delivery (coverage 7)

The explicit checkpoint route installs a local dependency journal alongside
Room 211 owner capture. Standalone Workspace properties, presentation
preferences, capability instances, Inbox records, tags, bindings, referenced
subjects, direction entries, GENERAL Workspace occurrences, linked appearance
metadata, container memberships and Big Picture containers share one sequence. Capability and Inbox data retain
their canonical V1 owners. H1 remains the canonical V2 structural authority.
The local journal and transfer metadata are SEMANTIC_NOT_HIERARCHY.

The baseline includes retained tombstones. A delta selects the union of
Workspace IDs selected by the owner, preference, dependency and subject journals
since the last confirmed sequence. A change confined to Inbox selects its
owner even if the owner revision stayed constant. Each selected owner
carries its complete supported branch so a receiver can compare both
versions for lifecycle review. Preferences follow in a separate array and
only changed preferences appear in a delta. All rows, the head, digest,
frozen bytes and manifest refer to one Room transaction. Retry reuses
the exact bytes. An expired cursor requires a fresh baseline. Physical
removals and changes of dependency identity require deletion evidence.

The body contains `workspaces`, `workspacePresentationPreferences` and
`containers` in that order. Each Workspace object contains topology-neutral
owner fields, booleans `lifecycleComplete` and `lifecycleBlocked`, and
mandatory arrays `capabilities`, `inbox`, `tags`, `bindings`, `directions`,
`inboundDirections`, `linkedAppearances`, `memberships`, `subjects` and
`placements`. Rows use the replicated
SQLite column names with JSON booleans for deletion and omit local ACKs.
The writer limits each encoded Workspace to 1,048,576 UTF-16 code units
and 2,048 dependency rows. The reader allows bounded framing and read-ahead.
Oversized branches require full exchange.

The receiver validates identities, immutable ownership, capability type,
Inbox references and placement structure. A temporary table rejects
duplicate owners and preferences lacking evidence in the same body.
It validates the complete hierarchy and presentation graph after staging
placement changes. A failure rolls back the owner, dependencies, preferences,
local journal and receipt. Exact replay returns the committed receipt.

### Semantic and cross-owner references

Tag identity is the Workspace ID and normalized tag. A winning versioned
tag tombstone keeps its received revision during Workspace deletion.
Bindings carry stable IDs and typed endpoints. Each branch supplies exactly
the semantic subjects referenced by its bindings and direction entries,
including retired edges. The subject projection carries common fields and
either an Orientation subtype or a root Aspect subtype. A later subject
edit selects every referencing owner. A temporary SQLite index of subject
digests rejects inconsistent copies across branches of a single packet.
Conversion history on either peer, Aspect ancestry and disagreements about
semantic deletion require full exchange.

The receiver validates the final set of live bindings after all owners
have arrived. A reassignment can therefore retire the previous EMBODIES
binding and create its successor in either packet order. Two live
embodiments for the same subject or Workspace reject the whole transaction.
The identity and liveness rules remain with the canonical semantic graph.

Direction rows wait in a temporary SQLite table until all packet owners
have landed. The canonical direction merger verifies each owner, capability
and target by ID against the resulting database in bounded batches. The
source carries the writable direction. The target carries inbound evidence
for review, including tombstones. A self-reference travels once. Both images
must agree if both endpoints travel. An explicit reviewed result takes
precedence over the packet's original edge regardless of order. Overlapping
decisions that publish different results for one edge reject the packet.

### Mixed Workspace hierarchy

H1 owns PRIMARY and LINK occurrences, their exact parent, mixed sibling
order, container ancestry and memberships. Linked appearance is independent
presentation metadata for one exact occurrence. The sender resolves the
placement ID to its Workspace when a membership or linked appearance changes.
Containers have independent IDs. A rename can therefore travel with empty
Workspace and preference arrays. The container array is bounded to 2,048
records and the same character budget as one owner. The combined linked
appearance and membership staging area permits 2,048 rows with up to
1,048,576 characters of placement and container IDs per packet.

Membership history for retired occurrences remains inert under H1 rules.
A live linked-appearance marker requires a live occurrence.
Parents and anchors may arrive later in the packet. The receiver applies
the canonical merge policies and validates the final H1 graph before
committing. Missing endpoints, cycles, invalid parent references, group
scope dependencies on transferred Workspace occurrences and duplicate
primary placements reject the exchange. Non-Workspace occurrences and
their memberships remain outside this scope. A missing external anchor
requires full exchange.

### Authenticated Workspace checkpoint rounds

The explicit Workspace round uses mode bits 4, capability bit 256 and
coverage 7 in the epoch transcript. Both endpoints require the same mode,
capability and installed owner journal before registration. A preference-only
checkpoint cannot claim an owner direction. Transitions between an existing
owner direction and a preference direction require separate reconciliation.
An explicit owner rebaseline cannot discard a pending transfer.

The sender consults the authenticated receiver checkpoint, freezes a body or
recovers its receipt, then advances its own cursor. Network ingress uses the
same atomic owner admission as verified file ingress. This entry point is
available to the protocol harness. Production device provisioning and phone
listener integration are pending.

### Standalone Workspace lifecycle review

Full Android Merge and indexed Wi-Fi ingress compare the two owner rows
before any domain writes. Only a live/deleted disagreement loads the local
dependency snapshot. Each branch includes the owner's bindings, capabilities,
tags, Inbox, backlog, logs, problems and refs, connections, incoming and
outgoing direction entries, H1 occurrences, linked appearances, scopes and
container memberships. H1 retains structural authority. A live child,
anchored container or day task or tactical mission requiring a live owner
on either side prevents choosing deletion. Presentation preferences
retain their own revision and conflict queue.

An unresolved disagreement rolls back the whole receive transaction. The
receiver then persists the fingerprints, names, counts, a preview and optional
choice in local workspace_reviews. Both devices retain their respective
sources. The home notice opens Device Sync. No option is preselected.
Postponement leaves data and delivery cursors untouched. On the next exchange
both reviewed branches must still match. Changed content requires fresh
review even when the owner revision is unchanged.

The choice creates an owner revision above both alternatives. Keep restores
the active branch. Delete retires even the active peer's additional records.
The existing domain writers validate the result. The transaction includes
workspace_resolutions and, for checkpoint delivery, the receipt. Explicit
Restore replaces local review state. Neither review previews nor choices are
part of a snapshot.

The optional lifecycleResolution field has the form
`1:<live SHA-256>:<deleted SHA-256>:<result SHA-256>`. The branch digest
uses the topology-neutral owner, structural blocking flag and ordered rows
by family, excluding local ACK times and the resolution itself. A peer accepts
a prior decision across opposite states only when the winner is newer and
the resulting and losing branch fingerprints match. These hashes identify
content. Peer authentication remains a transport responsibility.

Coverage 7 applies lifecycle review only when the sender declares the
branch complete and the receiver verifies its own scope. Inbound directions
from standalone Workspaces participate in the fingerprint and the choice.
Deletion retires the reference while preserving its source Workspace.
A nested occurrence can be reviewed independently. The sender records a
structural blocker at freeze time. The receiver preserves its own blocker
set before the first placement write. Live children of another target and
anchored live containers disable deletion and still permit keeping the
Workspace. A change in blocker state invalidates the previous choice.
Inbound links from outside the standalone scope, missions, day tasks and
other uncovered content require full exchange for a live/deleted disagreement. Earlier checkpoint protocols require a new
baseline after any pending transfer is reconciled. Production phones
continue to use full exchange.


### Recoverable Workspace rounds (coverage 8)

Historical capability. Coverage 9 below supersedes this handshake and
retains its full-image and rejection protocol.

The opt-in `exchangeRecoverableWorkspaces` and `acceptRecoverableWorkspaces`
entry points require mode 4 and capability 512 on both ends of the
authenticated connection. A new epoch separates these rounds from coverage
7. Existing pending work must be reconciled first. A and B run independent
directions. A legacy HTTP exchange cannot establish a cursor here.

The first transfer is a full Room image. The same paged Day writer, wire
checks, disposable assessment index and indexed merge as Wi-Fi exchange
are used. The sender freezes the image, journal head, SHA-256 and local
body chunks in one Room transaction. The image omits settings and Day
runtime state because a Room receipt covers only Room effects. The receiver
checks the digest and builds the index before taking the Room writer. It
rechecks admission, merges and commits the exact manifest together.
The receiver retains local-only edits under normal merge rules.

The manifest reserves transfer IDs beginning with `room-v1-` for full
images. Other transfers carry the coverage-7 Workspace delta. A full
replacement starts at the previous confirmed cursor and ends at a new
consistent head. Its ID is fresh even if both cuts happen to be identical.
Late edits remain eligible after that head. An unchanged round is idle
only within the Workspace capture scope.

* Sender-side budget and dependency limits select a full image before any
  pending manifest is published. A partial spool is overwritten.
* If the receiver discovers a local dependency requiring full merge, it
  rolls back the delta. In a separate transaction it checks that the exact
  range is still admissible, then records the rejected manifest in
  `wifi_workspace_rejection`. The local table is SEMANTIC_NOT_HIERARCHY.
  The `FAF1` reply carries that exact manifest. It grants no acknowledgement.
* Only a matching reply permits atomic replacement of the pending body.
  Lost rejection replies and interrupted exports leave the old transfer
  available. The receiver refuses a delayed delta even after restart. A
  verified full image must cover at least the rejected cut. The rejection
  clears with the new receipt or an explicit epoch change.
* The same connection allows one replacement. A failure during full merge
  retains the frozen full image for the next connection. The ordinary
  exact-receipt recovery path handles a lost success reply. No transfer
  can skip a physical removal lacking deletion evidence.

Authentication errors, digest errors, malformed packets and unresolved
user choices do not authorize a replacement. The 128 MiB transport limit
and index quota remain in force for full images. Expired retained history
still requires a new negotiated epoch. Full-image recovery does not extend
change capture to every family present in the full snapshot. Production
phones continue to exchange full snapshots until coverage and listener
integration are complete.

### Day and Planning checkpoints (coverage 9)

Historical wire format. Coverage 10 keeps the capture, recovery and
retention rules below and replaces the Day payload and handshake.

Both authenticated endpoints require mode 4 and capability 1024. Previous
epochs need a new full cut. Finish any pending work using the matching
protocol before upgrading. Production phone routing remains on full sync.

The explicit Room delivery store installs Day triggers alongside owner
capture. The local table `day_checkpoint_changes` is SEMANTIC_NOT_HIERARCHY.
It shares the 256-event suffix, generation, floor and physical removal fence
with Workspace capture. Replacement clears the suffix. The full image must
include the canonical Theme arrays and composition-format Planning arrays.
The existing Day, recurrence and Planning owners retain authority.

* For live one-off tasks and priorities, an UPDATE limited to title, notes,
  increasing version and timestamp can emit a sparse edit. The journal
  retains the previous text and revision for each eligible change. Freeze
  takes the earliest predecessor since the cursor and the current row in
  the same transaction. Prior and resulting text each fit 8 KiB, identifiers
  fit 4 KiB and the row's stored text fits 128 KiB. Larger edits use full
  recovery. Updates confined to `syncedAt` produce no change.
* After the three Workspace arrays, every delta includes `dayText`. Each
  record carries family, id, previous, result, title, nullable notes, version
  and updatedAt. Both digests use SHA-256 of UTF-8 Gson output for the
  canonical Day snapshot with sync bookkeeping cleared. They bind the text
  to the rest of the row, including its Day and realization links. Different
  serializations can conservatively trigger full recovery.
* The receiver validates the live parent and exact previous and resulting
  images. An identical result is inert. An unavailable predecessor or
  incompatible context rolls back the entire batch before requesting a
  full image. Full admission rejects differing live one-off text at the
  same version, preserving the pending transfer and both edits. There is
  no Day conflict chooser in this prototype. A newer explicit revision
  on the receiving device can resolve the ambiguity before retry.
* Inserts, tombstones, series, theme assignments, Planning and other
  changes outside the text subset trigger full merge. A physical deletion
  or primary key change still needs evidence. When an acknowledged prefix
  falls behind the floor, the initiator requests a fresh epoch on the next
  handshake, only after pending work has been reconciled and with no
  unproven removals. A suffix expiring during negotiation can still return
  rebaseline-required and needs a new connection.

`WifiDayCheckpointRoomTest` uses two file-backed databases, production
export, paged writer, indexed merge and loopback TLS. Activation services
and unrelated repositories are doubles. This covers a bounded Day fixture,
without establishing whole-app idle, end-to-end phone performance or a
constant-memory full importer.

### Day assignments and occurrence edits (coverage 10)

Historical handshake. Coverage 11 keeps the Day edit proofs and adds
standalone series, occurrence images and initial personal days.

The opt-in Room protocol uses mode 4 and capability 2048. A fresh
authenticated baseline is mandatory across this change. Reconcile any
pending transfer with the matching client first. Upgrading the test store
replaces only its old Day triggers and suffix in one transaction. Shared
sequence numbers, physical removal evidence and frozen transfers survive.
The local journal and all realization data are SEMANTIC_NOT_HIERARCHY.

The last array in a delta is now `dayEdits`. It contains at most 256 unique
(family, id) pairs. Each record has the resulting revision and SHA-256
digest. The `previous` array contains the digests of the actual predecessors
retained since the peer's cursor. An initial null represents an absent
assignment document only. A peer can receive an edit, make another and
send the result back before the reverse cursor has caught up. Any known
predecessor must match the entire local record. Intermediate text and link
values never travel in this proof. Replaying an identical result is inert.

* A task edit carries title, notes, priority IDs and the optional versioned
  Realizes override. Priority IDs and overrides use canonical JSON strings
  in the envelope. Only live same-plan priority endpoints are admitted.
  An occurrence also binds the canonical series digest and its keyed Day.
  A series change, a new occurrence or a change of occurrence identity
  still requires full merge. One-off priority text remains eligible.
* An assignment edit carries the complete per-Day assignment document,
  including creation time and an explicit empty set for clearing links.
  Creation and revision are distinct. The receiver validates the canonical
  Theme payload with local definitions, participations and the live plan.
  Changed owners must resolve unambiguously on that day. Missing dependencies
  use full recovery. Editing a definition or participation uses full merge.
* The 8 KiB payload limits apply separately to text, links with overrides,
  and the assignment document. The receiver bounds recurring reconciliation
  by row counts and 1 MiB of stored text for each affected plan. It runs the
  existing Day resolver within the receipt transaction after all edits.
  If it would write a repair, the entire delta rolls back and requests
  full recovery. Partial changes cannot accompany a receipt.
* Full recovery rejects conflicting equal-version assignment memberships
  and divergent live task text, including recurring occurrences. Delivery
  remains pending until the ambiguity is resolved. The Day conflict chooser
  and production listener remain outside this prototype.

### Standalone recurrence delivery (coverage 11)

Coverage 11 used mode 4, capability 4096 and a
fresh baseline. Previous clients must finish pending transfers before
upgrading. The Day journal now includes prior values of the fields a
template can change. It remains local SEMANTIC_NOT_HIERARCHY state.
The production phone listener still exchanges full images.

Changes use the existing `dayEdits` transaction. The sender orders them
by dependency and freezes the entire suffix at a single committed cut.

1. A newly inserted personal Day requires all three captured rows. The
   sender checks the compatibility plan, Planning scope and Day extension
   against the same initial state used by Day creation. Date, creation zone,
   title and wall clock recreate that state. The receiver checks the exact
   scope ID, never matches by midnight alone, and preserves an independently
   created matching day. Modified or partially present days use full merge.
2. A series record carries the canonical snapshot and the hashes of the
   previous templates in this range. Only creation and template revisions
   with stable kind, schedule and identity qualify. The receiver invokes
   the existing series merge planner, retaining its Realizes intent rules.
3. Priority occurrences precede task occurrences, then come assignments.
   For new keyed occurrences and template projections, `image` contains
   canonical JSON and `series` binds the exact master. The receiver checks
   schedule, physical ID, creation instant, plan, occurrence uniqueness and
   series version. Initial proof comparison ignores the first revision's
   wall clock. Updates need an exact previous image. Ordinary notes and
   single-occurrence Realizes changes retain the smaller edit format.
4. Recurring realization runs after all affected records arrive. This
   includes existing local plans affected by a task template change.
   Missing closure rolls back the batch before full recovery. Two different
   live series at the same version block full admission and retain the
   previous receipt.

Each recurrence image is limited to 32 KiB of UTF-8 JSON. More than 64
affected realization plans, unsupported changes, external Planning sources,
project or attachment dependencies, schedule changes, splits and retirement
use full recovery. Physical removal still requires evidence. The 256-event
journal, deletion fence and exact receipt replay rules remain in force.

[Filtered app-prod run 49075723104](https://github.com/phoenixway/forwardapp-android/actions/runs/49075723104)
passed all 92 tests on `32fad588b`. The two-day fixture creates a task and
a focus series through the authoring adapters, materializes the next day,
edits both templates and combines forward defaults with a one-day exception.
Its task, priority, series, plan and Day extension rows match an independent
indexed full merge. Reverse baseline returns to idle. The conflict case
retains the last receipt and both independent template edits. These are
Room and loopback tests with the activation and unrelated service doubles
described above. Physical phone performance remains unmeasured.

### Priority sources and recurrence lifecycle (coverage 12)

Coverage 12 used mode 4, capability 8192 and a fresh directional
baseline. Drain old transfers before upgrading. Only the local journal and
its triggers are replaced. The generation, deletion fence and domain tables
stay intact. Phone routing is unchanged.

* A schedule change closes the existing series and creates a successor with
  its own rule and ID. The old end can only move earlier. Closing on the
  first occurrence allows the day immediately before the start as an empty
  range. Deleted occurrences still have to match their original rule, Day
  and deterministic ID. Live ones must fit the current inclusive range.
  Authored replacements can have a wall-clock creation timestamp. Updates
  must preserve it.
* Priority conversion includes retirement of the original one-off item,
  the new series and occurrence, and the typed Planning references.
  Only canonical DAY_FOCUS → ORIENTATION SOURCE records are eligible.
  The receiver checks the target against the series and validates each
  owner with the same Planning reference merge rules as full recovery.
  Per-owner reads are limited to 64 references and 128 KiB of text.
  Missing or ambiguous source history requires full recovery. An explicit
  source tombstone suppresses rematerialization.
* The receiver checks affected series after the entire delta. Full recovery
  checks the resulting database before publishing its receipt. A live
  occurrence stranded by a shorter schedule or retired master blocks
  promotion, including when only the receiving peer created that Day.
  Equal-version lifecycle conflicts also block full admission. No occurrence
  is silently removed to resolve a conflict.
* Task Planning sources and participation, related links, detached one-offs
  created during a split and unsupported changes still use full exchange.
  The existing image, event and plan limits apply.

[Filtered app-prod run 49103670430](https://github.com/phoenixway/forwardapp-android/actions/runs/49103670430)
passed 121 tests on `8a13cf5f6` with no skips. Room loopback tests compare
the results of a responsibility conversion, split, SOURCE removal and
retirement, and a first-day task split and stop against an independent
indexed full merge. Two peers also materialized the same sourced priority
at different times and reached idle in both directions. Both delta and
full paths rolled back a retirement that would strand a receiver-only
occurrence. Physical phone tests remain deferred.

### Recurring task sources and participation (coverage 13)

Coverage 13 used mode 4, capability 16384 and a fresh baseline
per direction. Drain older pending transfers before changing coverage.
Installation replaces the local Day capture journal and triggers. Existing
domain rows, generation, sequence and deletion fence retain their roles.
The production phone listener still exchanges full snapshots.

A task series can carry an exact Orientation, Aspect or Workspace target.
The receiver resolves the typed ID locally and checks the template and
per-occurrence DAY_TASK SOURCE against the same master. The target must
already be available when the series is admitted. No entity is created
from the task title or a legacy field. A SOURCE tombstone suppresses repair.
Removing the edge alone leaves the separately owned participation intact.

Only an Orientation can produce DAY.TASK participation. Eligible records
use the existing deterministic participation ID and MANUAL provenance
pointing to the task. The delta includes the canonical Planning snapshot,
series proof and previous revision hashes. Standard Planning revision
arbitration also handles independently materialized initial metadata at
different wall clocks. The affected Day, Orientation and role history is
limited to 512 records and 1 MiB of text before loading the tuple.

Task conversion, schedule split, stop and occurrence retirement travel
with the affected source and participation history. Validate the prospective
state after the whole packet to allow a replacement and its predecessor
to share the same logical participation slot during application. A live
duplicate, mismatched owner or unresolved composition dependency prevents
delta admission. Full recovery checks for live task SOURCE or DAY.TASK
metadata stranded on deleted tasks before committing its receipt.
Equal-version Planning conflicts retain the previous receiver state.

RELATED changes, composition edits, carried participation, detached
one-offs, unsupported template dependencies and large ranges continue
to use full recovery. Physical phone testing remains deferred.

[Filtered app-prod run 49106825547](https://github.com/phoenixway/forwardapp-android/actions/runs/49106825547)
passed all 171 tests on `e8086e775` without skips. Three independent
Room peers agreed on keyed participation and SOURCE clocks, reached idle
on return paths and relayed a deletion from A through B to C. Indexed
full-merge comparisons covered initial order and timing, status edits,
conversion, split, stop, explicit SOURCE removal and non-Orientation
targets. Both equal and higher local participation revisions blocked
conflicting retirement without advancing the receipt.

### Detached tasks and related references (coverage 14)

Coverage 14 used mode 4 and capability 32768. Finish
outstanding transfers before upgrading and establish a new baseline in
each direction. Production phone routing remains unchanged.

The recurrence writer knows the exact task pair during explicit detach
and during a schedule split that preserves an edited occurrence outside
the new rule. In that transaction it marks the new task's insertion in
the optional capture journal. A peer applying a delta records the same
pair so the replacement can be relayed. The mapping is bounded by the
existing journal window. No title, timestamp or ID pattern selects a
replacement. Ordinary one-off inserts still require full recovery.

* The old occurrence carries `detachedTo`, the new task carries
  `detachedFrom`. Admission requires the reciprocal pair in order, a
  matching prior state and a single original Day. The new task has its own
  identity and no recurrence origin or override. Coalesced text and
  explicit priority changes are permitted. Other content must agree
  with the detached copy.
* Canonical DAY_TASK RELATED rows can name an Orientation, Aspect or
  Workspace. Their identity includes the role. They remain local to the
  individual task and never imply SOURCE, participation or a change to
  the series template. A standalone task owns its explicit source.
  The Planning reference store still arbitrates revisions and endpoints.
* The replacement's `result` binds its reference history, DAY.TASK
  participation and Day Theme membership. The receiver checks the final
  state after all rows arrive. Removing membership from a retired task
  is valid. Assigning new themes requires a live owner. Incomplete
  replacement, leftover live references and independent detachment of
  the same occurrence block the receipt and roll back all writes.
* This conflict check relies on the retained pair. A legacy full snapshot
  carries only the resulting task rows, so concurrent replacements outside
  that window cannot be identified as siblings from the full image alone.
  Do not infer identity from similar task contents. Composition edits,
  carried participation and unsupported references still use full recovery.

[Filtered app-prod run 49109686017](https://github.com/phoenixway/forwardapp-android/actions/runs/49109686017)
passed 188 tests on `87005b6ac` with no skips. Three Room peers relayed a
detachment and subsequent reference changes. The suite compares results
with indexed full merge and covers a split preserving an edited future
occurrence, explicit priorities and themes, independent replacements,
and an omitted RELATED row followed by a valid retry. These tests use
loopback connections. Physical phone acceptance remains deferred.

### Planning composition (coverage 15)

The coverage 15 prototype used mode 4 and capability 65536. Drain older
transfers before upgrading and start a new baseline per direction.
The new local journal captures the previous relation order alongside
version, update time and deletion state. The Room domain schema and
Planning v5 export remain unchanged.

* The sender emits one canonical `PlanningCommitmentRelationRecord` per
  changed ID after participation edits in `dayEdits`. The `endpoints`
  digest covers the ordered pair of commitment IDs, each commitment's
  scope, role, Orientation and creation time, plus scope kind and creation
  time. Independent status, order and edit clocks stay outside that identity.
  The `previous` array includes intermediate revisions. Delivery ACK state
  stays local. Relation add, reorder, remove and re-add are eligible.
* Both paths use the same version arbitration. The receiver checks prior
  state, immutable identity and endpoint evidence, then stages the winners.
  It validates the entire prospective live COMPONENT_OF graph, including
  paths known only to the receiver and paths across scopes. Shared Planning
  validation rejects cycles, self-links, duplicate live tuples and unavailable
  endpoints. A divergent equal revision blocks the receipt.
* An occurrence's participation and all incident edge retirements commit
  with one receipt. Removing a link alone leaves its participants intact.
  Detachment and split retire incident links. They do not imply carry.
  A missing prerequisite can request a full v5 retry. A failed graph or
  endpoint identity check rolls back the whole packet.
* The receiver checks the size of its live graph before loading it. More
  than 2,048 existing live edges or 1 MiB of live relation text requests
  full recovery. The existing 256-event suffix and 32 KiB image limits
  bound incoming changes. Tombstone history is read by exact ID. Live
  endpoint checks use batches of at most 400 IDs and verify scope and
  Orientation availability in SQL.

At coverage 15, carried participations still required full recovery.

[Filtered app-prod run 49111899475](https://github.com/phoenixway/forwardapp-android/actions/runs/49111899475)
passed all 191 tests on `4b7dbcfa0` without skips. Room loopback cases
compare relation state with indexed full merge, relay cross-day retirement
through three peers, and reach idle after reverse delivery of coalesced
revisions. A receiver-only cycle, conflicting reorder and removal, omitted
retirement and altered endpoint proof preserve the previous receipt.
Over 2,000 retired rows did not force full recovery for an independent
live edge. Physical phone acceptance remains deferred.

### Day task carry-forward (coverage 16)

Coverage 16 used Room mode 4 and capability 131072. Finish pending transfers
before upgrading. The new local capture layout preserves the shared
sequence and starts each direction from a fresh full baseline. Production
phone routing, Planning v5, the domain schema and existing backup formats
are unchanged.

* The command and an admitted relay annotate the standalone insert with
  `carrySource` in the same transaction. This marker lives only in the
  bounded transport journal. It identifies the source task in another
  Day. The receiver verifies the deterministic destination ID and the
  same copy and reset rules used by the command. Text and explicit
  priority changes may follow creation in the same suffix. An unmarked
  standalone creation still requires a full image.
* Planning V3 owns the new participation. Its existing provenance is
  `CARRIED_FORWARD / PLANNING_COMMITMENT / priorCommitmentId`. Resolve
  the prior task by deterministic participation ID within the prior
  scope, then verify the new task, participation, role and Orientation.
  This also permits later status edits and chains of carries. Neither
  recurrence identity nor yesterday's priority choices move with a task.
* Typed references, participation and outgoing composition travel as
  ordinary revisions. A result digest binds all three to the new task,
  including subsequent tombstones. Validation runs after graph admission
  and before publishing the receipt. The receiver never recreates edges
  from its own source graph. Only the author decides which links to copy.
  Existing participation and incoming edges stay with the original.
* The prior Day lookup reads at most 513 IDs and requests full recovery
  above 512. The outgoing history check allows up to 256 edges and 1 MiB
  of text per carried participation. The existing reference, image and
  journal bounds still apply. An expired marker or a source that can no
  longer explain the copy requires full recovery. Conflicting copies
  with the same ID and no shared predecessor block the delta. The full
  format has no task carry marker. There is no new conflict chooser.

[Filtered app-prod run 49114908432](https://github.com/phoenixway/forwardapp-android/actions/runs/49114908432)
passed 199 tests on `f80021911` with no skips. Three Room peers relayed
two successive carries and a later status change. Tests compare against
indexed full merge and cover a recurring source, coalesced notes, an
unlinked task after journal upgrade, competing copies, omitted metadata,
wrong origin and valid retry. After 257 additional edits displaced the
carry evidence, a full image restored the baseline and a subsequent delta
retired only the copy and its dependent links. This was loopback testing.
Physical phone acceptance remains deferred.

### Standalone Day task creation (coverage 17)

Coverage 17 used mode 4 with capability 262144. Drain
pending transfers before upgrading and start from a new full baseline
per direction. Reinstalling capture preserves the shared sequence.
The production phone listener continues to exchange full snapshots.

* The Day writer records the journal head immediately before its task
  callback. It marks only a new standalone INSERT in that interval,
  inside the same Room transaction as priority sorting, SOURCE and
  participation. Relay repeats this step on insertion. An ordinary
  upsert of an existing row cannot retroactively mark an older insert.
  A raw, unmarked standalone insert remains a full recovery barrier.
* A new task image has a null first predecessor and a `creation` digest.
  The receiver checks the exact canonical task, SOURCE and RELATED
  history, optional manual DAY.TASK participation, outgoing composition
  and the task's memberships in its Day theme document before committing
  the receipt. Explicit priority links travel in the task image.
  Orientation requires participation. Aspect and Workspace sources
  remain typed references. Creation carries no recurrence identity.
* Priority sorting can move other tasks. For a live standalone revision
  without creation evidence the receiver needs the exact prior task or
  an identical replay. The permitted changes are order, text, priority
  membership and revision metadata. An incompatible creation with the
  same ID blocks delivery. Independent IDs can converge with equal order
  values, preserving the canonical row values on both peers.
* Creation uses the existing image and reference bounds plus an 8 KiB
  assignment document limit. External task dependencies, unsupported
  execution changes and mixed writes outside coverage require full
  recovery. A task retirement alone can travel incrementally. Repository
  deletion also refreshed DailyMetric and Day progress, which at this
  stage required a full image. AI event delivery is outside this prototype.

[Filtered app-prod run 49127969498](https://github.com/phoenixway/forwardapp-android/actions/runs/49127969498)
passed 208 tests on `fb861f48e` with no skips. Nine standalone cases
exercise the repository creation command, three-peer Room relay, sorting,
typed references, themes, priorities, reverse notes edits, independent
inserts, conflicts, incomplete packets and valid retry. A task deleted
before delivery retained its tombstones. Repository deletion with metric
recalculation used full recovery and the next insert resumed incremental
delivery. The full merge fixture now uses the real DailyMetric DAO.
These were loopback tests. Physical acceptance remains deferred.

**Issue identified in coverage 17, addressed in coverage 18.** Each call to
`calculateAndSaveDailyMetrics` created a new UUID at version 1.
`getWeeklyInsights` counted rows as days. Repeated calculations
could therefore distort analytics even on one device.


### Day progress and task completion (coverage 18)

Coverage 18 used mode 4 with capability 524288. Finish
pending transfers before upgrading and start each direction from a fresh
baseline. The domain schema and the backup format do not change.
The production listener continues to use full snapshots.

#### Current record and history

Android uses `day-progress:v1:<dayPlanId>` for the current DailyMetric.
The whole plan ID is significant, including the calendar identity of a
keyed Day. Reads select one live record per plan. Before the first
refresh they prefer the latest live legacy row by effective edit time,
version and ID. A tombstone at the current ID suppresses older rows.
Backups and exact Restore keep all rows, including legacy observations.

The existing refresh commands aggregate live tasks in SQLite. The first
refresh seeds personal fields from the latest live observation with
personal data. Later refreshes retain the current record's observations
and creation time. An unchanged aggregate and matching plan progress
produce no write. Otherwise a Room transaction updates both the current
metric and the plan's completed minutes and percentage. The existing
task deletion remains visible before refresh. This is a stored summary
at the last refresh, not a live recomputation on every task insertion.

Normal metric merge remaps legacy plan IDs, preserves newer current
revisions and rejects divergent ties or incompatible personal fields.
Equivalent ties reconcile creation and edit clocks. Full Room checkpoint
validation compares the completed task identities at tied metric
revisions, using the existing task batches. Equal numbers alone would
miss two devices completing different tasks.

#### Incremental receipt

* Only the paired writer and admitted relay can annotate the two
  consecutive capture entries for the plan and metric. Other metric or
  progress writes still require full recovery. The shared suffix retains
  the digest of each previous pair, including intermediate revisions.
* A `day_progress` row carries the keyed plan ID, plan version, metric
  snapshot, predecessors and result digest. Plan progress and edit time
  are reconstructed from the metric. Task revisions include their
  previous completion flag, status and completion time. Task completion
  and undo require accompanying progress evidence.
* The receiver stages progress until task, reference and composition
  winners are known. It checks the calendar, revisions, personal fields,
  reconstructed digest and SQL totals, then saves the pair inside the
  receipt transaction. Missing completion evidence, malformed results
  and conflicting local totals roll back the packet. There is no new
  conflict UI. Unsupported changes and stale sender summaries use the
  existing full recovery path.

[Filtered app-prod run 49132536345](https://github.com/phoenixway/forwardapp-android/actions/runs/49132536345)
passed 195 tests on `230cc3a9f` without skips. Eight progress cases
cover legacy history and personal data, unchanged refresh, A→B→C relay,
coalesced deletion and undo, reverse delivery, creation and recurring
completion, metric arbitration and exact Restore. Corrupt or omitted
progress and conflicting completions block a receipt. The repository
deletion test now requires a delta. Validation used file-backed Room
and loopback connections. Physical phone acceptance remains deferred.

### Standalone Day task properties (coverage 19)

Coverage 19 used mode 4 with capability 1048576. Finish
pending transfers before upgrading and establish a fresh full baseline
in each direction. Production phone sync still uses full snapshots.

#### Local edit and capture

A repository save reads the live task, applies the edit, reorders the
Day by priority and refreshes any affected stored summary in one Room
transaction. Alarm reconciliation runs after commit using the final task.
For a standalone task, changing planned minutes or the points of a
completed task can affect a summary. Missing minutes and negative points
contribute zero. Editing properties alone does not start tracking a Day.
The single-Day lookup prefers the current metric ID and falls back to
the latest live legacy observation only when that ID is absent. A
tombstone at the current ID suppresses fallback.

Text-only edits retain the compact path. Changes to description, priority,
duration, start, due time, execution strictness or points use the task
image with predecessor evidence. They can travel with reordering, priority
membership and completion changes. The receiver also admits edits made
after creation, carry or detachment in the same retained history. These
edits cannot change ownership, recurrence identity or external references.
Unsupported project and attachment changes require full recovery.

#### Progress and conflict checks

The local journal marks revisions that can change stored totals with
`progressImpact`. Before sending a delta, the sender compares any stored
summary on each affected Day with SQL task totals. Stale totals require
full recovery. The receiver independently identifies affected Days from
the task images. It verifies incoming progress or checks the existing
summary against the final tasks before acknowledging the packet. A
missing required update rolls back the entire receipt. Completion and
undo still require explicit paired progress evidence.

Divergent property edits on live standalone tasks at the same revision
block the Room full retry even after retained history expires. The check
uses the existing batches of 100 IDs. User resolution remains pending.

[Filtered app-prod run 49136310889](https://github.com/phoenixway/forwardapp-android/actions/runs/49136310889)
passed 214 tests on `bbb31dd96` without skips. Coverage includes A→B→C
relay, timing and clearing fields, sorting, retained links, edits before
first delivery, metric lookup, transaction rollback, omitted progress,
conflicts and external dependencies. Validation used Room and loopback
connections. Physical phone acceptance remains deferred.

### Standalone Day priorities (coverage 20)

Coverage 20 used mode 4 with capability 2097152. Finish
pending transfers before upgrading and establish a fresh full baseline
per direction. Capture replaces the local Day journal and its triggers
to retain the previous priority type and order. Domain schema, backup
format and production phone routing are unchanged.

#### Creation and references

* The quick creation command and the Orientation-based Day priority
  command share the repository insert. The author marks that insert
  inside the transaction, using the same journal sequence check as
  standalone tasks. The sourced command also writes its typed Planning
  SOURCE in that transaction. A receiver repeats the marker only on a
  new insert so another peer can receive the creation incrementally.
  Raw inserts require full recovery.
* A standalone priority can be a focus or a responsibility on a verified
  live Day. It has no recurring key or legacy links. It may have one
  DAY_FOCUS → ORIENTATION SOURCE history, including a tombstone. Planning
  validates the typed reference. Quick creation needs no source.
* For a creation, the first predecessor must be absent. The creation
  digest covers the final priority, reference history, theme memberships
  and linked live task IDs among the changed tasks. The receiver checks
  the same result after staging all rows. Missing evidence rolls back
  the packet and receipt. Membership stays on the task. The inverse
  lookup only reads tasks in this packet, up to 256 IDs, each with at
  most 128 priority links and 8 KiB of stored membership. Independent
  receiver tasks do not enter the digest.
* The sender emits priorities before tasks. Existing task admission
  requires live same-Day priority endpoints. Conversion before first
  delivery can transmit the old priority and source tombstones together
  with the new series, occurrence and source.

#### Property edits and conflicts

A one-off priority can change title, notes, type, budget and order.
Budget may be absent or in the range 0–100. Text alone retains the
compact path. The editor may reorder one-off and recurring rows in
one transaction. Occurrence type still belongs to its series.
The receiver checks prior fingerprints and immutable fields before
applying changes. Concurrent edits to the same priority block delivery.
Full recovery also rejects tied live standalone revisions with divergent
Day, type, budget or order. No conflict chooser was added for priorities.

[Filtered app-prod run 49140129524](https://github.com/phoenixway/forwardapp-android/actions/runs/49140129524)
passed 241 of 245 tests on `f22a532e3`, including all seven new priority
cases. A full recovery test now uses an unmarked insert because ordering
is eligible for deltas. Three recurrence tests now provide keyed Day
fixtures and check materialization by plan. Only test sources changed.
[Focused retry 49141351373](https://github.com/phoenixway/forwardapp-android/actions/runs/49141351373)
passed exactly those four cases on `91652144c`. The two XML reports
cover 245 distinct passing cases without skips. A→B→C used file-backed
Room and loopback connections. Physical acceptance remains deferred.

### Day theme budget and order (coverage 21)

Coverage 21 used mode 4 with capability 4194304. Finish
pending transfers before upgrading and establish a fresh full baseline
in each direction. Capture replaces the local journal and triggers.
The domain schema, backup format and production phone routing are unchanged.

#### Ownership and capture

The existing Day theme owns its daily budget. The canonical DAY.THEME
commitment owns order and status. The Day theme stores a compatibility
projection of those Planning fields. Each budget or order save advances
the daily revision. A move also advances the Planning revision. The
two edit clocks can differ after a later budget change.

Capture retains the previous daily budget and order and records Planning
order changes separately under `day_theme_order`. The sender groups the
two histories by the canonical Day theme commitment ID. An unmatched
Planning edit or inconsistent projection requires full recovery. Inserts,
deletion, activation changes and definition edits including a carry
toggle remain outside coverage. The protocol neither edits reusable
Orientation content nor recalculates the carry rule.

#### Receipt and recovery

* One `day_themes` record carries the canonical daily image, prior
  daily digests and a digest of the final pair. When Planning changed,
  the record also carries `commitmentOrder`, the member version and
  update time and the `planningPrevious` digests. The receiver reconstructs
  only the changed fields of the existing member. Budget-only edits
  preserve that member and its clock.
* Both sides verify the keyed Day, deterministic theme and participation
  IDs, live definition, cut-over THEME Orientation, role, status, order
  and direct or carried provenance. For the initial keyed carry only,
  predecessor comparison ignores the first materialization clock while
  retaining the exact origin. A daily change leaves the dated carry
  defaults in the definition intact.
* A missing order change, conflicting predecessor or invalid pair aborts
  the receipt transaction. The existing Planning winner check guards
  member writes. Full Room recovery checks tied live budgets in batches
  of 64 IDs and leaves order conflicts to canonical Planning. A stale
  compatibility order alone cannot veto the daily budget.

[Filtered app-prod run 49150567704](https://github.com/phoenixway/forwardapp-android/actions/runs/49150567704)
passed 180 tests on `2c6edcfc3` without skips. Eight focused cases cover
reverse budget edits, assignment changes, two-theme reorder and A→B→C
relay, dated carry defaults and carried origin, missing proof and valid
retry, independent budget and order conflicts, stale projection and full
fallback. The reference merge compares both Day themes and commitments.
Validation used file-backed Room and loopback connections. Physical phone
acceptance remains deferred.

### Dated Day theme carry switches (coverage 22)

Coverage 22 used mode 4 with capability 8388608. Finish
pending transfers before upgrading and start each direction from a fresh
full baseline. Installation replaces the local Day journal and triggers.
The domain schema, backup format and production phone routing are unchanged.

#### Capture and replay

* An existing live, unarchived ThemeDefinition owns the dated rule.
  The editor and receiver use the same decision function. Each switch
  preserves earlier decisions, replaces the suffix from the selected
  Day and retains the legacy switch for dates before the first decision.
  The decision captures the budget and order at switch time. Subsequent
  daily edits leave these defaults intact.
* A `theme_definitions` record carries the initial extension digest,
  the bound Theme Orientation and an ordered list of edits. Each edit
  contains the decision, revision, clock and resulting digest. The digest
  excludes the write clock, device sync acknowledgement and projected
  Orientation text. A clock-only update has no decision.
* The sender reconstructs each transition from the prior local rule
  and checks it against the next revision. Both sides verify each
  replayed switch against its keyed Day, exact calendar start, live
  Day theme, Orientation and DAY.THEME participation. A missing source
  requires full recovery. The receiver can resume from an identical
  intermediate result after a reverse exchange. Replayed edits enter
  the local journal individually for the next peer.
* Identical revisions with equal intent keep the later clock. Divergent
  histories without a matching predecessor block delivery. No partial
  switch batch or receipt survives a failed transaction. Applying a
  switch alone never prepares, deletes or rewrites Day occurrences.
  Preparation still runs on explicit Day entry.
* Capture limits each old and new rule to 8 KiB. The definition read
  limit is 32 KiB of text. Each batch contains at most 64 edits and
  fits the existing 32 KiB image limit. Every edit consumes a slot in
  the 256-entry Day packet limit. Longer histories require a fresh full
  image. Definition creation, color/icon and lifecycle changes and
  insertion of carried Day themes remain outside incremental coverage.

[Filtered app-prod run 49162656642](https://github.com/phoenixway/forwardapp-android/actions/runs/49162656642)
passed 188 tests on `a9be31fa1` without skips. Eight focused cases
exercise A→B→C relay and Day preparation, preserved existing occurrences,
reverse edits from an intermediate revision, concurrent equal and
divergent switches, rollback and retry, legacy policy, 65-edit recovery
and mixed definition edits. The reference merge compares carry flags
and rules. Validation used file-backed Room and loopback connections.
Physical phone acceptance remains deferred.

### Dated Day theme materialization (coverage 23)

Coverage 23 used mode 4 with capability 16777216.
Finish frozen transfers before upgrading. Each direction starts with
a fresh full image. Installing the local Day journal replaces its
triggers and preserves the shared sequence. Production phone routing,
the domain schema and backups are unchanged.

* Explicit Day preparation records the initial Day theme together with
  its DAY.THEME participation. A `dated_theme` record contains the
  version-one Day theme, a null predecessor, the exact source commitment
  ID and a digest covering both initial facts. Both sides use the same
  Planning constructor. Later budget and order edits remain separate.
* Replay checks the canonical target ID, the keyed Days and the earlier
  source participation for the same Theme Orientation. It checks the
  effective dated decision, its original Day start, budget and order
  after all packet rows and before committing the receipt. This permits
  a new Day, a switch, preparation and subsequent edits in one transfer.
  The receiver records verified creations for delivery to other peers.
* Independent preparations with the same initial facts retain the later
  clock. A budget edit advances only the daily revision. In that case
  a later initial participation clock can still travel to a third peer
  without replacing the edited budget. An advanced Planning revision
  stays intact. Conflicting initial facts cannot silently replace each
  other.
* Tombstones, incomplete pairs, legacy carry, missing or superseded
  decisions and unmarked inserts require full recovery. A rejected
  packet leaves no partial Day or receipt. Unsupported lifecycle changes
  also require full recovery.

[Filtered app-prod run 49169777988](https://github.com/phoenixway/forwardapp-android/actions/runs/49169777988)
passed 196 tests on `f8280fd0f` without skips. Eight focused tests cover
A→B→C relay, independent preparation, later budget and order edits,
tombstones, rollback and retry, raw inserts, legacy and superseded
decisions. Validation used file-backed Room, loopback transport and
comparisons against full merge. Physical phone acceptance remains deferred.

### Day theme pause and resume (coverage 24)

Coverage 24 used mode 4 with capability 33554432. Finish
pending transfers before upgrading. Start each direction with a fresh
full image. Installation replaces the local Day journal and triggers,
preserving the shared sequence. Production phone routing, the domain
schema and the backup format are unchanged.

* Planning owns DAY.THEME participation. Pausing or resuming changes
  the commitment status and its daily `isActive` projection. Both
  revisions advance. An order change in the same edit shares those
  revisions. A later budget-only edit advances just the daily row.
* Capture retains the prior daily activity flag and the prior Planning
  status. The sender compares both sequences of order and status pairs
  after collapsing adjacent repeats. A pause followed by a resume still
  requires matching participation history even if the final status is
  unchanged. An unpaired history requires full recovery.
* When Planning changed, the `day_themes` record includes
  `commitmentStatus`, `commitmentOrder`, the member revision, clock
  and `planningPrevious`. Admission allows only ACTIVE and PAUSED,
  verifies the projection against the combined digest and checks each
  changed owner's predecessor before advancing it. An already applied
  result is idempotent. Invalid or conflicting changes roll back with
  the receipt. Divergent tied Planning revisions also block full merge.
* A daily pause leaves assignments and dated carry policy intact.
  A newly carried theme starts active even when the original source
  has since been paused. If the new occurrence itself was paused before
  sending, the transfer delivers its active creation first and the
  daily edit second. Tombstones and unsupported lifecycle writes still
  require full recovery.

[Filtered app-prod run 49173885218](https://github.com/phoenixway/forwardapp-android/actions/runs/49173885218)
passed 202 tests on `549acb322` without skips. Six new cases cover
reverse resume, two transitions between rounds, dated preparation with
A→B→C relay, malformed status and predecessor rollback with retry,
unpaired history and concurrent pause versus reorder. Validation used
file-backed Room, loopback connections and full merge comparisons.
Physical phone acceptance remains deferred.

### Day theme removal (coverage 25)

Coverage 25 used mode 4 with capability 67108864. Finish
pending transfers before upgrading. Each direction starts with a fresh
full image. Installation replaces the local Day journal and triggers
while preserving the shared sequence. Production phone routing, the
domain schema and the backup format are unchanged.

* Removing a daily occurrence retains its ID, last activity projection,
  budget, order and origin. Its DAY.THEME commitment becomes DROPPED.
  Both histories must start live, advance their own revisions and end
  with tombstones at the same time. The receiver verifies both sets of
  predecessors and the final pair. An identical retirement is idempotent.
  Unpaired changes, hard deletes and revivals require full recovery.
* A dated creation followed by removal before the next exchange sends
  the original active pair and then the retirement. Explicit Day entry
  respects the stored tombstone. The reusable definition, dated rule
  and other Days stay independent. A new dated occurrence whose source
  can no longer be proven live still requires a full image.
* The existing assignment document and composition records carry their
  own replacements and tombstones. After staging the packet, verify
  that no live membership or incident relation remains on either side
  of a retired commitment. An omitted cleanup or a receiver-only link
  blocks the receipt. The transaction rolls back without fabricating
  removals or changing unrelated memberships.
* Full recovery rejects live versus deleted daily rows tied at the
  same revision. After merge, check the deletion flags of matched
  daily and Planning winners in batches of 64 and check remaining
  links before recording the receipt. Older daily tombstones may
  predate Planning. No missing participation is synthesized.

[Filtered app-prod run 49176431381](https://github.com/phoenixway/forwardapp-android/actions/runs/49176431381)
passed 209 tests on `49bb78faf` without skips. Seven new cases cover
A→B→C retirement with partial assignment cleanup, repeat preparation,
creation and retirement in one round, incomplete packets with valid
retry, receiver-only assignments, and tied or divergent daily and
Planning winners. Validation used file-backed Room, loopback transport
and comparisons against full merge. Physical phone acceptance remains
deferred.

### Day theme appearance (coverage 26)

Coverage 26 used mode 4 with capability 134217728. Finish
pending transfers before upgrading and start each direction with a fresh
full image. Installation replaces the local Day journal and triggers,
preserving the shared sequence. Production phone routing, the domain
schema and backup format are unchanged.

* One save on a live, unarchived ThemeDefinition may change its color,
  icon and dated carry decision in a single revision. The existing
  `theme_definitions` record carries ordered edits. Each edit includes
  only the changed `colorArgb`, `iconKey` and/or `decision` together
  with version, clock and result digest. A clock advance for identical
  intent has none of these three optional fields.
* An appearance edit needs no carry rule. A later edit preserves the
  decision history and its original budget and order. The daily budget
  remains a separate Day edit. Common title and description stay with
  Orientation and are excluded from the definition digest and wire
  edits. The record still binds to the exact live THEME Orientation.
* Both sides replay each new revision and verify its result. An identical
  intermediate result allows reverse delivery to resume from that point.
  Identical revisions retain the later clock. A mismatched predecessor
  blocks delivery. Full admission checks tied live colors and icon keys
  in batches of 64, preventing a timestamp from settling a conflict.
* Icon keys and carry rules are bounded to 8 KiB each during capture.
  The 64-edit, 32 KiB image and 256-entry Day packet limits still apply.
  Oversized histories, mixed common-text writes and unsupported definition
  creation or lifecycle changes require a full image.

Filtered app-prod reports contain 215 distinct passing tests without
skips. [Appearance](https://github.com/phoenixway/forwardapp-android/actions/runs/49188315882)
passed six on `d21264d98`. [Themes](https://github.com/phoenixway/forwardapp-android/actions/runs/49232632520)
passed 79 and [other sync regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49232632253)
passed 130 on `adfc32cb2` with unchanged application and test code.
Use separate filtered jobs for these groups. The earlier
[combined run](https://github.com/phoenixway/forwardapp-android/actions/runs/49189200254)
reported a socket failure followed by JVM heap exhaustion and timed out.
Neither failure repeated in the split runs. Validation covered reverse
edits, A→B→C relay, tied revisions, tampering, rollback, retry and
oversized history with file-backed Room and loopback connections.
Physical phone acceptance remains deferred.

### Day theme title and description (coverage 27)

Coverage 27 used mode 4 with capability 268435456. Drain
frozen transfers before upgrading and start each direction from a fresh
full image. The optional Day journal gains subject evidence. Installation
preserves the shared sequence. The domain schema, backup format and
production phone routing are unchanged.

* The canonical managed subject owns both text fields. A `theme_text`
  record identifies the definition, the deterministic subject ID, title,
  nullable description, revision and update time. Its proof binds text,
  identity, type, creation time and revision. The sender includes earlier
  digests from the suffix so reverse delivery can start from an
  intermediate revision. Equal revisions with identical text retain the
  later clock. Different text requires a higher revision and a matching
  predecessor. Tied text conflicts also block full admission.
* Both sides check the live CUT_OVER mapping, THEME Orientation, live
  definition and absence of subject conversion. The combined title and
  description limit is 8 KiB. A definition projection write needs a
  matching subject change and matching final text on the sender. An
  isolated projection, incompatible identity, changed mapping or
  Orientation lifecycle update requires a full image.
* An edit made directly to the canonical subject is sufficient. The
  receiver projects its text into the definition. A null description
  projects as an empty string. This leaves the definition revision,
  carry rule, daily budget and Planning participation unchanged. An
  appearance edit in the same save follows its own revision history.
* Workspace branches precede Day edits. The receiver defers newer
  mapped Theme subjects and uses the existing transaction-local
  semantic endpoint digest to check both representations. Missing
  evidence or disagreement prevents a receipt. Full recovery checks
  tied subject text in batches of 64 before promotion.

Filtered app-prod runs on `8f337a6e5` passed 222 distinct tests with no
skips. [Theme text](https://github.com/phoenixway/forwardapp-android/actions/runs/49261699335)
covered seven cases, [theme regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49263115778)
covered 85 and [other sync regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49263115641)
covered 130. Tests used file-backed Room and loopback connections for
reverse edits, relay, mixed saves, missing Workspace evidence, tied
conflicts, direct projection refresh and lifecycle recovery. Physical
phone acceptance remains deferred.

### Manual Day theme creation (coverage 28)

#### Room negotiation

Starting with coverage 28, the opt-in Room exchange uses FAWN header
format 2. The four big-endian 32-bit words are magic `0x4641574e`,
format 2, mode 4 combined with the fixed Room capability 268435456,
and the exact Room coverage number. Both sides compare that number
before reading epoch state. A future coverage bump changes the number
without consuming another capability bit. Format 1 Room peers reject
the new header and vice versa. Preference and Workspace-only exchanges
retain their original three-word format 1 headers.

Drain frozen transfers before upgrading. Each direction starts from a
fresh full image. Installation replaces the optional Day journal and its
triggers while preserving the shared sequence. Production phone routing,
the domain schema and the backup format are unchanged.

#### Creation and replay

* A `manual_theme` record carries the initial definition and Day image,
  a null predecessor and a proof binding the editor input to the derived
  subject identity, mapping version, assessment revision and DAY.THEME
  participation. The definition's initial text is the input to the
  canonical creation command. Later changes use the subject text path.
* Both sides require a verified calendar Day, a live draft or active
  scope, matching creation clocks, version-one records, the deterministic
  daily ID and the initial dated decision including the original budget
  and order. The existing editor constructors reproduce the managed
  subject, THEME Orientation, assessment and revision, CUT_OVER mapping
  and manual participation. All eight rows are checked in the receipt
  transaction. The receiver records the same evidence for relay.
* A new Day precedes its manual theme. Dated occurrences, later edits,
  assignments and retirements follow the creation. A matching complete
  initial state is idempotent. Incomplete capture, incompatible identities,
  changed assessment history, scoring overrides, conversion or unsupported
  lifecycle changes require full recovery. A malformed proof rolls back
  the entire packet, including other new themes and the receipt.
* The initial image fits the existing 32 KiB limit. Combined title and
  description and the icon key each have an 8 KiB limit. The shared
  journal retains at most 256 changes. Creation coverage does not
  establish idle for subsequent assessment changes or the entire app.

Filtered app-prod runs on `88a2d3f94` passed 231 distinct tests without
skips. [Creation and headers](https://github.com/phoenixway/forwardapp-android/actions/runs/49266356222)
covered nine cases, [theme regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49267553066)
covered 92 and [other sync regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49267552643)
covered 130. Validation included file-backed Room, A→B→C loopback
delivery, full merge comparisons, combined edits, same-round retirement,
unmarked inserts, collisions, packet rollback and header compatibility.
Physical phone acceptance remains deferred.

### Assessment change detection (coverage 29)

The opt-in Room exchange keeps header format 2, mode 4 and the fixed
Room capability. Drain pending transfers before upgrading. Both peers
must negotiate 29 and establish a fresh full baseline per direction.
Installation adds the assessment triggers to an existing coverage 28
journal without discarding the shared sequence, retained rows or frozen
transfers. Domain schema, backup format and production routing stay unchanged.

* Inserts and changes to any persisted field except `syncedAt` on
  `orientation_assessments`, `orientation_assessment_revisions` and
  `orientation_scoring_overrides` advance the shared sequence in the
  caller's transaction. A marker without a delta family requires one
  full Room image for the entire pending batch. The marker holds no
  assessment JSON. A physical delete or primary key change raises the
  existing deletion barrier. These records are SEMANTIC_NOT_HIERARCHY.
* Only the editor or verified relay can claim initial live version-one
  assessment and revision inserts for a new theme. The claim requires
  the exact CUT_OVER subject and current revision after the command's
  starting sequence. Freeze requires five distinct markers including the
  three original creation markers, and verifies all eight domain rows.
  Independent edits, extra history and scoring overrides remain full cases.
* A failed receipt rolls back the receiver's domain writes and capture.
  The sender retries the same frozen image. A later supported change can
  then travel as a delta. An unchanged assessment suffix alone cannot
  establish [whole-app idle](WIFI-CHANGE-CAPTURE-CENSUS.md#remaining-proof-before-idle).

On `bddf72241`, filtered app-prod CI passed 241 distinct tests without
skips. [Assessment, creation and negotiation](https://github.com/phoenixway/forwardapp-android/actions/runs/49405266101)
covered 19 cases, including isolated changes, receipt rollback, retry,
trigger reinstallation, ACK-only updates, deletion barriers and A→B→C
theme relay. [Theme regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49406945827)
covered 92 cases. [Other sync regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49406945734/attempts/2)
covered 130 on retry after Maven returned HTTP 429 during Robolectric
setup. Physical acceptance remains deferred.

### Semantic relations, tags, views and conversion history (coverage 30)

The authenticated Room prototype now detects changes to
`orientation_relations`, `aspect_orientation_refs`, `saved_orientation_views`,
`managed_subject_tag_refs` and `managed_subject_conversions`. These records
are SEMANTIC_NOT_HIERARCHY. Ownership, identity, merge rules, domain schema
and production Android routing are unchanged.

* Both peers must negotiate 30. Drain pending transfers before upgrading
  and establish a fresh full baseline per direction. Installation adds
  any missing semantic triggers to an existing coverage 29 journal.
* Each insert or effective update except a `syncedAt`-only write creates a
  sequence marker in the existing bounded journal, including writes from
  accepted peer merges. No filter JSON, conversion history or tag text
  is copied into the journal. A marker requires one full Room image for
  the pending batch. The next batch can use deltas after confirmation.
* Versioned retirements travel through full merge. Physical deletion and
  primary key changes block acknowledgement without deletion evidence.
  Conversion history must still pass the canonical validation of the
  resulting subject and subtype.
* Both export and admission require explicit semantic collections,
  including scoring overrides and subject tags. An empty collection is
  valid. An omitted collection cannot advance the cursor. This check is
  specific to negotiated Room images. Ordinary legacy imports keep their
  existing compatibility rules.

Filtered app-prod CI on `72670788c` passed 102 distinct tests with no
skips. [Recovery and negotiation](https://github.com/phoenixway/forwardapp-android/actions/runs/49412797809)
covered 36 cases, including full-merge comparisons, A→B→C tag relay,
incomplete images, failed receipt rollback, frozen retry and return to
deltas. [Related regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49412847223)
covered 66 cases across Day, Workspace, delivery restart, semantic deletion,
tags and conversion history. Physical acceptance is still deferred.

### Standalone semantic identities (coverage 31)

The authenticated Room prototype requires coverage 31 on both peers.
Drain pending transfers before upgrading and establish a fresh full
baseline per direction. Existing checkpoint journals retain their
sequence and frozen bodies. The domain schema, production phone routing
and hierarchy authority are unchanged. Managed subjects, subtypes, legacy
mappings and the transaction marker are SEMANTIC_NOT_HIERARCHY.

* Existing Workspace and mapped Theme triggers still capture their
  supported edits. The additional triggers cover independent writes to
  `managed_subjects`, `orientations`, `aspects` and `legacy_subject_mappings`.
  They ignore `syncedAt`-only updates. Unclaimed edits require a full Room
  image for the pending batch. Physical removal and primary key changes
  block acknowledgement without deletion evidence.
* A subject written before its binding retains a bounded key. At freeze,
  a changed Workspace dependency in the same suffix must select a
  standalone owner whose binding or direction references that exact
  subject. Existing branch checks still apply. Binding-first writes use
  endpoint capture. A mixed unbound edit still requires full recovery.
* Manual Theme creation now requires eight distinct insert markers.
  The command or verified relay associates the subject, Orientation and
  CUT_OVER mapping with the other five markers in that transaction.
  Unmarked writes in either order remain full cases.
* Canonical Aspect conversion and import retire an Aspect subtype as
  part of a verified identity-preserving replacement. A transaction-local
  marker scopes the exception to that one subject and DELETE statement.
  The journal still requires a full image. Failure rolls back the replacement,
  conversion evidence and journal together. Unrelated deletions remain fenced.
* Full admission compares common subject and subtype data, and mapping
  data, on identical version and update time. Full merge would otherwise
  skip a subtype-only edit at a tied parent revision. Divergence leaves
  the frozen sender transfer and the previous receipt intact. Resolution
  of these conflicts remains a prerequisite for phone rollout.

Filtered app-prod CI on `4848b4a36` passed 279 distinct tests with no
skips. [Identity and Theme cases](https://github.com/phoenixway/forwardapp-android/actions/runs/49419415341)
covered 31 cases including both binding and mapping orders, unversioned
subtype conflicts, deletion barriers, A→B→C conversion, late rollback and
frozen retry. [Workspace and semantic regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49420921322)
covered 97 cases. [Day, Planning and recurrence regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49420918678)
covered 151 cases. Loopback validation used file-backed Room databases.
Physical acceptance remains deferred.

### Workspace content and lifecycle resolutions (coverage 32)

Both peers must negotiate coverage 32 and establish a fresh baseline
in each direction after draining pending transfers. Installation adds
the missing triggers to existing opt-in journals. The Room domain schema
and production phone routing are unchanged. Operational rows, local
resolution evidence and capture markers are SEMANTIC_NOT_HIERARCHY.

* Changes to `context_execution_logs`, `workspace_connections`,
  `workspace_backlog_entries`, `workspace_problems`,
  `workspace_problem_workspace_refs` and `workspace_problem_attachment_refs`
  require one full Room image for the pending batch. This works without
  an owner update. Both export and admission require all six collections,
  including explicitly empty ones. An unchanged write or an update only
  to `syncedAt` or `synced_at` does not advance the journal.
* Versioned retirement uses the canonical merge rules. A physical deletion,
  including a cascade, or a changed primary key blocks acknowledgement.
  Execution logs and attachments use Room upsert for both single and
  batch writes. This prevents ordinary log edits from producing deletion
  events and preserves receiver-only connections when a full merge writes
  an existing attachment. An attachment-only edit remains a capture gap.
* Only a resolution matching a standalone owner's current revision and
  deletion state appears in its export. A change to that proof selects
  the owner through the dependency journal. A complete branch can travel
  by delta. Other content still requires full recovery. Identical proofs
  and stale rows stay idle. Removing an active proof without a new owner
  revision requires evidence because omission cannot revoke the peer's
  copy. The existing branch fingerprint checks and explicit review choices
  remain in force. Review previews and pending choices remain local.

Filtered app-prod CI on `9072bec63` passed 196 distinct tests without
skips. [Workspace recovery and evidence](https://github.com/phoenixway/forwardapp-android/actions/runs/49429684336)
covered 26 cases including independent writes, rollback, frozen retry,
proof relay, incomplete images and receiver-only connection retention.
[Canonical stores and conflict decisions](https://github.com/phoenixway/forwardapp-android/actions/runs/49430879386)
covered 78 cases. [Related protocol and merge checks](https://github.com/phoenixway/forwardapp-android/actions/runs/49430879239)
covered 92 cases. Physical phone acceptance remains deferred.

### Attachment and checklist recovery (coverage 33)

The authenticated Room prototype negotiates coverage 33. Drain any pending
transfer and establish a fresh full baseline per direction. Installing the
triggers adds independent observation of `attachments`, `link_items`,
`checklists` and `checklist_items` to existing opt-in journals. All four
are SEMANTIC_NOT_HIERARCHY. Room schema 211 and the production full
exchange route are unchanged.

* A change to any of the four tables, even without a Workspace, connection
  or checklist header update, requires a full Room image for that batch.
  Updates limited to `syncedAt` or `synced_at` and identical writes leave
  the sequence unchanged. Physical deletes, including cascades, item-set
  clears and primary key changes block delivery pending deletion evidence.
  Single and bulk checklist and link upserts preserve identity and children.
* Admission requires four explicit arrays in the staged index before
  decoding. Missing arrays cannot default to an empty collection. The
  checkpoint writer reads matching local rows in batches of 64 and checks
  IDs for uniqueness within each incoming collection. It compares version,
  then update time, including tombstones. Older or identical projections
  leave local data intact. Divergent ties reject the transaction, including
  earlier writes and the receipt. This protects a receiver edit until it
  can travel in the reverse direction. User resolution of these conflicts
  is still required before phone rollout.
* The Attachment projection normalizes an absent owner to an empty string.
  Local role code and system status survive a negotiated update. They
  carry no peer authority. Checklist item order retains the legacy integer
  `order`. Android writes `order64` when the exact value exceeds the signed
  32-bit range and prefers it on read. Older readers only see the low 32
  bits. This cannot recover precision already lost in an earlier export.
* Related documents, music notes and scripts still lack independent
  capture. A receipt for an Attachment provides no evidence that a later
  edit to one of those records will advance the sequence.

Filtered app-prod CI on `d90d0b466` passed 217 distinct tests without
skips. [Attachment and checklist recovery](https://github.com/phoenixway/forwardapp-android/actions/runs/49528715397)
covered 31 cases including receiver-only children, 64-bit order, tied
edits, bidirectional idle after relay, deletion barriers, missing arrays
and retry after a late failure. [Canonical stores and related features](https://github.com/phoenixway/forwardapp-android/actions/runs/49530390668)
covered 94 cases. [Protocol and merge regressions](https://github.com/phoenixway/forwardapp-android/actions/runs/49530390837)
covered 92 cases. Physical phone acceptance remains deferred.

### Document, music note and script recovery (coverage 34)

Both peers negotiate coverage 34 after pending deliveries drain. Each
direction requires a fresh baseline. Installation adds three triggers
per table to existing opt-in journals. These payloads and their local
associations are SEMANTIC_NOT_HIERARCHY. Room schema 211, Workspace
placement authority and the production full exchange route are unchanged.

* The journal detects writes to `note_documents`, `music_notes` and
  `scripts` independently of any Attachment or Workspace revision.
  Effective changes and tombstones require a full image. Physical deletes
  and key changes require evidence. Single and bulk writers update in place.
  Repeating identical rows and setting only `syncedAt` leave the head unchanged.
* A negotiated full image requires explicit `documents`, `musicNotes`
  and `scripts` arrays before decode. Admission reuses the attachment
  version and update time comparison, including rejection of divergent
  ties. Local lookups read up to eight text rows at once. The base
  snapshot still holds the incoming collections in memory.
* The document editor saves a cursor-only change against the revision
  it read. This leaves the shared clocks untouched. Negotiated merge
  retains the local cursor, which the editor bounds when loading text.
  Null and empty content have the same wire representation. Document
  and music note Context IDs keep their existing snapshot semantics.
* Android exports optional script `description`. A missing description
  reads as null, so a newer revision can clear it. Earlier exports cannot
  supply a lost description. The script's local `contextId` stays outside
  the snapshot. Negotiated merge retains it on updates and leaves it
  unset for a new row. Workspace connections remain independent.

Filtered app-prod CI verified 147 distinct cases across three runs.
[Payload recovery](https://github.com/phoenixway/forwardapp-android/actions/runs/49614716186)
passed 25 on `1d18042be`. The [regression run](https://github.com/phoenixway/forwardapp-android/actions/runs/49616187333)
retried after a Maven rate limit and passed 120 of 121. All 115 cases
outside NoteEditorSafetyTest passed. One old editor assertion contradicted
the [standalone Note creation decision](../../project/DECISIONS.md#2026-10-13---r113-standalone-global-note-creation).
The [revised editor suite](https://github.com/phoenixway/forwardapp-android/actions/runs/49619762087)
passed all seven cases on `d199d8f67`, including blank draft suppression
and identity reuse. The count replaces the six old editor cases with
these seven. Production code was unchanged between these runs.
Physical acceptance remains deferred.

### Note and Goal recovery (coverage 35)

Both peers negotiate coverage 35 and establish a new full baseline per
direction after pending transfers drain. The two payloads and operational
placements are SEMANTIC_NOT_HIERARCHY. Historical Note locators remain
compatibility evidence. Room schema 211 and production routing are unchanged.

* Independent inserts, effective edits and versioned retirement in `notes`
  and `goals` require a full Room image even with unchanged placements.
  The staged index must contain both arrays. In-place single and batch
  writes preserve identity. Identical writes and ACK metadata stay idle.
  Physical removal or primary key change still requires deletion evidence.
* Canonical Note merge compares version alone. Divergent content at one
  version blocks the receipt, including a difference in update time.
  Historical `contextId` changes alone have no delivery obligation.
  A receiver-only live Note placement blocks a tombstone until the
  placement retires. Retrying the frozen image preserves later Day edits
  for the next transfer.
* Negotiated Goal admission reads local rows in batches of 64. Version
  precedes update time and a tombstone cannot be resurrected by clock skew
  at the same version. A divergent tie blocks the receipt except for the
  scoring columns rebuilt by `GoalDao.projectCanonicalScoring` when both
  sides have the same live CUT_OVER Goal mapping and scoring owner.
  Existing canonical assessment, immutable revision and override admission
  owns the final projection in the same transaction. Peer import does
  not invoke the local Goal authoring bridge. A change to a Goal-owned
  field such as relative size cannot use the scoring exception.
* Android Goal export retains the five legacy integers. If truncation
  would lose information, `exactScores` carries the Float coordinates for
  importance, impact, effort, cost and risk. The reader checks agreement
  with the integer fields. Optional `relatedLinks` preserves link type,
  target, display name and vault. Earlier readers only see the old
  projection. Earlier exports cannot establish the original precision
  or restore omitted links.
* The local Goal editor checks persisted assessment values and origins
  against the immutable revision. It uses the revision as the starting
  point to retain provenance after a peer edit. At unchanged evaluation
  status it updates only edited axes and weights. An effort-only change
  on an unassessed Goal cannot clear the initial importance or impact.
  A change of evaluation status still projects the full scoring input.

Filtered app-prod CI covered 152 distinct tests using the latest result
for each case. [Note and Goal recovery](https://github.com/phoenixway/forwardapp-android/actions/runs/49646020073)
passed 24 on `40fac997f`. The [wider suite](https://github.com/phoenixway/forwardapp-android/actions/runs/49647481194)
passed 126 of 127 on that commit. The effort-only edit changed a canonical
subject version unexpectedly. After fixing field-scoped projection and
revision validation, [all 26 scoring and authoring cases](https://github.com/phoenixway/forwardapp-android/actions/runs/49649802087)
passed on `f113bbb3a`. These replaced 25 prior results and added a
receiver edit and return transfer with provenance. No tests were skipped.

Three historical Android JSON exports had integer Goal fields. Those
exports predate the precision extension and cannot prove the source
columns were integers. Fractional scores were verified in file-backed
Room tests. A retained production database and physical peer exchange
remain unverified.

### Tactical mission and attachment recovery (coverage 36)

Both peers negotiate coverage 36 and establish a new full baseline per
direction after pending transfers drain. The two operational tables are
SEMANTIC_NOT_HIERARCHY. Planning and Orientation retain authority over
eligible participation and semantics. Room schema 211 and production
phone routing are unchanged.

* A mission insert, effective update or versioned retirement, or an
  insertion into `tactical_mission_attachment_cross_ref`, requires one
  full image for the whole pending batch. ACK-only updates stay idle.
  Physical deletion and changes to either part of a link identity record
  removal evidence. A missing pair in a snapshot cannot prove unlink.
* Both `tacticalMissions` and `tacticalMissionAttachments` must be arrays.
  Validate every logical `projectId` against the effective Workspace,
  including stale incoming rows. The typed writer persists only
  `project_workspace_id`. Negotiated admission rejects zero or duplicate
  mission IDs, unsupported payloads, duplicate pairs and missing endpoints
  in the sender image. A retained link may refer to a versioned tombstone.
* Compare local missions in batches of 64. A differing creation time for
  one ID or a lifecycle disagreement at the same version blocks the receipt.
  Otherwise version precedes update time, falling back to creation time.
  Different content at equal clocks blocks the receipt. Ignore `syncedAt`
  for this comparison. Legacy zero creation times round-trip, with a
  [remaining identity risk](../../project/BACKLOG.md#tactical-mission-identity-between-independent-devices).
* Single and bulk mission writes update rows in place. An ordinary merge
  also preserves receiver-only links through parent updates. Repeating a
  pair insert is a no-op. The separate `linkedAttachmentIds` property
  remains part of the mission payload. It cannot replace the pair table.
  Negotiated conflicts roll back the whole transaction. The existing
  delivery coordinator keeps the frozen transfer for retry.

Filtered [mission, link and required-array tests](https://github.com/phoenixway/forwardapp-android/actions/runs/49683707603)
passed 19 cases on `45463d051`. They include a failed mixed receipt,
retry of the original image, the next Day delta and bidirectional idle.
The [wider suite](https://github.com/phoenixway/forwardapp-android/actions/runs/49684699928)
passed 73 of 74 cases on the same commit. The failing owner rollback
fixture used two Plan IDs one millisecond apart on the same day. Calendar
identity admission correctly rejected the image before owner validation.
After separating the fixture dates, [both owner tests and the calendar conflict test](https://github.com/phoenixway/forwardapp-android/actions/runs/49685934900)
passed on `20c454db1`. Using the last result per case gives 95 distinct
passes and no skips. Physical peer acceptance remains deferred.

Two historical exports (December 8 and 16) shared 92 mission IDs and one
valid attachment pair each. No creation-time or tied payload conflicts
were observed. In both, 76 missions had a zero creation time. This sample
does not establish identity across independently authored databases.

### Tactical iteration and stream recovery (coverage 37)

Both peers need coverage 37 and a new full baseline in each direction
after outstanding transfers drain. The two tables are SEMANTIC_NOT_HIERARCHY.
Room schema 211, the local authority marker and production routing are unchanged.

* Both arrays must be explicitly present, including when empty. Effective
  inserts, edits, archive and versioned retirement require a full image
  for the pending batch. A physical delete or ID change requires deletion
  evidence. Single and batch upserts avoid replacement churn. Replays and
  `synced_at` changes alone leave the journal head unchanged.
* Before admitting Planning, compare each canonical iteration copy with
  its own side's Tactical scope and extension using the runtime projection.
  A discrepancy other than ACK metadata blocks the transaction. A
  standalone iteration on one side cannot silently acquire a canonical
  owner with the same ID on the other. Skip provisional writes for
  canonical cycles. The existing Planning stores arbitrate revisions and
  project the winning state once. A stale incoming copy cannot generate
  an outbound change merely by being overwritten during projection.
* Standalone iteration rows remain compatibility evidence. Their presence
  cannot create a Planning scope. Compare version first and then update
  time, falling back to creation time. The same order applies to mission
  streams, with local reads in batches of 64. Divergent ties, identity
  changes and disagreement on lifecycle at one version block the receipt.
  The reserved `general` stream is seeded separately on each phone, so
  creation times may differ. Only this live unarchived stream may be
  marked as default. Stream selection remains device-local.
* The [focused run](https://github.com/phoenixway/forwardapp-android/actions/runs/49710895073)
  passed 14 tests on `4bfd2c7a3`, including real canonical admission,
  start and close, independent defaults, ordinary merge replay, mixed Day
  rollback, frozen retry, return to deltas and bidirectional idle.

The [regression run](https://github.com/phoenixway/forwardapp-android/actions/runs/49711756249)
passed 69 further cases on the same commit. Together, 83 distinct
app-prod tests passed with no skips.

Two historical exports (December 8 and 16) each contained one iteration
matching the canonical scope and extension, with one valid default
stream. They shared the same creation identities. Independent creation
of [weekly cycles](../../project/BACKLOG.md#independent-weekly-tactical-cycle-creation)
still needs separate review. Physical acceptance remains deferred.

### Tactical activity slot recovery (coverage 38)

Both peers negotiate coverage 38 and establish a new baseline per direction
after pending transfers drain. Slots are SEMANTIC_NOT_HIERARCHY operational
routing state. The legacy Context FK remains in Room schema 211 under
[Context-FK.7](../../project/DECISIONS.md#2026-10-11---context-fk7-tacticalactivityslot-authority-boundary).
Production phone exchange remains full.

* Slot insert, reorder, versioned retirement and reactivation require one
  full image for the batch. ACK-only updates and identical replay stay
  idle. A change to `contexts.is_deleted` for a live slot forces a new
  target check. Physical deletion, including an FK cascade, and changes
  to either `id` or `context_id` require deletion evidence.
* Before freezing a transfer, the sender verifies that each live target
  exists in the filtered local Context set. The envelope still carries
  `contexts = []`. The receiver requires an explicit `tacticalActivitySlots`
  array and checks physical targets after final Workspace refresh in the
  receipt transaction. Live slots cannot target deleted or canonically
  retired Contexts. A historical tombstone still needs its FK. Reserved
  System targets block both sides. No Context or Workspace is synthesized.
* The shared DAO checks the slot ID and unique target together in batches
  of 64 and writes in place. Competing identities, including tombstones,
  cannot evict one another through REPLACE. Existing ordinary imports
  retain reserved-target filtering. Negotiated merge additionally checks
  creation identity and compares version before update time. A tied
  payload conflict or lifecycle divergence at one version rolls back the
  entire transaction. A higher version can reactivate the same slot.
* A missing receiver target leaves the frozen transfer pending. It can
  be retried unchanged if the target becomes available. There is no
  automatic recovery for a missing parent or a [physical cascade](../../project/BACKLOG.md#context-retirement-and-tactical-activity-slots).

The [focused run](https://github.com/phoenixway/forwardapp-android/actions/runs/49714361824)
passed 18 tests on `9358d2791`. Cases included the source validation
barrier, decoder and receiver rejection, rollback across batches, ordinary
import replay, bidirectional idle, mixed Day retry and return to deltas.
The [wider run](https://github.com/phoenixway/forwardapp-android/actions/runs/49715213994)
passed 96 of 98 cases on that commit. Two stale Beacon replay fixtures
carried current GroupScope records without the corresponding H1 placements.
After pairing those test inputs, [both deletion checks](https://github.com/phoenixway/forwardapp-android/actions/runs/49716813539)
passed on `373c0ae31`. The latest result for each of 116 distinct app-prod
cases passed with no skips. Physical acceptance remains deferred.

### Arc Quest recovery (coverage 39)

Coverage 39 replaces the opt-in checkpoint generation after pending
transfers drain. Room schema 211 and the production phone exchange
remain unchanged. Arc Quest is SEMANTIC_NOT_HIERARCHY under the existing
[Quest to Direction contract](../../project/DECISIONS.md#2026-11-20---arcquest-participation-survives-semantic-quest-to-direction-conversion).

* Independent edits to `arc_quests` trigger one full Room image for the
  pending batch. This includes changes to operational links, deferred
  rows and projections without a new carrier version. Physical removal
  and changes to ID, arc key or source require deletion evidence. The
  DAO uses in-place upserts. ACK-only updates and replay stay idle.
* The receiver requires the `arcQuests` array. Each incoming Strategic
  FOCUS must have one matching carrier with the same retirement state.
  After Orientation and Planning merge, both carrier copies are projected
  from the winning subject and participation before comparison. The
  Strategic adapter supplies the projection for title, description,
  order, status and participation retirement. Existing Strategic
  admission validates identity and ownership before the receipt commits.
* Operational links travel together with the winning carrier revision.
  Deferred participants have no FOCUS and retain their entire row.
  Retirement requires a version change. Version precedes update time.
  Conflicting identity, unresolved ties
  and attempted resurrection of a retired deferred row block the batch.
  Receiver-only carriers survive. Retiring participation leaves its
  Orientation intact. A mapped Quest converted to Direction retains the
  same carrier and participation.

The [initial 10 checks](https://github.com/phoenixway/forwardapp-android/actions/runs/49728788226)
covered independent operational and deferred edits, projection, conversion,
retirement, replay, conflict rollback and frozen retry followed by a Day
delta. After adding same-version retirement and incomplete participation
checks, the [wider run](https://github.com/phoenixway/forwardapp-android/actions/runs/49730108945)
passed 105 of 111 tests on `2e818bb80`. Six reorder tests assumed that
manual quests had a source ID and that insertion respected the supplied
order. The fixture now establishes the initial order and uses canonical
FOCUS identity. [All six](https://github.com/phoenixway/forwardapp-android/actions/runs/49731236574)
passed on `266a4c5c8`. The latest result for each of 111 distinct app-prod
cases passed with no skips. Physical acceptance remains deferred.
