# Android Wi-Fi change capture census

**Proposed.** This inventory starts at the production full exporter in
`FullBackupLocalDataSourceImpl`, its paged Day writer, and
`SyncFileService.writeFullWifiBackupJson`. It identifies outgoing families and
the mutation surfaces that need coverage before incremental sync can advertise
an idle round. A row in this table does not establish complete write capture.

| Family | Exported collection or state | Write surfaces to trace |
| --- | --- | --- |
| Workspace and hierarchy | `workspaces`, H1 placements, group scopes, scope coverage, linked appearances, Big Picture presentation | Workspace and hierarchy commands, repair/bootstrap, merge and replacement Restore. H1 owns structural placement. Embedded Workspace and Beacon topology is neutralized on export. |
| Workspace features | Canonical execution logs, direction entries, problems and their Workspace/attachment refs, Inbox, connections, backlog, tags and presentation preferences | Canonical feature commands and sync stores. Include replacement of membership, movement across owners, and derived Goal/Inbox tag cache repair only where it changes exported state. |
| Semantic graph | Managed subjects, Orientations, Aspects, relations, Aspect-Orientation refs, Workspace bindings and capabilities, saved views, legacy mappings, managed tags and conversions | Canonical repositories, semantic lifecycle, adoption bridges, bootstrap, conversion and sync stores. Conversion history can be required even when another collection supplies the changed row. |
| Assessments | Current assessments, revisions and scoring overrides | Orientation repository, specialized adoption bridges, kind/lifecycle edits, scoring activation and bounded promotion. Current and history rows share closure with mappings and scoring. |
| Day occurrences and themes | Plans, tasks, focus items, reusable theme definitions, day themes, assignment documents, recurring series, daily metrics | Day commands, recurrence materialization/reconciliation, realization edits, and canonical Theme writes. Assignment documents are aggregate values. |
| Canonical Planning | Scopes, commitments, references, commitment relations and Day/Tactical/Strategic extensions | Planning commands, carry/materialization, sync stores and cutover/adoption. Respect each format's absent, empty and authoritative semantics. |
| Tactical and Strategic compatibility | Missions and attachment refs, iterations, streams, activity slots, arc quests | Trace specialized runtime mechanics and sanctioned deferred records alongside canonical Planning. Preserve their current authority and presence contract. |
| Legacy and compatibility | Filtered Context rows, Goals, legacy Notes, Context role profiles and items, Context configurations and structure items, Beacon carriers, groups, group members, Context/attachment cross-refs and Beacon level status | Trace old mutation entry points and current adapters. Export filters can suppress a row when a different table changes. Empty legacy arrays in the full exporter have no new writer authority. |
| Knowledge and activity | Documents, music notes, checklists/items, scripts, attachments, activity records, focus and user-state intervals, link items | Owner commands and attachment handling. Identify physical deletion, cascade, replacement semantics and referenced payloads before enabling sparse batches. |
| Chat and system | Conversations, messages, folders, AI insights and events, reminders, system apps, life management level statuses, life system states, recent projects | Runtime and background writers, sync ingress, and retention. Recent entries are filtered to the PROJECT discriminator. |
| Settings | Envelope settings and Day management runtime state | Envelope settings are read outside the Room export snapshot and full peer merge does not restore them. Runtime state participates in peer merge through DataStore after Room commits. Resolve its retry and capture contract separately before an all-family idle claim. |

## Explicit Workspace delivery on schema 211

