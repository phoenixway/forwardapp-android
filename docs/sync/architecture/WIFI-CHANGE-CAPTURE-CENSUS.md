# Android Wi-Fi change capture census

**Static source census of coverage 39, Room schema 211.** Production Android
manual exchange and foreground auto-sync still use full snapshots. Coverage
below refers to the explicitly installed, authenticated Room checkpoint
prototype. The legacy dirty and timestamp routes have their own selectors
and ACKs. Those routes provide no evidence about the checkpoint's head or
whether an individual peer committed a change.

## Export and capture boundaries

The production peer envelope is assembled by
[SyncFileService.writeFullWifiBackupJson][file-export],
[FullBackupLocalDataSourceImpl.withFullWifiSnapshot][export] and
[WifiSnapshotEnvelopeWriter][envelope]. The exporter loads its base and
canonical fields in one Room transaction and pages `dayPlans`,
`dayFocusItems` and `dayTasks` inside that transaction via [DaySnapshotPages][pages].
The envelope explicitly writes `contexts = []`. The filtered Context rows
returned by `loadFullSnapshotBundle` still matter to backup and older callers.
They have no write-dependent field in this peer envelope. The checkpoint
sender checks live slot targets against those local rows before encoding.

**Delta** means a bounded operation exercised by the cited coverage
contract. **Full** means capture sees the write, but a delta cannot represent
it in that case. The sender may freeze a full Room image when merge can
preserve the change. **Untracked** means an exported change can occur without
a corresponding checkpoint observation. A full image can include untracked
Room data when some other event happens to cause an exchange. That coincidence
cannot establish idle. **Deletion evidence required** means a captured physical
removal or key change can block both formats. Omission in a mergeable full
image cannot retire the receiver's copy.

[WorkspacePreferenceCaptureStore][owner-capture] installs Room triggers for
owners and preferences on production databases. The rest of the coverage 39
triggers are installed by [WifiDeliveryStore.install][delivery]. These
observe effective inserts, updates and deletes according to their table
predicates, regardless of whether the writer is a command or Room merge.
An observation can be a retained row/key, a Day entry without an eligible
family, or an expired suffix. `syncedAt` ACK-only updates are ignored by the
capture predicates. Full serialization can include that bookkeeping for
some entities. Domain parity should compare the effective replicated values.

## Workspace, hierarchy and semantic graph

