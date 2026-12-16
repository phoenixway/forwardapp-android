# ForwardApp Backlog

## Context retirement and Tactical activity slots

Open risk (2026-12-16). Context deletion and canonical migration paths
call `ContextDao.insert(context.softDelete(now))`. The DAO uses REPLACE,
which can physically cascade to the slot before reinserting the parent.
Coverage 38 blocks acknowledgement of such removals. It cannot recover
a deleted slot or prove retirement to a peer. A peer missing the
physical Context also cannot admit even a slot tombstone.

Estimate medium (2–8 hours) to audit local retirement paths and test
explicit slot retirement plus an in-place Context update. Review mission
routing and reactivation before changing those writers. A portable
replacement for the target and FK retirement need a separate decision
under [Context-FK.7](DECISIONS.md#2026-10-11---context-fk7-tacticalactivityslot-authority-boundary).

## Independent weekly Tactical cycle creation

Open multi-writer risk (2026-12-16). `TacticalIterationRepository` uses
the week key as the first timeboxed cycle ID and local creation time
as `createdAt`. Two phones can independently create the same ID with
different creation times before pairing. Canonical Planning rejects the
identity conflict. This can block that exchange without losing either
cycle. The two sampled backups shared a consistent cycle.

Evaluate a creation identity policy for future cycles and explicit
reconciliation of existing collisions with references and participation
preserved. Estimated scope is large (at least one day). No identity or
migration change has been authorized.

## Tactical mission identity between independent devices

Open risk for multi-writer sync (2026-12-16). Estimated scope is large
(at least one day, including historical and cross-reference handling).
Room allocates integer IDs locally. Coverage 36 rejects different creation
times for the same ID, but equal timestamps and historical zero timestamps
cannot prove shared identity. Two independent missions with the same ID
and timestamp could be treated as successive revisions. Legacy exports
also use this ID for attachment pairs, carry history, Planning provenance
and Arc Quest links.

Before wider rollout, evaluate stable origin identity or baseline evidence
for existing pairs. Preserve references and historical IDs. Ambiguity needs
explicit review before merging. No identity migration has been selected.

## Wi-Fi multi-peer full exchange optimization

Status: DEFERRED / NON-BLOCKING (2026-11-26). Estimate: large (>=1 day).

Foreground auto sync currently exchanges full verified snapshots with each
peer every five minutes to avoid the global dirty ACK losing delivery to later
peers. A future protocol can use durable per-peer revisions or content hashes
to reduce CPU, bandwidth and battery cost, but must prove clock-skew safety,
deletion propagation, exact-version merge and independent peer acknowledgement
before replacing full exchange. Background operation remains unrequested.

## Connections command error containment when capability is absent

Status: OBSERVED / NON-BLOCKING for assessment NPE fix (2026-11-09).
Priority: UNSET. Estimate: small (0.5–2 h).

Device crash buffer has a distinct ForwardApp crash at 15:51:05: an uncaught
IllegalArgumentException (CONNECTIONS capability does not exist) from
CanonicalCapabilityInstanceStore.requireActiveInstance ->
CanonicalConnectionsRepository.requireActive -> createLinkAttachment.
Exact initiating UI path is not established from that truncated asynchronous
stack. Inspect the caller/availability gate and contain rejection as a visible
command error. Do not silently activate capabilities, manufacture owners or
weaken repository authoring admission. This is separate from the confirmed
release JSON/R8 crash at 19:33 and has not been fixed/physically verified here.

## Strategic Arc reorder cancellation / atomicity

Status: IMPLEMENTED / HOST VERIFICATION PENDING (2026-11-05).
Estimate: small (0.5–2 h).

User authorized the bounded fix. `CanonicalStrategicPlanningAdapter.reorder`
now wraps every existing canonical/carrier update in one outer Room transaction,
with cancellation checks between items and before completion. The ViewModel's
cancel-previous behavior remains intact. Six focused Room regressions cover
success, no-op, late carrier/canonical SQL failures, missing endpoint and
mid-command cancellation followed by a successful retry. Independent component
relation order and semantic identity remain unchanged. Room 206 unchanged.
The focused HOST run is currently waiting on cold-cache Gradle/Android dependency
downloads; no PASS is claimed until XML evidence is available.

## Historical GroupScope migration test fixture stops at Room 201

Status: OBSERVED / NON-BLOCKING / NOT DECIDED. Priority: UNSET.
Estimate: tiny (<30 min).

`Migration199To200GroupScopeCoverageRoomTest` opens current AppDatabase (206)
but registers only 199->200->201 and asserts user_version=201. It fails before
checking migration data with "migration from 199 to 206 ... not found". Refresh
the fixture's complete migration chain/current-version assertion, or isolate
the intended historical migration against its exported schema. This is test
harness debt, not evidence of a missing production migration. Discovered during
H1 container/root-admission regression checks; no schema change in that fix.

## DayTask -> Tactical action: canonical/free-form promotion boundary

Status: OBSERVED / NON-BLOCKING / NOT DECIDED. Priority: UNSET.
Estimate: small (0.5–2 h).

`DayPlanViewModel.addTaskToTacticalMissions` still authors a Mission from task
fields. For already canonical Day participation, a future explicit cutover should
reuse its Orientation, admit/reuse Tactical MISSION and link Day COMPONENT_OF
Mission. Preserve the distinct free-form DayTask boundary: no hidden Orientation
adoption merely to fabricate a relation. This reverse-horizon action is separate
from the completed Quest -> Tactical / Mission -> Today / Mission -> Arc V2 slice.

## Planning composition across recurrence replacement — policy follow-up

Status: NON-BLOCKING / NOT DECIDED. Priority: UNSET. Estimate: medium (2–8 h).

V1 composition correctly retires edges when an old Day participation is
tombstoned during recurrence split/replacement. That operation is not an
explicit carry-forward and therefore does not silently clone incident links.
If composition should survive logical-task replacement, agree the exact
one-to-one/one-to-many replacement semantics first, then add a narrow atomic
replacement-map command and recurrence regression tests. No hidden Orientation
creation or inferred relation transfer. Does not block explicit carry support.

<!-- R2A3P_DEVICE_PERF_ACCEPTED_2026_10_15 -->

## PERF-P2 - Remaining canonical runtime performance debt

Status: NON-BLOCKING / MEASURED

Correlated op=1 later located 2985 ms waiting to enter the Backlog read
transaction (73 ms actual read), with an overlapping redundant post-create
visibility transaction. Ordinary list/direct reads now use one coherent joined
SQL statement on the read path; new Goal creation without hashtag copies skips
the visibility no-op. HOST busy-executor regression PASS. Device follow-up must
also test rapid successive creation: initial Goal writes and full aggregate
read frames still use the transaction executor. This bounded fix does not
claim elimination of all global transaction contention.

Follow-up reproduction after the bounded fix still showed ~3.5 s from parser
result to list/scroll delivery. The user requested per-command timings before
further optimization: debug-only `BacklogAddTiming` now correlates write queue,
write stages, post-write hooks, read delivery and actual visible layout. Gather
fresh correlated evidence before attributing the delay to decoder or global
Mission sharing; neither speculative optimization was retained in this step.

2026-11-01 read-only Workspace quick-Add logs reconfirm this debt: reminder
parsing completed in ~4 ms, while three Mission read frames took ~1.3/1.7/2.1 s
and ProductRead assembly ~1.05 s during the same update burst. The bounded fix
shares Workspace's two Tactical badge consumers, consolidates Backlog snapshot
invalidation reads and replaces correlated whole-Goal inventory scanning.
It does not eliminate the remaining full ProductRead/Mission frame cost.
If device Add latency persists after this fix, profile the remaining graph
assembly/consumers and introduce narrower reads only with equivalent canonical
integrity checks. Estimate: medium (2–8 h), proposed follow-up, not a new
authority/cutover decision. No new end-to-end device timing is claimed yet.

R2A.3P removed the severe runtime regressions, but the physical historical
dataset still exposes bounded performance debt.

Measured remaining areas:
- ProductRead assembleFrame is still roughly 1-2 s;
- some database invalidations still lead to repeated ProductRead snapshot or
  projection work;
- concurrent/repeated ProductRead.project consumers should be consolidated
  where ownership permits;
- Hierarchy.project still repeats and costs roughly 0.10-0.20 s per measured
  execution;
- legacy Context Markers initialization measured roughly 4.8 s and should be
  classified for removal, deferral, or optimization during shell cleanup.

Reopen PERF-P2 when:
- the user again observes material CRUD/navigation lag;
- R2B browsing exposes unexpected jank;
- a dedicated performance-hardening milestone is scheduled.

Do not solve this debt by weakening canonical validation or by coupling new
lightweight browser surfaces to the full ProductRead graph.


Status: CANONICAL

This file stores work deliberately not being done now.

Use these classifications:

- `DEBT` - known technical or architectural debt.
- `DEFERRED` - accepted work intentionally postponed.
- `IDEA` - potentially useful direction not yet committed.

Do not copy TODO items from old plans here without checking whether they are
still relevant to the current implementation.

## DEBT

- Documentation corpus still contains mixed historical/current material that
  requires gradual classification.

- Remove the orphaned legacy Attachments ViewModels and the mixed
  `ContextRepository.getContextContentStream()` path after confirming no
  reflection/generated navigation integration depends on them. They are not
  part of the current Context Backlog or Attachments Library runtime, but keep
  obsolete mixed Backlog/CONNECTIONS semantics alive in source. Cost: `small`.

- Export shared JS validation entry points for BACKLOG and DIRECTION capability
  configuration, then replace the exact v1 mirrors currently used only by
  Desktop readonly Features status. The mirrors match the shared Kotlin codecs
  today (`BACKLOG` v1 `{}` and DIRECTION v1
  `{"autoLinkChildWorkspaces":boolean}`), but shared export should remain the
  long-term single validation authority. Cost: `small`.

- **DEBT — Desktop file-import adapter targets canonical-only Merge with a
  pre-canonical payload.** `DesktopWorkspaceSnapshotSyncAdapter` emits Context
  plus legacy BACKLOG data without coherent H1/canonical capability streams,
  while `SyncFileService` sends that result through the fail-closed normal
  Merge ingress. The H6 modern Android hierarchy boundary is now coherent H1
  presence and does not wait for this frozen client. Resolve Desktop import
  ownership independently (restore-only canonicalization or a genuinely
  canonical adapter). Cost: `medium`.

## DEFERRED

- **H6.E6k-L3d registered physical migration — COMPLETE / HOST VERIFIED / REAL
  HISTORICAL DB VERIFIED / LIVE UI SMOKE VERIFIED.** Schema 180 and registered
  `MIGRATION_179_180` run migration-time establishment before cleanup, remove
  Workspace parent/order, `context_parent_links`, MainBeacon embedded parent
  and `main_beacon_parent_links`, preserve `beacon_order`, and leave Context
  parent/order under Epic A. Historical backup DTO fields remain governed by
  B2. The immutable real schema-178 database was restored byte-identically and
  successfully migrated through bootstrap/integrity/UI closure.
  Cost: `done`.

- **Post-H6 compatibility follow-up — retire remaining non-hierarchy Workspace parent/order
  presentation dependencies.** The production V2 hierarchy boundary is now
  topology-free, as is the internal canonical owner/details DTO. Context
  Screen linked-target pickers are also topology-free. Current-owner parent
  display and automatic child-link filtering are now explicitly target-level
  and topology-free. The orphan Android Workspace Explorer/adapter has been
  removed, and the target-only `ProjectOption` picker DTO no longer carries
  unused parent metadata. Production `ContextPresentation` projection also
  emits no topology; its retained parent/order members are historical
  DTO/test-fixture shape only. Production V2 Restore reads parent/order from
  raw old-backup evidence, supplies it explicitly to H1 and frozen BACKLOG
  accounting, and creates canonical Workspaces topology-neutral from the
  outset. Ordinary V2
  Workspace bootstrap no longer projects Context topology. Exact-System first
  activation now consumes factory topology only before the durable marker,
  atomically neutralizes Workspace fields and records marker v2; marker-v1
  upgrades do not recapture V1. Current V2 canonical reference validation is
  topology-neutral while explicit pre-cutover compatibility retains its old
  check. Audit retained historical Restore/migration input before any Room
  column/index removal. The zero-caller Room BACKLOG dry-run adapter has been
  removed; the shared planner and schema migration remain. Modern
  Android full backup, Wi-Fi and canonical H1 selective-import producers
  already emit neutral Workspace topology, and production V2 merge normalizes
  compatible incoming Workspace rows before persistence. The equivalent
  Main Beacon output/merge projection is also complete. H6.E6c/E6d prove
  the current production Workspace runtime has no embedded-topology dependency,
  and H6.E6e decouples historical Workspace wire compatibility from Room
  `WorkspaceEntity` through `WorkspaceSnapshot`. Physical Workspace/MainBeacon
  hierarchy storage retirement is now complete in schema 180. Remaining work is
  raw historical Restore/DTO lifetime plus cross-client/Epic A dependencies.
  The
  retained `SharedContextSummary.parentId` is separate Desktop snapshot/import
  compatibility and needs its own future Desktop protocol decision. This work
  does not reopen or block completed H6. Cost: `medium`.

- **B2 follow-up — decide when the currently shape-supported historical Restore
  generations may be retired.** H6.E6g makes the existing support and malformed
  topology contract explicit: no numeric cutoff exists; pre-H1 input remains
  reconstructible, pre-v177 H1 recovery is exact-parity gated, complete H1 is
  authoritative, duplicate/ambiguous authority rejects, missing parents may
  promote to roots, anomalous order may normalize, and unusable legacy routes
  may be dropped without inventing PRIMARY authority. Three focused Restore
  characterization cases are HOST green. `WorkspaceSnapshot.parentWorkspaceId`
  and `workspaceOrder` therefore remain required while these historical shapes
  are supported. Future removal needs an explicit product support-window
  decision, not inference from existing version numbers. A/B/C may intentionally
  outlive H6 under the accepted closure policy. Cost: `small`.

- **H6.E7a COMPLETE / HOST VERIFIED — post-schema180 dead compatibility
  scaffolding retired.** Removed-table Room link entities/mappers, stale
  selective-import local-link output, and the unselectable
  `CURRENT_PRE_CUTOVER` production selector are gone. B2 Restore snapshots,
  migration compatibility, Desktop/shared, Epic A and current semantics are
  preserved. The subsequent durable checkpoint closed H6 with no remaining
  H6-owned implementation work.

- **H6.E6j COMPLETE — established-runtime MainBeacon raw-parent seams are
  retired.** Core Level/editor parent identity is exact-H1 occurrence state only;
  metadata save writes `parentBeaconId = null`; repository update rejects stale
  persisted or incoming embedded parent topology. Nested-create parent identity
  remains validation-only. Remaining physical MainBeacon topology debt belongs
  to finite pre-marker capture, raw Restore and schema-history compatibility.
  Cost: `done`.

- **DEBT — Operational-owner Context CUT is not transactionally fused with H1
  occurrence removal.** Context CUT -> Beacon and Context CUT -> NoBeacon
  commit occurrence removals separately from Beacon-association mutation, so a
  later failure can leave partial state. This is not GENERAL hierarchy
  authority and must not block H6 classification, but it needs a dedicated
  operational-owner transaction boundary. Cost: `medium`.

- **DEBT — Ordinary Workspace -> Beacon clipboard routing still crosses the
  historical Context-named DAO boundary.** Exact System ids route to
  `main_beacon_workspace_cross_ref`, while an ordinary Workspace id is routed
  toward the Context-FK branch and fails closed. Repair this in the canonical
  operational-owner repository, not by recreating Context. Cost: `small`.


<!-- BACKLOG_WORKSPACE_LIBRARY_PRODUCT_SURFACE_2026_10_16 -->

- **Backlog addition:** `#1`
- **Priority:** `UNSET`
- **Status:** `COMPLETE`

- **Workspace + Library product-surface adaptation.**
  Evolve the existing legacy Context-oriented UI into the canonical Workspace
  product surface rather than creating a parallel replacement screen.

  Scope:
  - adapt the existing Context screen into the canonical Workspace screen;
  - adapt the already-existing Context properties screen into Workspace
    properties instead of designing a second properties surface;
  - Workspace properties must read/edit canonical WorkspaceBinding relations
    to semantic entities using the established relation authority rather than
    legacy Context ownership;
  - the Workspace screen should expose an action to open one of its linked
    semantic entities in the corresponding canonical semantic editor;
  - Workspace rows in the Library should navigate to this canonical Workspace
    destination once the surface is ready;
  - product copy should prefer the shorter name `Library` over
    `Entity Library`, while internal implementation names may be migrated
    separately when useful;
  - Library needs explicit ordering controls, at minimum ascending/descending
    datetime ordering and other canonical sort keys justified by the existing
    catalog model, such as name ordering.

  Architectural boundary:
  Workspace remains an operational container. Adapting the old Context screens
  must not recreate Context as semantic identity, hierarchy authority or
  Planning owner. WorkspaceBinding remains an independent relation family.
  Opening a linked semantic entity is navigation to canonical identity, not
  ownership transfer.

  Split implementation into bounded slices:
  1. [x] canonical Workspace destination over the existing Context screen
     — R2D.1 COMPLETE;
  2. [x] canonical Workspace properties adaptation
     — R2D.2 COMPLETE;
  3. [x] Workspace -> linked semantic entity navigation
     — R2D.3 COMPLETE / PHYSICAL UX ACCEPTED;
  4. [x] Library naming and sorting polish
     — R2E.3 COMPLETE / HOST VERIFIED; physical smoke not performed.

  Cost: `medium/large`.

<!-- BACKLOG_DAY_THEME_DELETION_LIFECYCLE_AUDIT_2026_10_16 -->

- **Backlog addition:** `#2`
- **Priority:** `UNSET`
- **Status:** `OPEN`

- **Day Theme deletion lifecycle audit.**
  Independently audit deletion from the Day Theme home-screen flow and the
  adjacent Tactical Mission / Planning tombstone-status paths.

  Startup S4 proved one Strategic FOCUS tombstone defect
  (`isDeleted=true` with `status=ACTIVE`) and added bounded canonical recovery,
  but that evidence must not be generalized to Day Theme or Tactical Mission
  deletion without direct inspection and regression evidence.

  Scope:
  - trace Day Theme deletion from UI command through canonical persistence;
  - verify tombstone status/lifecycle invariants;
  - inspect adjacent Tactical Mission / Planning deletion paths only where they
    share actual code or authority;
  - add focused regression coverage for any proven defect;
  - preserve startup performance and schema 198 unless independent evidence
    requires otherwise.

  This backlog number records chronology only. Priority remains explicitly
  unset until Project Orchestrator triage.

  Cost: `small/medium`.

<!-- BACKLOG_MAINBEACON_PARENTAGE_SEMANTIC_FACT_20261018 -->

- **Backlog addition:** `#3`
- **Priority:** `UNSET`
- **Status:** `OPEN`

- **Define authoritative semantic MainBeacon-parentage fact for Library queries.**
  R2F.2C intentionally did not implement the proposed virtual
  `No MainBeacon parent yet` Library filter because the current canonical model
  cannot truthfully distinguish authoritative absence of MainBeacon parentage
  from unknown / legacy-ambiguous state at entity level.

  Required architectural outcome:
  - define the canonical entity-level fact or relation that means an entity has
    a MainBeacon parent;
  - define explicit `known parent`, `known none`, and `unknown` semantics where
    historical data cannot be classified safely;
  - define which canonical entity classes the relation applies to;
  - establish persistence / transport / merge / restore semantics only if a new
    durable fact is actually required;
  - preserve the distinction between semantic parentage, historical GroupScope
    provenance, exact-occurrence applicability, and H1 / Big Picture placement;
  - only after the predicate is authoritative may Library expose a virtual
    `No MainBeacon parent yet` query/filter.

  Must NOT infer semantic parentage or its absence from:
  - H1 root/nesting position;
  - Big Picture container membership;
  - missing GroupScope;
  - `GroupScope.groupSubjectId = null`;
  - occurrence `NATIVE / HISTORICAL / LEGACY_UNKNOWN` applicability;
  - title, Orientation kind, or other presentation heuristics.

  Big Picture placement must remain independent: adding or moving an occurrence
  does not establish MainBeacon semantic parentage.

  This backlog item owns the missing semantic fact, not the Library UI itself.
  The eventual Library filter is a consumer of that fact.

  Cost: `medium` pending discovery.

- **POSTPONED — canonical entity lifecycle UI/UX.** Legacy `Context` status,
  completion/scoring and Project-Management-style state are not Workspace
  properties. Orientation-like entities already have canonical lifecycle
  semantics, but editing must move to entity-aware Orientation/Aspect/Goal UI
  instead of recreating those fields on Workspace.

- **POSTPONED — canonical Workspace start-view policy.** Legacy
  `Context.defaultViewModeName` is no longer a capability-lifecycle authority
  and currently has no canonical Workspace persistence owner. Define the
  navigation/start-view behavior during the later canonical UI/UX adaptation
  rather than introducing a 1:1 replacement solely for compatibility.

- Define explicit deletion semantics for timestamp-only cross-client collections
  that currently support update freshness but cannot always represent physical
  deletion in an Android delta: `mainBeaconParentLinks` and
  `mainBeaconLevelStatuses`. Prefer an explicit owner-scoped authoritative-set
  contract where valid; otherwise add durable deletion metadata/versioning
  deliberately rather than inferring absence. `contextKeyProblems` no longer
  belongs to this debt after the schema-157 typed/tombstoned canonical cutover,
  and `contextArtifacts` no longer belongs to it after schema-165 hard removal.

- Remove legacy persisted `InboxRecord.hideInOwnerInbox` after the current
  cross-client Inbox policy has remained stable long enough to perform the
  schema/snapshot compatibility cleanup deliberately. It is no longer business
  authority.

## IDEA

None recorded yet.