Installing the checkpoint store on an owner-aware database adds
`workspace_dependency_changes`. Triggers on capability instances, Inbox
records, tag refs, bindings, direction entries and Workspace placements
store only the sequence and Workspace ID. For referenced subjects and
subtypes, `workspace_subject_changes` stores a subject ID once per write.
Freeze joins the retained keys to bindings and directions at the same cut.
Membership and linked-appearance triggers resolve the placement to its
Workspace ID and use the dependency journal. The independent
`workspace_container_changes` journal stores container IDs. Earlier
installations add missing triggers when the checkpoint store opens and
negotiate a fresh coverage-7 baseline. Capture ignores local ACK timestamps.
A shared floor prunes all five journals
to the latest 256 changes. An owner ID above 4096 bytes expires the retained
range. Physical deletion or identity reassignment sets the removal barrier.
Replacement suspends these triggers with the existing generation guard.
[Delivery contract](WIFI-INCREMENTAL-DELIVERY.md#workspace-dependency-delivery-coverage-7)

## Production local capture on schema 211

Owner and preference images use one sequence inside the committing Room
transaction. Each table stores its own typed image. The combined budget is
256 changes with up to 4096 UTF-8 text bytes per image. An oversized change
expires the preceding range in both tables. Only a committed head is a cut.
Capture covers all Workspace provenance values so a later sender can enforce
the narrower standalone delivery contract. The metadata is
`SEMANTIC_NOT_HIERARCHY`. The ACK timestamp is local.

The 210 upgrade rotates the generation, keeps user rows as baseline and
expires preference-only history. It retains any known physical removal
barrier. A lifecycle tombstone carries the owner's revision and deletion
flag. Physical removal records a barrier even when the image exceeds the
budget. JSON replacement suspends both writers and rotates the generation
atomically. The preference-only wire prototype uses coverage version 2 and
rejects the expanded journal before deciding idle or freezing a body.

## Production local capture on schema 210

Fresh creation and migration from 209 install the local capture tables and
triggers. The tables are SQLite metadata outside Room's entity schema and
outside snapshot export. Existing rows supply the baseline. Only later
changes are journaled. The default window retains up to 256 entries with at
most 4096 UTF-8 bytes of variable-length text per entry. An oversized image
advances the floor so an incomplete range cannot be used as a delta.

JSON replacement suspends capture before clearing tables and starts a new
generation after validation. The data replacement, history reset and
generation commit together. The journal and generation are
`SEMANTIC_NOT_HIERARCHY`. They do not confer any lifecycle or topology
authority. Android peer exchange continues to use the full exporter.

## First shadow capture candidate (prototype design)

Use `workspacePresentationPreferences`. Its canonical table has one row per
Workspace. The transport mapper includes the three preference fields, owner,
creation time, modification time and revision. It omits `syncedAt`. This
family is `SEMANTIC_NOT_HIERARCHY`. The shadow journal has the same
classification and confers no ownership over Workspace lifecycle or topology.

| Write path | Expected capture |
| --- | --- |
| `WorkspacePresentationPreferencesRepository` setters, toggle and remember | Capture revision changes in the same transaction as the preference write. A setter can bump the exported revision even when the visible setting keeps its value. |
| `mergeWorkspacePresentationPreferences` | Capture accepted remote winners for onward delivery. Replayed or losing records generate no change. |
| Exact ACK in the DAO | A write to `syncedAt` alone generates no change. |
| `SnapshotRestoreLocalDataSourceImpl` and migration seed | Establish a new baseline for restored or preexisting rows. A failed Restore must roll back the journal and generation together with user data. Recheck replacement and reset paths when introducing the generation table. |
| Workspace physical delete | The Room FK uses `ON DELETE CASCADE`. Capture removal locally and prove whether the supported delete path carries a replayable Workspace tombstone. A preference row has no independent tombstone, and its absence in a snapshot is not a delete command. |

Prototype capture under real Room transactions with local-only SQLite
triggers or an equivalent common transaction seam. For the trigger option
cover inserts, exported-column updates, and deletes. Verify against existing
database creation and migration paths before installing permanent triggers.
Keep the first prototype isolated from production transport and production
schema until the tests establish the write behavior.

Required cases are local change, remote winner, losing/replayed remote
write, legacy ACK-only write, Workspace cascade, late rollback and a stable
export cut while a later write commits. Compare the emitted changes with the
canonical full exporter. For this first family, a sparse export remains
blocked until Workspace deletion, owner closure and reseeding are covered.

## Room prototype on schema 208

All five cases passed on `3309d7927`. The filtered app-prod JUnit report
recorded zero skips, errors or failures. [CI run](https://github.com/phoenixway/forwardapp-android/actions/runs/48683677557)

The experiment installs triggers only on the test database. It stores ordered
copies of exported preference fields, including null values, and the previous
image on physical deletion. The capture predicate compares exported values
with SQLite's null-safe `IS NOT`. This covers a same-version merge winner with
a later timestamp and excludes ACK-only updates. A frozen journal boundary
can still reproduce an earlier value after the live row changes.

`CanonicalWorkspaceRepository.tombstone` writes a versioned owner tombstone.
The preference FK continues to reference the owner and the live UI lookup
hides it. A physical cascade produces a local removal observation. Turning
that observation into a replayable remote deletion requires owner lifecycle
evidence.

The replacement experiment suspends capture inside the live Room transaction
before invoking the actual `TransactionAwareRoomClearer`. This is necessary
because the clearer enumerates application tables, deletes their contents and
checks that each table is empty. An active DELETE trigger could repopulate a
journal already cleared earlier in that loop. Capture stays suspended while
the restored rows are inserted. A new generation becomes visible on commit.
On rollback the old generation, captured changes and preference values return
together. The experiment exercises the clear and reseed boundary. Integration
of that boundary into the full JSON Restore entry point is still pending.

Before permanent installation, verify a file-backed database across close and
reopen, both fresh creation via `DatabaseModule.provideAppDatabase` and upgrade
via `ALL_MIGRATIONS`, plus a full Restore with a late failure. Configure a
storage bound for shadow images before enabling capture on users' databases.
The per-row sequence identifies changes within this family. A cut read in a
Room transaction observes committed work. An arbitrary intermediate sequence
is insufficient evidence that a multi-row domain transaction is complete.

## File-backed lifecycle and JSON Restore

`WorkspacePreferenceCaptureFileRoomTest` uses named Room databases. The fresh
database installs the prototype in the creation callback. The upgrade starts
from exported schema 207 with a stored preference, runs the 207→208 migration
and installs the prototype in the migration transaction. Existing rows form
the baseline. Closing and reopening the file must preserve the generation,
captured changes and ability to record further writes. Prototype installation
is test-only. A later production rollout needs its own migration from the
then-current schema.

The JSON fixture contains one Workspace and its preferences. The file goes
through Android URI reading, wire admission, canonicalization, and the
production Room replacement transaction. The test writer restores this
family and implements the transaction writer's before-clear and
after-validation hooks. The latter rotates the generation and can inject a
failure just before commit. Assertions after reopening the file distinguish
rollback from success and verify that only a successful replacement proceeds
to restore settings. Unrelated activation services are test doubles.

The import item count includes Workspace and preference rows. Previously
a backup containing only this pair could be rejected as empty.

The app-prod JUnit report for `d68fbbf70` records three passing tests and
zero skipped tests. [File-backed Room test run](https://github.com/phoenixway/forwardapp-android/actions/runs/48686468451)

## Bounded history and offline peers

The preference prototype keeps the latest 256 revision images by default.
Each image has a fixed number of integer fields and at most 4,096 bytes of
variable-length text (Workspace ID plus view mode). Together these limits
cap retained text at 1 MiB plus bounded row and index overhead. SQLite
database pages, WAL, domain tables and frozen transfer files have separate
storage costs. The numbers are prototype budgets.

Each effective write increments the generation's head. In that same
transaction the capture trigger advances a floor, removes images through
that floor and appends the new image. A row over the text budget advances
the floor to the new head and clears the retained suffix. The domain write
can commit and a new baseline can include the value. The independent head
survives an empty journal. A failed transaction rolls back pruning and
cursor metadata together. Eviction does not modify peer acknowledgements.

A cursor equal to the floor can read the entire suffix. An older cursor
requires agreement on a fresh direction epoch and a mergeable baseline at
a committed cut. The test uses the normal preference winner comparison on
the receiving database, including preservation of receiver-only rows. Other
peers continue from their own checkpoints. Reconcile an outstanding
transfer against the last receipt or its frozen file first. Never regenerate
an evicted transfer from today's data under its old ID.

A physical preference deletion records its sequence in the generation even
after eviction. A peer behind that deletion (including one starting a fresh
epoch) requires independent, versioned deletion evidence before it can
receive a new baseline or delta. The prototype blocks that direction while
the evidence is unavailable. A before-image or an absent row cannot
authorize a remote delete. The default full-exchange path on devices is
independent of the prototype.

JUnit reports on `99641b310` record seven passing protocol cases and twelve
passing Room cases, including four retention scenarios. The offline rejoin
test uses three separate databases with the Workspace owner already present
on all peers. It exercises the preference scope in process.
[Protocol tests](https://github.com/phoenixway/forwardapp-android/actions/runs/48741855822)
[Room tests](https://github.com/phoenixway/forwardapp-android/actions/runs/48741855842)

### Day and Planning capture in the opt-in checkpoint store

Since coverage 9 the store observes all columns except `syncedAt` on the following Room
211 tables. Insert and physical removal always affect the shared sequence.

| Scope | Tables |
| --- | --- |
| Execution | day_plans, day_tasks, day_focus_items, daily_metrics |
| Theme and recurrence | theme_definitions, day_themes, day_theme_assignment_documents, canonical_recurring_series |
| Common Planning | planning_scopes, planning_commitments, planning_references, planning_commitment_relations |
| Extensions | day_planning_scope_extensions, tactical_planning_scope_extensions, strategic_planning_scope_extensions |

Legacy theme documents, activation markers and DataStore are outside this
capture. Coverage 10 retains the prior priority IDs and Realizes override for
eligible task updates, and the earlier assignment aggregate for same-plan
assignment edits. An assignment insert records absence. Scheduling, new
occurrences and Theme lifecycle remain full-image barriers.
[Protocol and fallback](WIFI-INCREMENTAL-DELIVERY.md#day-assignments-and-occurrence-edits-coverage-10)

### Standalone recurrence capture

Coverage 11 records creation of all three personal Day rows, standalone
series creation and template updates, and new recurring tasks and priorities.
Template projections retain previous version, origin revision, task fields,
priority budget and prior Realizes data. Any unsupported intervening edit
forces full recovery for the range. No new domain authority is introduced.
[Admission and limits](WIFI-INCREMENTAL-DELIVERY.md#standalone-recurrence-delivery-coverage-11)

### Recurrence lifecycle and priority provenance

Coverage 12 records previous end dates and deletion flags for series,
occurrences, retired one-off priorities and typed priority SOURCE rows.
Other reference changes remain full-image barriers. A schedule split
retains individual old and new identities. The journal stores transport
evidence only. Recurrence V2 and Planning V3 retain their existing authority.
[Admission and limits](WIFI-INCREMENTAL-DELIVERY.md#priority-sources-and-recurrence-lifecycle-coverage-12)

### Recurring task participation

Coverage 13 adds typed DAY_TASK SOURCE and deterministic MANUAL DAY.TASK
records to the Day suffix. Capture retains previous order, schedule and due
times for authored tasks, plus previous status, priority level and order
for participation. These are local transport proofs. Planning V3 owns
references and participation, and recurrence V2 owns schedules and occurrence
identity. This slice is SEMANTIC_NOT_HIERARCHY.
[Protocol and limits](WIFI-INCREMENTAL-DELIVERY.md#recurring-task-sources-and-participation-coverage-13)

### Detached task and RELATED capture

Coverage 14 adds `detachedFrom` to the local Day journal. The replacement
writer or admitted relay annotates the standalone insertion inside the
same Room transaction. Unmarked inserts remain full-image barriers.
Canonical DAY_TASK RELATED rows share the existing reference revision
capture. Recurrence V2 owns occurrence identity, Planning V3 owns the
links and Day Theme documents own membership. The journal remains
SEMANTIC_NOT_HIERARCHY transport evidence.
[Pair admission and limitations](WIFI-INCREMENTAL-DELIVERY.md#detached-tasks-and-related-references-coverage-14)

### Planning composition capture

Coverage 15 records insertion and forward revisions of COMPONENT_OF rows,
including order changes, explicit re-add and incident link retirement.
Changing the durable tuple or creation time requires full recovery.
Physical removal remains fenced. Planning V3 owns the graph and its
lifecycle. This is SEMANTIC_NOT_HIERARCHY transport evidence.
[Admission and bounds](WIFI-INCREMENTAL-DELIVERY.md#planning-composition-coverage-15)

### Day task carry capture

Coverage 16 records the source task ID on a retained standalone insertion
when the Day carry command or an admitted relay creates it. Capture also
recognizes DAY.TASK participation with CARRIED_FORWARD provenance. The
marker expires with the journal. It adds no field to the task, commitment
or backup. Planning V3 owns participation, typed references and composition.
This is SEMANTIC_NOT_HIERARCHY transport evidence.
[Carry checks and limits](WIFI-INCREMENTAL-DELIVERY.md#day-task-carry-forward-coverage-16)

### Standalone task capture

Coverage 17 marks authored one-off task inserts in the retained journal
and captures accompanying order revisions. The marker expires with the
suffix. Planning V3 owns typed references, participation and composition.
Day tasks own explicit priority membership. Day theme assignment
documents own theme membership. No new domain column or backup field
is introduced. This is SEMANTIC_NOT_HIERARCHY transport evidence.
[Creation and revision checks](WIFI-INCREMENTAL-DELIVERY.md#standalone-day-task-creation-coverage-17)

### Day progress capture

Coverage 18 captures task completion, undo and the paired writes of
the plan and its current metric. Plan and metric updates without the
command's paired evidence remain full recovery barriers. Execution
and evidence own these values. The journal is SEMANTIC_NOT_HIERARCHY.
[Identity, recovery and bounds](WIFI-INCREMENTAL-DELIVERY.md#day-progress-and-task-completion-coverage-18)

### Standalone task property capture

Coverage 19 admits scheduling, description, priority, duration, strictness
and points through the existing task image. The local `progressImpact`
marker limits sender checks to Days whose stored totals may have changed.
The receiver derives that set independently. This journal evidence is
SEMANTIC_NOT_HIERARCHY. Task, Planning and progress ownership, domain
schema and backup format are unchanged.
[Admission and limits](WIFI-INCREMENTAL-DELIVERY.md#standalone-day-task-properties-coverage-19)

### Standalone Day priority capture

Coverage 20 extends the local authored insert marker to one-off
`day_focus_items`. The journal retains `priorFocusType`, prior order
and budget for predecessor reconstruction. A creation digest binds
Planning SOURCE history, theme memberships and affected task links.
Ownership stays with the Day item, typed Planning references, Day theme
assignment documents and Day tasks respectively. All of this transport
evidence is SEMANTIC_NOT_HIERARCHY.
[Admission and bounds](WIFI-INCREMENTAL-DELIVERY.md#standalone-day-priorities-coverage-20)

### Existing Day theme edits

Coverage 21 captures budget and order changes on live `day_themes`
rows and order revisions of existing DAY.THEME commitments. The local
`priorThemeBudget` and `day_theme_order` evidence is SEMANTIC_NOT_HIERARCHY.
Planning V3 owns the order. The daily order column is a
TRANSITIONAL_PROJECTION. The daily budget stays with the Day theme.
Definition changes, carry rules and lifecycle writes still require
full recovery.
[Pair validation and recovery](WIFI-INCREMENTAL-DELIVERY.md#day-theme-budget-and-order-coverage-21)

### Dated carry switch capture

Coverage 22 records the previous `carryForward` and bounded `carryRuleJson`
for eligible updates of existing `theme_definitions`. The journal carries
SEMANTIC_NOT_HIERARCHY evidence. The extension owns the switch and
decision history. Orientation owns common text. Daily rows, assignments
and Planning participation are independent of switch replay.
[Replay and recovery](WIFI-INCREMENTAL-DELIVERY.md#dated-day-theme-carry-switches-coverage-22)

### Dated Day theme materialization

Coverage 23 adds SEMANTIC_NOT_HIERARCHY evidence to the optional local
Day journal. Triggers leave candidate inserts and initial clock advances
without a supported family. Only explicit dated preparation or verified
relay can mark matching writes after the transaction's starting sequence.
The marker records the original budget, order and exact source commitment.
A verified initial member clock can advance independently after a budget
edit. Raw writes cannot acquire delivery rights from matching values.
Planning V3 owns participation, status and order. Daily status and order
are TRANSITIONAL_PROJECTION. The daily row owns the budget.
[Pair validation and recovery](WIFI-INCREMENTAL-DELIVERY.md#dated-day-theme-materialization-coverage-23)

### Day theme pause and resume

Coverage 24 extends the optional Day journal with `priorThemeActive`
and replaces `day_theme_order` with `day_theme_participation`. Prior
order and status identify the earlier Planning revision. The journal
and Planning V3 participation are SEMANTIC_NOT_HIERARCHY. The daily
`isActive` and order fields remain TRANSITIONAL_PROJECTION. Capturing
both histories lets the sender detect unpaired intermediate transitions.
[Status validation and recovery](WIFI-INCREMENTAL-DELIVERY.md#day-theme-pause-and-resume-coverage-24)

### Day theme removal

Coverage 25 records the prior live activity projection as
`priorThemeStatus` and accepts the paired retirement of an existing
daily row and DAY.THEME participation. Planning V3 owns DROPPED
status. The retained daily order and activity fields remain
TRANSITIONAL_PROJECTION. The journal, Day occurrence, assignments
and Planning composition are SEMANTIC_NOT_HIERARCHY. Each dependent
owner supplies its own revision. No new backup field is needed.
[Removal and recovery checks](WIFI-INCREMENTAL-DELIVERY.md#day-theme-removal-coverage-25)

### Day theme appearance

Coverage 26 adds `priorThemeColor` and `priorThemeIcon` to the optional
Day journal alongside the previous carry decision history. These fields
are SEMANTIC_NOT_HIERARCHY evidence. ThemeDefinition owns color, icon
and dated carry policy. The title and description columns remain
TRANSITIONAL_PROJECTION of the linked Orientation. Appearance edits
alone leave the daily row and Planning participation intact.
[Replay and conflict checks](WIFI-INCREMENTAL-DELIVERY.md#day-theme-appearance-coverage-26)

### Day theme title and description

Coverage 27 records predecessor text from `managed_subjects` for a
mapped THEME Orientation. A separate `theme_projection` marker checks
writes to the definition copy regardless of their order in the editor
transaction. Only the subject supplies text to the delta. Subject,
mapping evidence and journal entries are SEMANTIC_NOT_HIERARCHY.
Definition title and description remain TRANSITIONAL_PROJECTION.
No Workspace binding, hierarchy or legacy ownership changes.
[Receipt and Workspace checks](WIFI-INCREMENTAL-DELIVERY.md#day-theme-title-and-description-coverage-27)

### Manual Day theme creation

Coverage 28 marks the three newly inserted definition, daily and
participation journal entries only within the editor transaction or
verified replay. The marker binds the exact IDs and stores the initial
command once in `manualThemeImage`. Unmarked inserts remain full-image
barriers. The semantic subject, THEME Orientation, assessment and its
revision, CUT_OVER mapping, definition, Day occurrence, participation
and journal evidence are SEMANTIC_NOT_HIERARCHY. The definition's
common text and the Day status and order stay TRANSITIONAL_PROJECTION.
No Workspace or hierarchy authority changes.
[Creation and negotiation](WIFI-INCREMENTAL-DELIVERY.md#manual-day-theme-creation-coverage-28)