| Peer export | Verified delta and captured full cases | Untracked writes and deletion boundary |
| --- | --- | --- |
| `workspaces` | **Delta** for admitted standalone owner revisions, including lifecycle with the required dependency and review evidence. The trigger covers identity, name/description, role, clocks, version, provenance, source Context ID and deletion. **Full** for captured non-standalone changes and incomplete branches. Embedded parent and order are neutralized by `toWorkspaceSnapshot`. | `lifecycleResolution` is projected from [`workspace_resolutions`][resolution] for the matching standalone revision and deletion state. [Resolution capture][resolution-capture] selects the owner on effective proof insertion or replacement. Stale and identical proofs do not trigger delivery. Loss of an active proof, physical owner removal and identity changes require deletion evidence. |
| `workspacePresentationPreferences` | **Delta** for the bounded standalone preference row. The trigger observes view mode, expansion, checkboxes, identity, clocks and version. **Full** for captured rows outside the standalone scope or its bounds. Divergent exact ties require a user decision. | The owner can retire via tombstone while the preference row remains. Physical disappearance, including an observed FK cascade, requires independent deletion evidence. |
| `workspaceCapabilityInstances`, `workspaceInboxRecords`, `workspaceTagRefs`, `workspaceBindings`, `workspaceDirectionEntries` | **Delta** for admitted Workspace-owned dependencies, including versioned tombstones. Direction delivery includes the typed target and inbound evidence when required. The trigger fields and owner keys come from [WorkspaceDependencyRows][dependency-rows]. **Full** for non-standalone owners, incomplete dependency closure and limits. | [WorkspaceDependencyCapture][dependency-capture] fences physical deletion and changes to dependency identity or owner. A repair to a separate local tag index creates no event in these tables. Any effective canonical tag/ref write goes through the table predicates. |
| `canonicalExecutionLogs`, `workspaceConnections`, `workspaceBacklogEntries`, `workspaceProblems`, `workspaceProblemWorkspaceRefs`, `workspaceProblemAttachmentRefs` | **Full** for independent inserts, changes and versioned retirements. [Checkpoint triggers][day-capture] cover these rows even when the Workspace revision is unchanged. ACK-only updates are ignored. | Physical deletes, cascades and key changes need deletion evidence. Attachment and execution log upserts preserve row identity. [Workspace content and proof delivery](WIFI-INCREMENTAL-DELIVERY.md#workspace-content-and-lifecycle-resolutions-coverage-32) |
| `attachments`, `linkItemEntities`, `checklists`, `checklistItems` | **Full** on insert, effective change or versioned retirement, independent of placement or parent changes. [Checkpoint triggers][day-capture] ignore ACK-only writes. Negotiated full merge compares each revision in batches, retaining newer receiver rows and blocking divergent ties. | Physical deletes, checklist clears, cascades and key changes require evidence. System role fields are outside the Attachment projection. [Attachment and checklist recovery](WIFI-INCREMENTAL-DELIVERY.md#attachment-and-checklist-recovery-coverage-33) |
| `documents`, `musicNotes`, `scripts` | **Full** on independent inserts, exported changes and versioned retirements. The [checkpoint triggers][day-capture] ignore ACK-only updates, document cursor and local script Context ID. Document null and empty content have the same projection. Script description is exported. | Physical deletes and key changes require evidence. The receiver compares revisions in batches of eight and retains local cursor and script association. [Document, music note and script recovery](WIFI-INCREMENTAL-DELIVERY.md#document-music-note-and-script-recovery-coverage-34) |
| `goals`, `notes` | **Full** for independent inserts, changes and tombstones. [Checkpoint triggers][day-capture] ignore ACK metadata and the historical Note locator. Canonical Note content is versioned independently of placements. Goal scoring projections are checked separately from Goal-owned fields. | Physical deletes and key changes require evidence. A live BACKLOG Note placement requires a live target after merge. [Note and Goal recovery](WIFI-INCREMENTAL-DELIVERY.md#note-and-goal-recovery-coverage-35) |
| `hierarchyPlacements`, `hierarchyPlacementLinkedAppearances` | **Delta** for admitted GENERAL Workspace occurrences and linked markers with valid parents. [WorkspaceDependencyCapture][dependency-capture] watches Workspace-target placements, and [WorkspaceHierarchyCapture][h1-capture] resolves linked markers through a Workspace placement. **Full** for a captured unsupported Workspace target/branch or external anchor. | **Untracked** non-Workspace placements and their independent linked markers. Versioned H1 tombstones and linked-marker retirement need replay. Physical removal of a captured key is fenced. The linked-marker trigger requires a resolvable owner, so a cascade needs parent-removal and ordering evidence. |
| `hierarchyPlacementGroupScopes`, `groupScopeCoverage` | **Untracked**. Coverage 39 has no observation of the group scope table or [GroupScopeCoverageStore][scope-coverage] applicability records (`groupScopeCoverage.records`). A covered placement event alone cannot prove that independent historical scope or applicability edits were sent. | Scope rows have tombstones. Applicability can outlive the placement tombstone. Historical adoption, legacy applicability backfill, merge and exact Restore write separate records. |
| `bigPicturePresentation.containers`, `bigPicturePresentation.memberships` | **Delta** for bounded container rows and memberships on admitted Workspace placements. Container insert/update/delete is keyed by container ID. Membership trigger scope and cascade constraints match linked markers. **Full** for captured external anchors and unsupported branches. | Non-Workspace membership changes are **untracked**. Membership/containers have their own revisions and tombstones. Physical removal of an observed key requires deletion evidence. The two collections come from [BigPicturePresentationRepository.snapshot][presentation]. |
| `managedSubjects`, `orientations`, `aspects` | **Delta** for supported [Workspace endpoints][endpoint], mapped Theme text and verified manual Theme creation. [Identity capture][identity] retains keys for writes before the binding. **Full** for independent identity, lifecycle and taxonomy edits and unsupported endpoint images. | Physical deletion and primary key changes require evidence. The canonical Aspect conversion and accepted import replace the subtype inside the transaction that verifies the conversion fact. An equal revision with divergent common or subtype data blocks the receipt. |
| `legacySubjectMappings` | **Delta** for the exact initial CUT_OVER Theme mapping in a verified manual creation. **Full** for independent inserts, adoption, state, retirement and other effective changes irrespective of subject write order. | A physical delete or primary key change requires evidence. An ACK-only update is inert. [Identity and conversion checks](WIFI-INCREMENTAL-DELIVERY.md#standalone-semantic-identities-coverage-31) |
| `orientationAssessments`, `orientationAssessmentRevisions`, `orientationScoringOverrides` | **Full** for independent inserts and effective UPDATEs, including axis values, provenance, revision JSON, scoring parameters and versioned retirement. [DayCheckpointCapture][day-capture] observes the [OrientationDao][orientation-dao] tables regardless of writer. **Delta** only for the exact initial assessment and revision verified by [ManualThemeCheckpoint][manual-theme]. | Physical and cascade deletion or primary key change requires deletion evidence. ACK-only updates are ignored. [Assessment change detection](WIFI-INCREMENTAL-DELIVERY.md#assessment-change-detection-coverage-29) |
| `orientationRelations`, `aspectOrientationRefs`, `savedOrientationViews`, `managedSubjectTagRefs`, `managedSubjectConversions` | **Full** on independent inserts or effective changes, including ordering, primary membership, retirement and imported facts. [DayCheckpointCapture][day-capture] stores a sequence marker only. [SubjectConversionSnapshotAdapter][conversion] derives the wire-generation marker and base version from the facts. | Physical deletion, including tag cascades and removal of a conversion fact, or a primary key change requires deletion evidence. ACK-only writes are ignored. [Semantic recovery](WIFI-INCREMENTAL-DELIVERY.md#semantic-relations-tags-views-and-conversion-history-coverage-30) |

H1 placements and container location are Canonical V2 current after cutover.
Historical GroupScope and its applicability carry bounded H1 lineage
evidence. Embedded Workspace/Beacon topology and legacy hierarchy streams
are historical compatibility. Semantic membership, bindings, operational
links and presentation-only fields are `SEMANTIC_NOT_HIERARCHY`.
See the [Workspace delta proof][workspace-proof] and
[recoverable Room proof][recovery-proof].

## Day and Planning in Room

[DayCheckpointCapture][day-capture] captures all columns except `syncedAt` or `synced_at`
on the tables below. Theme definition text has a separate paired UPDATE
trigger. `DayTextCheckpoint.writeDayTextChanges` checks the entire pending
suffix for entries without an admitted family and validates matched
command evidence. A physical delete or primary key change records
`lastRemoval` even if the retained suffix rolls over. Raw writes that
coincidentally match new values do not get command-scoped markers.

| Peer export | Verified delta subset | Captured full cases and deletion boundary |
| --- | --- | --- |
| `dayPlans`, `dailyMetrics` | Initial personal Day creation with its Planning records. Completion/undo with paired progress writes to the plan and current metric. | Other plan/metric writes and unpaired or opaque changes require **Full**. Physical clear or key changes require deletion evidence. |
| `dayTasks`, `dayFocusItems` | Bounded text and realization edits, including same-Day priority IDs and Realizes override. Supported recurring materialization, reconciliation and retirement. Typed carry, detachment, authored task/priority insertion, property edits and reorder, and supported completion/undo. | Unsupported creation, identity/recurrence changes, version history or dependent links require **Full**. Only supported lifecycle operations carry tombstones in delta. A physical remove, key move or unsupported incident graph change requires its own evidence. |
| `recurringSeries` | Supported standalone creation, template revisions and schedule/retirement transitions, with compatible occurrence effects. | Unsupported recurrence shape, identity changes and reconciliation require **Full**. A split retains independent series/occurrence evidence. Physical removal is fenced. |
| `themeDefinitions` | Existing dated carry switch edits, appearance edits, and title/description via the canonical subject and a paired definition projection. Marked manual creation includes initial assessment/Planning closure. | Unsupported raw inserts, lifecycle/archive or unpaired text/carry changes require **Full**. Physical removal is fenced. Definition title/description are projections of the Orientation. |
| `dayThemes`, `dayThemeAssignmentDocuments` | Supported dated materialization, manual Day Theme creation, daily budget/order, pause/resume and paired occurrence/commitment retirement. Same-plan assignment revisions send the complete versioned aggregate, including explicit empty assignments. | Unproven origin, incompatible members, unpaired retirement and other unsupported changes require **Full**. Physical row/document removal is fenced. A daily status/order field is a Planning projection. A membership clear uses the aggregate's versioned result. |
| `planningScopes`, `planningCommitments`, `dayPlanningScopeExtensions` | Initial personal DAY scope and Day extension. Eligible DAY.TASK and DAY.THEME participation moves with their exact command evidence, including supported tombstones and paired projections. | Other scopes, roles, retirements and extension/property revisions are detected and require **Full**. Physical removal and rekeying are fenced. |
| `planningReferences`, `planningCommitmentRelations` | Supported typed Day SOURCE/RELATED insertions and revisions including retirements. Admitted COMPONENT_OF insertion, ordering, re-add and incident retirement. | Other roles and unsupported tuple/lifecycle changes require **Full**. A physical DELETE is fenced. Incident tombstones need their own revision evidence. |
| `tacticalPlanningScopeExtensions`, `strategicPlanningScopeExtensions` | **Full** for changes. The generic Day/Planning triggers observe these tables and leave an unsupported entry. | Physical removal or rekeying is fenced. |
| `tacticalMissions`, `tacticalMissionAttachments` | No delta encoder. | [Full recovery](WIFI-INCREMENTAL-DELIVERY.md#tactical-mission-and-attachment-recovery-coverage-36) on mission insert, effective edit, versioned retirement or pair insert. Physical deletion, including cascade, and changes to the mission ID or either component of the pair require deletion evidence. |
| `tacticalIterations`, `missionStreams` | No delta encoder. | [Full recovery](WIFI-INCREMENTAL-DELIVERY.md#tactical-iteration-and-stream-recovery-coverage-37) on independent insert, effective update or versioned retirement, including start, close, detail, order and archive changes. Both arrays are mandatory. Planning projects canonical cycles. A conflicting carrier blocks the receipt. Physical deletion or rekeying requires evidence. |
| `tacticalActivitySlots` | No delta encoder. | [Full recovery](WIFI-INCREMENTAL-DELIVERY.md#tactical-activity-slot-recovery-coverage-38) on independent slot insert, edit, retirement or reactivation. Context liveness changes for a live slot force revalidation. Physical removal, including a Context cascade, or changes to either slot ID or routing target require deletion evidence. A missing or inadmissible target blocks the receipt. |
| `arcQuests` | No delta encoder. | [Full recovery](WIFI-INCREMENTAL-DELIVERY.md#arc-quest-recovery-coverage-39) on insert, effective projection, operational link change, deferred edit or retirement. Physical removal or change to the ID, arc key or source requires deletion evidence. Strategic FOCUS and Orientation project common fields independently of the carrier revision. |

The modern full image declares composition Planning format and carries the
three canonical Theme streams and complete Planning collections. The
prototype explicitly checks their presence. An authoritative empty
collection, an omitted historical family and a missing deletion record carry
different meanings. See [Day capture and replay][day-proof] and the subsequent
coverage sections through [manual Theme creation][theme-proof].

## Remaining Room exports

Every family here can change outside coverage 39. The listed write paths
show where add/update/removal evidence would have to come from. They do not
establish physical-deletion parity with full merge. Use the full export's DAO
calls as the source of each collection's current persistence and snapshot
projection.

| Peer export | Untracked mutation surfaces and deletion forms |
| --- | --- |
| `mainBeacons`, `mainBeaconGroups`, `mainBeaconGroupMembers`, `mainBeaconContextCrossRefs`, `mainBeaconAttachmentCrossRefs`, `mainBeaconLevelStatuses` | `MainBeaconDao` and repository retain carrier edits, group-member replacement, association replacement and physical unlink/clear. The exporter neutralizes embedded Beacon topology and projects the Context-shaped logical owner association from `main_beacon_workspace_cross_ref`. Canonical semantic Group membership and H1 placement have separate evidence. An independent Beacon attachment association, level-status or operational association update has no checkpoint trigger. |
| `contextRoleProfiles`, `contextRoleProfileItems`, `contextConfigurations`, `projectStructureItems` | `StructurePresetDao`, `StructurePresetItemDao` and `ContextStructureDao` write profiles/configs and use delete/reinsert for item-set replacement. The exporter excludes reserved system Context configurations. Membership deletion or export-filter transitions require explicit evidence. |
| `activityRecords`, `focusContextIntervals`, `userStateIntervals`, `recentProjectEntries` | `ActivityRecordDao` and interval DAOs write progress/history independent of Planning. Their retention/delete and duplicate cleanup can physically remove previously exported records. `RecentItemDao` deletes retained keys and exports only the PROJECT discriminator through this envelope, so a transition out of that filter also removes an exported value. |
| `conversations`, `chatMessages`, `conversationFolders`, `aiEvents`, `aiInsights` | `ChatDao`, `ConversationFolderDao`, `AiEventDao` and `AiInsightDao` write independent rows. Include deleting messages and deleting a conversation with its messages, plus folder/event/insight clear or prune. |
| `reminders`, `systemApps`, `lifeManagementLevelStatuses`, `lifeSystemStates` | `ReminderDao`, `SystemAppDao`, `LifeManagementLevelStatusDao` and `LifeSystemStateDao` supply runtime changes independent of the capture tables. Include reminder entity unlink/deletion, row replacement and clears. |

## DataStore, wire metadata and replacement

* **Untracked** `dayManagementRuntimeState` comes from
  [DayManagementRuntimeRepository][day-runtime], which reads
  `day_management_runtime` preferences. The export includes session ID,
  calendar anchor, wake/sleep times, phase and its start, Theme/Focus/Plan
  finalization times, implementation/finalization starts, alarm IDs, risk
  flags and `updatedAt`. Runtime commands persist a new state. Replacement
  import writes the whole value, and full peer merge replaces it only for a
  newer timestamp. Null fields remove keys and empty sets remove memberships.
  The event log file is local. The Room read transaction cannot share a
  commit cut with this DataStore. [Indexed merge][merge] applies it after
  Room commits. [WifiRoomCheckpointSnapshot][room-image] explicitly excludes
  it, even on prototype full recovery. Whole-app idle needs sender detection
  and an independently retryable settings application or receipt contract.
* Envelope `settings` also comes from a separate preferences read.
  Device-local Wi-Fi keys are filtered. Production peer merge ignores
  envelope settings. The prototype writes an empty map. Backup Restore uses
  a separate settings policy. This map does not gate replicated peer idle.
* Legacy arrays `contexts`, `contextParentLinks`, `backlogItems`,
  `backlogOrders`, `inbox`, `logs`, `dayThemeDocuments`, `recurringTasks`,
  `mainBeaconParentLinks` and `contextInboxSortingRules` are emitted empty in
  this peer envelope. Locally stored historical input or compatibility
  rows for these fields convey no new peer write evidence.
* `backupSchemaVersion`, each `exportedAt`, `snapshotVersion`,
  `hierarchyFormatVersion` and `planningFormatVersion` are envelope or
  format metadata. The `formatVersion` properties on Big Picture
  presentation and GroupScope coverage also declare wire formats. The conversion adapter derives `canonicalSnapshotBaseVersion`
  and the conversion-aware `snapshotVersion` from `managedSubjectConversions`.
  Track the underlying conversion facts. Local delivery, conflict and
  activation markers are outside the exported domain.
* [SnapshotRestoreLocalDataSourceImpl][restore] suspends capture for
  replacement, clears and reseeds Room, then changes generation after
  validation, all in one transaction. A failed replacement rolls that
  boundary back. Its DataStore operation follows commit. Export preparation
  and indexed ingress can also materialize Themes, Orientations, scoring,
  Workspace and historical H1 data. Their Room writes follow the same table
  predicates and untracked gaps as ordinary commands. Check effective
  accepted imports, physical SQL `REPLACE` and cascades against the journal
  before a whole-app claim.

## Remaining proof before idle

The static inventory covers all 98 SnapshotBundle fields. An untracked
write can still leave the shared head unchanged. Compare each remaining
family with full export and merge after independent edits, mixed batches,
import, cascades, rollback and retry. Verify deletion separately. Merging
an image missing a previously synced row cannot prove deletion.

[file-export]: ../../../sync/src/syncOn/java/com/romankozak/forwardappmobile/sync/SyncFileService.kt
[export]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/FullBackupLocalDataSourceImpl.kt
[envelope]: ../../../sync/src/syncOn/java/com/romankozak/forwardappmobile/sync/WifiSnapshotEnvelopeWriter.kt
[pages]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/DaySnapshotPages.kt
[owner-capture]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/WorkspacePreferenceCaptureStore.kt
[delivery]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/WifiDeliveryStore.kt
[resolution-capture]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/WorkspaceResolutionCapture.kt
[resolution]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/WorkspaceLifecycleChoices.kt
[dependency-rows]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/WorkspaceDependencyRows.kt
[dependency-capture]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/WorkspaceDependencyCapture.kt
[h1-capture]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/WorkspaceHierarchyCapture.kt
[scope-coverage]: ../../../app/src/main/java/com/romankozak/forwardappmobile/data/hierarchy/GroupScopeCoverageStore.kt
[presentation]: ../../../app/src/main/java/com/romankozak/forwardappmobile/data/hierarchy/container/BigPicturePresentationRepository.kt
[identity]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/SemanticIdentityCapture.kt
[endpoint]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/WorkspaceSubjectCheckpoint.kt
[theme-text]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/ThemeTextCapture.kt
[manual-theme]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/ManualThemeCheckpoint.kt
[orientation-dao]: ../../../app/src/main/java/com/romankozak/forwardappmobile/data/orientation/OrientationDao.kt
[conversion]: ../../../core-data-models/src/main/java/com/romankozak/forwardappmobile/core/data/models/sync/SubjectConversionSnapshotAdapter.kt
[workspace-proof]: WIFI-INCREMENTAL-DELIVERY.md#workspace-dependency-delivery-coverage-7
[recovery-proof]: WIFI-INCREMENTAL-DELIVERY.md#recoverable-workspace-rounds-coverage-8
[day-capture]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/DayCheckpointCapture.kt
[day-proof]: WIFI-INCREMENTAL-DELIVERY.md#day-assignments-and-occurrence-edits-coverage-10
[theme-proof]: WIFI-INCREMENTAL-DELIVERY.md#manual-day-theme-creation-coverage-28
[day-runtime]: ../../../app/src/main/java/com/romankozak/forwardappmobile/features/daymanagement/runtime/data/DayManagementRuntimeRepository.kt
[merge]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/MergeLocalDataSourceImpl.kt
[room-image]: ../../../sync/src/main/java/com/romankozak/forwardappmobile/sync/WifiRoomCheckpointSnapshot.kt
[restore]: ../../../app/src/main/java/com/romankozak/forwardappmobile/core/sync/SnapshotRestoreLocalDataSourceImpl.kt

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

## First shadow capture candidate (historical prototype design)

This section records the initial experiment before the production
replacement integration described above.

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
