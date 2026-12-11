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

## First shadow capture candidate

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
