# ForwardApp Decisions

## 2026-12-12 - Users resolve divergent tied Workspace preferences

For the same Workspace, differing presentation preference rows with identical
version and update time require explicit user choice. Keep the effective
local row, retain received alternatives durably, and show them in Device Sync.
The user may postpone. An explicit choice publishes a new preference revision
for subsequent sync. This decision applies to the full and incremental Android
merge paths. The local conflict inbox is sync metadata
(`SEMANTIC_NOT_HIERARCHY`) and adds no replicated domain owner.
[Protocol and lifecycle](../sync/architecture/WIFI-INCREMENTAL-DELIVERY.md#concurrent-offline-preference-edits-and-manual-resolution)

## 2026-11-26 - Device sync management uses existing local peer configuration

The dedicated device-sync screen presents the primary Settings peer and extra
local peers as one list. Primary address/key storage and additional-peer IDs
are preserved. A device-local primary name and participation switch extend the
existing configuration; the global foreground switch remains the master auto
sync gate. Manual synchronization uses the same full pull/merge/push exchange
as auto sync and serializes locally with it. Saved peers are configuration,
not a claim of a verified live connection. No SnapshotBundle or hierarchy
authority changes. Peer configuration remains `SEMANTIC_NOT_HIERARCHY`.
The local event journal is diagnostic metadata only, not sync or backup state.

## 2026-11-26 - Android foreground Wi-Fi auto sync uses per-peer full exchange

The Android auto-sync switch operates only while MainActivity is foregrounded.
The configured primary peer plus any additional local peers are visited
independently, immediately on foreground/configuration change and every five
minutes afterward. Each cycle pulls a verified full SnapshotBundle, merges it
without restoring device settings, then pushes the resulting full verified
snapshot. The automatic path never uses the legacy global dirty ACK: that ACK
cannot prove delivery to more than one peer. Manual Push retains its existing
contract. Peer addresses, keys and auto-sync enablement stay device-local.

The new peer configuration is connection metadata, `SEMANTIC_NOT_HIERARCHY`;
SnapshotBundle hierarchy authority and V1/V2 cutover are unchanged. Full
exchange trades bandwidth and merge cost for safe initial multi-peer delivery.
Per-peer revision/checkpoint optimization requires a separately verified
protocol and remains deferred.

## 2026-11-20 - ArcQuest participation survives semantic Quest to Direction conversion

A MANUAL ArcQuest remains the same operational carrier in its arc, with the same
deterministic semantic Orientation ID and the same Strategic/Tactical Planning
participation, when its Orientation changes from QUEST to DIRECTION. The carrier
role is independent of OrientationKind. New manual quests still start as QUEST.
The only newly admitted mapped conversion is QUEST -> DIRECTION, with an immutable
format-4 conversion fact and conversion wire generation 3. An ARC_QUEST mapping is
allowed with that fact only; all other mapped conversions remain blocked. Historical
unsupported format-3 facts remain invalid and retain their bounded repair path.
Direction capability entries are not created by the semantic conversion. Existing
Workspace Direction entries block this command. H1 placement and other semantic
relationships retain their current owners. This is a Canonical V1 semantic and
Planning boundary change, classified SEMANTIC_NOT_HIERARCHY; no V2 hierarchy
authority changes.

## 2026-10-28 - Orientation Planning Context and canonical promotion

Planning is a reusable product surface over canonical Orientation participation
and Planning Composition. Workspace is not a commitment target; it delegates
through exact Orientation bindings, with a chooser when multiple are relevant.
Backlog badges derive from exact Goal -> Orientation identity and canonical
Planning, not Context/H1. Main lists show counts, full composition lives in
Planning Properties/details. Quest -> Mission / Mission -> Day means creation
or reuse of participation plus COMPONENT_OF, not semantic/carrier record copy.
Carrier roles remain domain-owned; no generic role conversion UI is introduced.

## 2026-10-28 - Planning composition navigation preserves participation context

Part of / Components present a many-parent DAG, not semantic parenthood. Their
primary navigation uses exact Planning participation context (Day task Properties
or commitment-keyed Planning details); semantic editor and operational EMBODIES
Workspace remain explicit secondary actions. No automatic Workspace redirect in
composition navigation. Reuse the existing canonical relation/carry authorities.

## 2026-10-28 - Planning composition belongs to commitments, not semantic identity

User accepted `PlanningCommitmentRelation(COMPONENT_OF)` as a separate canonical
Planning-only authority, with typed commitment endpoints, same/cross-scope
many-to-many DAG semantics and relation-local order. Scope horizons are not a
rigid tree; neither role nor OrientationKind encodes composition. Remove retires
only relation; commitment/scope retirement owns atomic dependent-link lifecycle.
No Orientation graph, Aspect taxonomy, WorkspaceBinding, H1 or PlanningReference
authority is merged into it. Classified SEMANTIC_NOT_HIERARCHY, not a hierarchy
migration. Carry is explicit endpoint remapping after all selected replacement
participations are known, never scopeId mutation or semantic cloning. Room
205 -> 206 starts with an empty relation table; Planning transport v5 protects
the new stream. Selective Planning composition import remains explicitly
fail-closed until an endpoint-selection closure exists. Focused contract:
CANONICAL-PLANNING-CONTRACT-V3.md, PlanningCommitmentRelation V1.

## 2026-10-26 - One global dock, route-owned contextual creation

MAIN_SCREEN_GLOBAL_DOCK_HOST_20261026

User-authorized Variant 5: the visible Command Deck dock order/semantics apply
to every main-screen tab. Global create and More remain independent of the
active tab. Local composers and clearly separate contextual Tune menus reuse
existing handlers, scope, mode selection and availability; they must not omit
advanced workflows or reinterpret canonical creation. Content-specific calendar,
cycle/arc menus and journal controls may stay inline. One inset owner and
route/subtab saveable drafts are presentation policy only, classified
SEMANTIC_NOT_HIERARCHY. No Room/domain/hierarchy/sync cutover. The audited parity
matrix is in docs/ui/MAIN-SCREEN-DOCK-PARITY.md; HOST implemented, full physical
functional parity still requires user acceptance.

## 2026-10-26 - Dashboard and Semantics are intrinsic Workspace views

WORKSPACE_CORE_VIEWS_HOST_20261026

User-approved presentation policy: every live canonical Workspace always exposes
Dashboard and Semantics. Optional instance lifecycle metadata no longer decides
their product availability; existing rows/configuration/history/transport are
preserved, not automatically activated or rematerialized. Properties cannot
disable them. Other capabilities retain their typed lifecycle authority.
Default presentation is Dashboard when no valid remembered view is available
on opening; an already active valid view is not arbitrarily reset. Initial UI
waits for actual preference/session resolution instead of showing a provisional
Dashboard. This is SEMANTIC_NOT_HIERARCHY presentation policy, not a new content,
semantic relation or H1 authority. Room 205 unchanged.

## 2026-10-25 - OrientationKind changes are canonical lifecycle commands

ORIENTATION_KIND_TRANSFORMATION_HOST_20261025

The user-approved first slice changes native INTENT/PROJECT/MILESTONE/
ONGOING_STANDARD/OPPORTUNITY without replacing ManagedSubject/Orientation identity.
CanonicalOrientationKindCoordinator owns the atomic command; the editor only
selects and confirms. Existing assessment applicability determines exactly which
axes reset to target defaults; common scores/overrides and independently owned
facts remain intact. Historical assessments are never rewritten to fit a new kind.
Room 205 extends the existing immutable semantic conversion ledger (format 2),
with a version-ordered kind chain and exact old-revision ownership. The previous
Aspect fact remains immutable; subsequent kind facts may follow it. Generation-2
wire protects this history from older writers; no parallel transport authority.
Specialized/legacy-mapped sources and reverse Orientation -> Aspect remain out of
scope. This does not authorize removing Context or old-backup compatibility.

## 2026-10-25 - Native Aspect -> Orientation conversion preserves identity and history

SEMANTIC_SUBJECT_CONVERSION_HOST_20261025

IMPLEMENTED / HOST VERIFIED; physical acceptance pending. User approved the identity-preserving native
Aspect -> explicitly selected ordinary OrientationKind flow (including PROJECT)
and durable immutable conversion evidence, implemented in Room 203 -> 204.
Aspect-specific memberships/parentage end through lifecycle, not history erasure;
direct child Aspects are promoted to former parent/root. Compatible bindings,
typed semantic tags, supported PlanningReference intent and exact H1 appearances
are preserved under their own authorities; no Planning participation is invented.
The current subtype is unique; conversion history is separate immutable semantic
provenance, SEMANTIC_NOT_HIERARCHY, never a legacy mapping or H1 authority.
Only verified history permits obsolete typed tombstone endpoints. Snapshot,
Restore/Merge, delta and exact-version ACK carry/protect that history. Wire marker
semantic-subject-conversion/1 prevents older decoders from silently dropping it;
history-bearing selective import rejects explicitly in V1. No global validation weakening.
Historical/specialized sources, reverse conversion and unhandled dependencies
are excluded. Full contract: DOMAIN-CONTRACT.md, semantic subject conversion.
Current runtime is Room 204. The editor requires explicit choice among PROJECT,
INTENT, MILESTONE, ONGOING_STANDARD and OPPORTUNITY. TASK recurrence Aspect SOURCE
is an explicit blocker, not silently retargeted; no general kind-transform UI.

## 2026-10-25 - PROJECT is native Orientation vocabulary, not an operational owner

CANONICAL_PROJECT_ORIENTATION_HOST_20261025

Implement the already accepted architecture vision: PROJECT is a bounded
undertaking with a recognizable completed state, represented by ManagedSubject
ORIENTATION + Orientation(kind=PROJECT). Standard common lifecycle including
REALIZED, assessment/scoring, tags and relations apply. Optional work surface is
a separate Workspace via existing EMBODIES/REALIZES WorkspaceBinding. Planning
participation reuses the same Orientation identity; H1 remains presentation only.
No Project entity/container/status authority, automatic Context/Workspace
conversion, migration history or newly authorized kind-transform command.

## 2026-10-25 - Workspace semantic context is derived, editing is delegated

WORKSPACE_SEMANTIC_CONTEXT_HOST_20261025

The user-approved extension admits a single live typed WorkspaceBinding EMBODIES
source: Aspect exposes its taxonomy/direct relations; Orientation exposes Aspect
memberships and semantic graph edges. This supersedes the earlier read slice's
Orientation-direct-only restriction, not any persistence authority. Missing or
ambiguous source exposes no inferred hierarchy. Source-labelled edit actions open
the existing exact Universal Semantic Editor; commands and confirmations remain
owned there. Aspect.parentAspectId, AspectOrientationRef and OrientationRelation
remain SEMANTIC_NOT_HIERARCHY, independent from canonical H1. Move in Navigation
!= Change Aspect parent != Change Orientation BELONGS_TO. No Workspace taxonomy,
Context inference, relation copying, schema change or new relationship writer.

## 2026-10-24 - Related entities separates Workspace and embodied Aspect relation contexts

WORKSPACE_RELATED_ENTITIES_ASPECT_HOST_20261024

The presentation capability keeps its stable RELATIONS / relations identity,
but its English product name is `Related entities`, not document `Connections`.
The user-authorized read lens includes one explicit hop through unique live
WorkspaceBinding EMBODIES to an Aspect, then that Aspect's direct canonical
relations in a separate labelled section. Those edges do not become Workspace
relations. No recursive graph expansion, H1/Context inference, relation copying
or new relationship authority. Orientation embodiment remains direct-only in
this slice. Room 203 unchanged.

## 2026-10-20 - Concrete Day Task realization is day-owned execution metadata

DAY_TASK_REALIZES_NOTES_HOST_20261020

Themes reuse canonical DayTheme assignment documents. Multiple concrete
DayFocusItem endpoints (FOCUS/RESPONSIBILITY) are stored as a typed ID set on
DayTask, validated against the task's DayPlan on authoring. This is
SEMANTIC_NOT_HIERARCHY execution metadata, not a new semantic relation,
PlanningCommitment role, generic PlanningReference target or RelatedLink.
Deleted/missing/wrong-day endpoints are inert in live projection. Explicit
cross-day carry clears the new set; recurrence templates never inherit it.
Room 203 adds only this empty-default column; no inferred/backfilled links.

Description/instruction and journal remain independent existing text authorities,
presented together in Notes at the user's explicit choice. No automatic copy or
merge. Realization links save immediately; text retains explicit Save/draft/close
protection. Suggested themes from selected priorities require explicit acceptance.
No scheduling, completion, semantic, H1 or WorkspaceBinding effects.

## 2026-10-19 - Semantic tags are independently owned ManagedSubject metadata

CANONICAL_SEMANTIC_TAGS_HOST_20261019

Orientation and Aspect share ManagedSubjectTagRef, keyed by explicit subject
type/ID and normalized tag, with a deterministic namespaced membership ID.
ManagedSubject IDs remain globally unique; a type mismatch is rejected, never
resolved by raw-ID table lookup order. Tags are lightweight labels, not Aspects.
This is `SEMANTIC_NOT_HIERARCHY` metadata, not a hierarchy authority cutover.

Workspace tag persistence stays independent; no automatic inheritance/copy via
bindings, Context, H1 or bootstrap. Library may combine both direct authorities
in one read-only tag facet. Generic semantic deletion atomically retires owned
memberships; live reads additionally join owner type, subtype and lifecycle.
Retained historical rows under tombstoned subjects never become live results.
Room 202 adds one empty table; current canonical transport carries a nullable
additive collection with strict version conflict admission and exact ACK.

## 2026-10-19 - Saved canonical queries are presentation preferences, not Lens identities

CANONICAL_ENTITY_QUERY_SAVED_HOST_20261019

Reuse CanonicalEntityQuery for Library and its textual parser. SavedEntityQuery
owns the full versioned structured specification, never DSL authority or result
IDs. It is `SEMANTIC_NOT_HIERARCHY` presentation/query preference; it changes no
semantic, operational, Planning, binding or H1 authority. UUID is identity; names
may repeat. Apply copies into current Library state; no implicit autosave.

Reuse the existing settings DataStore and its full backup/Restore map. Collection
and specification each have format version 1. Unknown specifications remain
renameable/deletable but Apply fails closed; unknown collection format blocks
writes instead of erasing it. Existing explicit settings transfer replaces the
whole snapshot; no per-query conflict resolution, delta or ACK is claimed.
No new Room persistence or Lens/preset hierarchy; Room remains 201.

At the initial query checkpoint tag persistence was Workspace-only; semantic
tags are now added by the checkpoint above. Orientation assessment/policy
coordinates still have no cross-binding inheritance. Missing numeric
values fail numeric predicates. MagicBox now adapts the same engine/catalog and
structured query; no parallel filtering implementation. `saved:<name>` is
standalone V1 syntax (exact name, spaces allowed); duplicates require stable-ID
selection and unsupported specifications fail closed. No saved composition.

## 2026-10-19 - Recurring Task creation provenance remains typed Planning SOURCE

RECURRENCE_PLANNING_SOURCE_HOST_20261019

Retain recurrence-v2 scheduling/identity authority. Its existing JSON Task
template may hold an optional typed canonical creation source. Android derives
per-occurrence SOURCE and Orientation-only DAY.TASK participation through the
existing Planning authorities, fused with recurrence writes in Room transactions.
Aspect/Workspace never become PlanningCommitment. RELATED remains per occurrence.

Replacing execution IDs (conversion/split/detach) must also replace ownership of
references/participation; old metadata is tombstoned/versioned, not stranded or
physically erased. Recurrence deletion/stop retires the same metadata. Explicit
source-reference tombstones block metadata repair. Legacy templates without
SOURCE are not reinterpreted using raw IDs, title matching or RelatedLink.
This extends neither semantic/H1 ownership nor PlanningCommitment recurrence.
Existing JSON/transport suffice; Room remains 201.

## 2026-10-19 - Day participation history, task recurrence and Theme carry-forward

DAY_CARRY_FORWARD_HOST_20261019

Accepted product clarification: Day tasks may be one-off or recurring; retain
the existing canonical recurrence-v2 rule/occurrence separation. Themes may be
one-off or carry-forward. No parallel Day recurrence table/scheduler is needed
for this bounded scope.

Carry-forward is a new participation identity in another DAY scope, not mutation
of the source commitment.scopeId. Reuse common provenance
`CARRIED_FORWARD / PLANNING_COMMITMENT / priorCommitmentId`; do not add a redundant
carriedFrom field. The source remains historical fact. Day execution records
must follow the same boundary: new task/day-theme identity, not relocation of
the source row. Scope immutability also applies to restoring a commitment.

Theme carry preference remains in the existing specialized ThemeDefinition
extension, independent from per-day commitment history. Turning it off stops
future preparation; it does not erase already materialized participation.
Canonical deterministic ownership IDs resolve execution rows to commitments;
provenance describes origin and must not be overloaded as the current owner ID.
Strict legacy DAY_THEME provenance validation remains preserved.

New Day-entry materialization is an explicit command, not an effect of a plain
repository read. It cannot resurrect tombstones or rewrite past-day browsing.
Room remains 201; no H1, semantic or Workspace authority cutover is involved.

## 2026-10-19 - Planning participation and Planning references are separate axes

CANONICAL_PLANNING_REFERENCES_PHYSICAL_ACCEPTED_20261019

Physical acceptance confirms the canonical Planning distinction:

```text
PlanningCommitment
!=
PlanningReference
```

PlanningCommitment owns Orientation participation.

PlanningReference owns explicit typed SOURCE / RELATED relations to canonical
Orientation, Aspect or Workspace identities.

Creating a Planning item from an existing Orientation must reuse that Orientation
identity rather than create a semantic duplicate.

Creating from Aspect or Workspace does not make those identities Planning
participants; they remain explicit typed references while the Planning item keeps
its normal lifecycle.

Relation editing in Properties changes references only.

This model is now physically accepted across Strategic, Tactical and Day flows.
Room schema is 201.

## 2026-10-19 - Coherent Planning reads need short snapshots, not per-row transactions

PLANNING_MUTATION_LATENCY_HOST_20261019

The latency repair preserves accepted authority and validation:

- Related persisted facts are loaded once in a coherent Room frame; pure
  projection and canonical aggregate validation run after releasing the
  transaction. No independent pre/post-write Flow mixing is reintroduced.
- Legacy validation uses the same canonical gate with scoped current/revision
  rows. It neither skips history checks nor repeatedly reads whole tables.
- Creation reads canonical sibling order directly, atomically with insert;
  compatibility carrier order contributes only for admitted deferred rows.
- Day committed rows do not await metadata/metrics. This is reactive persisted
  truth, not optimistic removal before commit.
- The user selected automatic reveal of newly created Mission/Quest. Pending
  exact IDs are consumed only once the real rendered key is visible; no creation
  command is persisted/replayed. Existing semantic and structural ownership is
  unchanged.
- Completed bootstrap remains finite. Runtime reads canonical winners despite
  carrier drift; tests must not require repeatedly restoring carrier state by
  rerunning the bootstrap.

HOST verified; physical timing pending. Room 201 unchanged. This is contract
conformance/performance work, not a new Planning or hierarchy architecture.

## 2026-10-19 - Planning reference is separate from Orientation participation

CANONICAL_PLANNING_REFERENCES_HOST_20261019

The user-approved distinction is implemented:

- PlanningCommitment remains scope + Orientation + planning role/state.
- PlanningReference is a typed, versioned SOURCE/RELATED edge from an exact
  Scope/Mission/ArcQuest/DayTask/DayFocus locator to Orientation/Aspect/Workspace.
  No RelatedLink, raw-ID inference or Planning-to-Planning target support.
- Create on Orientation reuses that identity as participant + SOURCE, without
  duplicate INTENT/QUEST. Aspect/Workspace retain normal creation + SOURCE and
  never become commitment subjects. Manual creation remains unchanged.
- Existing Properties link RELATED only; no identity, participation,
  WorkspaceBinding, Context or H1 side effect.
- Creation + required source/participation is atomic. Deterministic tuple IDs,
  one live SOURCE per owner, tombstones, strict equal-version conflict admission
  and exact-version ACK govern references.
- Room 201 is additive. Legacy Context links/operational routing do not prove
  SOURCE and are retained rather than guessed. Absent stream means legacy/no
  authority; explicit empty is exact empty in Restore. Selective entity import
  does not implicitly import Planning authority.
- Deleted targets remain representable history but disappear from live catalog
  presentation/navigation. Missing or typed-invalid endpoints fail admission.
- Integrity-critical reactive joins read one Room snapshot. Tactical crash paths
  use this rule; Search passes persisted coverage/history rather than guessing.

HOST acceptance: 173 app + 12 sync tests and both separate compile gates.
Physical acceptance pending; no hierarchy authority or project priority change.

## 2026-10-19 - Workspace dashboard is a consumer of canonical semantic bindings

R2D6A_WORKSPACE_DASHBOARD_SEMANTICS_PHYSICAL_ACCEPTED_20261019

Workspace dashboard semantic references are derived exclusively from canonical
WorkspaceBinding state.

Dashboard presentation and navigation do not infer semantic meaning from Context,
H1, Big Picture, GroupScope, MainBeacon, tags or operational Connections.

A displayed semantic reference resolves by exact canonical subject identity and
opens the Universal Semantic Editor.

Context-backed Workspace compatibility does not regain semantic authority.

Room schema remains 200.

## 2026-10-19 - R2D.6A dashboard is a canonical binding consumer

R2D_6A_WORKSPACE_DASHBOARD_SEMANTIC_REFERENCES_HOST_20261019

The dashboard reuses R2D.3's WorkspaceLinkedSemanticsViewModel and read projection,
fed by CanonicalWorkspaceBindingRepository.observeBindingsForWorkspace(workspaceId)
and the lightweight canonical catalog. The header/dialog and inline dashboard
card share the same route-scoped model; there is no second semantic relation
repository, per-row lookup, persisted dashboard membership or transport format.

One canonical subject is one row, even with multiple binding kinds. Orientation
and Aspect display their current canonical titles/class and exact relation labels;
ordering uses locale-independent title normalization plus typed identity ties.
Opening passes exact subjectId to the existing Universal Semantic Editor.

Context, title similarity, capabilities, tags, Connections and H1 never determine
semantic references. A missing/deleted/ambiguous target or malformed relation
stays non-navigable under the accepted read-model policy; the dashboard neither
resurrects entities nor repairs edges. Empty bindings are valid. Mutation remains
in Properties/domain authorities; the dashboard adds read/navigation only.

HOST XML 49/49 in 10 classes, separate compile gates PASS, schema 200 unchanged.
Physical dashboard acceptance pending; no global priority or milestone change.

## 2026-10-19 - Workspace semantic bootstrap preserves separate identities

R2D5B_WORKSPACE_SEMANTIC_BOOTSTRAP_PHYSICAL_ACCEPTED_20261019

Physical acceptance confirms that historical semantic meaning carried by a
Workspace is extracted only through an explicit user command.

Workspace remains an operational container. Orientation and Aspect remain
separate canonical semantic identities.

The bootstrap command may prefill compatible editable fields, but it must not
infer semantic type or convert Workspace identity in place.

The durable relation between the two is WorkspaceBinding.

Product-level atomicity requires semantic creation and binding to succeed
together or leave no bootstrap result.

No hierarchy placement, Big Picture appearance, Planning participation or
operational relation is implied by semantic bootstrap.

Room schema remains 200.

## 2026-10-19 - Canonical projections that must agree are read from one snapshot

WORKSPACE_BACKLOG_QUICK_ADD_RACE_FIX_PHYSICAL_20261019

The Workspace Backlog crash established a general consistency boundary:

When legacy/cutover evidence, mapping evidence and canonical semantic projection
jointly describe one admitted canonical state, they must not be exposed to
product logic through independently updating reactive streams if transient
cross-product states are invalid.

Such state must be assembled from one transactionally consistent Room snapshot.

This does not weaken fail-closed canonical integrity. Truly inconsistent
persisted state continues to fail integrity checks.

Goal creation with optional reminder setup also distinguishes persisted-domain
success from secondary reminder failure. A secondary failure must not cause the
already-created Goal to be submitted again.

This decision was verified by focused HOST tests and physical Android acceptance.
Room schema remains 200.

## 2026-10-18 - Big Picture may invoke source lifecycle but never own it

R2A4_R2F2D_SOURCE_LIFECYCLE_PHYSICAL_ACCEPTED_20261018

Physical EXP acceptance closes the occurrence/source lifecycle distinction.

A Big Picture occurrence is presentation structure. Removing it changes only
that exact appearance.

Deleting the underlying source is a separate explicit domain command. Big
Picture resolves the typed canonical target and invokes its accepted lifecycle;
the Workspace or semantic domain owns tombstone/version/dependency behavior and
coordinates retirement of all live H1 appearances.

Therefore:

```text
appearance lifecycle != source lifecycle
```

A LINK occurrence has no lesser ownership than PRIMARY for source deletion:
invoking Delete source from either refers to the same canonical target.

Containers have no canonical source and therefore never expose source-delete.

Unsupported target classes must fail closed rather than approximate deletion.

Room schema remains 200.

## 2026-10-18 - R2F.2D consumes source lifecycle, never owns its cascade

R2F_2D_BIG_PICTURE_SOURCE_DELETE_HOST_20261018

Occurrence lifecycle != source lifecycle. Big Picture's typed target-action
resolver only resolves capability/title/version and dispatches canonical identity
to CanonicalSemanticEntityLifecycleCoordinator or CanonicalWorkspaceRepository.
It does not enumerate/delete appearances or write source DAOs. Containers have
no source identity, including those with historical semantic provenance.

Source deletion is explicitly named and strongly confirmed, independent of
`Прибрати з Big Picture`. Domain admission remains authoritative: R2A.4's four
ordinary unmapped Orientation kinds/unmapped Aspect and canonical-owned non-System
Workspace only. No Context-backed fallback or specialized lifecycle inference.
Workspace target cleanup joins typed H1 in the existing Workspace transaction;
unrelated typed children reject rather than being promoted/deleted implicitly.
Surviving siblings may be reordered/versioned by H1's existing compaction rule.

Confirmation is transient and non-replayable; expected source version is checked
inside the domain transaction. Busy guards prevent duplicate confirmation.
Focus/breadcrumb/clipboard recovery is presentation-only, using surviving exact
typed identities, not semantic ancestry. Generic placement remains independent
of semantic graph, Planning and Context authority.

HOST XML 142/142 in 22 classes; separate compile gates PASS; schema 200 unchanged.
Final tests used a process-only C2 workaround after a HOST CompilerThread crash;
project toolchain configuration is untouched. Physical acceptance is pending.
Backlog #2 remains `Priority: UNSET`; no new global milestone is selected.

## 2026-10-18 - R2A.4 semantic deletion is target lifecycle, not occurrence removal

R2A_4_CANONICAL_SEMANTIC_DELETION_HOST_20261018

The narrow CanonicalSemanticEntityLifecycleCoordinator owns product-independent
semantic deletion composition, with explicit ManagedSubjectType and expected
subject version. It joins existing family-specific relation/Aspect commands and
H1 target-dependent cleanup in the same Room transaction. It is not a universal
entity/Workspace deletion service and is not owned by Big Picture.

R2A.4 admits only unmapped Aspect and unmapped INTENT/MILESTONE/ONGOING_STANDARD/
OPPORTUNITY. MAIN_BEACON/MAIN_BEACON_GROUP/GOAL/DIRECTION/THEME/DAY_THEME/QUEST/
ARC_QUEST remain outside generic admission due to specialized/compatibility
lifecycle boundaries. Unmapped newly authored instances of those eight kinds
are also conservatively blocked; absence of a mapping is not proof that a
specialized kind can be generically retired. Unknown codes and any legacy mapping,
including historical mapping evidence, fail closed rather than inventing ownership.

ManagedSubject is tombstoned/versioned, subtype/history retained. Orientation
current assessment and scoring override are tombstoned; immutable assessment
revisions remain evidence. Aspect taxonomy-child promotion stays with the Aspect
authority. Incident non-PART_OF graph, Aspect association and WorkspaceBinding
rows are tombstoned through their authorities, never physically erased.

Current typed H1 authority retires all exact PRIMARY/LINK occurrences, memberships
and sidecars atomically; containers/other targets are not deleted. Non-target live
typed children still reject deletion. Live Planning participation must be ended
explicitly through Planning first. No hierarchy-derived semantic cascade exists.

Incoming and merged-state semantic endpoint admission fail closed on live orphan
edges. Same/older live semantic identity/assessment/scoring/edge versions cannot
resurrect local tombstones using a future updatedAt. Other merge freshness rules
and exact-version ACK are preserved; transport fields/formats are unchanged.

HOST XML 127/127 in 17 classes; both separate compile gates PASS; schema 200.
Big Picture source-delete UI remains separately scoped and was not implemented.

## 2026-10-18 - Explicit Workspace semantic bootstrap composes two authorities

R2D_5B_WORKSPACE_SEMANTIC_BOOTSTRAP_HOST_20261018

The Workspace action creates a NEW ManagedSubject (Orientation or Aspect), not
a Workspace conversion. The user chooses semantic class, admitted Orientation
kind when applicable, and binding type (EMBODIES/REALIZES/SUPPORTS/MONITORS).
No default binding type or semantic classification is inferred from legacy data.
EMBODIES primary/uniqueness remains owned by the existing binding authority.

Only canonical Workspace title and Markdown description provide editable
defaults. Tags have no compatible creation field and are not copied. No Context
fallback, capabilities, Connections, reminders, presets, scores, H1 or Planning
state is copied or changed. Ordinary semantic creation remains identity-only.

The narrow WorkspaceSemanticBootstrapCoordinator joins canonical creation and
WorkspaceBinding commands in one Room transaction, including assessment writes.
Any binding failure rolls back identity creation. Successful canonical rows use
normal catalog, editing and transport paths without source-specific semantics.

Confirmation is imperative, guarded in flight, and never replayed from SavedState.
Completed result navigation is consumed once. A process-interrupted confirmation
is not retried automatically; the next explicit action warns to inspect Properties.
This is a no-replay contract, not a new persistent idempotency ledger. Cancellation
before confirmation writes nothing; scalar form state is not a mutation intent.

HOST 73/73 in 13 XML classes and both separate compile gates PASS; Room 200.
Physical bootstrap acceptance remains pending; accepted Workspace surface is unchanged.

## 2026-10-18 - Workspace is the accepted operational product surface

R2D_WORKSPACE_SURFACE_PHYSICAL_ACCEPTED_20261018

The physical EXP acceptance confirms Workspace as the user-facing operational
identity. Canonical `workspaceId` owns product navigation; Context remains a
bounded compatibility implementation detail where still required.

Workspace Properties is one consolidated Workspace-owned product surface.
General fields, semantic bindings, display, capabilities, reminders and
capability configuration may coexist in that UI while retaining their separate
domain write authorities.

Structural presets and scoring/Evaluation are not canonical Workspace
properties. Their historical persisted data is preserved, but normal Workspace
Properties no longer exposes those controls.

Historical Workspaces that carried semantic meaning must not be silently
reclassified. Any extraction into the canonical semantic model must be an
explicit user action that creates a separate semantic identity and an explicit
WorkspaceBinding.

Room schema remains 200.
## 2026-10-18 - One Workspace properties surface; no preset/scoring controls

WORKSPACE_PROPERTIES_UNIFIED_20261018

User-requested consolidation is implemented in the existing tabbed settings
shell, not another product destination. Workspace edit aliases admit a canonical
Workspace row; they do not re-establish Context identity authority. The separate
legacy-settings navigation event/command is retired.

Workspace name/description Save, WorkspaceBinding, tag membership, display,
individual capability toggles and reminders keep separate canonical commands.
No cross-family Save or preset application is introduced. Structural presets
and Evaluation controls are absent; existing preset/scoring data and semantic
assessment editors elsewhere remain untouched. Context.relatedLinks are not
copied into new Workspace fields or reinterpreted as semantic bindings.

Workspace reminder UI uses the existing PROJECT discriminator and type-scoped
clear command, rather than clearing all classes sharing a raw ID. Legacy clear
callers retain their prior behavior. Room proof covers canonical operational
changes without Context/scoring/H1 writes. HOST 68/68 in 13 XML classes; both
compile gates PASS, schema 200 unchanged, no physical acceptance claim.

## 2026-10-18 - R2D.4 Workspace owns the operational product destination

R2D_4_WORKSPACE_SURFACE_HOST_20261018

The accepted Workspace product-authority cutover is implemented without
renaming/replacing the Context-era operational screen or removing Context
persistence. Canonical Workspace route presence takes precedence over restored
legacy listId; missing/invalid canonical identity fails closed. Explicit optional
sourceContextId may support legacy operations, never identity or title fallback.
Canonical row observation owns visible title/description updates and tombstones.
Both properties actions retain exact Workspace identity and use the existing
Workspace properties form.

Canonical Workspace opening is not intent to author Direction entries from H1
nesting. That legacy on-open write is restricted to explicit legacy routes;
semantic graph, Aspect membership, WorkspaceBinding, Planning and H1 are not
mutated by this cutover. Existing operational commands/history remain available.
This is a legacy-to-canonical product-surface change, not a persistence or H1
authority migration. H1 remains the cut-over CURRENT V2 structural owner;
Context structural state remains LEGACY compatibility, not new authority.

Preset findings: the private legacy FeaturesTabContent/PresetCard is removable
locally from properties; StructurePresetService itself has capability, role and
optional structural effects and must not be recast as a Workspace scalar save.
Leave cleanup for R2D.5. Existing canonical binding editing stays intact; no new
relation semantics are introduced. HOST: 100/100 tests in 14 XML classes and
both separate compile gates PASS. Room 200 unchanged; no physical claim.

## 2026-10-18 - R2F.2C consumes H1; no inferred MainBeacon-parent query

R2F_2C_LIBRARY_ADD_HOST_20261018

Library Add is a consumer of the accepted H1 authority, not a second placement
writer. Existing `addAppearance` owns atomic first PRIMARY/additional LINK
selection. Existing typed Big Picture destination dialog receives persisted
Occurrence/Container IDs, including historical containers. Library stays open;
pending canonical identity is SavedState-backed and never replayed on restore.
Presence invalidation, rather than optimistic UI writes, updates Unplaced.

No MainBeacon parent yet is a virtual query concept, not an H1 section. Its
implementation fails closed pending a defined entity-level canonical predicate
and authoritative known-none/unknown coverage. GroupScope `groupSubjectId=null`
means no historical Group, not no MainBeacon parent. NATIVE/HISTORICAL/
LEGACY_UNKNOWN are exact-occurrence lineage; semantic PART_OF/group-membership
contracts do not define the proposed generic parent query. Do not guess from
visual placement or absence of sidecars. No Aspect/Workspace applicability is
invented. This records a concrete limitation, not a replacement architecture.

HOST: 111/111 tests in 17 XML classes; both separate compile gates PASS.
Room 200 unchanged. Physical acceptance of R2F.2C is pending; R2F.2B remains
physically accepted. Backlog #2 stays `Priority: UNSET`.

## 2026-10-18 - Big Picture is a lens; R2F.2B physically accepted

R2F_2B_PHYSICAL_ACCEPTED_20261018

R2F.2B is COMPLETE / HOST VERIFIED / PHYSICAL EXP ACCEPTED.

Big Picture is not the canonical semantic graph. It is one user-authored lens
over the canonical model. Its visible structural parents and children must,
however, correspond exactly to canonical typed H1 structural nodes used by
navigation and mutation.

Physical EXP re-acceptance confirms the historical-group cutover: named
historical groups are ordinary H1 Containers for Big Picture structure, reorder
addresses the same direct children the user sees, and LINK can be inserted into
those containers using the normal typed H1 destination.

Synthetic `NoGroup` / `NoBeacon` parents are not part of Big Picture structure.
The concept `No MainBeacon parent yet` belongs to Library as a virtual
query/filter. If the user wants such a section in Big Picture, they explicitly
create an ordinary section and populate it.

Historical GroupScope/MainBeacon provenance remains compatibility/semantic
history and does not determine Big Picture topology. Room schema remains 200.


Status: CANONICAL

## 2026-10-18 - Every visible Big Picture parent is a typed H1 node

HISTORICAL_GROUP_H1_CONTAINER_CUTOVER_20261018

The accepted cutover is implemented using schema-200 persistence, without a
new authority/table. Historical named groups have deterministic H1 container
IDs `historical-group:v1:<canonical-group-subject-id>`; the reserved prefix
separates them from generated user-container UUIDs and preserves exact
provenance identity. Their initial title/order comes from canonical identity
and explicit legacy display order; exact historical member occurrences move
through H1. GroupScope is retired atomically, retaining versions/history and
HISTORICAL lineage. No semantic identity or relation is changed.

Container identity, including a tombstone, is the durable cutover receipt.
After materialization, H1 is user-authored: changing/deleting a container or
moving a member is never undone merely because a semantic group still exists.
Old payload admission preserves provenance and materializes missing receipts
once; existing canonical structure is respected. Invalid provenance/topology
fails transactionally, and strict equal-version conflict/ACK rules remain.

Big Picture has no synthetic Group, NoGroup or NoBeacon structural wrapper.
Every displayed parent, mixed reorder input and Add/Paste destination refers
to an ordinary occurrence/container. Historical CoreLevel grouping remains a
separate compatibility read; it does not feed Big Picture topology.
Future Library “No MainBeacon parent yet” is a virtual semantic/provenance
query, not a structural section or automatic membership maintainer. Its UI
and R2F.2C remain deferred. HOST: 192 app + 23 sync tests and two separate
Kotlin gates PASS; physical re-acceptance pending. Backlog #2 Priority: UNSET.

## 2026-10-18 - GroupScope coverage applies to production reads too

Contract-conformance correction following the physical Add-root/startup crash:
schema-200 applicability governs the existing background hierarchy scope planner
and synthetic composer as well as transport admission. Native occurrences
and historical occurrences with retired provenance may render without an
active synthetic group. Unknown legacy roots remain conservative; active
historical scopes retain PART_OF consistency checks. Applicability and scope
history are joined with H1 in one read frame, preventing split-flow coverage
races. This introduces no new architecture or semantic mutation authority.
The shared read keeps explicit native occurrence IDs; historical CoreLevel and
legacy Beacon screen adapters skip these instead of fabricating Beacon data.
Unscoped branches have occurrence-only breadcrumbs. HOST regression: 58/58.

## 2026-10-18 - R2F.2B mutation UX activation boundary

R2F_2B_ACTIVATION_20261018

The accepted prepared Big Picture mutation surface is enabled through its
single existing runtime flag. No additional writer, picker, destination model,
or semantic authority was introduced. Add Entity, Group/Section, clipboard
Move, occurrence Remove, container deletion/promotion and mixed reorder retain
H1 as canonical structural authority.

This activation relies on the schema-200 applicability decision below; it does
not supersede it. Device acceptance remains separate, R2F.2C is not
authorized, and Backlog #2 remains Priority: UNSET.

## 2026-10-18 - GroupScope applicability is durable compatibility provenance

GROUPSCOPE_APPLICABILITY_COVERAGE_V1_20261018

Schema 200 resolves the proven schema-199 information deficit without making
historical GroupScope generic H1 structure. `GroupScopeApplicability` is keyed
by exact PlacementId and has only three compatibility meanings: NATIVE requires
no GroupScope; HISTORICAL preserves GroupScope history; LEGACY_UNKNOWN retains
conservative old admission. Generic Move preserves lineage, retiring an active
historical scope atomically when its location makes that scope inapplicable;
generic return to root never invents provenance.

Migration and pre-coverage payload decoding classify only authoritative
evidence. An existing scope history is HISTORICAL; a canonical Aspect without
any MainBeacon/Group mapping is safely NATIVE; all other relevant ambiguity is
LEGACY_UNKNOWN. No semantic relation, Context, Planning, WorkspaceBinding,
PART_OF, or generic-container authority is inferred or changed. GroupScope
equal-version divergence now fails closed; exact-version ACK remains safe.

Focused HOST tests and the separately required Kotlin compile gates are green.
The later activation checkpoint enables R2F.2B while preserving physical
device acceptance and R2F.2C as separate decisions.

## 2026-10-18 - R2F.2B implementation safety boundary

R2F_2B_20261018_TRANSPORT_ACTIVATION_BLOCKED

This is a bounded implementation observation, not a replacement architecture
decision. The accepted presentation/semantic separation remains unchanged.
Prepared UX uses only H1 structural writes, canonical picker identities and
exact occurrence/container IDs. PRIMARY/LINK admission is atomic in H1.

Activation is withheld: Room evidence shows that native root Add cannot pass
current complete GroupScope ingress, and scoped-root Move can retain a live
non-root sidecar which that ingress rejects. Prior command-layer HOST success
does not prove these product-path roundtrips. Keep the safety gate false;
do not create fake provenance, infer semantic membership, weaken historical
Restore/Merge admission or claim physical acceptance. A compatible ingress /
sidecar lifecycle policy remains unresolved; this task does not decide it.
107/107 focused tests PASS, including two blocker-characterization tests.
Schema 199 and Backlog #2 Priority: UNSET remain unchanged.

## 2026-10-17 - H1 A+ consumer structural authority convergence

H1_A_PLUS_CC_20261017_CONSUMER_CONVERGENCE

**Accepted bounded implementation result: product structural
occurrence commands converge on one H1 typed coordinator.**

H1StructuralMutationCoordinator owns create, placement MoveMany,
mixed-aware ordering, occurrence/subtree retirement and exact
historical restore. Structural prospective and persisted graph
admission occurs transactionally; linked provenance correlation,
version/dirty history and semantic target liveness are retained.

Context, clipboard, Workspace and MainBeacon consumers preserve
their enclosing semantic transactions, including GroupScope,
PART_OF, Direction and Beacon responsibilities. Their semantic
companion writes are not replaced by structural parent inference.

BigPicturePresentationRepository is not an alternative product
structural writer: legacy create/update/tombstone/assign/unassign
are internal compatibility/test operations without production
callers in the final census. Snapshot/observe, Restore/Merge,
dirty/delta, ACK and validation remain. Lifecycle reconciliation
is restricted to legacy occurrence paths.

HOST acceptance: 88/88 focused Room/unit tests PASS and both
separate Kotlin compile gates PASS. Schema 199 remains the
baseline. Real Direction companion persistence has not been
independently established by the mocked parent-plan proof.

This records completed scoped implementation and does not itself
authorize R2F.2B UI activation, R2F.2C Library Add, a schema
migration or protected EXP-device execution. Project-wide
readiness and priorities remain with the Project Orchestrator.

## 2026-10-17 - H1 A+ structural command authority boundary

H1_A_PLUS_20261017_TYPED_WRITER_COMPATIBILITY

**Accepted implementation boundary: one typed logical structural
coordinator for NEW mixed occurrence/container commands, with
explicit bounded legacy compatibility until consumer convergence.**

`H1StructuralMutationCoordinator` owns typed structural intent:
Root/Occurrence/Container destinations, mixed immediate sibling
ordering, nearest-occurrence ancestry, live container membership,
container anchor and nested-parent propagation. Changes to H1
placements, containers and memberships are validated and committed
in one Room transaction with monotonic version/dirty updates.
Deleting a generic container promotes ALL direct live mixed children
in relative order, tombstones the container and retains semantic
targets and historical records.

Existing occurrence-only writers are not silently treated as typed
commands. Their reorder APIs reject incomplete mixed typed levels;
move/create have bounded admission and lifecycle compatibility
constraints. Uniform container-owned source sibling moves may use
the legacy cleanup path. Semantic compound writers, GroupScope,
Workspace/Beacon authorities, transport and Restore/Merge admission
retain their separate responsibilities.

This is NOT a decision to activate R2F.2B or R2F.2C and NOT proof
of complete global single-writer cutover. Direct presentation
mutation entry points and legacy occurrence create/remove/restore
remain explicit consumer-convergence work. In particular,
`reconcileLegacyOccurrenceMutation` is compatibility cleanup,
never an independent generic typed-structure mutation authority.

Consolidated HOST JUnit acceptance: nine suites, 59/59 PASS with
zero failures/errors/skips. The Context parent-plan Room rollback
proof mocks the ContextRepository semantic companion and does not
assert real Direction companion writes. No schema migration,
protected EXP-device deployment or semantic authority rewrite.

The prior CA peer-conflict/Policy B decision remains in effect.

## 2026-10-17 - H1 peer admission and Policy B decision

H1_CA_20261017_COMPAT_CONFLICT_ADMISSION

**Accepted implementation decision, HOST VERIFIED: immutable
versioned peer payload at equal record version.**

For H1 placements, Big Picture containers and memberships:
incoming higher versions can win subject to structural validation;
lower versions are stale; equal versions are admissible ONLY for
identical transport payload, ignoring receiver-owned syncedAt.
Different updatedAt, title, structural parent, sibling order,
membership target or deletion at the same version is a conflict.
There is no timestamp or tombstone tie-break for divergence.
Deletion is a semantic mutation and must increment version.

Container metadata and structure share one record version.
Independent same-version rename and Move cannot be silently
merged. Existing id+version ACK remains valid only under
version-monotonic writer ownership; that requirement is not yet
proven across all future production structural writers.

Historical Policy B nondeleted memberships referencing tombstoned
containers remain durable inert transport history. The live
projector excludes such edges without deleting records, while
still validating all references and active typed topology.

Peer Merge checks the final unified graph after the H1 and
presentation streams inside one enclosing Room transaction.
Exact Restore uses separate semantics: prospective decoded graph
validation before clear and final graph validation before commit.
Neither ingress gate is a structural command coordinator.

Evidence: six HOST JUnit XML classes, 57/57 PASS, no failures,
errors or skips. Single-writer authority, normalized mixed order
and production deletion/promotion remain future cutover decisions.
Earlier spike hazards below are historical PRE-CA observations.

## 2026-10-17 - H1 Option A+ feasibility decision [HISTORICAL PRE-CA CHECKPOINT]

H1_SPIKE_20261017_A_PLUS_VERDICT

**Decision: A+ SAFE for lossless schema-199 typed-graph encoding
subject to explicit compatibility and coordinator contracts.**
NOT an authorization to activate production H1 mixed mutations.
No typed-node table is justified by the present evidence.

The single logical structural authority owns nodes
Occurrence(PlacementId) and Container(ContainerId), each with one
effective immediate typed parent or root and one ordered sibling slot.
Occurrence membership overrides the immediate H1 occurrence parent
ONLY when the membership is active in a live container.
Nearest-occurrence ancestry remains in parentPlacementId; container
anchorPlacementId is the same ancestry for a container.
Nested parentContainerId remains within that anchor. Typed identity
prevents equal String IDs across kinds from aliasing.

Stored live graph must be composite-acyclic, closed under references
and strict about anchors and parents. Historical deleted/inert rows
must survive intact for Restore/Merge/Sync and anti-resurrection;
they must not be mistaken for current active edges. The present pure
proof projector is stricter than historical policy B and is NOT yet
a production-compatible materialization.

Mixed order uses the existing container and occurrence siblingOrder
columns; no independent membership order. Stable typed/id tie-break
supports historical collisions. Future explicit reorder normalizes
the complete mixed sibling set and versions every modified row.
Atomic Move coordinates H1 ancestry, membership and mixed order.
Container deletion atomically tombstones the container and promotes
ALL direct live occurrence and container children into its typed
parent preserving their relative order. It never deletes occurrences
or semantic entities. The old policy-B reject/inert behavior remains
historical, not the new deletion command.

**Confirmed current Sync hazard:** presentation and H1 merge may
accept same-version divergent structural state by updatedAt. ACK
checks id/version only. Two HOST-GREEN characterization tests reproduce
an accepted membership/container-parent conflict followed by stale
ACK incorrectly clearing dirty state. Current production A+ cutover
MUST reject divergent equal-version structural changes irrespective
of clock; require monotonic semantic revisions, idempotent replay,
strict dependency admission and version-safe ACK. Future distributed
merge must atomically validate a complete prospective typed graph and
fail closed on noncommuting structural changes. No operation-ID schema
requirement has been proven; neither may its absence be ignored.

Wi-Fi full canonical hierarchy/presentation dependency envelopes and
dirty-only ACK selection already exist. Selective container closure
is membership-driven and excludes standalone empty containers unless
the selection contract is deliberately extended. Restore and old
peer support must preserve optional historical presentation streams
while rejecting incompatible mixed graphs. GroupScope stays H1
historical provenance, not a parallel parent authority.

Evidence: H1.6 6, H1.7 4, H1.8D 2, H1.9 3 focused tests reported
HOST GREEN; no cumulative XML audit. No source schema modification,
production coordinator cutover, new mutation UX, Sync rewrite,
protected EXP data operation or physical device acceptance.
R2F.2B and R2F.2C are still blocked pending implementation gates.

## 2026-10-17 - H1 unified structural direction and proof gate [PRE-SPIKE CHECKPOINT]

**Accepted product architecture direction, NOT a persistence cutover.**

H1 is the intended single logical structural authority for:
- Occurrence(PlacementId), retaining the canonical entity target
  and PRIMARY/LINK semantics;
- Container(ContainerId), with no canonical semantic identity
  and no HierarchyTarget;
- typed parent/root, mixed sibling ordering and lifecycle.

GroupScope belongs to H1 as historical provenance/compatibility.
Generic nesting must not create Orientation/Aspect/Workspace semantic
relations. Entity Library remains independent from structural layout.

Schema 199 remains the accepted implementation baseline. Its current
container anchor, nested-container parent, membership and occurrence
parent fields are NOT yet proven to encode a single unified graph
without conflicting writers and transport ownership.

The selected next task is an architecture spike evaluating Option A+:
retain physical schema 199 but make one H1 coordinator the only
structural writer with a pure typed graph projection.

No A+ verdict has been approved. No schema vNext or migration is
authorized solely by this decision.

**Future unified-container deletion target:** tombstone container,
atomically promote ALL direct live child occurrences and containers
to its parent, preserve relative order, never delete canonical
entities/occurrences, and fail closed on invariant violation.
This is a future target, NOT current schema-199 command behavior.
The historical deletion policy B remains evidence of the prior
implementation and must not silently be described as this target.

R2F.2A is HOST-verified as a schema-199 integration baseline, with
physical EXP UX smoke still pending. R2F.2B mutation UX and R2F.2C
Library Add remain deferred until the structural contract is proven.

Older decisions below remain historical records, not the current
authorization to expose presentation commands as H1 authority.

## 2026-10-16 - R2F.2A concrete presentation persistence boundary [HISTORICAL CHECKPOINT]

Implementation of the existing Big Picture decision, currently PARTIAL.
Schema 199 adds independent container identity and placement-keyed membership.
Containers are not H1 targets or semantic subjects. Optional anchorPlacementId
identifies the H1 sibling level; parentContainerId nests sections at that same
level. Assigning an occurrence cannot implicitly change its H1 parent.
Membership has no independent order: mixed sequence compares container order
with H1 occurrence order, then typed stable ties. Root occurrences may remain
uncontained. No target-class restriction applies.

Container deletion retains historical memberships inert (policy B), preserves
targets/placements and rejects live child containers. Existing semantic Group
creation/deletion and GroupScope/PART_OF contracts are not reused or modified.
Transport adapters, production read composition and placement lifecycle hooks
remain required R2F.2A work; do not mistake local repository methods for their
completion or expose mutation UX prematurely.

## 2026-10-16 - Big Picture adapts the existing hierarchy surface

**R2F.1 COMPLETE / HOST VERIFIED.** Reuse the existing hierarchy destination,
top bar, breadcrumb navigation and hierarchy cards, with the canonical GENERAL
placement/GroupScope frame, narrow group display metadata and lightweight catalog.
A separate parallel Big Picture route/screen
is not introduced. Existing internal ContextHierarchy naming/route remains a
navigation compatibility name; it does not define current hierarchy authority.

Library answers what exists. Big Picture projects where occurrences are placed.
Occurrence identity is placementId; entity identity is the typed canonical
target. Duplicate appearances are valid and never deduplicated by entity id.
Focus is local presentation state keyed by placement id. Show only roots at
entry, then the active unit and its direct children. Breadcrumbs navigate to
ancestors/root; Back inside focus goes to the parent. Never render a flattened
expandable tree. Row tap changes focus; separate opening uses canonical entity
identity. This corrects the initial R2F.1 tree-rendering regression rejected
by the user. Semantic nesting,
WorkspaceBinding, Aspect membership and Planning are not inferred from placement.

H1 authority was already activated by H0-H6; R2F.1 changes no persistence or
authority contract. Preserve synthetic Group/NoGroup/NoBeacon navigation from
the existing canonical presentation contract: GroupScope assigns exact root
occurrences; persisted WORKSPACE roots derive NoBeacon. Group title/order is
display metadata, not H1 parentage. Never infer a grouping from Context parents,
WorkspaceBinding, equal names or coincident IDs. Unknown/ambiguous catalog targets disable navigation;
invalid topology uses the existing canonical validator and an Error state.

R2F.1 exposes no placement mutation. R2F.2 must invoke existing H1 commands with
explicit occurrence identity for add/remove/move/reorder and role operations.
Removing an occurrence must never silently delete the canonical target.
Physical UX acceptance for R2F.1 has not yet been performed. Room remains 198.

Implementation conformance to `ENTITY_LIBRARY_BIG_PICTURE_DECISION_2026_10_15`:
historical Group -> Main Beacon layout is preserved for parity only. It does
not limit future authored composition. Orientation, Aspect and Workspace may
be visually nested in any class combination; semantic relations are independent.
The read surface accepts unassigned roots instead of imposing historical
GroupScope completeness as universal grammar, without changing legacy ingress
validation or synthesizing provenance.

Outcome B: existing GroupScope cannot be a generic presentation container.
Its non-null groupSubjectId is a canonical MAIN_BEACON_GROUP with CUT_OVER
mapping and PART_OF consistency; creation/deletion uses semantic Group commands.
BigPictureContainer separates presentation read metadata from entity identity;
production currently supplies historical origins only. Generic container
persistence/transport and safe separation from the old mixed semantic writer
are explicit R2F.2 prerequisites. The focused UX contract records the evidence
and proposed minimal persistence seam. No new decision marker or schema change.

## 2026-10-16 - Library naming, sorting and fuzzy inventory search

R2E.3 is COMPLETE / HOST VERIFIED. Product copy uses Library; internal entity
type and implementation names remain unchanged. Sort choices are typed enum
values persisted in SavedStateHandle, defaulting safely to Name ascending.
Created/Updated mean canonical row metadata: managed_subjects for semantic
entities and workspaces for operational entities. They do not imply the time
of the latest related activity or relation change. Imported historical values
are preserved; missing summary dates sort last. Stable title/class/id ties
apply independently of direction.

The shared lightweight browser uses substring and bounded word edit-distance
matching, including multiword queries in any order. Explicit Library sorting
orders matches; no relevance rank or full Product graph is introduced.
Unplaced remains GENERAL live placement absence. No mutation or schema change.

<!-- R2D3_LINKED_SEMANTICS_STARTUP_S4_2026_10_16 -->
## 2026-10-16 - Linked-semantic navigation and Planning tombstone recovery

**DECIDED / R2D.3 PHYSICAL UX ACCEPTED / STARTUP S4 PHYSICAL EXP ACCEPTED.**

Workspace-linked semantic navigation is a read projection of canonical
WorkspaceBinding plus the semantic entity catalog. It does not make
Workspace the owner of semantic identity, hierarchy placement, Planning
participation or the semantic graph.

Canonical semantic type and subject identity determine the editor target.
Multiple binding types for one canonical semantic entity are presented
together. Missing, deleted, malformed or ambiguous targets fail closed;
raw-ID equality cannot establish semantic identity or Context ownership.
Standalone and System Workspaces require no Context shell.

Planning commitment deletion must set both isDeleted=true and
status=DROPPED, preserving canonical identity/provenance with normal
version/sync lifecycle. This generic contract also affects Tactical
Planning users of the shared tombstone operation.

Historical Strategic recovery is permitted only on the established
authority-marker startup path, for a deleted expected Strategic FOCUS
whose canonical identity, ownership and provenance agree with the
current authoritative mapping. It is transactional, idempotent and
non-resurrecting. Strict runtime admission remains mandatory, and
unrelated integrity divergence remains a failure.

The accepted physical EXP deployment workflow is
`make exp-arm64-cycle`, which verifies APK signing. No emulator or
destructive database recovery is required.

The R2D.3 physical navigation UX smoke is accepted. The separate Day Theme
deletion audit remains open. Room schema 198 is unchanged.

<!-- R2D2_CANONICAL_WORKSPACE_PROPERTIES_2026_10_16 -->
## 2026-10-16 - Workspace properties have canonical, separated authorities

**DECIDED / R2D.2 COMPLETE / HOST VERIFIED.**

Canonical Workspace presentation is Workspace-owned. WorkspaceBinding
relation commands remain an independent typed canonical authority, not
a Context setting, hierarchy placement or Planning edge.

Legacy Context settings are a bounded compatibility surface, not the
Workspace properties authority. Admission requires an explicit live
`sourceContextId`, matching ordinary Workspace and Context identities,
and fail-closed revalidation after asynchronous reads. Standalone and
System Workspaces cannot enter the legacy Context settings route.

Other operational settings retain their existing independent authorities,
including capabilities, evaluation/scoring, lifecycle and preferences.
No implicit authority cutover follows from sharing a settings screen.

The canonical editor may author Workspace name/description and explicit
WorkspaceBinding relations. It must not manufacture Context records or
silently mutate semantic graph, hierarchy placement or Planning.

R2D.3 semantic editor/navigation integration remains separately scoped.
Room schema 198 is unchanged. HOST regression acceptance: 64/64 PASS.
Manual visual runtime acceptance has not been established.

<!-- R2D1_CANONICAL_WORKSPACE_DESTINATION_2026_10_16 -->
## 2026-10-16 - Workspace destination identity is canonical Workspace

**DECIDED / R2D.1 COMPLETE / HOST VERIFIED.**

Product navigation opens Workspace by typed canonical `workspaceId`.
Workspace existence never derives from Context existence or raw-ID equality.
The existing operational screen may be reused only when the Workspace carries
an explicit live `sourceContextId`; this is a compatibility presentation seam,
not identity authority.

Standalone and System Workspaces render without a Context shell. Their legacy
operational sections and Context-properties action remain unavailable until
those capabilities receive canonical Workspace implementations. R2D.2 owns
the properties cutover. No Room migration is required.

<!-- R2E2_ENTITY_LIBRARY_UNPLACED_2026_10_16 -->
## 2026-10-16 - Unplaced is derived hierarchy presentation state

**Decision: Unplaced is live canonical Library identity minus visible
canonical hierarchy occurrence identity.**

For the selected hierarchy scope, currently GENERAL:

    Unplaced =
        admitted live canonical Library identities
        MINUS
        identities having at least one visible hierarchy occurrence

Presence comes from hierarchy_placements using hierarchyId,
targetType and targetId with isDeleted = 0.

PRIMARY and LINK both count. Multiple occurrences count as one
placed target identity.

HierarchyTargetType.MANAGED_SUBJECT maps to canonical Orientation
or Aspect through R2B catalog identity; WORKSPACE maps to Workspace.
Never collapse target identities by raw ID alone.

Canonical hierarchy validation enforces live parent closure and
rejects malformed hierarchy topology. The narrow presence query
assumes this established invariant rather than projecting a full tree.

Unplaced is not:
- a persisted entity property;
- WorkspaceBinding or missing Workspace ownership;
- NoBeacon;
- Aspect membership or semantic graph relation;
- Planning participation;
- legacy Context state.

The read-only implementation combines a narrow indexed Room presence
Flow with the lightweight R2B catalog. It introduces no ProductRead,
full hierarchy projection, N+1 lookup, schema migration or mutation.

Catalog and presence must both emit before Unplaced can be shown.
Read errors are explicit and must not appear as an empty hierarchy.

R2E.2 is complete with 41/41 focused HOST tests passing.
Placement creation, deletion, movement and hierarchy interaction
remain outside this slice.

<!-- R2C2_CANONICAL_ORIENTATION_RELATIONS_2026_10_15 -->
## 2026-10-15 - Orientation graph editing preserves hierarchy authority

**Decision: semantic graph editing uses the existing canonical Orientation
graph repository and does not take ownership of hierarchy PART_OF membership.**

CanonicalOrientationGraphRepository provides transactional commands for seven
independently editable Orientation relation types. Their validation includes
live typed endpoints, no self-relations, canonical CONFLICTS_WITH ordering,
duplicate identity, per-type acyclicity, tombstone resurrection and expected
version on removal.

PART_OF remains visible but read-only in the Universal Semantic Editor.
CanonicalV2HierarchyOccurrenceWriter and GroupScope provenance retain authority
for Beacon Group PART_OF membership and its sibling ordering. General semantic
editing must never independently change that state.

The R2B typed picker remains identity-only. Relation type and directed-edge
orientation are explicitly confirmed after picker return. Picker results are
consumed before dispatch. Subject-filtered graph reads plus the lightweight
catalog replace any need for ProductRead or hierarchy projection in this UI.

R2C.2 does not merge Aspect, WorkspaceBinding, Planning, Context, or
HierarchyPlacement mutations into one service. No schema migration is needed.

<!-- R2C1_CANONICAL_RELATION_EDITING_2026_10_15 -->
## 2026-10-15 - Canonical relation editing keeps family-specific authorities

**Decision: canonical relation editing does not use one universal mutation
service.**

R2C.1 preserves separate authorities:

- Aspect association -> `CanonicalAspectLinksRepository`;
- Workspace binding -> `CanonicalWorkspaceBindingRepository`;
- typed entity selection -> R2B canonical picker.

The picker performs no domain mutation.

Aspect associations and Workspace bindings retain their different type,
primary, validation, and persistence semantics.

Picker results are consumed before mutation dispatch so process/back-stack
recreation cannot replay an add action.

Removing a relation removes or tombstones that relation only. It does not
delete semantic identity, Workspace identity, Planning participation, or a
HierarchyPlacement occurrence.

General Orientation-to-Orientation graph editing remains R2C.2 and must
preserve its own graph-specific invariants.


<!-- R2E1_ENTITY_LIBRARY_SHELL_2026_10_15 -->
## 2026-10-15 - Entity Library is a browse shell, not a relation or placement surface

**Decision: R2E.1 is a dedicated Library orchestration shell over the R2B
catalog, with no ProductRead, hierarchy, Planning, Context or mutation
dependency.**

The Library owns search/filter browse state and canonical row opening. Picker
selection state remains in the separate picker shell. Orientation and Aspect
open the Universal Semantic Editor by canonical subject identity.

There is currently no honest canonical Workspace destination. Workspace rows
therefore remain inventory-visible and report opening as unavailable instead
of routing through legacy Context identity. A future Workspace product surface
must establish its own canonical destination.

Unplaced, archived browsing, Add to Big Picture, bulk operations and relation
editing remain outside R2E.1.

<!-- R2B_FINAL_ACCEPTANCE_R2E1_PRIORITY_2026_10_15 -->
## 2026-10-15 - Thin Entity Library shell precedes relation editing

**Decision: after R2B, implement the thin Entity Library shell before R2C.**

Reason:

R2B has already established the expensive shared infrastructure required by
both pickers and Library:
- lightweight canonical Orientation / Aspect / Workspace inventory;
- typed identity;
- search and class filtering;
- reusable rows/list presentation;
- reactive catalog ownership independent of ProductRead and hierarchy.

A thin Library shell therefore has low incremental architectural cost and high
immediate product value: standalone canonical entities become discoverable
without requiring prior knowledge of their name or location.

This does not move relation ownership into Library.

R2E.1 may browse and open canonical identity only.

R2C remains responsible for atomic relation mutation.

Unplaced derivation, Big Picture placement actions, bulk operations and richer
archive management remain later bounded Library/Big Picture work.


<!-- R2B_CANONICAL_ENTITY_BROWSER_2026_10_15 -->

## 2026-10-15 - Canonical entity browsing uses one typed lightweight inventory

**Decision: Orientation, Aspect and Workspace browsing shares one identity-only
catalog, while picker and Entity Library remain separate orchestration shells.**

The Android catalog is one reactive Room union over canonical identity tables.
It returns typed references and minimal summaries, excludes tombstones, and
performs search/filter/order without per-row reads. Equal string IDs in
different entity classes remain distinct typed identities.

Picker owns constraints and selection only. It does not mutate
WorkspaceBinding, semantic relations, Planning or HierarchyPlacement. Entity
Library-specific Unplaced/archive behavior stays outside the picker/catalog
base and remains R2E work.

<!-- R2A3P_DEVICE_PERF_ACCEPTED_2026_10_15 -->

## 2026-10-15 - Browser/catalog UX must not depend on full ProductRead

**Decision: reusable canonical browsing and picking use a lightweight entity
catalog boundary rather than the complete CanonicalProductRead frame.**

Physical profiling proved that full canonical Product assembly remains
meaningfully more expensive than identity browsing requires, even after major
projection optimization.

Therefore R2B is broadened from Canonical Picker Foundation to Canonical Entity
Browser Foundation.

The shared foundation owns:
- lightweight canonical entity summaries;
- canonical identity references;
- search/query/filter behavior;
- reusable entity row/card presentation;
- reusable browse/list content.

Picker and Entity Library are separate UX shells over this shared foundation.

They must not be implemented as one god-screen controlled by a growing set of
mode flags.

Picker owns constrained selection and return-to-caller behavior.

Entity Library owns persistent browsing, discovery, inventory-oriented
filters, and later Unplaced/Big Picture actions.

Both surfaces resolve the same canonical identities.

The initial catalog covers Orientation, Aspect and Workspace. It does not
create a universal persistence entity table and introduces no Room migration.

<!-- ENTITY_LIBRARY_BIG_PICTURE_DECISION_2026_10_15 -->

## 2026-10-15 - Entity Library inventory is separate from Big Picture placement

**Decision: canonical entity inventory and hierarchy presentation are separate
product surfaces with separate meanings.**

Entity Library answers what exists.

Big Picture / Hierarchy answers how the user wants to arrange and see it.

Library identity is canonical entity identity.

Big Picture entries are HierarchyPlacement occurrences.

A placement is presentation structure only. It does not silently author
semantic relation, WorkspaceBinding, Aspect membership, Planning participation
or target ownership.

Orientation, Aspect and Workspace may exist without any hierarchy placement.

A semantic entity with no visible hierarchy occurrence is classified as
Unplaced for Library presentation regardless of whether it has Workspace
bindings or other relations.

NoBeacon is not the generic unplaced semantic bucket. Existing NoBeacon
Workspace/Beacon semantics remain presentation-only and unchanged.

Deleting or removing a Big Picture occurrence must not delete the underlying
canonical entity unless a separate explicit domain command is invoked.

The same canonical target may appear through PRIMARY and supported LINK
occurrences without cloning identity.

The full accepted product contract is:
docs/architecture/orientation-workspace-refactor/ENTITY-LIBRARY-BIG-PICTURE-UX.md

This decision changes no Room schema and creates no new persistence authority.

<!-- CANONICAL_PRODUCT_UX_PHASE_2026_10_15 -->

## 2026-10-15 - R2A.2 edits semantic identity in place

**Decision: the first universal semantic editor is a typed canonical-subject
surface; it does not perform semantic class or OrientationKind conversion.**

Orientation reads use the canonical product projection and Orientation writes
use `CanonicalOrientationRepository.updateOrientationSemantics`. Aspect reads
and writes use `CanonicalAspectRepository`. Both rename the existing
ManagedSubject under an expected-version check, so an edit preserves identity
and cannot silently overwrite a newer record.

The typed navigation target carries only canonical subject identity. Semantic
creation success and Global Search Orientation primary action open the editor;
Workspace navigation stays an independent secondary action. Core editing does not create or mutate
Context, Workspace, hierarchy, Planning, or relation edges.

Entity class and OrientationKind are displayed as immutable metadata because
the canonical ordinary runtime API contains no accepted conversion command.
Aspect/Workspace relation mutation remains deferred to R2B/R2C, and future
Goal-specific or other specialized editors may reuse the generic identity
section without moving specialized state into this screen.

## 2026-10-15 - R2A authors standalone semantic identity first

**Decision: R2A creates only the canonical semantic aggregate; optional graph
edges wait for the reusable picker and relation-editing slices.**

The main global creation menu exposes `Semantic entity`. Orientation creation
uses `CanonicalOrientationRepository.createOrientation`; Aspect creation uses
`CanonicalAspectRepository.create`. Both are valid without Workspace,
hierarchy, Planning, or legacy Context state.

New Orientation authoring exposes the current canonical `OrientationKind`
vocabulary except the historical compatibility kinds `DAY_THEME` and
`ARC_QUEST`.

Canonical Aspect membership and Workspace binding commands already exist, but
R2A has no accepted reusable picker and no atomic create-plus-multiple-edges
command. The UI therefore omits those optional controls rather than creating a
partial graph or substituting tags, Context IDs, BACKLOG placement, or
HierarchyPlacement. R2B/R2C own that follow-up.

## 2026-10-15 - Canonical product UX starts from semantic identity

**Decision: semantic entity creation is the primary foundation of the next
ForwardApp UI/UX phase.**

The canonical UI must treat semantic identity as primary and operational or
planning relations as explicit independent edges.

The main product creation flow should expose:

`Main screen -> + -> Semantic entity`

followed by a focused creation dialog.

The dialog distinguishes two levels that must not be collapsed:
- semantic entity class: `Orientation` or `Aspect`;
- when the class is Orientation, its canonical `OrientationKind`.

Minimum creation state is name plus required semantic type information.

Optional progressive-disclosure sections may add:
- associated Aspects;
- linked Workspaces;
- other supported canonical semantic relations.

These selections create explicit canonical relations. They do not make
Workspace the semantic owner, do not create implicit hierarchy placement,
and do not automatically add the entity to Planning.

A canonical Orientation or Aspect may exist with:
- no Workspace relation;
- no hierarchy placement;
- no Planning participation.

Such an entity remains valid.

For hierarchy presentation, semantic identity and Big Picture placement are
independent. A canonical Orientation or Aspect may have zero hierarchy
occurrences and remains valid.

Such entities are discoverable through the derived Entity Library `Unplaced`
view. `Unplaced` means no visible Big Picture occurrence and does not mean
missing Workspace ownership.

`NoBeacon` retains its existing Workspace/Beacon presentation semantics and
must not be used as the generic bucket for standalone semantic entities.

Workspace creation is a separate operational-entity action. Workspace is a
capability host, not a semantic-entity subtype.

Planning consumes semantic identity downstream. Creating an Orientation is
not the same operation as committing it to Strategic, Tactical or Day
Planning.

Canonical picker components should therefore select canonical identities and
be reusable across:
- semantic creation;
- Workspace relation editing;
- semantic relation editing;
- Planning participation.

The legacy Context-oriented screen is expected to evolve into a
Workspace-oriented product surface. Context compatibility must not regain
semantic or operational authority as part of that UI transition.

The product shell direction is also accepted:
- merge Recent and MagicBox;
- place direct Hierarchy access in the released navigation slot;
- hide/remove the main-screen Context Markers action for now;
- hide Structure Presets for now because they remain coupled to legacy-model
  semantics.

Conversation shorthand such as `простір` for Workspace or `СОА` for
Orientation/Aspect does not rename canonical source-code or architecture
terms.

This decision activates canonical UI/UX work that earlier roadmap entries
described as postponed. Those older entries remain historical checkpoints.

## 2026-10-14 - R11.31 offline recovery acceptance and safety boundary

**Decision: accept the historical EXP recovery OFFLINE ONLY.**

- Evidence: R11.31C.4 HOST XML PASS, all 20 synchronous startup stages,
  S0 baseline and S0/S1/S2 preservation markers, negative Goal drift check,
  and unchanged original SQLite/WAL/SHM and rescue archive hashes.
- Historical deleted Strategic participation retains canonical provenance:
  deleted ArcQuest + valid tombstoned CUT_OVER mapping may resolve to a
  deleted/DROPPED FOCUS. Projection and repeated admission support aligned
  deletion without weakening live Orientation-target admission.
- Room stays at version 198. No new versioned database migration is part
  of R11.31. This acceptance does not certify every table byte-for-byte
  or establish full physical-device UI/runtime behavior.
- Physical device deployment is a separate safety and product decision.
  Shared EXP/PROD applicationId and existing on-device data require an
  explicit authorization, readiness audit, backup and rollback plan.
  Do not install, uninstall, clear data or mutate the phone by inference.
- Preserve pre-existing dirty/untracked repository changes and parallel
  work. This checkpoint neither commits work nor decides FK.10B,
  R1.13 or overall V3.8 closure.

## 2026-10-13 - R1.13 standalone global Note creation

Decision: global New document -> Note targets canonical
LegacyNote persistence instead of historical NoteDocument.

A new Note needs no Context, Workspace or Inbox owner.
Auto-save and explicit save must retain one Note identity.

Existing NoteDocument records and compatibility paths remain intact.
Notes Model Consolidation is deferred to a separate architecture,
migration and acceptance task. R1.13 does not consolidate models.

## 2026-10-13 - FK.10B.4 Note runtime compatibility closure

**Decision: FK.10B.4 COMPLETE / HOST VERIFIED / DURABLE.**

- Historical notes.contextId is optional compatibility metadata, not
  Note identity, admission authority, current Context owner or BACKLOG
  membership. Never reject a Note content edit because that stored
  historical locator names a System Context.
- Canonical Workspace membership is the live BACKLOG LEGACY_NOTE
  target relation; render by Note ID and preserve 0..N placements.
- Open canonical Note by NavTarget.LegacyNote(noteId, workspaceId?);
  do not route Note clicks to obsolete editor-disabled messages.
- Active registered editor: NoteEditorScreen/NoteEditorViewModel.
  Unreferenced NoteEditViewModel is legacy/dead code, not another
  content authority. Context hierarchy's similarly named create method
  creates NoteDocument, a distinct persistence model.
- Evidence: HOST XML **33/33 PASS** across five App test suites;
  git diff --check PASS.
- FK.10A already removed the physical Notes Context FK in Room 198.
  Retain nullable notes.contextId as historical metadata. No FK.11
  migration is required for Notes; cleanup requires separate authority.
- Remaining physical Context FK: tactical_activity_slots.context_id.
  Standalone direct Selective Import Note selection is additional
  product scope. Overall FK.10B/V3.8 completion is not implied.

## 2026-10-13 - FK.10B.3c canonical Note Wi-Fi transport contract

**Decision: FK.10B.3c COMPLETE / HOST VERIFIED / DURABLE.**

- `LegacyNote.id` and `version` govern Note content identity
  and synchronization. Historical `contextId` remains
  non-authoritative compatibility metadata.
- Timestamp deltas include changed standalone Notes and
  tombstones. Dirty selection uses Note-specific syncedAt
  convergence instead of permanently selecting deleted rows.
- Preserve the shared legacy `isUnsynced` deletion policy
  for other entities; do not broaden this Note-only cutover.
- Note ACK updates synchronization metadata only when the
  selected ID and version still match the persisted row.
- Wi-Fi requires successful HTTP response before ACK.
  Canonical BACKLOG may require Note payload dependencies,
  but Note content and placement remain independent.
- Desktop historical Note JSON mapping is a compatibility
  projection, not a second Note persistence authority.
- Evidence: App Room 40/40 and Sync Wi-Fi push 5/5 PASS
  (eleven new FK.10B.3c cases); six cross-module HOST
  compilation tasks PASS; scoped transport UNKNOWN=0.
- No Room migration: schema 198. FK.11 and broader FK.10B
  completion are not implicitly authorized by this decision.

## 2026-10-13 - Context-FK.10B.3b Selective Import Note authority

**ACCEPTED / IMPLEMENTED / HOST VERIFIED** for canonical
placement-driven Note Selective Import.

Canonical BACKLOG placement IDs, not historical Context references,
select Note dependencies. Each live selected `LEGACY_NOTE`
placement requires one live authoritative Note by `LegacyNote.id`.
Multiple selected placements may reference the same Note without
duplicating content. Unselected placements remain independent.

Selective Import must use the same canonical Note version,
conflict and idempotent replay policy as Normal Merge.
The selective hierarchy-delta flag is not permission to bypass
Note authority or Note-placement integrity checks.

Historical nullable `contextId` is compatibility locator evidence
only. It must neither suppress Note admission nor synthesize
Context, Workspace ownership or additional placements.

Missing/tombstoned Note targets for live placements fail closed.
Note and BACKLOG writes are transactionally validated; rejected
content and invalid placement graphs roll back together.

The existing Snapshot selective selection contract has no direct
standalone Note ID selection. This decision does not introduce
a new UI or selection contract. Such expansion requires separate
product scope.

Evidence: App Room 34/34 PASS; Sync filter 11/11 PASS, including
nine new FK.10B.3b tests. HOST compilation and additional
regression GREEN. Room schema remains 198.

Wi-Fi timestamp delta/ACK, compatibility transport, FK.11
residual retirement and V3.8 closure are not authorized by
this bounded decision.

## 2026-10-13 - Context-FK.10B.3a Restore and Merge Note authority

**ACCEPTED / IMPLEMENTED / HOST VERIFIED** for Historical Restore
and Normal Merge only.

Canonical Note identity is `LegacyNote.id`. Authoritative content
consists of title, body, createdAt, updatedAt, isDeleted and version.
Nullable historical `contextId` is not identity or ownership and does
not participate in same-version content equivalence.

Restore persists exact Notes, including standalone records,
tombstones and locators referencing missing/deleted historical
Contexts, without rebuilding Context ownership.

Normal Merge compares Note record versions, not timestamps.
Higher-version content wins; lower-version content is ignored.
Equal-version identical authoritative content replays idempotently,
preserving local `contextId` and ACK metadata. Equal-version divergent
content is rejected.

Workspace BACKLOG remains the independent zero-to-many placement
authority for target kind `LEGACY_NOTE`. A live placement requires a
live Note target. Invalid Note/placement graphs fail transactionally.

The existing Selective Import branch is intentionally unchanged by
this implementation; Selective Import Note convergence remains
unverified here. Wi-Fi timestamp delta/ACK and compatibility transport
require independent acceptance. No Room schema change or remaining
Context FK retirement is authorized by this decision.

Evidence: primary 29/29 Room PASS, eight new acceptance cases;
independent 45/45 regression PASS; Kotlin/JS and Android production/
test compilation PASS. Room 198 unchanged.

## 2026-10-12 - Context-FK.10B standalone Note search and navigation

**ACCEPTED / IMPLEMENTED / HOST VERIFIED** for FK.10B.1/2a/2b.

The canonical search identity of an independent Legacy Note is
`note_<LegacyNote.id>`; title/content and liveness come from Note
authority, not a Context presentation or BACKLOG placement read.
Historical `contextId` is inert compatibility evidence.
`WorkspaceBacklogEntryEntity` with target kind `LEGACY_NOTE` remains
the independent zero-to-many placement authority.

Global Search presents Notes as a distinct result type and opens
`NavTarget.LegacyNote(noteId)` directly. No Workspace/Context/
Orientation owner is inferred from historical IDs or placement count.
`LegacyNote` and `NoteDocument` remain distinct content types.

Saved all-types filters from before the Notes type was introduced
are extended to include Notes; saved partial selections are retained.
Ordinary, structured and fuzzy search consume Note title/content;
tombstoned Notes are suppressed. A search result remains a single
Note identity with zero, one or many BACKLOG placements.

Evidence: Kotlin/JS and Android/test compilation PASS, 51/51 focused
prior suite cases PASS, and 26/26 SearchRepositoryTest cases PASS
after adding the zero/one/three-placement regression (52 cumulative
focused cases across runs). Room remains 198.

This decision is limited to FK.10B.1 and FK.10B.2a/2b.
It does not assert FK.10B transport convergence, FK.11 residual
retirement or overall V3.8 completion.

## 2026-10-12 - Context-FK.10A storage implementation decision

**ACCEPTED / IMPLEMENTED / HOST VERIFIED / DURABLE**.

Implement standalone Legacy Note storage through Room **198**
without prematurely performing FK.10B runtime convergence.

For the enabling migration, retain the existing serialized
column name `notes.contextId` but make it nullable and remove
its physical Context FK/CASCADE. This is transitional historical
locator evidence, NOT canonical ownership.

The FK.9 contract proposed a future `legacy_context_id` name.
FK.10A deliberately retains `contextId` for compatibility and
minimal migration scope. A field rename or broader transport
normalization is NOT claimed complete.

Preserve `LegacyNote.id`, title/content, created/updated/synced
timestamps, tombstone and version; preserve independent
BACKLOG placements, FTS4 and the historical locator index.
Deleting Context must not delete independent Note content.
No direct Workspace owner or Orientation subject is introduced.

Context-bound legacy creation remains guarded. Conversion to
legacy NoteDocument produces no projection for a standalone Note;
the legacy importer rejects that unsupported conversion explicitly.
No fake Context or silent skip is authorized.

FK.8 version-guarded ACK remains metadata-only.
HOST compilation and six focused Room tests PASS;
exported schema and remaining Context FK census PASS.

The original FK.10 schema-gate checkpoint remains historical.
FK.10B must establish canonical runtime behavior independently.
FK.11 residual retirement and V3.8 closure remain deferred.

## 2026-10-12 - Context-FK.9 canonical standalone Note

Decision: approve Model A, **STANDALONE LEGACY NOTE**.

`LegacyNote.id` is canonical Note content identity.
The Note owns its own title/content, lifecycle and version.
Workspace is classified NO DIRECT CONTENT OWNER.
Orientation is classified NO SUBJECT RELATION.
BACKLOG placements are independently versioned zero-to-many
operational occurrences, never Note content ownership.

Remove placement, move placement, delete Note, delete Workspace,
delete Context and tombstone Orientation are distinct commands.
Deleting the final placement leaves a live standalone Note.
Deleting Note tombstones content and all its live placements
atomically. Deleting historical Context cannot erase Note
content by cascading persistence coupling.

Modern navigation and search resolve Note independently by ID;
an initiating placement is optional presentation context.
Historical Context is preserved only as inert locator evidence.
No matching-ID inference or synthesized Context/Workspace/subject.

Choose a future nullable, non-FK `legacy_context_id` Note field
to retain historical evidence while retiring the mandatory
`notes.contextId` Context FK/column. Do not create a generic
content table, mandatory Workspace owner or subject-ref table.

Full Backup/Restore, Normal Merge, Selective Import, Wi-Fi
Push/timestamp delta and ACK must preserve Note authority
independently of placement and Context. Version conflicts,
dangling authoritative placements, ambiguous mutations and
unexplained migration losses fail closed with rollback.
Exact-version, metadata-only Note ACK remains the FK.8 invariant.

Detailed scenarios, persistence shape, historical row classes,
transaction boundaries and physical retirement readiness gates:
`docs/architecture/orientation-workspace-refactor/LEGACY-NOTE-PERSISTENCE-CONTRACT.md`.

This approves a contract, not implementation. Room remains
**197**, Context FK count remains **2**, and retirement is
**NOT READY**. Context-FK.10 convergence and Context-FK.11
physical retirement remain separately authorized future work.

## 2026-10-12 - Context-FK.8 Legacy Notes authority boundary

Decision:

Classify `notes.contextId` as **D. MIXED_ROLE_REQUIRES_SPLIT**.
Legacy Note is an independently identified content entity, not a
NoteDocument alias or an implicitly mapped Orientation subject.
Its current Context FK supplies historical persistence,
grouping and navigation compatibility. Canonical BACKLOG placement
is independently Workspace-owned and targets `LEGACY_NOTE` by
Note identity; placement is not Note content ownership.

Do not replace the physical Context FK with a same-ID Workspace
or Orientation reference, invent a default placement/owner or
synthesize compatibility Context shells. Zero or multiple
placements, soft-deleted/missing Contexts, divergent canonical
Workspace state and physical CASCADE require explicit semantics.

Retain Room **197** and both remaining Context foreign keys.
No Context-FK.8 migration or physical retirement is authorized.
Normal Merge, Restore and Selective Import need explicit Note
parent/owner admission and rollback acceptance before a
persistence cutover. Ordinary Wi-Fi Push already exports selected
Notes, while timestamp-delta coverage for standalone Note edits
remains open.

Approve only metadata-only, version-guarded Legacy Note ACK:
`LegacyNoteDao.markSyncedIfVersionMatches` sets `syncedAt`
for matching `id` and `version`, preserving Note payload,
Context reference, lifecycle and version without REPLACE.
The Room acceptance harness must use the real LegacyNoteDao.

Verification: focused HOST acceptance **21/21 PASS**, including
fresh/stale Note ACK; required Kotlin/JS and ProdDebug compile
tasks PASS; structural diff check PASS.

The next canonical Note persistence contract, comprehensive
transport convergence, migration and any FK retirement require
a separate Project Orchestrator scope decision. Neither
Context-FK.7 nor Context-FK.8 closes Canonical V3.8 overall.

## 2026-10-11 - Context-FK.7 TacticalActivitySlot authority boundary

Decision:

Classify `TacticalActivitySlot` as a specialized Tactical activity
mode with its own UUID. Its `context_id` currently combines routing,
historical target identity and presentation lookup. This is not
TacticalMission project ownership, which remains canonical
Workspace-only through `project_workspace_id`.

Do not migrate `context_id` to a Workspace or Orientation ID merely
because IDs match. Same-ID equivalence does not prove Workspace
provenance, Orientation kind, Context liveness or slot-target validity.
Physical slot Context FK retirement is **BLOCKED** until a separate
canonical target contract and migration scope are authorized.

Preserve current Room **197** and both remaining physical Context
foreign keys. Do not synthesize Context shells or canonical target
rows. Full Restore, Normal Merge, tombstones, missing/divergent
targets, source routing and historical transport require explicit
fail-closed admission and acceptance in the follow-on scope.

Approve only version-guarded, metadata-only TacticalActivitySlot
sync ACK in Context-FK.7. ACK does not alter slot routing identity,
ordering, lifecycle, version or other payload. It does not by itself
resolve Merge/Restore canonical admission.

Evidence: focused HOST XML **21/21 PASS**, required compile gates
PASS, Room 197 FK census PASS and `git diff --check` PASS.
This checkpoint does not approve physical FK retirement or declare
the complete Canonical V3.8 program finished.

## 2026-10-11 - Context-FK.6 physical TacticalMission owner retirement

Decision:

Retire physical `tactical_missions.projectId`, its Context foreign key
and index through Room migration **196 -> 197**. Persist operational
TacticalMission project ownership exclusively through canonical
`project_workspace_id`.

Retain ignored Kotlin/Gson `projectId` compatibility and the historical
`TacticalMissionSnapshot.projectId` wire field. Export ownership via
`logicalProjectId`; route incoming logical ownership through validated
Workspace persistence, never through Context persistence authority.

Historical migration must validate Workspace identity, liveness and
frozen provenance before dropping the legacy owner column. Invalid,
missing, deleted, divergent and unproven owners fail closed with
transaction rollback. Preserve all unrelated mission payload, source
lineage, streams, slots, attachments, deferred/tombstone state,
ordering, sync metadata and SQLite sequence continuity.

Preserve historical migration implementations and references required
to reproduce older Room schemas. Do not remove compatibility APIs
merely because the physical column has been retired.

Verification: exported Room 197 schema audit PASS; HOST compile PASS;
migration/DAO/Planning regression **21/21 PASS**; Restore and App
transport **74/74 PASS**; sync/Wi-Fi/Desktop **17/17 PASS**;
structural diff PASS. Existing App transport tests cover full
TacticalMission backup/restore and Merge round trips.

The remaining physical Context FKs are `notes.contextId` and
`tactical_activity_slots.context_id`. Both require independently
scoped decisions and verification. Context-FK.6 does not close the
overall Canonical V3.8 integration program.

## 2026-10-11 - Context-FK.5 TacticalMission logical Workspace authority

Decision:

Use canonical `project_workspace_id` as the exclusive operational
TacticalMission project owner. Treat logical incoming `projectId` as
compatibility evidence, never independent Context persistence authority.

Require valid Workspace identity and provenance in ordinary writes and
normal Merge. Reject missing, deleted, divergent or unproven owners;
preserve transaction rollback. Restore-only historical normalization may
clear unsupported owner references without inventing canonical identities.

Preserve `TacticalMissionSnapshot.projectId` compatibility and independent
mission source fields, ordering, iteration, streams, slots, attachments
and deferred status. WiFi ACK must update only `syncedAt` when the selected
version still matches. Deferred canonicalization must not manufacture
Planning Commitments.

Verification: HOST focused DAO/restore/activator PASS; integration
transport **54/54 PASS**; selected sync, desktop-data and shared-core-domain
contracts PASS.

Do not drop the physical TacticalMission Context FK or change Room schema
in FK.5. Keep Room **196** and **3** physical Context FKs. Physical
TacticalMission retirement requires distinct Context-FK.6 scope and
migration verification; FK.6 remains **NOT STARTED**.

## 2026-10-11 - Context-FK.4 physical DayTask owner retirement

Decision:

Retire the physical `day_tasks.projectId` column, Context foreign key
and dedicated index in Room migration **195 -> 196**. Persist DayTask
project ownership exclusively through `project_workspace_id`.

Keep legacy Kotlin `projectId` as an ignored compatibility constructor
field. Provide a separate Room persistence constructor so KSP reads
the 38 surviving columns. Preserve the logical `projectId` wire
contract through `DayTaskSnapshot.projectId`, with outbound mapping
from `logicalProjectId`.

Historical migration 195-to-196 must fail closed unless every
non-null project owner has valid canonical Workspace identity and
frozen provenance evidence. Reject divergent, missing, deleted and
unproven mappings before dropping the legacy column. Preserve all
non-owner payload, recurrence state, sync metadata and transaction
rollback semantics.

Keep historical 193-to-195 acceptance contracts version-specific
using explicit SQLite helper upgrade callbacks rather than treating
the current AppDatabase 196 as historical Room 195. Historical
migration implementations are unchanged.

Verification: exported schema delta PASS; HOST KSP/compile PASS;
20/20 historical migration and DAO tests PASS; 62/62 recurrence,
transport, restore and historical DayTask tests PASS in a separate
HOST run; structural diff PASS.

Three physical Context FK carriers remain: `notes`,
`tactical_missions`, `tactical_activity_slots`. Their retirement
is separately scoped. Overall V3.8 closure remains an Orchestrator
decision.

## 2026-10-11 - Context-FK.3 DayTask owner admission

Decision:

Canonical Workspace is the authority for DayTask project ownership.
Legacy logical `projectId` is preserved for compatibility at the
ingress and snapshot transport boundary, never as independent
permission to restore persisted Context ownership.

Require Workspace existence, liveness and valid provenance for new
DayTask ownership writes. Validate Context mapping where present;
reject missing, deleted, divergent or unproven owners. DAO, recurrence
and normal Merge must fail closed, with transactional rollback.

Full Restore is a distinct compatibility boundary. It may neutralize
an unsupported historical DayTask owner without deleting the task.
This must not weaken normal Merge admission or synthesize Workspace
or Context rows.

Sync acknowledgment must be metadata-only and version-guarded.
It must not use DayTask replacement/upsert that rewrites ownership,
including historical Context-only records.

Retain physical Context-FK retirement as a separate decision and
migration. Context-FK.3 does not remove the `day_tasks` Context FK,
change Room schema **195**, or reduce the four remaining Context FKs.

Verification:

Consolidated five-suite app HOST acceptance: **88/88 PASS**,
zero failures/errors/skips; ProdDebug Kotlin and unit-test Kotlin
compilation PASS. Structural diff check PASS.

## 2026-10-10 - Context-FK.2 MainBeacon physical retirement

Decision:

`main_beacon_workspace_cross_ref` is the only current
physical MainBeacon owner association. Room schema **195**
does not contain `main_beacon_context_cross_ref`.

Preserve `MainBeaconContextCrossRef` as a logical compatibility
DTO and retain the historical
`SnapshotBundle.mainBeaconContextCrossRefs` contract.
Do not restore physical Context association writes through
DAO, Restore, Merge, backup or sync.

The immutable 194 -> 195 migration must validate historical
Context-to-Workspace lineage and owner liveness before
convergence. Equivalent canonical rows remain idempotent;
divergent ordering, invalid provenance and missing or deleted
Workspace owners fail closed. A rejected migration must not
partially alter the historical database.

Keep historical schema-specific migration SQL and the
schema-aware hierarchy evidence reader. Their references to
the retired table do not authorize current-schema persistence.

Verification:

Room 195 exported schema shows Context FK **5 -> 4**, with
only the retired MainBeacon table removed. HOST migration
acceptance **7/7 PASS**; scoped regression **59/59 PASS**;
ProdDebug and unit-test Kotlin compilation PASS.

The other four Context FK carriers remain separate Epic A
work units. This decision does not change Epic C Planning
authority or Planning transport.

Record decisions that future work could otherwise accidentally reopen or
contradict.

## 2026-10-10 - Planning multiplicity is membership, not identity cloning

Decision:

One canonical Orientation can participate concurrently in Strategic,
Tactical and Day planning. Each participation is a separate
PlanningCommitment attached to its PlanningScope. These memberships
must not create duplicate semantic Orientation or subject identities.

The canonical product read combines the shared semantic subject
with independent Planning memberships. Local ordering and state
must not overwrite the semantic subject or another horizon.
Tombstoning one membership must not delete the shared subject.
Restoring membership and reopening Room must preserve these
invariants; duplicate live participation must fail closed.

Verification:

Epic C Android file-backed Room acceptance passed 1/1 test on
API 35 x86_64. Focused app JVM and shared-domain regressions and
required compile gates also passed. This records an accepted
invariant, not a new schema or transport migration.

## 2026-10-09 - Context-FK.1 MainBeacon associations use Workspace authority

Decision:

All ordinary MainBeacon owner associations are physical Workspace
crossrefs. Legacy Context-shaped APIs and the named SnapshotBundle
field are logical compatibility contracts only. A coincident Workspace
id does not establish ownership: admission must validate live
Workspace provenance against any original Context identity. Ordinary
Create/Edit, ADD/CUT, Merge and Restore share this authority boundary.

Historical Context-era Restore must authenticate the original live
Context. Mixed historical sources additionally require a matching
`CONTEXT_BACKED.sourceContextId`; modern canonical sources may be
Workspace-only. Dual physical references with conflicting order
must fail closed, and atomic replacement must roll back on failure.
Reactive reads must invalidate on owner-authority mutations.

Reason:

A Context-shaped locator can outlive or collide with its original
owner. Physical Workspace FK storage, provenance validation and
transactional convergence prevent accidental ownership resurrection
without breaking historical logical transport.

Consequence:

Context-FK.1 is HOST VERIFIED without a Room version increment.
Schema remains 194 with five physical Context FKs. The legacy
MainBeacon crossref FK is retained until a separately scoped physical
retirement. Canonical V3.8c is not marked complete by this decision.

## 2026-10-09 - Retire local legacy BACKLOG persistence at schema 194

Decision:

Physically retire Context-era `backlog_orders` and `list_items` together
at Room schema 194 after canonical BACKLOG runtime/transport cutover.
Canonical placement identity and lifecycle remain with
`workspace_backlog_entries` and the owning Workspace BACKLOG capability.
Retain historical Room migration SQL and Restore-only legacy payload
decoding without recreating retired local tables.

Reason:

Ordinary runtime no longer depends on the legacy tables. Keeping their
physical storage and two Context foreign keys would preserve dead
compatibility dependencies without adding authoritative behavior.

Consequence:

Context FK count falls from seven to five. Current Android full backup,
merge, Wi-Fi delta/ACK and selective import do not emit or persist
legacy BACKLOG authority. Historical full-backup Restore canonicalizes
legacy rows before persistence. Desktop Workspace JSON import via ordinary
merge is distinct from Restore and can reject legacy-only BACKLOG payload.
Remaining Context FK carriers and MainBeacon/V3.8c need separate work;
overall V3.8 is still in progress.

## 2026-09-02 - Canonical BACKLOG selective import is placement-id based

Decision:

Selective BACKLOG selection uses `WorkspaceBacklogEntry.id`. Selecting a
placement includes its owning Workspace, its exact BACKLOG capability instance,
the required Workspace parent closure, and the minimum live typed-target
dependency graph. Selecting target content alone never selects placements.

No selected placement emits `workspaceBacklogEntries = null`; selected
placements emit a non-empty list. Selective import does not express
authoritative empty BACKLOG state and never emits `workspaceBacklogEntries = []`.
Legacy `backlogItems` and `backlogOrders` remain outside selective authority.

Reason:

Placement identity, owner identity, and typed target identity are independent.
Selecting by target or Workspace would unintentionally import sibling
placements, while omitting owner/target closure would create a bundle Android
cannot validate or merge safely.

Consequence:

Canonical BACKLOG preview rows retain their source placement ids and freshness.
Live placement selection pulls dependencies in the placement-to-target
direction only; tombstones retain identity/deletion state without requiring a
live target. Historical full-backup fallback and live merge behavior are
unchanged.

## 2026-09-01 - BACKLOG placement identity is scoped to one owning BACKLOG

Decision:

`WorkspaceBacklogEntry.id` identifies one explicit target appearance inside
one owning BACKLOG. Its `workspaceId`, `capabilityInstanceId`, `targetKind`,
`targetId`, and `createdAt` are immutable for that placement id. Cross-Workspace
MOVE therefore tombstones the source placement and creates or resurrects a
separate destination placement; it never mutates the source placement's owner.

Reason:

Stable owner-scoped placement history keeps canonical peer freshness and
tombstone semantics unambiguous across Android and Desktop. BACKLOG changes
placement/presentation only; typed target content remains owned by its external
domain and is never copied, moved, or deleted by MOVE.

Consequence:

Android canonical runtime MOVE now uses source tombstone plus destination
create/resurrection. Canonical sync rejects same-id owner or target identity
changes. Destination logical placement selection reuses the existing
live-first, newest-tombstone fallback contract.

## 2026-09-01 - Legacy Note remains distinct from Note Document during BACKLOG cutover

Decision:

Legacy Backlog type `NOTE` maps losslessly to canonical BACKLOG target kind
`LEGACY_NOTE`. It is not silently discarded and is not automatically converted
to `NOTE_DOCUMENT` during the BACKLOG authority migration.

`LegacyNoteEntity` (`notes`) and `NoteDocumentEntity` (`note_documents`) are
different historical content identities. `NOTE_DOCUMENT` descends from the
former `CUSTOM_LIST` model through schema 60 -> 61; it is not a rename of
legacy `NOTE`. At the time of this decision, `JOURNAL_DOCUMENT` was a separate
semantic document role over `NoteDocumentEntity` persistence. That role was
subsequently hard-retired by the 2026-09-03 decision below and is not current.

Reason:

Legacy Notes can still exist in backups and retained Backlog history. Current
runtime treats them as historical/read-only content, while delete and other
compatibility operations still require stable typed identity. Converting them
during placement cutover would mix BACKLOG placement migration with a separate
content migration and could introduce id, attachment, lifecycle, and sync
collisions.

Consequence:

The BACKLOG planner, resolver, compatibility reader, and validator preserve
`NOTE` as `LEGACY_NOTE`. Any future conversion to `NOTE_DOCUMENT` must be an
explicit content migration with its own accounting and must not be inferred
from the BACKLOG placement cutover.

## 2026-08-24 - Canonical project memory lives in repository documentation

Decision:

Use these files as the project-level long-term memory:

- `STATE.md`
- `ROADMAP.md`
- `BACKLOG.md`
- `NEXT.md`
- `DECISIONS.md`

Reason:

Chat history and old plans are useful context but are not reliable enough to
serve as project source of truth.

Consequence:

Important durable conclusions should eventually be crystallized into the
appropriate repository document.

## 2026-08-24 - Engineering rules and web workflow are separate authorities

Decision:

- `AGENTS.md` owns engineering and repository policy.
- `docs/governance/WEBCHAT.md` owns ChatGPT web and AI CLI Bridge workflow.

Reason:

Model-specific transport rules should not duplicate or redefine engineering
policy.

Consequence:

If WEBCHAT conflicts with AGENTS on repository or build behavior, AGENTS wins.

## 2026-08-24 - Desktop application is a separate repository

Decision:

`apps/day-goals-desktop/` remains ignored by the parent repository because it
is its own Git repository.

Consequence:

Desktop-local implementation documentation belongs in the desktop repository.
Cross-client contracts and shared architectural decisions may still be
documented at the parent project level when appropriate.

## 2026-08-26 - Shared KMP owns cross-client recurrence semantics

Decision:

`shared-core-data-models` and `shared-core-domain` are the canonical owners of
recurrence-v2 model and domain semantics shared by Android and Desktop.

Platform adapters may translate persistence shapes, JavaScript/Kotlin numeric
and collection representations, enum representations, nullable values, and
legacy compatibility shapes. They must not independently implement recurrence
rule matching, schedule/lifecycle semantics, logical or physical occurrence
identity, tombstone behavior, collision policy, order allocation, or
materialization semantics.

Desktop persistence and UI state remain plain serializable platform objects.
They are converted to canonical KMP models at the shared-domain boundary rather
than being replaced by persisted Kotlin/JS class instances.

Reason:

Parallel KMP and Desktop TypeScript implementations of the same recurrence
semantics create multiple sources of behavioral truth and allow cross-client
drift.

Consequence:

Cross-client recurrence behavior changes belong in the shared KMP model/domain.
Android and Desktop adapters remain technical translation boundaries.

## 2026-08-26 - Kotlin/JS Long interop is an explicit boundary risk

Decision:

The current Desktop-to-KMP recurrence boundary exports canonical Kotlin `Long`
values to JavaScript as `bigint` and accepts Desktop integer-valued JavaScript
`number` inputs only when they are exactly representable in the JavaScript
safe-integer range.

The KMP JavaScript build currently relies on:

- `-Xes-long-as-bigint`;
- `-XXLanguage:+JsAllowLongInExportedDeclarations`.

Reason:

Canonical persisted metadata and ordering fields are `Long` in KMP, while
Desktop persistence represents them as JavaScript numbers. The boundary must
preserve exact integer values without creating a second canonical data model or
exposing Kotlin collection/runtime internals to Desktop.

Consequence:

`-XXLanguage:+JsAllowLongInExportedDeclarations` is an internal compiler
feature without stability guarantees. Kotlin upgrades must explicitly
revalidate generated TypeScript declarations, runtime `Long`/`bigint`
behavior, safe-integer guards, KMP JavaScript tests, and the Desktop recurrence
test slice.

## 2026-08-27 - Shared KMP owns Inbox association and visibility semantics

Decision:

Inbox hashtag association and owner-visibility behavior shared by Android and
Desktop belongs to `shared-core-domain`.

Canonical behavior is derived from `InboxRecord`, `Context.tags`, and
`ContextConfiguration`. Platform code must not independently define hashtag
grammar, context matching, or `removeInboxEntryAfterTagAutocopy` visibility
semantics.

Android `InboxRecordLink` is a local rebuildable materialized cache only. It is
not a sync entity, backup authority, or independent source of business truth.
Desktop evaluates the shared policy directly and does not require this cache.

The persisted `hideInOwnerInbox` field is legacy compatibility state and is not
canonical visibility authority.

Reason:

Persisting or independently calculating the same Inbox association semantics on
both clients creates multiple sources of truth. In particular, associations can
change when context tags or configuration change even when the Inbox record
itself does not.

Consequence:

Changes to shared Inbox matching or visibility rules belong in the shared KMP
domain. Android cache maintenance may optimize lookup but must remain
rebuildable from canonical inputs. Desktop sync must keep those canonical inputs
fresh rather than transporting Android cache rows.

For the canonical INBOX capability, owner visibility is typed capability config
(`KEEP_VISIBLE` or `HIDE_WHEN_ASSOCIATED`), not record content. Canonical Inbox
rows omit `hideInOwnerInbox`; a live legacy true value blocks hard cutover until
review so visible behavior cannot change silently. Canonical order is zero-based
inside the capability instance, while migration preserves the current legacy
display sequence deterministically.

## 2026-08-28 - Desktop sync collection ownership is explicit

Decision:

Desktop sync collections must have an explicit ownership and transport policy.
The Desktop policy registry records whether each collection is bidirectional,
Android read-only, Android opaque, special, or a compatibility alias, together
with its receive and push policy.

The registry is the authority for deciding which collections may participate in
Desktop context push. Domain-specific merge implementations remain close to
their existing sync logic rather than being replaced by a generic registry
engine.

Android-owned opaque/read-only collections must not be sent back merely because
they are present in Desktop backup storage. Collections that Android sends as
complete relation sets may use authoritative replacement; versioned,
timestamped, composite-identity, recurrence, Day Theme, and other special
domains retain their own merge contracts.

Reason:

The previous context push copied nearly the whole Desktop database. Some
Android-owned collections were not refreshed on Desktop after the initial seed,
so an unrelated Desktop context edit could send stale rows back to Android,
where replace-style import could overwrite newer Android state.

The same missing ownership model also allowed several Desktop-used collections
to remain on seed-only receive behavior, making first import work while later
Android updates were silently ignored.

Consequence:

Adding a Desktop database-list collection or Android `SnapshotBundle`
collection now requires an explicit sync-policy decision covered by tests.
Context push is a whitelist derived from that policy instead of a whole-database
projection.

## 2026-08-28 - Orientation, Aspect, and Workspace domain contract v1

Decision:

Adopt `docs/architecture/orientation-workspace-refactor/DOMAIN-CONTRACT.md` as
the authoritative domain contract for the incremental refactor.

The accepted model separates:

- Orientation as direction, desired outcome, or standard;
- Aspect as stable domain or lens;
- Workspace as configurable capability host;
- placement and semantic relations;
- planning/commitment;
- execution and evidence.

`ManagedSubject` is constrained to Orientation and Aspect. Contexts are
classified individually into Workspace/Aspect/Orientation combinations rather
than universally converted. Main Beacon Group owns its own assessment. A
subject and Workspace may participate in at most one primary `EMBODIES`
binding each. The contract also fixes v1 Orientation kinds, ordered assessment
axes, lifecycle, relation vocabulary, capability-instance rules, assessment
history, time attribution, Filter AST semantics, legacy mappings, and stable ID
strategy.

Reason:

The current entities overlap semantically and technically. Adding another
metadata layer without canonical identity and ownership would increase
duplication and ambiguity. The accepted model provides a migration target while
preserving specialized entities and existing product behavior.

Consequence:

Subsequent phases must follow the accepted contract and incremental plan.
Existing entities remain authoritative until an explicit cutover. No UI change
is implied or authorized by this decision. Any contract revision requires a
new recorded decision and contract version.

## 2026-08-29 - Android-first canonical DIRECTION cutover and legacy persistence retirement

Decision:

DIRECTION will use an Android-first hard cutover rather than a long-lived
dual-write or bidirectional compatibility-authority phase.

The current Android `direction_items` table is migration input, not permanent
post-cutover persistence. A dedicated Room schema migration will transfer every
existing Direction row into the canonical DIRECTION model before the legacy
table is removed.

The migration must fail closed:

- all live and tombstoned legacy Direction rows are included;
- unlinked semantic rows resolve to canonical `Orientation(kind=DIRECTION)` plus
  their `WorkspaceDirectionEntry`;
- linked rows preserve the navigation fact as `targetWorkspaceId` without
  guessing semantic Orientation intent;
- existing quarantine/diagnostic state preserves unresolved semantic ambiguity;
- every legacy row must be explicitly accounted for before the legacy table is
  dropped;
- if accounting or canonical dependency validation fails, the migration fails
  and the pre-migration database remains authoritative.

After successful cutover:

- `direction_items` is removed from active Android persistence;
- Android DIRECTION reads and writes use only canonical Orientation /
  WorkspaceDirectionEntry repositories;
- `LEGACY_DIRECTION_ITEM` becomes provenance meaning "migrated from the legacy
  Direction model", not a statement of current write authority;
- both migrated and newly created Direction entries are canonical-owned;
- the runtime legacy-to-canonical Direction shadow materializer is retired;
- canonical DIRECTION sync becomes the active Direction sync contract.

The legacy `DatabaseContent.directionItems` / sync-v1 Direction collection no
longer exists as an active transport path. The later SnapshotBundle-only
decision supersedes the earlier possibility of retaining backward parsing:
old sync-v1 backup/client formats are intentionally unsupported and no
DatabaseContent migration ingress remains.

Implementation status: **CURRENT / VERIFIED** as of 2026-08-30.

The Android schema-156 DIRECTION hard cutover is complete.
`SnapshotBundle.directionItems` and legacy `direction_items` persistence are
removed; canonical Orientation + `WorkspaceDirectionEntry` is the active
Android persistence and transport contract. DIRECTION must not reintroduce
DatabaseContent compatibility work.

Desktop DIRECTION compatibility is intentionally allowed to lag behind the
Android cutover. Desktop will be migrated afterward to author the canonical
Direction model. During that interval, old Desktop `directionItems` writes must
not regain Android Direction authority.

Rationale:

A one-time migration followed by deletion of the legacy persistence and
Direction-specific v1 sync path removes dual ownership, continuous
materialization, and bidirectional compatibility logic. It yields one
persistent model, one writer boundary, and one canonical sync contract while
preserving all existing Android data before destructive cleanup.

## 2026-08-29 - SnapshotBundle is the sole sync model; sync v1 is removed

Decision:

`SnapshotBundle` is the sole target live-sync, full-export, restore, delta, and
selective-transfer model for ForwardApp.

The legacy `DatabaseContent` / sync-v1 transport is approved for complete
removal. It is not a compatibility architecture and must receive no new
features, adapters, collection mappings, or ownership logic.

The completed model inventory found no legacy `DatabaseContent` state that
lacks a representation in the current full `SnapshotBundle` model:

- 47 DatabaseContent fields have direct SnapshotBundle representation;
- 6 are naming aliases (`projects` -> `contexts`, `inboxRecords` -> `inbox`,
  `contextLogs` -> `logs`, `contextArtifacts` -> `artifacts`,
  `contextAttachmentCrossRefs` -> `crossRefs`, `legacyNotes` -> `notes`);
- legacy `recurringTasks` has already been replaced by canonical
  `recurringSeries`;
- legacy `dayThemeDocuments` has already been replaced by canonical Day Theme
  collections;
- legacy `directionItems` was transitional and is now replaced on Android by
  canonical Orientation + WorkspaceDirectionEntry at schema 156.

The accepted transport shape is:

- full transfer: SnapshotBundle;
- incremental transfer: SnapshotBundle containing changed rows/collections;
- selective transfer: SnapshotBundle containing the selected subset;
- receive/merge: SnapshotBundle only.

Old sync-v1 backups and clients are intentionally unsupported. They are relic
formats and are not a reason to retain compatibility code or an importer-only
legacy subsystem.

The architecture must not retain two parallel sync models.

Implementation status: **CURRENT / VERIFIED** as of 2026-08-30.

The transport/mechanics retirement described above is complete:

- `SnapshotBundle` is the only current live/full/delta/selective/merge transport;
- `DatabaseContent` and `LegacyMigrationMapper` are deleted;
- legacy `migrateV1ToV2`, broad DatabaseContent delta/ACK, and legacy backup
  restore paths are removed;
- local dirty transport uses `LocalSyncSelection` plus exact-version
  acknowledgement without adding sync bookkeeping to `SnapshotBundle`;
- old database-only backup JSON and raw legacy database payloads are rejected;
- `:app:assembleDebug`, targeted canonical Wi-Fi sync tests, and
  `SyncFileServiceSnapshotTest` are green.

The separate DIRECTION authority migration is now complete at schema 156.
`SnapshotBundle.directionItems` is removed; `workspaceDirectionEntries` is the
current canonical Direction placement collection.

## 2026-08-30 - Capability cutovers are Android-first and do not wait for Desktop parity

Decision:

The Android migration of each Workspace capability uses a hard canonical
authority cutover after fail-closed data accounting. It does not preserve or
extend Desktop compatibility for that migrated capability and does not wait for
a corresponding Desktop implementation.

For a capability being cut over:

- Android persistence, repositories, backup, restore, merge, delta, and exact
  acknowledgement move to the canonical capability contract;
- every legacy Android row, including tombstones, must be accounted for before
  retired persistence is removed;
- no new Desktop persistence, adapter, compatibility writer, transport alias,
  or UI work is part of the Android capability migration;
- old Desktop writes for the retired legacy collection must not regain Android
  authority after cutover;
- Desktop support may be implemented later as a separate canonical client
  migration;
- unrelated Desktop features and unrelated SnapshotBundle collections remain
  outside the capability cutover.

SnapshotBundle remains the only sync model. This decision does not permit a
Desktop bridge through `DatabaseContent`, sync v1, a shadow legacy collection,
or a long-lived dual-write path.

Rationale:

Requiring simultaneous Desktop parity preserved legacy ownership, multiplied
adapters and tests, and made removal of obsolete persistence contingent on a
paused client. Android-first cutovers make each capability converge on one
model and one writer boundary. Data safety is provided by migration accounting,
provenance validation, tombstones, and fail-closed behavior rather than by
retaining obsolete cross-client authority.

## 2026-08-30 - Retire ARTIFACT and context JOURNAL capabilities; historical KEY_PROBLEMS dateTime omission

**HISTORICAL / SUPERSEDED FOR `dateTime`.**

The original decision to omit the semantically unspecified `KEY_PROBLEMS`
`dateTime` field is superseded by the 2026-09-05 lossless-data decision below.
The ARTIFACT and Context JOURNAL retirement direction remains historical
context for their later hard removal.

This decision also established the still-valid architectural direction that
`ARTIFACT` and Context `JOURNAL` / `journal_log` must not become canonical
Workspace capabilities or new permanent content models. Artifact duplicated
ordinary document/note plus Workspace-connection composition, while Context
Journal duplicated document storage and was distinct from Life Journal.

The original 2026-08-30 migration plan proposed preserving their legacy text as
ordinary document content before removing the wrappers. That preservation and
compatibility policy is historical and was explicitly superseded by the
2026-09-03 hard-removal decision. It is not a current migration requirement.

The original DOMAIN-CONTRACT v1 `ARTIFACT` and `JOURNAL` entries therefore
remain historical legacy-mapping evidence only. Current code must not activate,
canonicalize, preserve, import, or recreate compatibility state for them.

For canonical `KEY_PROBLEMS`, related Workspace and Attachment references are
unordered typed sets. A target tombstone preserves the historical relation;
deleting the owning Problem tombstones its live refs transactionally.
`RESOLVED` and `CLOSED` remain live statuses rather than deletion aliases, and
an update command must reject an absent or tombstoned Problem id instead of
implicitly creating or resurrecting it.

## 2026-08-30 - Capability kernel with typed archetypes, not a universal content store

Decision:

Workspace capabilities share one architectural kernel and a closed set of
data-shape archetypes. They do not share one universal content table,
polymorphic graph, EAV model, or opaque `payloadJson` repository.

The kernel owns only cross-capability invariants:

- capability definition and archetype registry;
- stable instance identity and default-instance convention;
- configuration codec/version boundary;
- enable, disable, archive, non-activating restore, and metadata-delete state
  transitions;
- canonical Workspace authorization and provenance checks;
- version/timestamp/tombstone mutation;
- whole-contract instance validation;
- reusable sync freshness, migration-accounting, and contract-test patterns.

Workspace authorization is explicit per typed module. Before authority
cutover, canonical commands may be restricted to `CANONICAL_ONLY`. After a
capability's accepted hard cutover, that module may opt into canonical
authority for active Context-backed Workspaces as well; provenance is not a
permanent blanket ban on already migrated capability state.

Initial archetypes are:

- `PRESENTATION` — metadata/configuration without owned content;
- `OWNED_COLLECTION` — independently identified capability-owned records;
- `ORDERED_PLACEMENT` — ordered appearances or links to separately owned
  targets;
- `POLICY` — configuration and commands over other capability owners;
- `CONTENT_HOST` — typed note/document/attachment hosting surfaces;
- `RETIRED_LEGACY` — migration input that must not become a target capability.

Capability modules still own their typed content schema, target constraints,
relations, deletion semantics, search/navigation contribution, cross-domain
commands, and migrations. A shared implementation may provide ordering or sync
algorithms, but it cannot decide domain semantics.

Rationale:

Copying complete repositories per capability duplicates lifecycle and sync
rules. Conversely, putting Problems, Inbox records, Backlog placements,
Connections, and policies into one generic row removes referential integrity,
type-safe queries, and meaningful deletion contracts. A small kernel plus a
few explicit archetypes unifies what is genuinely invariant while preserving
domain-specific ownership.

## 2026-08-30 - INBOX_SORTING is typed policy with command-scoped dependencies

Decision:

`INBOX_SORTING` owns versioned sorting configuration, not the collections or
order rows it affects. Its target vocabulary is `BACKLOG`, `INBOX`, and
`CONNECTIONS`; legacy `attachments` is an explicit migration alias for
`CONNECTIONS`.

The capability has no unconditional dependency on `INBOX`. An eventual apply
command must instead require the active capability corresponding to the
selected target and delegate the reorder transaction to that capability's
canonical owner. Disabling, archiving, restoring, or deleting the sorting
policy must not reorder or delete target content.

Configuration v1 is a strict typed list with at most one rule per target.
Absent rules mean `NEWEST`. Invalid legacy lines, unknown modes, duplicate
effective targets, unresolved owners, and multiple legacy rows for one
Workspace block cutover rather than being silently discarded.

Implementation status:

The shared typed codec, target/mode contract, conditional dependency mapping,
strict legacy planner, and fail-closed accounting are current. Room,
SnapshotBundle, runtime apply behavior, and UI remain legacy and unchanged.
Authority cutover waits until every allowed target has a canonical order owner.

Rationale:

A static Inbox dependency both over-constrains non-Inbox policies and fails to
protect Backlog/Connection mutation. Treating sorting as content would also
create false ownership. Command-scoped dependency checks preserve capability
boundaries and let each target remain authoritative for its own order.
## Goal-like creation during canonical BACKLOG transition

For a newly-created goal-like item, Goal compatibility state and canonical
subject state are created together before canonical placement. Android creates
the Goal, `ManagedSubject`, `Orientation`, and live `GOAL` to subject mapping in
the final `CUT_OVER` state, then creates an `ORIENTATION` BACKLOG placement in
one Room transaction. BACKLOG owns only placement; removing that placement does
not delete the subject or Goal content. Desktop target creation remains a
separate follow-up transport slice.

The canonical subject-family construction is shared as a pure factory. It
accepts caller-supplied identities and timestamps and returns the
`ManagedSubject`, `Orientation`, initial assessment/revision, and final
`CUT_OVER` Goal mapping. It performs no persistence, transaction, sync, or
BACKLOG placement. Android remains the persistence/transaction owner; Desktop
may reuse the same construction contract only after dependency-closed peer
transport is established.

## 2026-09-02 - Desktop KEY_PROBLEMS remains Android-authoritative read-only

Decision:

Desktop KEY_PROBLEMS remains Android-authoritative and read-only after canonical
read-side convergence. Do not add Desktop KEY_PROBLEMS create/edit/delete/reorder
commands, pending-version state, ACK handling, or peer push until a separately
accepted Desktop authoring requirement exists.

The canonical Desktop read boundary is the typed
`workspaceProblems` + `workspaceProblemWorkspaceRefs` +
`workspaceProblemAttachmentRefs` graph. Legacy `contextKeyProblems.payloadJson`
remains historical/noncanonical local-file fallback only.

Reason:

The current Desktop product surface exposes KEY_PROBLEMS as a readonly capability
view and has no production writer. Implementing capability-specific authoring and
three-stream exact-version peer transport without an accepted user-facing writer
would create unused protocol and ownership complexity. Android already owns the
canonical mutation and sync contract.

Consequence:

Future Desktop KEY_PROBLEMS authoring requires a separate explicit decision and
implementation slice. Read-side convergence is complete and does not imply a
write-side commitment.
## 2026-09-03 - Hard-remove Artifact and Context Journal without compatibility

Decision:

`ARTIFACT` and Context `JOURNAL` / `journal_log` cease to be domain concepts.
Their legacy payloads and compatibility boundaries do not need to survive the
retirement.

This supersedes the 2026-08-30 requirement to preserve non-empty
`ContextArtifact` text and the special Context Journal document as ordinary
documents.

The canonical retirement contract is:

- no `ARTIFACT` or Context `JOURNAL` Workspace capability type;
- no `ContextArtifact` entity, snapshot, repository, runtime, UI,
  configuration, sync collection, backup compatibility importer, or
  enablement flag;
- no `JOURNAL_DOCUMENT` semantic document type, navigation target, creation
  path, Backlog target kind, or special `system_journal_log_*` content;
- schema 165 physically removes `context_artifacts` and both
  `enable_artifact` columns and deletes recognizable persisted retired
  Artifact/Journal data and placements;
- old Artifact/Context-Journal backups are intentionally unsupported;
- ordinary unrelated `NOTE_DOCUMENT` data is not part of the destructive
  retirement and must survive migration.

Schema 163 -> 164 remains a no-op bridge. Schema 164 -> 165 is the sole
hard-removal boundary.

Two names that contain "Artifact" or "Journal" are explicitly outside this
decision:

1. Strategic Arc's Artifact tab/panel remains. Its content is an ordinary
   `NOTE_DOCUMENT` with `roleCode = "strategic_arc_artifact"`; it is a product
   presentation name, not the retired Context Artifact subsystem.
2. Life Journal / `DayManagementTab.JOURNAL` remains. It is the ActivityRecord
   execution/history feature and is not Context `JOURNAL`, `journal_log`, or
   `JOURNAL_DOCUMENT`.

Rationale:

The user explicitly chose deletion over compatibility for these legacy
concepts. Keeping preservation materialization, legacy snapshot ingress, or a
special Journal document role would preserve exactly the ontology and
compatibility machinery the retirement is intended to remove.

Verification:

The generated Room schema 165 contains neither `context_artifacts` nor either
`enable_artifact` column. The 164 -> 165 structural delta contains no other
table or column changes. Room acceptance tests pass for both direct
164 -> 165 and chained 163 -> 164 -> 165 migration, including schema
validation, retired-data deletion, unrelated ordinary-document survival,
foreign-key checks, and SQLite integrity checks.

## 2026-09-03 - Context semantic migration is explicit and user-directed

Decision:

Legacy entities with an unambiguous canonical semantic equivalent may be
migrated automatically and deterministically.

Legacy `Context` is different. Context historically represents several
different concepts and therefore has no single safe canonical semantic mapping.
A Context may represent, among other things, a Workspace, Aspect, Orientation,
Aspect with Workspace, Orientation with Workspace, a mixed semantic area, or a
system/compatibility container.

Consequently, Context classification is advisory only.

The canonical migration flow is:

1. the classifier may produce a suggested interpretation, evidence and
   confidence;
2. the user explicitly invokes migration for one Context;
3. the user explicitly selects or confirms the canonical target shape;
4. a transactional migration command applies that chosen shape using existing
   canonical owners;
5. after successful cutover, the legacy Context representation ceases to be a
   live domain owner for that migrated Context.

There is no automatic bulk semantic conversion of the existing Context
hierarchy.

The migration command is conceptually:

`migrateContext(contextId, userChosenTarget)`

rather than:

`classifyContext(contextId) -> automatically apply`.

The existing Context-backed Workspace may be used as a temporary compatibility
bridge during the transaction, but retaining a live Context representation is
not the target architecture. Once the selected canonical state owns all
required semantics, placement, capabilities and navigation for that item, the
legacy Context representation should be retired rather than maintained as a
permanent second source of truth.

A minimal technical migration record or redirect may be retained when needed
for idempotency, diagnostics, old deep links or explicitly supported migration
boundaries. Such a record is not a Context content/configuration owner.

The regular/non-system Context retirement checkpoint is reached only after no
live non-system legacy Context remains. Reaching that checkpoint does not by
itself authorize removal of Context persistence. Reserved `SystemContexts` are
an explicit remaining compatibility boundary. Context persistence,
hierarchy/configuration/runtime compatibility projection and other Context-only
infrastructure may be removed only in a separately verified cutover that first
replaces or retires the reserved system identities and audits every remaining
compatibility consumer.

Rationale:

Semantic legacy entities such as an established Orientation-like source can be
mapped by code because their meaning is encoded in their type. Context is a
historical general-purpose container whose intended meaning often exists only
in user knowledge. Requiring explicit user choice prevents destructive
heuristics while allowing the legacy universe to shrink incrementally to zero.

This decision supersedes any interpretation of the classification preview as
an automatic migration oracle. Preview remains useful as a recommendation
engine for the migration dialog.


## 2026-09-03 - First Context cutover preserves Workspace identity

Decision:

The first canonical Context semantic cutover reuses the Context's existing
operational Workspace rather than creating a replacement Workspace or moving
capability-owned state.

For the verified `Context -> new Aspect + existing Workspace` path:

- only one explicitly selected Context is migrated;
- the initial implementation accepts only a live leaf Context;
- canonical semantic identity is materialized as an Aspect;
- the existing Workspace keeps its id;
- Workspace provenance changes from `CONTEXT_BACKED` to `CANONICAL_ONLY`;
- `sourceContextId` is cleared;
- existing capability instances and capability-owned content remain attached to
  the same Workspace id;
- a durable live `CONTEXT -> Aspect` `LegacySubjectMapping` in `CUT_OVER` state
  records semantic retirement;
- the legacy Context becomes a tombstone rather than remaining a live second
  owner.

A live `CONTEXT/CUT_OVER` mapping is also the compatibility-bootstrap retirement
signal. Workspace bootstrap must not recreate Context-backed ownership,
tombstone the promoted/pending Workspace, project Context capability config, or
report a canonical-id collision solely because the retired Context row still
exists as replicated tombstone evidence.

At the time of this decision, the leaf-only requirement was a temporary safety
gate while mixed legacy/canonical hierarchy semantics were undefined. The later
2026-09-04 bottom-up Context-tree retirement decision resolves that question and
retains the leaf gate as the canonical migration-order invariant.

The migration command does not call the classifier. User-selected target
authority remains independent from classifier recommendations.

Rationale:

Keeping the Workspace id preserves already-cut-over capability ownership and
avoids a second migration of BACKLOG, INBOX, DIRECTION, KEY_PROBLEMS,
CONNECTIONS, EXECUTION_LOG and other Workspace-owned state. The CUT_OVER mapping
provides durable idempotency/anti-resurrection evidence without introducing a
new migration-record table.

Verification:

The dedicated Room suite is green 6/6 in both prodDebug and expDebug. It covers
success, Workspace/capability preservation, idempotent retry, conflicting retry,
leaf-hierarchy rejection, unrelated-Context isolation, and CUT_OVER bootstrap
protection. `CanonicalWorkspaceBootstrapperRoomTest` is green 11/11 in both
variants. Existing classification-preview coverage remains green in prod and
continues to prove suggestion without automatic classification.

## 2026-09-04 - Existing Aspect adoption preserves one-to-one legacy provenance

Decision:

A legacy leaf Context may be explicitly migrated into an already-existing
canonical Aspect while retaining its existing operational Workspace, but only
when that Aspect has no prior legacy provenance reservation and no conflicting
live Workspace embodiment.

`LegacySubjectMapping` remains the canonical one-source <-> one-subject
identity/provenance bridge. Its unique canonical `subjectId` constraint is not
weakened for Context migration.

An existing Aspect is therefore adoptable only when no
`LegacySubjectMapping`, including a tombstoned mapping, already references that
Aspect's subject id. After successful adoption, the Context's live
`CONTEXT/CUT_OVER` mapping becomes the Aspect's sole legacy provenance mapping.

This operation is adoption, not merge:

- the existing ManagedSubject and Aspect rows are not rewritten;
- the Context's existing Workspace id is preserved;
- the Workspace is promoted from `CONTEXT_BACKED` to `CANONICAL_ONLY`;
- `sourceContextId` is cleared;
- existing capability-owned state remains on the same Workspace;
- a primary `EMBODIES` binding connects that Workspace to the adopted Aspect;
- the legacy Context is tombstoned;
- identical retry is idempotent;
- conflicting provenance or Workspace embodiment fails closed before mutation.

No second Context-retirement redirect table or mapping source is introduced.

Rationale:

`LegacySubjectMapping` is used as an identity/provenance bridge in both forward
and reverse compatibility paths. Canonical `subjectId` uniqueness is therefore
a domain invariant, not merely a database convenience. Allowing multiple legacy
sources to point at one canonical subject would make reverse provenance
ambiguous and would weaken existing cutover contracts.

The existing-Aspect case can be supported without changing that invariant by
allowing only an otherwise-unowned canonical Aspect to adopt one Context
provenance.

This decision resolves the existing-Aspect identity question. Existing
Orientation adoption remains a separate target-shape decision.

Hierarchy was intentionally outside this adoption decision. It is resolved by
the later 2026-09-04 bottom-up Context-tree retirement decision; existing-Aspect
adoption follows the same leaf-first migration-order invariant.

Verification:

`CanonicalContextMigrationRepositoryRoomTest` is green 9/9 on host Gradle. The
suite covers new-Aspect cutover, identical and conflicting retry,
existing-Aspect adoption without rewriting the Aspect, rejection when any prior
legacy mapping reserves the subject id, rejection when another Workspace already
embodies the Aspect, non-leaf rejection, unrelated-state isolation, and
Workspace-bootstrap anti-resurrection behavior.

## 2026-09-04 - Context trees retire bottom-up while Workspace hierarchy survives

Decision:

Legacy Context semantic retirement proceeds bottom-up, from active leaves toward
the root.

A regular Context with any live non-system legacy child Context is not eligible
for semantic cutover. Its migratable active descendants must be retired first.
The production leaf gate is retained as the canonical migration-order invariant
for non-system Contexts.

Reserved `SystemContexts` children are the terminal exception. They cannot
themselves be migrated, so they do not block retirement of an otherwise-eligible
regular parent. If such a parent cuts over, the reserved child's operational
Workspace edge may remain attached to the parent's same-id canonical Workspace.
This exception does not permit parent-first retirement for ordinary non-system
children.

A child Context cutover preserves its existing Workspace id and
`parentWorkspaceId`. The promoted `CANONICAL_ONLY` child Workspace may remain
under the still-live parent's `CONTEXT_BACKED` Workspace. This mixed-provenance
Workspace edge is valid and survives bootstrap unchanged.

After all live child Contexts retire, the parent Context naturally becomes a
legacy leaf. Its later cutover preserves the same parent Workspace id, so the
child Workspace hierarchy edge does not need migration, redirection, or
reconstruction.

Parent-first Context retirement is intentionally unsupported. A live legacy
child must not derive operational parentage through an already
`CANONICAL_ONLY` parent Workspace. Existing Workspace bootstrap behavior
quarantines that inverse state with `WORKSPACE_PARENT_COLLISION`; migration
therefore continues to fail closed before producing it.

Workspace hierarchy and Aspect hierarchy remain separate contracts:

- `Workspace.parentWorkspaceId` owns operational/navigation placement;
- `Aspect.parentAspectId` owns semantic Aspect hierarchy;
- `Context.parentId` is not automatically converted into `Aspect.parentAspectId`;
- Context retirement preserves Workspace placement rather than using
  `LegacySubjectMapping` to encode hierarchy.

Rationale:

Workspace identity survives Context cutover. Preserving that identity also
allows the existing operational hierarchy edge to survive across the temporary
legacy/canonical provenance boundary. Bottom-up ordering therefore solves mixed
hierarchy without a hierarchy bridge table, duplicate parent relation, or
parent-id rewrite.

It also keeps semantic hierarchy explicit. A Context tree historically combined
operational organization with several possible semantic meanings; automatically
copying that tree into Aspect hierarchy would incorrectly couple concepts the
DOMAIN-CONTRACT keeps separate.

Verification:

`CanonicalContextMigrationRepositoryRoomTest` is green 10/10 on host Gradle.
The bottom-up acceptance test verifies:

- initial legacy parent/child Workspaces have the expected hierarchy;
- child cutover preserves `parentWorkspaceId`;
- bootstrap accepts the canonical-child / legacy-parent edge without
  `WORKSPACE_PARENT_COLLISION`;
- the child Context tombstone makes the parent an eligible legacy leaf;
- parent cutover preserves both Workspace identities and the existing child
  hierarchy edge;
- final bootstrap leaves the edge unchanged;
- neither child nor parent Aspect automatically receives a semantic parent.

## 2026-09-04 - Explicit Orientation cutover preserves the existing Workspace

Decision:

A legacy leaf Context may be explicitly migrated into a **new** canonical
Orientation while retaining its existing operational Workspace.

The accepted target is
`ContextMigrationTarget.NewOrientationWithExistingWorkspace`. The caller
explicitly selects `OrientationKind`. Classification may recommend an
interpretation in preview, but classifier output is never migration write
authority.

The cutover contract is:

- canonical subject identity is the deterministic Context semantic subject id;
- `CanonicalOrientationRepository` owns the complete
  ManagedSubject/Orientation/assessment/revision aggregate;
- initial assessment follows `OrientationKind` applicability: ordinary
  applicable axes start `UNSET`, unavailable axes start `NOT_APPLICABLE`, and
  `ONGOING_STANDARD` receives derived `ONGOING` expected span;
- the existing Context-backed Workspace keeps its id, hierarchy edge and
  capability-owned state;
- the canonical graph owner creates the primary `EMBODIES` binding;
- this binding is fail-closed and never displaces another live embodiment;
- Workspace provenance changes from `CONTEXT_BACKED` to `CANONICAL_ONLY` and
  `sourceContextId` is cleared;
- a live `CONTEXT -> Orientation` mapping in `CUT_OVER` state records durable
  semantic retirement;
- the legacy Context becomes a tombstone.

Identical retry is idempotent. A retry with another `OrientationKind` fails
closed rather than rewriting the completed canonical shape.

This decision does not authorize adopting an already-existing Orientation.
Existing-Orientation adoption remains a separate target because provenance,
existing embodiment and adoption/merge semantics must be resolved explicitly.

Rationale:

Orientation aggregate persistence already has a canonical owner and Workspace
embodiment already belongs to the canonical graph contract. Reusing those
owners keeps Context migration an orchestration boundary and preserves the
existing Workspace hierarchy/capability ownership without a second migration.

Verification:

`CanonicalContextMigrationRepositoryRoomTest` is green 12/12 on host Gradle.
The new coverage verifies explicit new-Orientation cutover, kind-aware
`ONGOING_STANDARD` assessment state, Workspace/capability preservation,
primary embodiment, durable CUT_OVER provenance, idempotent retry, and
fail-closed retry with a different Orientation kind.

`OrientationContractTest` is green on the shared JVM target, including
regression coverage for kind-aware initial state of `ONGOING_STANDARD` and
`DAY_THEME`.

## 2026-09-04 - Existing Orientation adoption preserves independent Orientation ownership

Decision:

A live leaf Context may be explicitly retired into an already-existing
canonical Orientation while preserving its existing operational Workspace, but
only when the selected Orientation is complete, independently canonical,
otherwise unreserved by legacy provenance, and not already embodied by another
live Workspace.

This operation is adoption, not merge.

The existing Orientation aggregate remains owned by its canonical Orientation
lifecycle. Context migration does not rewrite the ManagedSubject,
title/description, Orientation kind/lifecycle, current assessment, immutable
revision history, timestamps, or versions.

Before cutover the selected Orientation must have:

- one active `ORIENTATION` ManagedSubject;
- one Orientation node;
- one live current assessment;
- a matching live immutable revision for that Orientation;
- assessment values valid for the Orientation kind.

The revision does not need migration provenance because the Orientation existed
independently before Context retirement.

`LegacySubjectMapping` remains the one-source <-> one-subject
identity/provenance bridge. Any existing mapping, including a tombstoned
mapping, that references the selected Orientation subject id blocks adoption.
The unique canonical `subjectId` invariant is unchanged.

Workspace embodiment remains owned by
`CanonicalOrientationGraphRepository.bindExistingPrimaryEmbodiment`. The
command is fail-closed and never displaces another live `EMBODIES` edge. The
Context Workspace must likewise not already embody another canonical subject.

On successful adoption:

- the same Workspace id and parent edge survive;
- capability instances and capability-owned state stay attached to that
  Workspace;
- Workspace provenance becomes `CANONICAL_ONLY`;
- `sourceContextId` is cleared;
- one primary `EMBODIES` edge connects the Workspace to the adopted
  Orientation;
- a live `CONTEXT -> Orientation` `CUT_OVER` mapping records durable semantic
  retirement;
- the legacy Context is tombstoned.

Identical retry validates the completed aggregate/Workspace/provenance shape
and returns idempotently without modifying Orientation state. A retry selecting
another Orientation fails closed.

Rationale:

Existing Aspect adoption established that an otherwise-unowned canonical
semantic subject may adopt one Context provenance without weakening
`LegacySubjectMapping` cardinality. Orientation requires one additional safety
gate because its canonical identity is an aggregate with a current assessment
and immutable revision history. Validating that aggregate at the canonical
Orientation repository boundary permits safe adoption while preserving the
Orientation's independent ownership and history.

Verification:

`CanonicalContextMigrationRepositoryRoomTest` is green 17/17 on host Gradle.
New coverage verifies successful existing-Orientation adoption with unchanged
ManagedSubject/node/current assessment/revisions, preserved Workspace
capabilities, exact primary embodiment, idempotent retry without duplicate
revision/binding, rejection of both live and tombstoned provenance reservation,
rejection of an Orientation embodied by another Workspace without displacement,
rejection of an incomplete existing Orientation aggregate before cutover
mutation, and fail-closed retry to another existing Orientation. Static
ownership checks confirm Context migration does not directly author
WorkspaceBinding rows or call Orientation aggregate writers. `git diff --check`
is clean.

## 2026-09-04 - Workspace-only Context retirement is an ownership transition, not a semantic mapping

Decision:

A live leaf Context may be explicitly retired while preserving only its
existing operational Workspace.

This target creates no semantic identity. Workspace is not a ManagedSubject, so
Workspace-only retirement does not create a ManagedSubject, Orientation,
Aspect, `LegacySubjectMapping`, or `WorkspaceBinding`.

The fresh pre-cutover state must contain:

- a live leaf Context;
- the same live Workspace id;
- Workspace provenance `CONTEXT_BACKED`;
- `sourceContextId` equal to the Context id;
- no existing CONTEXT `LegacySubjectMapping`, including tombstones;
- no live `EMBODIES` binding owned by that Workspace.

Successful cutover preserves Workspace identity, parent hierarchy,
capability instances and capability-owned state. It changes Workspace
provenance to `CANONICAL_ONLY`, clears `sourceContextId`, bumps Workspace
version/timestamps through the established migration path, and tombstones the
legacy Context.

`ContextMigrationResult.subjectId` and `mappingId` are nullable because
Workspace-only retirement has neither semantic subject nor semantic provenance
mapping. Existing semantic targets continue to return both values non-null.

No new retirement ledger is introduced. The exact durable completed state is:

- tombstoned Context;
- same live `CANONICAL_ONLY` Workspace;
- `sourceContextId == null`;
- no CONTEXT `LegacySubjectMapping`;
- no live `EMBODIES` binding.

This combined shape is sufficiently specific for idempotent retry. It also
distinguishes Workspace-only retirement from Aspect/Orientation cutover, where
a CONTEXT CUT_OVER mapping and primary embodiment remain.

The existing Workspace bootstrap contract provides anti-resurrection
protection. Legacy Context projection always proposes a `CONTEXT_BACKED`
Workspace. `mergeWorkspaceProjection` refuses to overwrite a Workspace whose
provenance is not `CONTEXT_BACKED`; a same-id `CANONICAL_ONLY` Workspace is
preserved and the legacy projection is diagnosed as `WORKSPACE_ID_COLLISION`.
Therefore bootstrap cannot silently restore legacy Context ownership after
Workspace-only retirement.

Rationale:

`LegacySubjectMapping` is structurally and semantically reserved for
legacy-source to ManagedSubject provenance and has a foreign key to
`managed_subjects`. Reusing it for Workspace-only retirement would either
invent a fake semantic identity or weaken an accepted ownership contract.
Creating another ledger would duplicate evidence already encoded by the
canonical Workspace ownership transition plus Context tombstone. The existing
state machine is sufficient and simpler.

Verification:

`CanonicalContextMigrationRepositoryRoomTest` is green 24/24 on host Gradle.
Seven focused Workspace-only tests verify successful cutover with preserved
Workspace/capabilities, nullable semantic result fields, exact idempotent retry,
Workspace-bootstrap anti-resurrection, rejection of semantic-cutover
reinterpretation, rejection of existing embodiment without displacement,
non-leaf rejection, and fail-closed live-Context/canonical-Workspace collision.
Static review confirms the Workspace-only branch writes only the promoted
Workspace and Context tombstone and does not author semantic identities,
legacy-subject mappings, or Workspace bindings. `git diff --check` is clean.

## 2026-09-04 - Aspect-only is not a Context migration target

Decision:

Do not add `ContextMigrationTarget.AspectOnly`.

Canonical Aspect identity is independent of Workspace identity and can exist
without any Workspace or `EMBODIES` binding. However, this does not imply that
legacy Context migration should delete the Context's existing Workspace.

Every legacy Context entering canonical migration already has a compatibility
Workspace. That Workspace is an operational owner with its own identity,
hierarchy edge, capability instances, and capability-owned data. Canonical
Workspace deletion is a destructive lifecycle operation: it tombstones
Workspace-owned capability data and performs owner-deletion behavior across
the supported capability repositories.

Combining that destructive operation with semantic Context-to-Aspect migration
would conflate two independent ownership decisions:

1. what semantic subject replaces the legacy Context;
2. whether the operational Workspace should continue to exist.

The accepted Context-to-Aspect targets therefore preserve the existing
Workspace and, where appropriate, bind it as the Aspect's operational
embodiment.

If the user later decides that the Workspace is unnecessary, explicit canonical
Workspace lifecycle owns its deletion separately. The Aspect remains a valid
canonical ManagedSubject after the Workspace is removed.

No "empty Workspace" detector is introduced. Such a detector would duplicate
knowledge of every current and future capability-owned table and would create a
fragile second ownership policy inside Context migration.

Repository evidence:

- `CanonicalAspectRepository.create/createWithId` creates the ManagedSubject and
  Aspect node without requiring any Workspace or WorkspaceBinding;
- `ContextClassificationOutcome` contains `ASPECT_AND_WORKSPACE` but no
  `ASPECT_ONLY`;
- canonical Workspace lifecycle owns destructive cleanup of Workspace-owned
  operational data;
- the canonical architecture already treats Aspect hierarchy, Workspace
  hierarchy, Workspace binding, and capability ownership as separate contracts.

Consequently `Aspect-only` is removed from the remaining Context migration
vocabulary rather than implemented as another migration target.

## 2026-09-04 - Workspace-only retirement evidence does not own later Workspace bindings

Decision:

Completed Workspace-only Context retirement is identified by:

- tombstoned legacy Context;
- same live `CANONICAL_ONLY` Workspace;
- `sourceContextId == null`;
- no CONTEXT `LegacySubjectMapping`.

A live Workspace binding is not part of permanent completed-state evidence.

Fresh Workspace-only cutover still rejects any pre-existing live `EMBODIES`
binding on that Workspace. At that point the legacy Context is still live, so
silently converting a Workspace that already embodies a canonical
ManagedSubject would cross semantic ownership boundaries.

After successful Workspace-only cutover, however, the Workspace is independently
canonical. It may later acquire `EMBODIES`, `REALIZES`, `SUPPORTS`, or
`MONITORS` bindings through their canonical graph owners. Such later evolution
must not make an already-completed Context retirement fail its idempotent retry.

Semantic Context cutovers remain distinguishable because they persist a
CONTEXT-to-subject `LegacySubjectMapping` in `CUT_OVER` state. Therefore no
binding-state predicate is required to distinguish semantic retirement from
Workspace-only retirement.

Verification:

`CanonicalContextMigrationRepositoryRoomTest` is green 25/25 on host Gradle.
The added regression test performs Workspace-only retirement, subsequently
binds the canonical Workspace as the primary embodiment of an independently
created Orientation, then retries Workspace-only migration. Retry returns
`changed=false` and leaves Context, Workspace and binding unchanged. The
existing fresh-cutover test continues to prove that a pre-existing embodiment
blocks Workspace-only retirement.

## 2026-09-04 - WORKSPACE_WITH_RELATIONS is composition, not a Context migration target

Decision:

Do not add `ContextMigrationTarget.WorkspaceWithRelations`.

`WORKSPACE_WITH_RELATIONS` is a classifier outcome describing a composition of
independently owned canonical state:

1. explicit Context retirement/identity choice;
2. explicit Workspace-to-ManagedSubject graph relations.

Workspace binding types already have canonical semantics:

- `EMBODIES` is the optional primary operational embodiment and is constrained
  to at most one subject per Workspace and one Workspace per subject;
- `REALIZES`, `SUPPORTS`, and `MONITORS` are non-primary many-to-many bindings.

The canonical graph repository owns validation and persistence of these
bindings. Context migration must not become a second relation authoring
boundary.

The `main-beacon` classifier branch reinforces this separation. A Context role
of `main-beacon` does not itself select a semantic target; it requires an
explicit Beacon link before embodiment. Main Beacon semantic identity,
`LegacySubjectMapping` cutover, and ordered Beacon-group `PART_OF` relations
already belong to the dedicated Main Beacon Orientation bridge/cutover path.

Pre-canonical backup restore is an explicit migration boundary, not an ordinary
legacy compatibility write. When such a payload contains
`mainBeaconGroupMembers` but no canonical Orientation payload, those memberships
must be ingested into canonical `PART_OF` relations even if the destination
Main Beacon and Main Beacon Group mappings are already `CUT_OVER`. Outside that
explicit legacy-import path, canonical relations remain authoritative and
legacy membership drift must not overwrite them.

Consequently a Workspace may first be retired from Context ownership and later
receive canonical graph relations, or a semantic Context cutover may be
followed by additional non-primary bindings. These are compositions of commands,
not new atomic migration variants.

This keeps `migrateContext(contextId, userChosenTarget)` focused on retirement
and semantic identity ownership rather than turning it into a general graph
mutation command.

## 2026-09-04 - Context migration command vocabulary is complete

Decision:

The accepted atomic `ContextMigrationTarget` vocabulary is complete:

1. `NewAspectWithExistingWorkspace`;
2. `ExistingAspectWithExistingWorkspace`;
3. `NewOrientationWithExistingWorkspace`;
4. `ExistingOrientationWithExistingWorkspace`;
5. `WorkspaceOnly`.

No target is added for `Aspect-only`, `WORKSPACE_WITH_RELATIONS`,
`SYSTEM_OR_COMPATIBILITY_WORKSPACE`, or `REVIEW_REQUIRED`.

`Aspect-only` would incorrectly combine semantic retirement with destructive
Workspace lifecycle. `WORKSPACE_WITH_RELATIONS` is composition of independently
owned migration and graph commands. `SYSTEM_OR_COMPATIBILITY_WORKSPACE` and
`REVIEW_REQUIRED` are classifier outcomes rather than write commands.

Reserved system Context identities are a stronger boundary. Existing Context
deletion already protects them through `SystemContexts.isSystem`. The canonical
migration command now enforces the same invariant at its public entry point,
before dispatch to any target. A system Context therefore cannot be tombstoned
or semantically reinterpreted through direct migration invocation.

`REVIEW_REQUIRED` does not create an equivalent prohibition for non-system
Contexts. It means only that classification cannot safely choose a target.
Until review, the Context remains on the compatibility path. After explicit
user review and target selection, any otherwise-valid proven migration target
may be used.

Verification:

`CanonicalContextMigrationRepositoryRoomTest` is green 26/26 on host Gradle.
The final regression test submits every current target against
`SystemContexts.PERSONAL_MANAGEMENT` and verifies failure with
`System Context cannot be migrated` before mutation. Context, Workspace,
capabilities, ManagedSubjects, legacy mappings, and Workspace bindings remain
unchanged.

Together with the previously verified Aspect, Orientation, Workspace-only,
bottom-up hierarchy, retry, adoption, conflict, graph-evolution, and
anti-resurrection cases, this closes the Context migration command vocabulary.
The next product boundary is user-facing migration workflow exposure, not
another atomic migration target.

## 2026-09-04 - Context migration UI is explicit orchestration over the canonical command

Decision:

The first user-facing Context migration workflow is an orchestration layer over
the already-verified canonical migration command. It does not introduce another
migration authority.

Classifier output remains recommendation evidence only. Opening the migration
dialog records `classificationPreview()` for explanation, but the executable
`selectedChoice` starts `null`. The user must explicitly select one of the
accepted canonical target shapes. New Orientation additionally requires an
explicit `OrientationKind`; existing Aspect and Orientation adoption require an
explicit selected canonical candidate.

`ContextMigrationCandidateReader` is deliberately read-only. Candidate
visibility is not final adoption authorization. Final validation and mutation
remain inside `CanonicalContextMigrationRepository.migrateContext()`.

`ContextMigrationCoordinator` is the sole production feature-layer caller of
that command. It requires a two-step continue/confirm interaction before
execution. A classifier recommendation therefore cannot directly materialize
or execute a target.

Reserved `SystemContexts` are excluded twice: the UI does not expose/start the
migration workflow for them, and the canonical repository independently rejects
them before target dispatch. These are defense-in-depth checks around one
accepted lifecycle rule, not competing sources of truth.

Verification:

- `ContextMigrationWorkflowTest` is green 7/7 on host Gradle;
- `CanonicalContextMigrationRepositoryRoomTest` remains green 26/26;
- Aspect, Orientation and Workspace-only classifier recommendations leave
  `selectedChoice == null` until explicit user selection;
- new Orientation requires both explicit target choice and explicit kind;
- missing existing-target selection fails closed;
- `WORKSPACE_WITH_RELATIONS` cannot become a synthetic target;
- the production feature layer has one migration command caller, the
  coordinator.

## 2026-09-05 - KEY_PROBLEMS preserves generic dateTime losslessly

Decision:

Canonical `WorkspaceProblem.dateTime` is an optional opaque timestamp datum.
Android migration, persistence, sync models, canonical reads, canonical writes,
and the Context-screen compatibility facade preserve it losslessly.

No deadline, reminder, scheduling, urgency, or recurrence semantics are inferred
from this field. If such semantics are introduced later, they require an
explicit domain decision rather than reinterpretation of historical values.

This supersedes the 2026-08-30 decision to omit `KEY_PROBLEMS.dateTime`.
Historical KEY_PROBLEMS payloads contain populated values, so silently dropping
or hiding the field would violate the accepted lossless cutover contract.

`CanonicalKeyProblemsRepository.createProblem` and `updateProblem` own
`dateTime` mutation with the other `WorkspaceProblem` scalar fields. A
dateTime-only change is a real Problem mutation and follows the normal
version/timestamp/sync-dirty contract.

## 2026-09-05 - Android Goal edits write through to CUT_OVER canonical Orientation

Decision:

After a Goal has a live `GOAL -> subjectId` `LegacySubjectMapping` in
`CUT_OVER` state, canonical Orientation owns the shared semantic projection.
The existing Android Goal UI remains a temporary compatibility command surface,
so local Goal authoring writes the legacy Goal row and the canonical semantic
projection together.

The shared semantic projection is defined by `Goal.toEffectiveOrientation()`:
title, description, Goal lifecycle, projected importance/impact assessment, and
canonical deletion identity. Goal-specific compatibility fields such as
`relatedLinks`, effort/cost/risk, weights, raw/display score, relative size and
other preserved specialized fields remain Goal-owned and do not independently
bump canonical Orientation state.

A dedicated `GoalOrientationBridge` owns this transition boundary. For
`CUT_OVER` Goals it:

- updates ManagedSubject title/description and aggregate freshness;
- updates Orientation lifecycle from the canonical legacy-lifecycle mapping;
- applies Goal scoring compatibility only to the canonical importance/impact
  axes, preserving canonical-only assessment axes such as breadth, expected
  span, target window, attention tier, commitment and confidence;
- creates a new immutable USER assessment revision only when those projected
  legacy-owned assessment axes actually change;
- uses field-scoped write-through, so editing one compatibility-owned semantic
  slice does not re-project unrelated canonical state;
- leaves canonical state untouched for Goal-only mutations;
- tombstones the canonical subject, current assessment, related Orientation
  relations and Goal mapping when the Goal is deleted.

Mappings that are absent or still `MATERIALIZED` have not crossed write
authority and therefore remain on the legacy path.

Local Android Goal update/bulk-update/marker authoring uses this bridge.
Peer sync/merge ingestion deliberately does not: reconciliation is a separate
ownership boundary and must not be reinterpreted as local Goal authoring.

Canonical BACKLOG placement is still independently owned by BACKLOG. Goal
deletion tombstones matching BACKLOG placements while the GOAL mapping is live,
then tombstones the canonical Goal identity.

Rationale:

Creation had already crossed the canonical identity boundary while later Goal
edits still mutated only legacy storage, allowing canonical Orientation state to
drift. A scoped compatibility write-through closes that gap without making the
legacy Goal model a permanent second authority or copying Goal-only fields into
the canonical Orientation aggregate.

## 2026-09-07 - Reserved System Context children are a terminal compatibility boundary

Decision:

Bottom-up regular Context retirement counts only active non-system Context
children as migration blockers. Reserved `SystemContexts` remain live and
cannot be migrated by `CanonicalContextMigrationRepository.migrateContext()`;
therefore a reserved system child must not create an impossible terminal leaf
barrier for its regular parent.

When a reserved system Context keeps a legacy `Context.parentId` pointing to a
regular parent that has semantically cut over, Workspace bootstrap may preserve
that operational parent edge only when the parent id resolves to an active
same-id `CANONICAL_ONLY` Workspace. This is a narrow reserved-system boundary,
not general parent-first migration. A live ordinary non-system compatibility
child beneath a canonical parent remains invalid and is still quarantined with
`WORKSPACE_PARENT_COLLISION`.

The regular Context migration program is complete. Production verification
after the final wave reports:

- 483 regular Context cutovers completed;
- 652 persisted Context rows in total;
- 20 active Contexts, all 20 reserved system identities;
- zero active non-system Contexts;
- all final regular Contexts tombstoned with their operational Workspaces
  promoted to `CANONICAL_ONLY`;
- all tested reserved-system-to-canonical-parent Workspace edges preserved;
- database integrity clean, zero foreign-key violations and zero active
  hierarchy cycles.

The temporary AI migration review/export/import/apply pipeline and offline
snapshot evaluator were scaffolding for this finite retirement program and are
removed after completion. The classifier, candidate reader, manual migration
workflow, canonical single-target preflight and migration command remain
separate compatibility mechanisms.

Reaching zero active non-system Contexts closes regular semantic retirement but
does not authorize physical Context-infrastructure deletion. The 20 reserved
system Contexts and remaining Context-only consumers require a separate
authority census, replacement design and verified schema/runtime cutover.

Verification:

- the canonical Context migration Room suite is green after removal of the
  review-only batch-preflight machinery;
- the manual `ContextMigrationWorkflowTest` remains green;
- `:app:compileExpDebugKotlin` is green;
- production database audit confirms the persisted 0/non-system + 20/system
  boundary and preserved Workspace hierarchy described above.

## 2026-09-07 - SystemApp operational scope belongs to Workspace

Decision:

`SystemApp` is an operational system feature scoped by a stable canonical
Workspace identity, not by legacy Context semantics. The persisted owner is
therefore `system_apps.workspace_id -> workspaces(id)`. The stable `sys_*`
value remains unchanged, so the current `sys_strategic` owner becomes the
same-id Workspace owner without migrating the reserved SystemContext through
the normal Context migration vocabulary.

The 166-to-167 schema migration must fail closed unless every former
`system_apps.context_id` resolves to a live Workspace with the exact same id.
It never creates a substitute Workspace. Current SnapshotBundle export carries
`workspaceId`; full backup may accept historical `contextId` only as bounded
input that resolves to that identical live Workspace. Live merge does not
restore legacy Context ownership.

This decision concerns only SystemApp scope. It does not rename or reinterpret
`NoteDocument.contextId`, attachment owner fields, MainBeacon Context links or
TacticalMission Context references.

## 2026-09-08 - Reserved System Context adapters are transitional, not final architecture

Decision:

The 20 stable reserved `sys_*` identities are permanent operational identities,
but their persisted legacy `Context` rows are not accepted as permanent runtime
owners.

The target architecture is:

`stable system identity -> same-id CANONICAL_ONLY Workspace -> typed canonical capabilities`

At the 2026-09-08 checkpoint,
`SystemContextCanonicalWorkspaceMirror`,
`SystemContextCanonicalCapabilityLifecycleRouter`,
`SystemContextCanonicalCapabilityConfigurationMirror`,
`SystemWorkspaceOwnershipCutover`, and promoted-System
`ContextConfiguration -> bootstrap` projection existed only to preserve behavior
while legacy readers, writers, transport, materialization, and relational
dependencies were retired. This is historical context; later decisions retire
several of these boundaries.

Compatibility adapters must not become a second source of truth. Each adapter is
removed after the specific legacy boundary it protects has crossed to canonical
ownership.

The dependency order is intentionally incremental: direct canonical capability
authoring/read, closure of legacy-only configuration semantics, independent
fixed-id System Workspace materialization, canonical capability transport,
removal of promoted-System legacy capability projection, direct Workspace
UI/navigation ownership, tag/association ownership, remaining Context
relational cutovers, and finally stopping Context materialization before
physical deletion of the reserved rows.

Physical removal of the 20 active reserved System Context rows is a distinct
milestone from complete removal of the `contexts` persistence schema.
Historical tombstones, migration provenance, old-backup compatibility and other
Context-only persisted contracts must be audited separately.

At the 2026-09-08 checkpoint those Context-only domain concepts still required
their own evidence-led ownership decisions before destructive schema changes.
Subsequent decisions resolved canonical Workspace tag ownership, Main Beacon
operational ownership, Tactical Mission reserved-System project ownership, and
startup/restore materialization. The current continuation is the separate
fail-closed physical-deletion checkpoint recorded by the later 2026-09-12
Step-10 decision.
## 2026-09-10 - Workspace owns canonical tag membership independently

Decision:

Canonical tag membership belongs to the stable operational Workspace identity,
not to a persisted Context row and not to Workspace presentation metadata.

Workspace tag membership is represented as independently versioned
`workspace_tag_refs` rows keyed by `(workspaceId, normalizedTag)`. Each logical
membership has its own `updatedAt`, `syncedAt`, tombstone, and version lifecycle.

`Context.tags` remains a compatibility representation while step 8 readers and
writers are cut over. `context_tag_refs` remains a legacy/rebuildable Context
index until its relational retirement is handled separately. Stable `sys_*`
owner-key fields without a Context foreign key are not renamed merely because
their historical field name contains `ContextId`.

Reason:

Reserved System tags currently disappear semantically if their Context row is
removed because association code derives tag owners from `Context.tags`.
Putting tags directly on `WorkspaceEntity` would couple independent tag edits
to Workspace name/description/hierarchy/order through one whole-row Workspace
version and freshness winner. Existing Workspace-owned mutable collections
already establish independently versioned rows as the canonical pattern.

Consequence:

Schema 168 introduces canonical Workspace tag storage without changing runtime
tag authority yet. System tag seeding, transport, association/search cutover,
compatibility projection, and eventual Context FK/index retirement remain
separate evidence-led slices.

## 2026-09-11 - Reserved System legacy tag ingress is bounded and one-shot

Decision:

Canonical System Workspace tag state remains authoritative once established,
but pre-canonical backup/merge input requires one explicit compatibility
window. `system_workspace_tag_seed_states.legacyIngressClosedAt` records whether
that window has permanently closed.

Startup seed may establish an empty or populated canonical tag collection
without treating stale legacy transport as permanent authority. A direct
canonical System tag write or current canonical `workspaceTagRefs` transport
closes legacy ingress permanently. A pre-canonical payload may consume an
established but still-open legacy ingress once. It cannot later reclaim
authority after canonical authoring.

For existing schema-169 seed markers, historical provenance cannot be
reconstructed safely. Migration 169 -> 170 therefore closes their legacy
ingress conservatively by setting `legacyIngressClosedAt = seededAt`.

Reserved-id handling always uses the exact current reserved identity set, never
a `sys_%` prefix test.

## 2026-09-11 - Main Beacon operational owners use typed Context and Workspace branches

Decision:

Main Beacon has one logical ordered operational-owner relation. While ordinary
Context ownership still exists, that logical relation has two typed physical
storage branches:

- ordinary Context owners remain in `main_beacon_context_cross_ref` with the
  existing Context foreign key;
- exact reserved System owners use
  `main_beacon_workspace_cross_ref` with a Workspace foreign key.

A reserved System endpoint keeps the same stable `sys_*` id and is valid only
when a live same-id `CANONICAL_ONLY` Workspace with `sourceContextId = null`
exists. Missing, deleted or malformed canonical ownership fails closed. The
historical deleted `sys_strategic-beacons` row is not reserved and is not
reclassified by prefix.

The historical SnapshotBundle field name `mainBeaconContextCrossRefs` remains a
compatibility wire contract. Logical export unions both typed branches, while
import routes exact reserved ids to Workspace storage. Full restore and merge
must install canonical Workspace payload before typed Main Beacon relation
routing.

Main Beacon UI/read semantics use stable logical owner ids and canonical owner
labels. A reserved System Main Beacon relation therefore remains usable without
a persisted System Context shell. This relation is not converted into generic
Workspace bindings or Orientation relations; Main Beacon keeps ownership of its
specialized domain relation.

## 2026-09-12 - Tactical Mission reserved-System project owners use a Workspace branch

Decision:

`TacticalMission.projectId` represents one logical project-owner relation.
Ordinary project owners remain Context-backed, while an exact current reserved
System identity is owned by the same-id canonical Workspace rather than by its
temporary persisted System Context shell.

Room schema 171 therefore uses two mutually exclusive physical branches:

- ordinary owner: `projectId -> contexts(id)`;
- exact reserved System owner:
  `project_workspace_id -> workspaces(id)`.

The stable logical id is preserved. Exact reserved classification uses the
current reserved identity set, not a `sys_*` prefix. Migration and runtime writes
fail closed when a reserved owner lacks the required live same-id
`CANONICAL_ONLY` Workspace, and conflicting physical owner branches are invalid.

The historical transport meaning of `projectId` remains the logical project id.
Compatibility at the wire boundary does not return persistence authority to the
reserved Context row.

This closes roadmap Step 9D and the known Step 9 reserved-System relational/FK
cutovers. It does not authorize deletion of the 20 reserved System Context rows.
Step 10 first removes startup/restore dependence on their materialization; row
deletion remains the separate later fail-closed checkpoint.

## 2026-09-14 - DayTask reserved-System project ownership uses a Workspace branch

Decision:

`DayTask` has one logical project-owner relation. Ordinary project owners remain
Context-backed, while an exact current reserved System identity is owned by the
same-id canonical Workspace rather than by a persisted System Context shell.

Room schema 172 therefore uses two mutually exclusive physical branches:

- ordinary owner: `projectId -> contexts(id)`;
- exact reserved System owner:
  `project_workspace_id -> workspaces(id)`.

`DayTask.logicalProjectId` is the semantic owner accessor and current transport
continues to carry one logical `projectId`. Exact reserved classification uses
the current reserved identity set, never a `sys_*` prefix. Historical
non-reserved `sys_*` ids remain ordinary Context owners.

All persistence paths that can author DayTask rows must apply the same routing
invariant. This includes canonical recurrence atomic Room transactions, which
have raw task insert/update primitives for transactionality and therefore route
their task rows before those raw writes. Template-driven recurrence updates
clear any stale physical Workspace branch before rerouting, while recurrence
template equality compares the logical owner.

A reserved owner requires a live same-id `CANONICAL_ONLY` Workspace with
`sourceContextId = null`. Conflicting physical branches are invalid. Obsolete
reserved ownership without a valid canonical Workspace may be detached at
migration/import boundaries rather than recreating a Context shell.

This is a Step 11 runtime-shell extinction sub-slice. It does not authorize
physical deletion of the remaining reserved System Context rows by itself.

## 2026-09-12 - Reserved System Workspace ownership converges without Context materialization

Decision:

Roadmap Step 10 stops treating persisted reserved System Context rows as a
startup, restore, or Workspace-materialization prerequisite.

Reserved classification is exact: only the current 20 identities recognized by
`SystemContexts` receive this behavior. A string merely beginning with `sys_*`
remains an ordinary Context unless it belongs to that exact reserved set.

`SystemWorkspaceMaterializer` owns canonical convergence:

- if the same-id Workspace is missing and no historical reserved Context exists,
  create the live `CANONICAL_ONLY` Workspace from
  `SystemOperationalDefinitions` create-time defaults;
- if the Workspace is missing and a live historical same-id reserved Context
  exists, create the Workspace directly as `CANONICAL_ONLY` using that Context's
  metadata;
- if an old same-id `CONTEXT_BACKED` Workspace exists, require a live same-id
  Context and exact agreement for name, description, parent, role, and order,
  then promote the Workspace in place to `CANONICAL_ONLY` and clear
  `sourceContextId`;
- deleted Context evidence, deleted System Workspaces, orphaned
  `CONTEXT_BACKED` ownership, stale projection metadata, or malformed
  provenance/source combinations fail closed;
- an already valid `CANONICAL_ONLY` Workspace is preserved and factory defaults
  never reclaim its mutable metadata.

Historical reserved Context rows are bounded evidence only in Step 10. The step
neither creates nor deletes them.

Factory capability defaults are deliberately a second phase from Workspace
ownership. Normal startup convergence seeds only genuinely absent logical
factory instances.

For merge of a pre-canonical backup, canonical Workspace owners are first
materialized with factory capability seeding disabled. When the payload has no
canonical `workspaceCapabilityInstances`,
`ingestLegacySystemCapabilityProjection()` then gets the first opportunity to
seed genuinely missing canonical System capability state from imported reserved
Context/configuration evidence. Final convergence afterwards fills only
still-missing factory defaults.

Any existing logical capability instance, including a tombstone, remains
canonical authority and is never overwritten or resurrected by factory seeding.

Ordinary Workspace bootstrap does not project exact reserved System Contexts
into `CONTEXT_BACKED` Workspace metadata. Normal bootstrap and ordinary Context
writes also do not derive promoted-System capability state from
`ContextConfiguration`; explicit pre-canonical import ingress is the bounded
legacy capability path.

`SystemContextEnsurer` and `SystemWorkspaceOwnershipCutover`, including the
dedicated one-shot live cutover harness, are retired. `DatabaseInitializer`
converges canonical System Workspace ownership and canonical System tag
collections without reserved Context seeding.

Consequence:

Step 10 is `CURRENT / VERIFIED / COMPLETE`.

Host verification is green for `:app:compileExpLocalKotlin` and the focused
System Workspace materializer, initializer, tag-seed, capability-transport,
SystemApp, Session Mode, and Command Deck regression suite.

Physical deletion remains the separate Step 11 operation. Before deleting
exactly the 20 surviving active reserved Context rows, current canonical owner
state, capabilities, tags, inbound dependencies, and any remaining Context-only
persisted state must be re-audited. Deletion must fail closed on any unaccounted
dependency or ambiguity.

## 2026-09-14 - Reserved System Context shells retire after runtime canonical convergence

Decision:

Physical retirement of the current reserved System Context compatibility
shells is a bounded runtime convergence operation, not a Room schema migration.

`DatabaseInitializer.ensureCanonicalSystemWorkspaceOwnership()` preserves this
dependency order:

1. `SystemWorkspaceMaterializer` consumes persisted or transient historical
   reserved-Context evidence and converges all exact reserved identities to
   same-id canonical Workspace ownership.
2. `SystemWorkspaceTagSeed.seedMissingCanonicalCollections()` establishes
   canonical System tag collections.
3. `SystemContextShellRetirer` performs one complete fail-closed preflight and
   physically deletes only active exact-reserved Context rows.

The retirer requires the exact current reserved definition set to contain 20
distinct ids. For every id, the same-id Workspace must exist, be live,
`CANONICAL_ONLY`, and have `sourceContextId = null`. A canonical tag-seed state
must also exist.

`legacyIngressClosedAt` is not a shell-retirement prerequisite. It represents
the separately bounded pre-canonical backup compatibility window, not whether
local persisted Context evidence has already been consumed safely.

Only active exact-reserved Context rows are deleted. Exact reserved tombstones
remain historical records. Ordinary Contexts and historical non-reserved
`sys_*` ids remain ordinary Context data. Reserved classification always uses
the exact `SystemContexts` identity set and never a prefix match.

Reason:

Room migration order is too early for this destructive operation. Verified old
upgrade behavior shows that a database can reach the current Room schema while
reserved System Workspaces are still `CONTEXT_BACKED`. Runtime
`SystemWorkspaceMaterializer` performs the later promotion to
`CANONICAL_ONLY`.

Before that promotion, the persisted reserved Context may still be the only
historical evidence for canonical name, description, hierarchy, role and
ordering. Deleting it during schema migration could therefore destroy valid
state before the canonical owner has consumed it.

Consequence:

No schema bump and no permanent shell-retirement ledger are introduced for
this cutover. Existing canonical Workspace ownership and tag-seed state are
sufficient preconditions.

Startup convergence retires surviving active shells only after canonical state
is safe. Full restore and merge never persist exact reserved Context snapshots
and finish in the same shell-free canonical postcondition.

Focused host acceptance verifies fail-closed behavior, idempotency, integrity,
and anti-resurrection across startup, full restore, merge and pre-canonical
old-backup ingress.

This completes roadmap Step 11 at the architecture, implementation and focused
test level. Whether a particular production database has already executed the
retirement is an operational observation and is recorded separately from the
architecture state.


## 2026-09-15 - Retired Context transport is tombstone-preserving and anti-resurrection

Decision:

A same-id Workspace with `provenance = CANONICAL_ONLY` and
`sourceContextId = null` is canonical Context-retirement authority for transport.

For such an id, current transport must not export, select, acknowledge, merge or
restore a **live** ordinary Context. This rule applies across full
backup/restore, merge/Wi-Fi ingress, local dirty selection and delta,
selective-import closure, and Context ACK handling.

Context tombstones are not suppressed by this rule. They remain transportable
compatibility/history evidence and preserve deletion/version semantics.

Exact reserved System Context identities remain governed by the separate
shell-free System transport contract and are classified by the exact
`SystemContexts` identity set, never by a `sys_*` prefix.

Reason:

After ordinary Context migration had been production-verified with zero active
non-System Contexts, a transport path resurrected `486` retired Context rows.
The canonical Workspaces and semantic migration evidence remained intact, so
the failure was transport ownership enforcement rather than loss of canonical
state.

Workspace-only retirement intentionally has no
`CONTEXT / CUT_OVER` mapping. Therefore a semantic mapping cannot be the
universal transport guard. The common durable ownership shape is the same-id
canonical Workspace with cleared `sourceContextId`.

Consequence:

Transport filters live retired Contexts while preserving tombstones and
legitimate `CONTEXT_BACKED` Contexts. Incoming canonical Workspace payload may
establish the retirement authority used by the same restore/merge operation, so
ingress cannot recreate a Context merely because the local pre-merge database
does not yet contain that canonical Workspace.

Dependent legacy Context-parent links to rejected retired Context ids are also
excluded.

This rule is transport ownership protection, not permission for arbitrary local
Context deletion. In particular, code must not infer a destructive local
cutover solely from the canonical Workspace shape. Explicit Context migration
and its completed-state contracts remain the authority for intentional local
retirement.

Verification:

Focused Room and sync tests cover full restore, merge/Wi-Fi ingress, selective
import, export/delta/selection, ACK, tombstone preservation and legitimate
`CONTEXT_BACKED` transport. The 2026-09-15 production incident recovery was
separately verified and its temporary recovery implementation was removed after
use. A subsequent clean APK without that recovery code was installed and
started against production; the database remained at zero active ordinary
Contexts and zero reserved Context rows with clean integrity.

## 2026-09-15 - Android mobile hierarchy is focus-mode only

Decision:

Android owns a focus-navigation hierarchy rather than an expandable full-tree
presentation.

The mobile root shows only level-0 operational hierarchy nodes. Entering a
Group, Beacon, Workspace or Context replaces the hierarchy body with that
node's direct children and a breadcrumb/back navigation path. A focused Group
does not inline Beacon grandchildren, and a focused ProjectLike node does not
render its complete descendant tree.

Expand/collapse is therefore not part of the Android hierarchy presentation
contract. Existing persisted `Context.isExpanded` data is retained as
compatibility/legacy state and may remain useful to a separate desktop tree
interface, but it must not become Android presentation authority again.

Canonical-only and shell-free Workspaces participate in the same mobile focus
contract through stable operational hierarchy ids. The UI must not manufacture
a fake Context solely to support navigation.

The Desktop application remains a separate repository. A Desktop expandable
tree, if desired, owns its own presentation behavior and must not require the
Android hierarchy to restore flattened-tree rendering.

Rationale:

The historical Context hierarchy originally used persisted expansion state.
Focus mode later became the primary mobile interaction model, but remnants of
the old tree renderer and newer orientation-container expansion controls caused
both models to coexist. That hybrid duplicated navigation state, exposed
grandchildren at the wrong focus level, and made reveal/search depend on rows
that should not exist on a focus-only root surface.

One navigation model is simpler and also fits the post-Context canonical
operational hierarchy: a stable Workspace can remain navigable even when no
legacy Context row exists.

Consequence:

Android hierarchy code, search/reveal behavior and shell-free Workspace
presentation should be reviewed against focus semantics, not against
`Context.isExpanded`. Reintroducing mobile tree expansion requires a new
explicit product decision rather than being treated as restoration of missing
behavior.

Verification:

The focused host Gradle gate is green and the installed APK passed manual
acceptance for root -> Group -> Beacon -> Context/subcontext traversal and
breadcrumb/back navigation.

## 2026-09-16 - Context read authority no longer uses persisted Context-shaped projection

Decision:

Runtime project presentation must not manufacture or return a persisted
`Context` entity merely to carry read/display state.

The canonical read boundary uses `ContextPresentation`, hierarchy presentation
nodes, stable ids, and narrowly scoped operational label contracts.

For an active ordinary compatibility Context, Context presentation ownership may
remain legacy-backed until that Context is explicitly retired.

For a retired ordinary project, a live same-id `CANONICAL_ONLY` Workspace with
`sourceContextId = null` supplies canonical presentation. A deleted same-id
ordinary Context may be consulted only as historical identity/retirement
evidence. Its name, description, parent, role, order and tags are not read
authority.

An arbitrary shell-free non-System Workspace is not sufficient evidence that a
project presentation exists. Without the retired ordinary identity evidence it
fails closed.

Exact reserved System identities remain independently shell-free. Their
canonical Workspace and System tag authority determine presentation; malformed
or unavailable canonical ownership fails closed rather than falling back to a
stale System Context shell.

Operational owner labels are a separate narrow relation contract. Main Beacon
and similar stable-owner relations may require `ownerId -> display label`
without requiring a complete project presentation. That label contract may use
canonical Workspace names for exact System owners and retired ordinary owners,
but it must not manufacture Context entities or become a second project
presentation source.

Retired ordinary canonical tag membership is Workspace-owned. Any established
canonical Workspace tag collection prevents stale legacy `Context.tags` from
reclaiming collection authority.

Consequence:

The obsolete Context-returning projector methods, reactive Context-shaped
projector API and `projectSystemWorkspacePresentation()` helper are removed.
Read-only UI and domain consumers migrate to presentation/id carriers rather
than receiving an adapter back to `Context`.

Raw Context objects may still exist at explicit mutation and compatibility
boundaries. Their continued existence is not evidence of read authority. Step
12C subsequently retired runtime mutation command carriers in favor of stable
ids and explicit semantic values; remaining Context-shaped compatibility is a
separate Step 12D concern.

This decision does not authorize immediate Context schema deletion. Transport,
old-format compatibility, relational FKs and persistence infrastructure remain
separate Step 12D/12E work.

Verification:

The final 12B2g production Kotlin compile and focused unit suite are green.
Static census reports zero production callsites of the removed Context-shaped
projector surfaces, and the remaining legacy hierarchy tests were migrated to
the current presentation contract.

## 2026-09-17 - Runtime Context mutations use explicit command ownership

Decision:

Runtime mutation boundaries must not accept caller-owned persisted `Context`
snapshots. Commands carry stable ids and only the values owned by their
operation; repository owners reread the current ordinary Context row before
persisting it. Exact reserved System ids use canonical Workspace owners where
that authority exists and otherwise fail closed.

Consequence:

Hierarchy delete/move/reorder, clipboard and migration commands, settings and
scalar updates, adapter updates, and project-reminder setup no longer require
a caller-owned Context as their write command. Private repository persistence
helpers and raw topology snapshots remain implementation details, not public
mutation authority.

This closes Step 12C. Context-shaped transport/compatibility remains Step 12D;
Room/FK/schema retirement remains Step 12E.

## 2026-09-17 - Context Big Cut uses current canonical Android state as the only supported migration authority

Decision:

Context Persistence Extinction will use the current canonical Android production state as the only supported migration starting point.

The compatibility boundary is intentionally hard:

- the current canonical Android database is the sole supported migration authority for the Context Big Cut;
- old Android installations that still contain active ordinary Context rows are unsupported and do not require an upgrade path through the cut;
- the `632` surviving ordinary Context tombstones in the current production database are not retained as permanent history or anti-resurrection evidence and may be dropped with Context persistence;
- Context-based Desktop compatibility is frozen across the cut; the existing Desktop Context protocol is not a blocker to Android Context extinction;
- a future Desktop version must target the canonical post-Context model rather than preserve or recreate the legacy Context aggregate;
- old Context-shaped backup/sync/import behavior does not justify preserving Context persistence after the cut boundary.

Reason:

The current production checkpoint already has zero active ordinary Contexts and zero exact reserved System Context rows. Preserving Context-shaped transport, tombstones, and compatibility adapters solely for unsupported historical Android/Desktop states would prolong dual ownership and require new transitional architecture whose only purpose would be later removal.

The project therefore prefers a clean canonical cut over constructing additional compatibility bridges.

Consequence:

Step 12D may retire Context transport and compatibility surfaces instead of replacing every historical Context field one-for-one. Each surviving Android-local Context dependency is classified as either:

1. canonical state that must move to an existing or explicitly accepted canonical owner;
2. still-live product behavior that requires a deliberate owner decision;
3. obsolete compatibility/history state that is deleted.

Once external Context ingress and Android-local Context consumers are closed, Step 12E may remove remaining Context foreign keys, DAO/schema infrastructure, tombstones, tables, and temporary anti-resurrection machinery.

This decision does not authorize inventing a new Context-like canonical entity or copying every legacy Context field into Workspace.

## 2026-09-17 - Project is not a canonical entity

Decision:

ForwardApp has no canonical `Project` entity.

`Project` is historical product/domain terminology from the model that later
became ordinary `Context`. Where current code, UI labels, tests, or historical
documentation still use “project”, that term must not be interpreted as a
separate persistence identity, aggregate root, or canonical domain type.

For Context Persistence Extinction:

- ordinary user-created Context behavior that remains part of the product may
  move to canonical `Workspace` ownership where the behavior is operational;
- this does not create a `Project` entity and does not mean `Workspace` is a
  renamed `Context`;
- `Orientation`, `Aspect`, and other semantic entities remain separate and are
  not aliases for Project, Context, or Workspace;
- legacy names such as `projectId`, “project picker”, “new project”, or
  project-oriented UI wording may survive temporarily as naming debt while
  their actual owner is migrated;
- such historical naming is not evidence that a canonical Project model should
  be introduced.

Terminology for architectural documentation should prefer:

- `ordinary Context` when referring to the legacy persisted entity/population;
- `Workspace` when referring to the canonical operational owner;
- “historical project terminology” when explaining old UI/API names.

Reason:

The application historically used “project” for the concept that evolved into
`Context`. Treating Project as a new entity during Context extinction would
invent a fourth overlapping concept and risk recreating the same aggregate
under a different name.

## 2026-09-17 - New operational Context creation moves to canonical Workspace ownership

Decision:

The current Android behaviors that historically create an ordinary `Context`
as an operational working container remain supported, but their canonical
persistence and identity owner is `Workspace`.

This is not the introduction of a `Project` entity. `Project` remains only
historical terminology for the model that later became ordinary `Context`.

For new operational creation:

- creation must converge on a canonical standalone `Workspace`, not a new
  ordinary `Context`;
- no new `ContextConfiguration` row is created merely to preserve the legacy
  aggregate;
- `Workspace` owns the operational identity and the Workspace semantics already
  established by the canonical model, including presentation, hierarchy and
  role;
- generic operational tags use canonical Workspace-owned tag membership;
- capability defaults must be explicit canonical capability-instance behavior,
  not copied wholesale from `ContextConfiguration`;
- legacy Context fields do not receive automatic one-for-one replacements;
- `Aspect`, `Orientation`, and other semantic entities are not automatically
  created merely because a Workspace is created;
- a Workspace is not a renamed Context and must not become a new catch-all
  aggregate.

The existing reachable Android flows historically labeled “new project”,
quick-create, picker-create, hierarchy creation, copy/create, Day/Tactical
target creation, Strategic/Core target creation, and similar ordinary-Context
creation paths are therefore migration targets toward canonical Workspace
creation/admission rather than reasons to preserve Context persistence.

Two narrow semantics remain separate decisions and must not block the general
creation cutover:

1. legacy `ArcQuestSourceType.CONTEXT` source meaning;
2. preset-driven `SUBCONTEXT` child creation.

Those cases require their own evidence-based owner decisions rather than
restoring generic Context creation.

Consequence:

Step 12D must establish generic non-System Workspace creation/admission for the
supported operational flows and migrate ordinary Context creators to it. Once
Android can no longer create live ordinary Context rows, Context transport can
be retired independently under the already accepted Context Big Cut.

This decision does not authorize physical Context schema removal; that remains
Step 12E after logical/runtime and transport extinction.

## 2026-09-19 - Canonical hierarchy V2 and architecture epoch discipline

**DECIDED.**

ForwardApp adopts `HierarchyPlacement` as the target Canonical V2 owner of the
general user-configurable structural and visual hierarchy.

The architecture distinguishes three independently owned worlds:

- ManagedSubject / Orientation / Aspect and their typed relations form the
  semantic world;
- Workspace and Workspace capabilities form the operational working-space
  world;
- Hierarchy Placement forms the configurable life / big-picture / battle-map
  structural world.

This decision does not make Canonical V2 CURRENT.

Canonical V1 remains the only CURRENT canonical authority until the specific V2
slice responsible for an authority completes an explicit cutover.

For Workspace structural hierarchy, Canonical V1 currently owns parent/order
through Workspace state, including `parentWorkspaceId`.

The unfinished Legacy -> Canonical V1 Context extinction program remains a
separate active migration lane. Canonical V2 hierarchy work neither completes
nor supersedes Context Persistence Extinction 12D or 12E.

Canonical V2 must never use legacy state as a new source of truth where
Canonical V1 already owns the concept.

Every hierarchy-related persisted field, table, relation, projection, mutation
path, transport collection, or read model must be classified before its
authority changes as one of:

- `LEGACY`;
- `CANONICAL_V1_CURRENT`;
- `CANONICAL_V2_TARGET`;
- `TRANSITIONAL_PROJECTION`;
- `SEMANTIC_NOT_HIERARCHY`.

Unclassified or contradictory ownership is fail-closed and blocks
authority-changing mutation until resolved.

A V2 cutover supersedes only the explicitly named V1 authority. It does not
implicitly reopen or supersede ManagedSubject identity, Orientation/Aspect
semantics, Workspace identity, WorkspaceBinding, capabilities, semantic
relations, lifecycle, sync, backup, or transport contracts outside that slice.

Cross-epoch authority is governed by
`docs/governance/PROJECT-CONSTITUTION.md`.

The focused V2 hierarchy contract is
`docs/architecture/orientation-workspace-refactor/HIERARCHY-PLACEMENT-CONTRACT-V2.md`.


## 2026-09-19 - Hierarchy V2 H0 authority census and snapshot boundary

**DECIDED.**

Hierarchy V2 H0 is complete.

H2 migration uses:

`classified Canonical V1 authorities -> CanonicalV1HierarchySnapshot -> HierarchyPlacement`.

The snapshot is a bounded read-only `TRANSITIONAL_PROJECTION` of visible
appearance occurrences, not a persisted competing authority.

`HierarchyPlacement` has explicit `hierarchyId`, initially `GENERAL`. Initial
target kinds are exactly `MANAGED_SUBJECT` and `WORKSPACE`.

PRIMARY is a main-appearance designation, not target ownership. A target may
have zero or one PRIMARY per hierarchy and multiple LINK appearances. LINK may
have explicit children but never implicitly mirrors a PRIMARY subtree.

Semantic Beacon Group membership and Beacon operational-owner association stay
independently owned. Their current visual projection may inform the H2 snapshot
without becoming ongoing hierarchy authority.

Migration-created placement identity is deterministic from
`hierarchyId + occurrenceKey`. Ambiguous PRIMARY selection must not be guessed.

Workspace target cloning remains distinct from hierarchy LINK creation.

This completes H0 only. Canonical V1 remains current runtime hierarchy
authority until later explicit H3/H4 cutovers. Context-extinction Epic A remains
independently unfinished.

## 2026-09-19 - Hierarchy V2 H1 readiness gate and syncOff blocker

**DECIDED.**

Hierarchy V2 H1.1-H1.4 are accepted as implemented and targeted HOST verified,
but H1 is not yet closed.

The H1.5 audit confirms that Canonical V1 still owns production hierarchy reads
and ordinary hierarchy mutations. `HierarchyPlacement` is a dormant Canonical
V2 persistence/transport foundation and there is no current V1/V2 hierarchy
dual-write.

H1 domain, Room 175 persistence, repository/lifecycle behavior,
backup/restore/peer merge, exact-version ACK, tombstone transport and Wi-Fi H1
graph closure are internally consistent with the accepted V2 contract.

Final H1 readiness is blocked by a repository-wide verification requirement
outside the H1 implementation. The CURRENT sync feature-toggle contract defines
`SYNC_ENABLED=false` / `syncOff` as supported compile-time behavior, but that
configuration does not currently compile. The break predates H1: shared
`WifiSyncRepository` depends on syncOn-only `SyncWifiService`, while the
syncOff DI module references `NoOpAttachmentsRepository` without a matching
implementation.

Therefore:

- the syncOff failure is not attributed to H1.4;
- H1 status is `IMPLEMENTED / READINESS BLOCKED`, not COMPLETE;
- H2 remains `DECIDED / NOT STARTED`;
- H2 may begin only after syncOff is repaired and HOST verified, or after a
  separate explicit decision retires that compile-time capability.

### Closure update - 2026-09-19

The repair branch of that gate has now been satisfied.

The CURRENT `SYNC_ENABLED=false` / `syncOff` capability was repaired without
changing H2/runtime hierarchy architecture. HOST verification passed:

- `./gradlew :sync:compileDebugKotlin -PSYNC_ENABLED=false`;
- `./gradlew :sync:compileDebugKotlin`;
- `./gradlew :app:compileProdDebugKotlin -PSYNC_ENABLED=false`;
- `./gradlew :app:compileProdDebugKotlin`.

`git diff --check` also passed. Source-set ownership now keeps the real
`WifiSyncRepository` in syncOn, provides the syncOff app-facing seams and
current no-op contracts, and preserves H1.4 syncOff hierarchy transport as
inert no-op behavior.

Consequently H1 is **COMPLETE**. H2 is **DECIDED / NOT STARTED** and is no
longer blocked by H1.5.

For H2 migration identity,
`CanonicalV1HierarchySnapshot.occurrenceKey` is transitional input only.
Materialization deterministically derives `PlacementId` from
`hierarchyId + occurrenceKey`. `occurrenceKey` is not persisted as a competing
second identity; once created, `PlacementId` is the durable placement identity.

## 2026-09-19 - Hierarchy V2 H2 deterministic V1 occurrence materialization

**COMPLETE / HOST VERIFIED.**

H2 implements the accepted boundary:

`classified CURRENT Canonical V1 -> CanonicalV1HierarchySnapshot -> HierarchyPlacement`.

The snapshot represents visible appearance occurrences, not persistence rows.
Its production reader uses the same canonical presentation admission boundary
as CURRENT V1, requires every visible Workspace to resolve to a live same-id
Workspace target, and requires every visible Main Beacon to resolve through a
live `CUT_OVER` mapping to a ManagedSubject target. Unsupported visible rows
fail closed before V2 mutation.

CURRENT sibling ordering is preserved rather than silently replaced by a new
id-order policy. The snapshot captures CURRENT stable visible input order as
transitional `sourceOrdinal` and uses it only as the stable tie-break after the
same order/name-or-title keys used by the current renderer. `sourceOrdinal` is
not persisted as V2 hierarchy identity.

Synthetic Group, `NoGroup`, and `NoBeacon` scopes remain presentation-only.
They may contribute to deterministic occurrence paths but are never persisted
as targets or placements.

PRIMARY is assigned only from explicit canonical-route evidence. Multiple
eligible occurrences produce an ambiguity diagnostic and zero PRIMARY; H2 does
not choose a first group, first row, or first ordered occurrence.

Migration placement ids are deterministic from
`hierarchyId + occurrenceKey`. Materialization is whole-table
pristine-or-exact-rerun: an empty placement table may be populated atomically;
an exact deterministic structural rerun is a no-op; any different existing V2
shape is a conflict and causes no write. V1 capture and V2 materialization run
inside one Room transaction.

The H2 path is deliberately dormant. It is not wired to startup, does not own
production hierarchy reads, does not own ordinary hierarchy mutations, does not
dual-write CURRENT V1 mutations, and does not authorize retirement of any V1
hierarchy storage.

Focused HOST verification is green for production compilation, pure snapshot
construction, Room capture/materialization, deterministic id and exact-rerun
behavior, missing-target/conflict rollback, stable tie-order preservation, and
visible occurrence-order parity against CURRENT `OrientationHierarchyBuilder`.

H2 completion verification passed production compilation, H1
HierarchyPlacement persistence/restore/sync seams, H2 pure and Room coverage,
CURRENT-renderer occurrence parity, stable tie-order preservation, and CURRENT
V1 hierarchy mutation/Workspace clipboard seams.

A broader 107-test hierarchy census separately exposed 7 failures confined to
the already-modified CURRENT V1 `OrientationHierarchyBuilder` / focus path.
They were not in H2 and were not evidence against H2 closure. Subsequent
focused follow-up classified all 7 as stale expectations against
already-established CURRENT V1 behavior; no production V1 repair was required,
and the corrected CURRENT V1 focused gate plus H2 parity gate are HOST green.

H3 remains `DECIDED / NOT STARTED`, and Canonical V1 remains CURRENT runtime
hierarchy authority. Epic A, Legacy -> Canonical V1 Context extinction, remains
independently active and unfinished.

## 2026-09-20 - Hierarchy V2 H3.1 dormant read projection and parity gate

**COMPLETE / HOST VERIFIED.**

H3.1 introduces a deterministic read-only Canonical V2 hierarchy projection
from persisted `HierarchyPlacement` plus canonically admitted presentation
metadata. It does not switch any production hierarchy reader.

`CanonicalV1HierarchySnapshot` remains a bounded migration/test oracle. The
production V2 projector, target resolver, and synthetic presentation composer
do not consume the snapshot or reconstruct topology from
`Workspace.parentWorkspaceId`, `ContextParentLink`, Beacon parent relations,
operational-owner relations, `OrientationRelation`, or `WorkspaceBinding`.

Occurrence-level parity is HOST verified across placement identity, canonical
target identity, parent occurrence, occurrence path, root/sibling order,
PRIMARY/LINK kind, duplicate target appearances, LINK-owned explicit children,
H2 deterministic exact rerun, malformed/fail-closed cases, equal-order
PlacementId ties, shell-free System Workspace visibility, first-visible focus,
and breadcrumbs.

Synthetic Group, `NoGroup`, and `NoBeacon` scopes remain presentation-only.
The scope plan consumes persisted MANAGED_SUBJECT root occurrences without
manufacturing, dropping, or collapsing duplicate same-target occurrences
across scopes.

A CUT_OVER legacy Beacon may have a CURRENT-visible presentation id different
from its canonical ManagedSubject target id. H3.1 therefore keeps presentation
identity separate from `HierarchyTargetRef`.

CURRENT `isLinkedAppearance` is not equivalent to `PlacementKind.LINK`.
The former describes the legacy rendering edge source; the latter is durable
occurrence semantics. H3.1 preserves topology and explicitly characterizes
that legacy presentation distinction rather than reintroducing V1 topology as
hidden V2 authority.

The authority audit found no production call sites for H3.1 projector/resolver/
composer, no persistence writes, and no V1/V2 dual-write. Canonical V1 remains
CURRENT production hierarchy read/write authority.

H3.1 completion does not complete H3 read cutover. The next H3 reader-cutover
slice requires its own explicit scope and HOST verification. H4 is not started.


## 2026-09-20 - Hierarchy V2 production read cutover is coupled to structural mutation authority

**DECIDED / H3.2 READINESS AUDIT COMPLETE.**

The production V2 reader must not cut over while CURRENT V1 structural writers
remain authoritative.

H2 materialization is intentionally one-time. There is no accepted
mutation-triggered V1 -> V2 refresh, startup rewrite, or ongoing hierarchy
dual-write. Therefore a standalone H3 production read switch would leave
`HierarchyPlacement` stale after the first later V1 topology mutation.

The accepted classification is **B**: the first production authority-bearing
slice combines H3 reader cutover with the H4 mutation authority required to
keep the same visible persisted occurrence graph current.

The combined boundary is structural-effect based. It must account for all
production commands that can create, remove, move, reorder, or add/remove a
persisted visible occurrence, including Workspace topology/lifecycle,
additional/link appearances, Main Beacon persisted parent/link/order
appearances, and compatibility owner mutations where their old behavior changes
visible occurrence membership.

This decision does not convert independently owned semantics into hierarchy
authority. Canonical Beacon -> Group `PART_OF` remains semantic; the logical
Beacon -> operational-owner association remains independently owned; synthetic
Group / `NoGroup` / `NoBeacon` remain presentation-only. Such inputs may still
shape presentation or retain their own meaning, but after the combined cutover
they cannot act as fallback structural authority or independently determine
`HierarchyPlacement` topology.

Continuous V1 -> V2 rematerialization and silent V1 reader fallback remain
rejected. H4 implementation has not started; this decision only corrects the
cutover staging boundary.


## 2026-09-20 - Hierarchy V2 combined H3/H4 authority-transfer partition

**DECIDED.**

The H3/H4.0 production writer/reader census is complete. No authority changed.

The authority transfer is partitioned into four explicit stages:

- **P0:** occurrence-aware command/read infrastructure with Canonical V1 still
  sole runtime hierarchy authority;
- **P1:** explicit command semantics where CURRENT behavior mixes hierarchy
  with independently owned semantic or operational effects;
- **P2:** production V2 structural authority activation;
- **P3:** compatibility projection and obsolete V1 structural-consumer
  retirement.

The central migration seam is occurrence identity. Canonical V2 hierarchy
commands operate on concrete `PlacementId` where a visible occurrence is being
moved, reordered or removed. Target identity alone is insufficient because one
target may have multiple independent appearances and LINK-owned child subtrees.

P2 may activate only when no remaining CURRENT V1 writer or hierarchy-bearing
ingress path can stale the persisted `HierarchyPlacement` graph. This includes
Workspace/Context topology, `ContextParentLink`, Main Beacon parent/link/order,
clipboard, lifecycle-sensitive structural operations, merge/sync ingress and
old-backup restore compatibility.

Canonical Beacon Group `PART_OF`, logical Beacon operational-owner
association, WorkspaceBinding and Orientation/Direction relations remain
independently owned. A command may combine semantic/operational and placement
operations only when that composite intent is explicit.

Normal post-cutover merge/sync must require canonical H1 hierarchy state.
Supported old-backup hierarchy may be converted to H1 only at the finite
restore boundary. Ongoing V1 -> V2 rematerialization remains forbidden.

Synthetic Group, `NoGroup` and `NoBeacon` remain presentation-only.

The immediate implementation task is P0/H4.0a. It changes no production
hierarchy authority.

## 2026-09-20 - Hierarchy V2 H4.0a occurrence-aware preparation completed

**COMPLETE / HOST VERIFIED.**

P0 establishes occurrence-native cutover infrastructure while Canonical V1
remains the sole CURRENT production hierarchy read/write authority.

`HierarchyOccurrenceRef` carries concrete `PlacementId`, canonical target,
parent placement id, `PlacementKind`, and sibling order. Canonical V2 presented
occurrences preserve the same mutation-adjacent identity.

Dormant commands cover PRIMARY/LINK creation, move one/many, complete sibling
reorder, occurrence removal, and occurrence restoration. Complete sibling
reorder operates on exact concrete `PlacementId` siblings and performs sibling-
set validation, prospective hierarchy validation, and persistence inside one
Room transaction. Duplicate same-target appearances remain distinct.

Legacy Main Beacon compatibility resolves only through a live `CUT_OVER`
`MAIN_BEACON` mapping to a live canonical ManagedSubject. Missing, deleted,
non-CUT_OVER, mismatched, and non-Beacon mappings fail closed. There is no raw
Context fallback and no subject manufacture.

Clipboard preparation preserves selected occurrence identity but deliberately
does not decide P1 semantics for selected-LINK CUT, Beacon/NoBeacon paste, or
Beacon-to-Group behavior. Group membership and Beacon operational ownership
remain independently owned semantics.

Occurrence removal and target deletion remain distinct intents. Synthetic
Group, `NoGroup`, and `NoBeacon` remain presentation-only and cannot become
persisted hierarchy targets.

The ingress policy seam distinguishes normal merge/sync from finite Restore
compatibility. Normal ingress never gains legacy hierarchy reconstruction;
canonical H1 becomes mandatory there only after explicit P2 activation.

The authority audit found no CURRENT production caller of the new command
service, Beacon resolver, or ingress policy. CURRENT hierarchy UI/event models
do not gain `PlacementId`. No production reader cutover, writer redirect,
runtime rematerialization, structural fallback, or V1/V2 hierarchy dual-write
was introduced.

Focused H4.0a plus H1/H3.1 regression tests and
`:app:compileProdDebugKotlin` are HOST green.

At this P0 checkpoint H4 remained unfinished and P1 mixed-domain command
semantic clarification was the next zero-authority-transfer slice. P2 remained
the separately gated production V2 hierarchy authority activation stage.

## 2026-09-20 - Hierarchy V2 H4.0b mixed-domain command semantics

**COMPLETE / HOST VERIFIED.**

P1 introduces a dormant pure planner that decomposes one user-visible hierarchy
action into independently owned operands:

- structural occurrence operations keyed by `PlacementId`;
- semantic Group `PART_OF` and conditional Direction companion operations;
- operational Beacon-owner association operations;
- target clone/delete lifecycle operations.

The planner does not execute persistence and has no external production caller.
Canonical V1 remains sole CURRENT production hierarchy read/write authority.

Established CURRENT-compatible semantics include:

- Workspace COPY to concrete parent = shallow target clone + new PRIMARY;
- Workspace CUT to concrete parent = move selected occurrence;
- Context LINK to concrete parent = create LINK;
- Context PRIMARY CUT = move PRIMARY;
- Context selected-LINK CUT = remove selected additional-parent LINK when the
  displayed destination differs, then move the same target PRIMARY;
- Direction auto-link remains a separate conditional semantic companion when
  Context PRIMARY parent actually changes;
- Workspace COPY/CUT to Beacon = operational-owner association only;
- Context COPY/LINK to Beacon = operational-owner association only;
- Context CUT to Beacon = displayed-location detach/root plus independent owner
  association replacement;
- Context CUT to `NoBeacon` = structural detach/root plus independent owner
  association clearing; `NoBeacon` is never persisted;
- Beacon COPY/LINK to Beacon = additional structural LINK appearance;
- true Beacon duplicate = target clone, separate from clipboard COPY/LINK;
- Beacon PRIMARY CUT to Group = structural root move plus Group membership
  replacement;
- Beacon COPY/LINK to Group = Group membership only;
- occurrence removal and target deletion remain distinct;
- standalone Workspace subtree deletion remains target-domain lifecycle, not
  occurrence-subtree deletion.

The final product decision is accepted for Beacon CUT initiated from a
selected LINK occurrence. Future occurrence-native V2 command semantics move
that exact selected occurrence by `PlacementId` and preserve
`PlacementKind.LINK`. The target PRIMARY remains exactly where it was. The
planner must not resolve selected-LINK CUT through target id, PRIMARY lookup,
first-visible occurrence, or presentation id, and must not encode delete-LINK +
move-PRIMARY, LINK promotion, target cloning, or replacement occurrence
creation.

The same occurrence-native rule applies to selected Beacon PRIMARY CUT: the
selected PRIMARY occurrence itself is moved. Beacon COPY/LINK remains appearance
semantics and true Beacon duplicate remains a separate target-clone operation.
For Group destinations the structural move and Group `PART_OF` replacement are
explicit independent operands; operational-owner association,
WorkspaceBinding, and Orientation/Direction semantics are not inferred from the
move.

Focused `HierarchyMixedDomainCommandSemanticsTest`,
`HierarchyPreparationContractTest`, and `:app:compileProdDebugKotlin` are HOST
green. `HierarchyPlacementTargetLifecycleRoomTest` remains previously HOST
green. The authority audit found no external production caller of the P1
planner or P0 occurrence command service, no V2 reader activation, no writer
redirect, no dual-write, no runtime rematerialization, and no synthetic
hierarchy target persistence.

P1 is closed. P2 has not started. The next hierarchy unit is a fresh bounded
readiness slice covering post-cutover merge/sync H1 enforcement, finite
old-backup Restore -> H1 canonicalization, and production V2 reader-adapter /
consumer-migration readiness before any authority transfer.

## 2026-09-20 - Hierarchy V2 H4.0c transport / restore authority-readiness

**COMPLETE / HOST VERIFIED.**

H4.0c prepares the transport, merge and finite restore boundaries required by
the later P2 authority switch while leaving Canonical V1 as the sole CURRENT
runtime hierarchy read/write authority.

Production hierarchy authority is represented by one shared dormant seam and
remains `CURRENT_PRE_CUTOVER`. `V2_AUTHORITY` is available only for explicit
readiness characterization. A mode change alone is not a valid P2 cutover;
reader, writer and transport authority must still switch coherently.

Normal merge/sync never reconstructs H1 from legacy hierarchy. Under the
dormant future V2 policy, hierarchy-bearing legacy structural transport
requires canonical H1 presence. `hierarchyPlacements=[]` is authoritative
present-empty; `null` is absent. Structural legacy evidence is limited to
Workspace hierarchy, Context compatibility hierarchy, ContextParentLink, Main
Beacon hierarchy, and MainBeaconParentLink. Group `PART_OF`, Beacon
operational-owner association, WorkspaceBinding, OrientationRelation and
presentation-only synthetic scopes do not independently establish hierarchy
authority.

Legacy hierarchy translation is finite Restore compatibility only. Native H1,
including `[]`, bypasses translation. Supported pre-H1 canonical Workspace-era
backups reuse the H2 pure CURRENT-V1 occurrence snapshot and frozen
deterministic `hierarchyId + occurrenceKey -> PlacementId` materialization
logic. Duplicate same-target appearances, PRIMARY/LINK identity, explicit
LINK-owned subtrees, deterministic ordering and canonical Workspace /
ManagedSubject target identity are preserved. Group / NoGroup / NoBeacon
synthetic scopes are never persisted as targets.

Translation fails closed for ambiguous PRIMARY evidence, missing live CUT_OVER
Beacon targets, duplicate legacy mapping source identities, missing canonical
targets and malformed H1. Translated output enters the same
`decodeAndValidateForRestore()` and transactional `restoreExactDecoded()` path
as native H1, so graph/target validation occurs before destructive clear and
the replacement remains atomic.

The authority audit found:
- no production caller activates `V2_AUTHORITY`;
- `LegacyHierarchyRestoreTranslator` is referenced only by
  `SnapshotRestoreCanonicalizerImpl` and is inert in CURRENT mode;
- no production caller invokes H2 migration/materialization;
- no production caller invokes the V2 hierarchy projector/presentation;
- no production caller invokes the occurrence command service;
- H1 target-lifecycle coordination only tombstones placements when canonical
  targets are deleted and is not structural V1 -> V2 dual-write.

Focused H4.0c ingress/translator tests, translated-H1 Room restore, existing H1
merge/store regressions and `:app:compileProdDebugKotlin` are HOST green.

P2 is **NOT STARTED**. The next hierarchy unit is H4.0d production V2
reader-adapter / consumer-migration readiness, still with zero authority
transfer.

## 2026-09-20 - Hierarchy V2 H4.0d occurrence-native production read readiness

#### H4.0d - production V2 reader adapter / consumer-migration readiness

**COMPLETE / HOST VERIFIED.**

H4.0d prepares the production H1 reader and structural consumer migration
boundary without activating it. Canonical V1 remains sole CURRENT hierarchy
read/write authority and P2 has not started.

The accepted production-facing read contract is occurrence-native.
`CanonicalV2ProductionHierarchyRead` carries exact `PlacementId`, parent
occurrence, occurrence ancestry, persisted order, target presentation identity,
synthetic scope identity, exact focus/breadcrumb support and explicit target
navigation policy. Duplicate same-target appearances and LINK-owned subtrees
remain distinct.

The persistence-facing dormant chain is
`CanonicalHierarchyPlacementRepository.getLiveHierarchy()` ->
`CanonicalV2ProductionHierarchyReadAdapter` -> H3.1 projection/presentation.
No external production caller currently invokes it.

The production V2 structural path may not infer topology from Workspace or
Context parent fields, ContextParentLink, Main Beacon parent/link fields,
operational owner, WorkspaceBinding or OrientationRelation. Canonical
`PART_OF` remains semantic Group membership only.

Synthetic Group assignment must preserve occurrence identity. H3.1 target-only
`rootTargets` remains a compatibility input, but the H4.0d planner emits exact
`rootPlacementIds`. Because `PART_OF` is target-wide, multiple Group
memberships cannot identify duplicate root occurrences by themselves. Exact H2
deterministic placement provenance may prove the pre-cutover mapping; otherwise
the V2 presentation fails closed. Assigning duplicate occurrences to Groups by
list order is rejected.

`HierarchyReadAuthorityRouter` reuses the shared authority mode.
CURRENT invokes only the current reader. V2 invokes only the V2 reader and
propagates failure without CURRENT fallback. Production mode remains
`CURRENT_PRE_CUTOVER`.

The durable consumer census identifies:
- hierarchy screen composition, Search ancestry and CoreLevel Beacon nesting as
  direct/derived V1 structural consumers;
- System Workspace target presentation as presentation-only where parent/order
  must cease to be structural;
- Group PART_OF, operational owner, WorkspaceBinding and
  Orientation/Direction relations as separately owned non-topology inputs;
- target-shaped chooser/picker trees as A6 compatibility consumers that require
  named one-way collapse policy or occurrence migration before/after P2;
- backlog historical structural-entry cleanup as a separately bounded V1
  structural predicate that must be replaced or retired.

Static authority audit is clean: no external production H4.0d caller, no V2
writer activation, no dual-read, no V1 -> V2 runtime rematerialization, no
V2 -> V1 fallback and no transport/P2 activation.

Focused H4.0d/H3.1 presentation and parity tests plus
`:app:compileProdDebugKotlin` are HOST green. H4.0d is therefore closed with
zero production hierarchy authority transfer.

## 2026-09-20 - Hierarchy V2 H4.0e occurrence-scoped Group provenance required before P2

#### Decision

**REQUIRED BEFORE P2 / NOT STARTED. Zero production hierarchy authority
transfer.**

A post-H4.0d audit confirmed a concrete mismatch between CURRENT multi-Group
Beacon behavior and the dormant P1/H4.0d V2 seams.

CURRENT allows the same Beacon target to be a member of multiple Groups.
`addBeaconToGroup()` appends membership, and H2 consequently emits a distinct
root occurrence for each Group-scoped route. The scoped H2 occurrence key is
part of the deterministic `PlacementId`, so the pre-cutover materialization
retains exact route identity.

P1 Beacon COPY/LINK-to-Group currently emits only
`AddBeaconGroupMembership`. That is correct as semantic `PART_OF` behavior but
is insufficient as the whole future operation because it creates no concrete
appearance. Creating an arbitrary root LINK alone is also insufficient:
`PART_OF` is target-wide and cannot identify which same-target root belongs to
which Group.

Therefore arbitrary V2 duplicate roots must never be assigned to Groups by
list order, target order, first match or any other inferred ordering. H4.0d's
fail-closed behavior remains correct.

Before P2, H4.0e must introduce a lossless occurrence-specific Group
presentation provenance contract, keyed by concrete `PlacementId` or an
equivalent occurrence identity. This provenance is presentation metadata, not
hierarchy parentage. Group remains synthetic and canonical `PART_OF` remains
target-wide semantic membership.

The H4.0e contract must cover creation/linking, CUT/move/remove, duplicate
same-target appearances, persistence, merge/sync and restore. Missing or
malformed provenance must fail closed. P2 cannot activate while this gap
remains because occurrence-aware clipboard, duplicate lifecycle, synthetic
Group reconstruction and no-fallback V2-read gates would otherwise be
violated.
## 2026-09-20 - Hierarchy V2 H4.0e final census complete; P2 blocked on selective-import occurrence semantics

#### Decision

**SUPERSEDED by the later 2026-09-20 selective-hierarchy-import decision below.**
This entry records the pre-implementation blocker state and is retained as
decision history.

**H4.0e COMPLETE / CENSUS COMPLETE / P2 BLOCKED. Zero production hierarchy
authority transfer.**

The H4.0e production reader/writer/ingress census is complete enough to
classify the P2 authority activation boundary. No additional unknown production
hierarchy-authority seam remains in the audited surface.

The earlier occurrence-scoped Group provenance blocker is resolved by the
schema-v176 `PlacementId` keyed GroupScope side-stream together with H2
materialization, transport/restore, lifecycle coordination, corrected P1
semantics, strict scope validation/planning and the dormant fused Beacon
occurrence writer. Group remains synthetic presentation state and canonical
`PART_OF` remains target-wide semantic membership.

Every audited non-selective P2 gate item now has an explicit activation action.
Context, Workspace and Main Beacon structural writers must route structural
effects through H1 occurrence identity; the hierarchy screen and Core Level
must consume V2 occurrence structure; search/focus/breadcrumb navigation must
derive ancestry from an explicit V2 occurrence; target-only A6 consumers may
use only a deterministic one-way V2-to-target navigation projection; target
lifecycle uses the existing H1 lifecycle coordinators; normal merge/sync must
require coherent H1 plus GroupScope under `V2_AUTHORITY`; Restore remains the
finite compatibility boundary for supported legacy-to-H1 canonicalization.

The one remaining semantic/product blocker is selective import.

Current selective-project selection is target-oriented through
`selectedContextIds`. Unlike canonical BACKLOG selective import, which already
selects exact canonical placement ids, the hierarchy selection contract has no
`PlacementId` identity. `SnapshotBundleSelectiveImportFilter` also does not
explicitly select or clear `hierarchyPlacements` and
`hierarchyPlacementGroupScopes`, so its `source.copy(...)` may inherit the
entire source hierarchy while the result enters ordinary `NORMAL_MERGE`.

That is not safe under future `V2_AUTHORITY`. Duplicate appearances mean one
target id may correspond to multiple concrete hierarchy occurrences, so
target-only selection cannot by itself define which hierarchy occurrence is
being imported.

Before P2, one explicit product/semantic contract must therefore be chosen and
implemented:

1. preserve hierarchy-bearing selective import by adding occurrence-aware
   hierarchy selection and computing an exact H1 plus GroupScope dependency
   closure with required canonical targets and deterministic ancestry/child
   semantics; or
2. define selective import as explicitly non-hierarchy-bearing, strip both V2
   hierarchy streams and all V1 structural evidence capable of authoring
   GENERAL topology, and route that payload through a distinct fail-closed
   ingress contract.

Neither policy may reconstruct topology from Workspace/Context/MainBeacon
parent fields, first match, target order or list order. Partial H1/GroupScope
provenance, accidental full-source topology import and silent V1 fallback are
forbidden.

Across the 13-point P2 production gate, items 1-5 and 7-13 are
activation-defined but deliberately not activated. Gate 6 remains blocked by
this selective-import decision and implementation.

Canonical V1 remains the sole CURRENT production hierarchy authority,
`HierarchyPlacementAuthorityMode.CURRENT_PRE_CUTOVER` remains unchanged, and
P2 remains **NOT STARTED**.

## 2026-09-20 - Selective hierarchy import derives exact H1 occurrence closure without occurrence UI

#### Decision

**H4.0e COMPLETE / HOST VERIFIED. P2 READY / NOT STARTED. Zero production
hierarchy authority transfer.**

Selective project import remains target/feature-selection oriented. The user
does not select hierarchy occurrences and the import UI does not expose
`PlacementId`.

When source canonical H1 is absent, selective import preserves the existing
CURRENT compatibility behavior and emits no H1/GroupScope authority.

When source H1 is present, hierarchy selection is derived from source H1:

`selected targets -> matching source occurrences -> roots + descendants whose
exact parentPlacementId is retained`.

All valid selected-target occurrences are preserved. PRIMARY and LINK remain
distinct; duplicate LINK occurrences remain distinct; LINK-owned child
subtrees remain attached to their exact occurrence. A child cannot pull an
ancestor, become an inferred root, or be attached through target identity.

A selected Context contributes a hierarchy target only when the source proves
a live same-id canonical Workspace. A Context without such a Workspace remains
a valid product selection and creates no synthetic H1 occurrence.
Canonical-only/System Workspaces and same-id canonical retirement-authority
Workspaces remain legitimate targets without a live Context shell.

Root MANAGED_SUBJECT occurrences carry exact GroupScope keyed by `PlacementId`.
Group `PART_OF` and Beacon operational ownership remain semantic/operational
state and never define H1 parentage. Required canonical dependencies are
carried as the minimum validator-coherent envelope and compose with canonical
BACKLOG selective-import dependencies.

The filter clears inherited `hierarchyPlacements` and
`hierarchyPlacementGroupScopes` before deriving the exact closure. Source H1
present with no selected hierarchy targets emits explicit empty H1 and
GroupScope rather than inheriting source topology.

Selective import uses the dedicated
`MergeLocalDataSource.applySelectiveSnapshotBundle()` boundary. GroupScope
selective merge validates the exact incoming placement/scope delta while
preserving unrelated local scopes. Ordinary full-stream merge semantics remain
unchanged.

`LegacyHierarchyRestoreTranslator` is forbidden in selective import. Supported
legacy-to-H1 conversion remains finite Restore-only compatibility behavior.

Selective hierarchy must never be reconstructed from
Workspace/Context/MainBeacon parent fields, `ContextParentLink`, target order,
list order, first-match lookup, Group `PART_OF`, or operational-owner
association. Duplicate ids, missing parents/targets/scopes, one-sided
H1/GroupScope transport, malformed canonical dependencies or ambiguous
Beacon/Group mappings fail closed.

#### Consequence

The final selective-import blocker to P2 is closed without adding occurrence
selection to product UI and without changing CURRENT production hierarchy
authority.

Focused HOST verification is green for selective hierarchy,
Context/retirement, BACKLOG/execution-log, syncOff, merge/store,
ingress-policy and production compile gates. Static audit confirms production
remains `CURRENT_PRE_CUTOVER`, no dual-write/runtime rematerialization/fallback
exists, and the Restore translator remains Restore-only.

The next hierarchy unit is **P2 combined production hierarchy authority
activation**. P2 remains **NOT STARTED** until that coherent activation unit is
explicitly executed and verified.

## 2026-09-24 - Hierarchy V2 Group order is presentation metadata and P2 establishment is one-shot

Decision:

Under Canonical Hierarchy V2, `MainBeaconGroup.order` orders synthetic Group
presentation scopes only. It is not GENERAL structural hierarchy authority.

A Group reorder may reorder complete synthetic Group scopes in the rendered
presentation while leaving persisted H1 structure unchanged. H1 alone owns
occurrence parentage and structural root/sibling order. Group reorder must not
mutate `HierarchyPlacement`, GroupScope provenance, canonical `PART_OF`, Beacon
membership/parentage, parent links, target identity, or target lifecycle.

A V2 Group reorder is accepted only for the exact complete active canonical
Group identity set. Empty input with active Groups, partial sets, duplicates,
unknown identities, duplicate mappings, invalid canonical Group mappings, or
disagreement between canonical mappings and persisted Group presentation rows
fail closed before mutation. Legacy Beacon structural reorder remains forbidden
under V2 authority.

The P2 hierarchy establishment boundary is finite and one-shot. On first V2
startup, required canonical target prerequisites are established before CURRENT
V1 capture. CURRENT V1 capture, deterministic H2 materialization and creation
of the local `hierarchy_authority_activation_state` marker occur in one Room
transaction. Once the marker exists, later startup returns before reading
CURRENT V1; there is no post-cutover V1 -> V2 rematerialization or repair path.

The activation marker is local cutover state, not hierarchy topology and not
sync/backup payload. Restore replacement preserves it so an older backup cannot
re-enable CURRENT V1 capture after the hierarchy authority has been
established.

Consequence:

The former Group presentation-order blocker is closed. Synthetic presentation
order is permitted to differ from H1 structural order as long as the exact
persisted occurrence membership is preserved and structural APIs continue to
read H1.

The 2026-09-24 final pre-activation audit finds no unresolved semantic blocker
across the 13-point P2 production gate. Production nevertheless remains
`CURRENT_PRE_CUTOVER`; this decision records readiness and establishment
semantics, not an authority switch.

Focused hierarchy/Group tests, prod/exp Kotlin compile, and the full
`:app:testProdDebugUnitTest` gate are HOST green after the final regression
repair.

## 2026-09-25 - Hierarchy V2 P2 production authority is activated

Decision:

The production GENERAL hierarchy authority is `HierarchyPlacement` under
`HierarchyPlacementAuthorityMode.V2_AUTHORITY`.

The shared production authority seam now resolves V2 coherently across
structural readers, writers, lifecycle, occurrence-aware clipboard,
merge/sync/selective ingress, search/ancestry/focus/breadcrumb consumers and
startup establishment.

`CURRENT_PRE_CUTOVER` is no longer production hierarchy authority. It remains
only an explicit compatibility/test mode for bounded historical behavior and
the finite pre-activation establishment path.

There is no production hierarchy dual-write, no silent V2 -> V1 structural
fallback and no ongoing V1 -> V2 rematerialization. Supported old-backup
translation from legacy structural evidence to H1 is allowed only at the
Restore compatibility boundary.

The durable local activation marker prevents later startup or restore from
re-enabling V1 capture after establishment. Restore preserves that marker.

The complete 13-point P2 production gate is satisfied. Final HOST verification
is green for the full `:app:testProdDebugUnitTest` suite,
`:app:compileProdDebugKotlin`, and `:app:compileExpDebugKotlin`.

Consequence:

`HierarchyPlacement` is the sole GENERAL structural authority. Legacy
Workspace/Context/MainBeacon hierarchy fields and links may survive as bounded
compatibility, presentation, migration or historical data but cannot
independently rewrite canonical GENERAL topology.

H5 compatibility/composition retirement and H6 obsolete V1 hierarchy-storage
retirement remain separate future units. P2 activation does not authorize
unclassified destructive cleanup and does not complete the separate Context
Persistence Extinction epic.

## 2026-09-25 - H5.1 retires the dead CURRENT runtime hierarchy composition

Decision:

After P2 made `HierarchyPlacement` the sole production GENERAL structural
authority, the production hierarchy screen no longer retains a runtime
CURRENT/V2 read fork.

`ContextHierarchyScreenStateUseCase` now directly consumes the Canonical V2
read stack for hierarchy presentation and occurrence-native search.
`HierarchyReadAuthorityRouter` and the production
`OrientationHierarchyBuilder` were removed. The old production composition from
Workspace parent/order, `ContextParentLink`, Main Beacon parent/order and
`MainBeaconParentLink` is no longer reachable.

`OrientationHierarchyBuilder` remains only under `app/src/test` as a
characterization helper for pre-cutover/H2 and V2 parity tests. This does not
make it production compatibility machinery.

Boundaries preserved:

- `CanonicalHierarchyAuthorityActivator`;
- `CanonicalV1HierarchySnapshotReader`;
- `CanonicalV1HierarchySnapshotBuilder`;
- `CanonicalV1HierarchyMaterializer`;
- `LegacyHierarchyRestoreTranslator`;
- activation-marker semantics;
- legacy structural persistence fields/tables pending H6;
- Context compatibility/persistence retirement pending Epic A.

Verification:

Production references to `HierarchyReadAuthorityRouter` and
`OrientationHierarchyBuilder` are both zero. Targeted H5.1 hierarchy tests,
`:app:compileProdDebugKotlin`, and the full `:app:testProdDebugUnitTest` suite
are HOST green.

Consequence:

H5.1 is COMPLETE / HOST VERIFIED. H5 remains IN PROGRESS. The next hierarchy
unit should census remaining production-only authority checks before selecting
H5.2; it should not jump directly into H6 storage/schema retirement.

## 2026-09-26 - H5 closes and H6 retirement begins with a dependency census

Decision:

H5 compatibility/runtime retirement is COMPLETE / HOST VERIFIED. Production
has no V1 GENERAL runtime reader/writer authority, dual-write, runtime
V1 -> V2 synchronization, or V2 -> V1 fallback. The marker-gated finite
startup capture remains migration input, not runtime authority.
`HierarchyPlacement` remains the sole GENERAL structural authority.

H6 is CURRENT / IN PROGRESS, but physical retirement remains evidence-gated.
The first H6 unit classifies every surviving legacy structural field, table,
DAO, snapshot, translator and materializer before deletion. A legacy structure
is not removable merely because it no longer owns GENERAL topology.

The census establishes these separate responsibilities:

- marker-gated first-establishment capture/materialization is STARTUP, not a
  runtime V1 reader;
- old-backup hierarchy conversion is RESTORE-only;
- legacy parent/link fields still occur in SnapshotBundle, full backup, delta,
  merge and selective-import contracts;
- Workspace/MainBeacon parent/order state still has bootstrap, validation or
  presentation consumers;
- Context-backed storage remains coupled to the separate Epic A extinction
  program;
- Beacon Group membership and operational-owner relations are semantic, not
  GENERAL structural hierarchy.

Consequence:

No H6 table or column is deleted at this checkpoint. The first bounded slice
removes only zero-caller DAO/repository methods, V1 Workspace topology APIs and
the production-unused migration wrapper. Transport/Restore closure,
presentation/bootstrap decoupling, fresh-install/upgrade establishment, and
Epic A dependency closure must precede Room column/table/FK retirement.

The first Restore ownership follow-up consumes `ContextParentLink` and
`MainBeaconParentLink` only as bounded source evidence for deterministic H1.
Under production `V2_AUTHORITY`, the canonicalized bundle clears both link
collections before the atomic canonical writer runs, so Restore no longer
repopulates those legacy tables. This does not decide current backup/delta or
normal-merge retirement: SnapshotBundle version 2 spans both pre-H1 and H1
payload generations and has no negotiated hierarchy-generation signal. Those
transport changes require a separate supported-client/version decision.

The safe transport rollout order is consumer-first. Under production
`V2_AUTHORITY`, a normal or selective merge that has passed the coherent-H1
ingress guard does not persist redundant `ContextParentLink` or
`MainBeaconParentLink` rows. The explicit `CURRENT_PRE_CUTOVER` mode retains
the bounded historical ingestion contract. This narrows legacy persistence
without changing SnapshotBundle versioning, current producer emission, Restore
translation, startup establishment, or physical schema. The focused host gate
is green, so this sub-slice is COMPLETE / HOST VERIFIED.

The exact classification and dependency order are recorded in
`docs/architecture/orientation-workspace-refactor/H6-LEGACY-STRUCTURAL-STORAGE-AUDIT.md`.

Operational-owner clipboard findings remain separate: Context CUT operations
are not atomically fused with occurrence removal, and ordinary Workspace ->
Beacon routing still crosses a Context-FK-oriented DAO seam. Neither relation
is GENERAL hierarchy authority; both are tracked as operational-owner debt
rather than used to justify H6 storage retention or deletion.

## 2026-09-27 - Modern Android H1 producers omit legacy structural link collections

Decision:

For hierarchy transport inside SnapshotBundle V2, coherent presence of all
three H1 streams is the modern generation marker. Current Android full-backup
and delta producers leave `contextParentLinks` and `mainBeaconParentLinks`
empty and carry GENERAL topology only through H1. A new numeric SnapshotBundle
version is not required for this bounded omission because the existing
nullable H1 triplet already distinguishes pre-H1 Restore input from current
canonical payload.

The legacy link members remain in the wire model solely for bounded old-backup
Restore translation. Production V2 merge already ignores them after coherent
H1 validation; explicit `CURRENT_PRE_CUTOVER` compatibility/test mode may still
ingest them. The accepted Context Big Cut means the pre-H1 Context-based
Desktop protocol is not a supported modern hierarchy peer and does not require
continued Android dual emission.

Consequence:

This retires new Android production of the two legacy link collections without
deleting their snapshots, Restore translator, DAO storage, migrations, or
embedded Workspace/MainBeacon parent/order fields. Those remaining dependencies
continue through later evidence-gated H6 slices.

The first embedded-field census found two additional APIs with zero production
callers after P2/H5: target-id Workspace ancestry projection and V1
Workspace-parent-based subtree tombstoning. H6 removes both APIs and their
test-only contracts. This does not retire the embedded fields themselves:
marker-gated startup capture, old Restore, general presentation compatibility,
bootstrap validation and Main Beacon editing still provide concrete blockers.

## 2026-09-27 - V2 hierarchy Workspace presentation is topology-free

Decision:

Production V2 hierarchy admission, target resolution, screen metadata and
occurrence-native chooser projection use `CanonicalV2WorkspacePresentation`.
That DTO carries stable identity and display metadata only; it cannot carry
Workspace/Context parent or order values. H1 is the sole GENERAL topology and
sibling-order input.

The broader `ContextPresentation` remains unchanged for audited non-hierarchy
compatibility consumers. Where V2 presentation is adapted to the temporary
hierarchy-screen node shape, parent/order are explicitly absent rather than
copied from legacy Workspace metadata.

Consequence:

Legacy Workspace parent/order can no longer influence production V2 hierarchy
or chooser structure through a presentation DTO. This is not authorization to
drop the persisted fields: startup establishment, Restore, bootstrap and
non-hierarchy consumers remain separately classified H6 blockers.

## 2026-09-27 - Main Beacon editor topology is occurrence-native

Decision:

Under V2 authority, Core Level presentation and editing identify a Main Beacon
appearance by exact H1 `placementId`. Parent display/edit metadata comes from
that occurrence's `parentPlacementId` and parent presentation identity, not
from `MainBeacon.parentBeaconId` or `beacon_order`.

Existing-Beacon metadata saves validate that the editor still describes the
same occurrence and preserve embedded legacy parent/order values unchanged.
Moving an occurrence remains an H1 hierarchy command. When one Beacon target
has multiple appearances, target-only editor resolution fails closed unless a
specific placement is supplied.

Consequence:

Legacy Main Beacon parent/order cannot act as production V2 GENERAL topology
through the Core Level editor or presentation. The fields remain required by
finite startup/Restore/transport compatibility and are not yet removable.

## 2026-09-27 - Context Detail is target-level, not occurrence-structural

Decision:

Context Detail identifies one operational Workspace target. It does not claim
one H1 appearance and therefore must not expose GENERAL parent/order or infer
structural children from `ContextPresentation.parentId`.

Linked-target pickers remain occurrence-presented through the canonical V2
chooser projection while selecting stable target IDs. Backlog project-link read
models carry target metadata only. The owner screen does not automatically
hide a linked target because legacy/presentation metadata says it is a child.

Explicit `originContextId` is retained solely as navigation history for return
behavior; it is not structural parent authority.

Consequence:

Supporting occurrence-specific parent display or structural-child behavior in
Context Detail would require a separately accepted occurrence-aware navigation
contract. It may not fall back to Workspace/Context embedded topology.

## 2026-09-27 - Orphan Android Workspace Explorer is not an H6 hierarchy blocker

Decision:

The Android `SharedWorkspaceExplorerViewModel` and
`AndroidWorkspaceRepositoryAdapter` are removed after an exact repository-wide
caller census found no production route, composable, DI binding, or other
consumer. The adapter was reachable only from the orphan ViewModel and its
dedicated tests. Its projection of `ContextPresentation.parentId` therefore
cannot justify retaining Workspace embedded topology as Android runtime
authority.

This does not retire the cross-platform `SharedContextSummary.parentId` member
or Desktop snapshot/import/sync code. Those remain a separately bounded
compatibility/transport contract and require an explicit future Desktop
protocol decision before removal.

Consequence:

The next Android H6 embedded-field blockers are startup/bootstrap and Restore,
not Workspace Explorer. No persisted field, Room schema, shared wire member, or
Desktop implementation changes in this slice.

The same census found `ProjectOption.parentId` had producers but no production
reader. Picker hierarchy is already derived exclusively from canonical V2
chooser occurrences, so the target metadata DTO no longer carries parentage.
This does not affect selective-import legacy Context ancestry.

## 2026-09-28 - Runtime ContextPresentation does not carry topology

Decision:

`SystemWorkspacePresentationContextProjector` projects operational target
identity and display metadata only. It does not copy `Context.parentId/order`
or `Workspace.parentWorkspaceId/workspaceOrder` into production
`ContextPresentation`. Search ancestry is derived from the selected canonical
H1 occurrence rather than presentation metadata.

The `ContextPresentation.parentId/order` members remain temporarily only as
historical DTO/test-fixture shape and production projection emits `null` / `0`.
They are not a compatibility justification for persisted Workspace topology.

Consequence:

Android runtime presentation no longer blocks the embedded-field H6 frontier.
Physical Workspace fields remain blocked by startup/bootstrap, Restore,
transport and Epic A; this decision does not authorize schema removal.

## 2026-09-28 - V2 Restore consumes but does not repersist Workspace topology

Decision:

Supported old backups may carry `Workspace.parentWorkspaceId/workspaceOrder`
as finite pre-V2 structural evidence. `LegacyHierarchyRestoreTranslator`
continues to consume that evidence while deterministically building H1 or
checking parity with a native pre-v177 H1 graph.

After the translation succeeds under production `V2_AUTHORITY`, Restore
canonical output neutralizes Workspace embedded topology to `null` / `0`
before the shared canonical writer runs. Context/MainBeacon parent-link output
remains empty as before. Explicit `CURRENT_PRE_CUTOVER` compatibility mode is
unchanged.

Consequence:

Restoring an old hierarchy no longer reintroduces redundant Workspace topology
into the current database. The fields remain supported Restore/transport input
and are still used by first activation/bootstrap and Epic A, so this decision
does not authorize their physical or wire removal.

## 2026-09-28 - V2 ordinary Workspace bootstrap does not project Context topology

Decision:

When hierarchy authority is `V2_AUTHORITY`,
`CanonicalWorkspaceBootstrapper` bypasses the ordinary Context-derived
Workspace metadata/topology projection and its merge step. A surviving Context
row therefore cannot create, tombstone, reparent, reorder or rewrite a
Workspace during startup or a write-through refresh. Existing Workspace and H1
state remain authoritative and unchanged.

The projection algorithm remains available only under explicit
`CURRENT_PRE_CUTOVER` compatibility coverage. Canonical capability-instance
repair, explicit exact-System legacy capability ingress and bootstrap-state
accounting remain active responsibilities of the bootstrapper.

Consequence:

Ordinary production Workspace bootstrap no longer consumes embedded Context or
Workspace topology and is not an H6 physical-field blocker. Exact-System
materialization, marker-gated first activation, Restore/transport input,
selective import and Epic A remain separately classified blockers.

`WorkspaceDao.observeAll()` likewise no longer publishes legacy structural
ordering. Its active consumers require identity/invalidation data or apply
their own canonical presentation ordering, so the DAO uses stable Workspace id
ordering. The physical parent/order indexes remain schema-only pending an
explicit retirement slice.

## 2026-09-28 - Modern Android Workspace transport omits embedded topology

Decision:

Current Android full backup and Wi-Fi canonical delta project Workspace rows
through one shared transport normalization. Stable identity, lifecycle,
version, timestamps, provenance and metadata are preserved, while
`parentWorkspaceId` and `workspaceOrder` are emitted as `null` / `0`.
Canonical H1 is the sole GENERAL structural payload.

Historical non-neutral Workspace fields remain accepted at bounded
Restore/compatibility ingress. This producer decision does not remove the wire
members or change selective-import/reference validation yet.

Consequence:

New Android payloads no longer create fresh embedded Workspace topology debt.
Exact-System/first-activation startup, historical ingress,
selective-import/reference validation and Epic A remain H6 blockers.

## 2026-09-28 - Canonical selective import emits topology-free Workspace dependencies

Decision:

The canonical H1 selective-import closure remains occurrence-authoritative and
retains only exact Workspace dependency IDs. Neither hierarchy nor BACKLOG
selective dependency closure walks embedded Workspace parents. BACKLOG
capability/reference validation uses exact Workspace identity. Before emitting
the filtered current payload, all retained Workspace rows are projected through
the shared transport normalization: `parentWorkspaceId = null` and
`workspaceOrder = 0`.

Consequence:

Selective import cannot create new embedded Workspace topology debt. Exact H1
placements remain the sole GENERAL structural payload. This does not retire
historical source validation, exact-System/first-activation startup, other
capability/reference consumers, wire members, or physical Room columns.

## 2026-09-28 - Production V2 merge does not persist embedded Workspace topology

Decision:

After canonical V2 ingress has required coherent H1, `MergeLocalDataSourceImpl`
projects incoming Workspace rows through the shared topology-free transport
projection before canonical reference validation and persistence. Incoming
identity, metadata, lifecycle, provenance and freshness remain eligible under
the existing merge rules; `parentWorkspaceId` and `workspaceOrder` become
`null` / `0`.

Explicit `CURRENT_PRE_CUTOVER` mode retains its bounded historical behavior.

Consequence:

Older compatible payloads cannot repopulate embedded Workspace topology in a
production V2 database, and H1 remains the only GENERAL topology authority.
Historical Restore translation/validation, first activation, exact-System
initialization, wire members and physical Room columns remain separate H6
blockers.

## 2026-09-28 - Hierarchy activation marker v2 closes embedded Workspace topology

Decision:

Before the GENERAL hierarchy activation marker exists, exact-System Workspace
materialization may use factory parent/order only as bounded input to the first
H1 capture. The activation transaction materializes H1, neutralizes every
Workspace `parentWorkspaceId/workspaceOrder`, and writes activation marker v2
atomically.

An existing marker v1 already proves H1 authority. Its upgrade therefore only
neutralizes the obsolete Workspace fields and writes marker v2; it must never
recapture V1. Once any supported marker exists, exact-System materialization
must fail closed if an owner is missing or would require promotion instead of
recreating structural input.

Consequence:

Startup can establish a genuinely fresh database without System Context shells,
but it cannot preserve or recreate embedded Workspace topology after H1
activation. Historical Restore/migration input, Epic A and physical Room schema
remain separate H6 blockers.

## 2026-09-28 - Current V2 canonical reference validation is topology-neutral

Decision:

The Android canonical Orientation payload store receives an explicit hierarchy
epoch policy. Under production `V2_AUTHORITY`, Workspace references participate
in identity, binding and capability endpoint validation, but their embedded
`parentWorkspaceId` is not supplied to the shared V1 single-parent validator.
H1 has already validated and owns GENERAL topology.

Explicit `CURRENT_PRE_CUTOVER` compatibility continues to supply embedded
Workspace parentage to the shared validator. The shared/Desktop contract is not
changed by this Android boundary.

Consequence:

Generic current-V2 ingress validation no longer makes Workspace embedded
topology a production dependency. Pre-V2 Restore translation, frozen BACKLOG
migration accounting, schema-history migrations, Epic A, wire shape and Room
columns remain independently retained.

## 2026-09-28 - Remove the zero-caller Room BACKLOG dry-run adapter

Decision:

`BacklogMigrationDryRunAdapter` and its dedicated Room test are removed. The
old `FullBackupLocalDataSource.applySnapshotBundle` execution path that called
the adapter was already retired, and an exact repository census found no other
production caller or consumer of its report/issue types.

The shared `BacklogMigrationPlanner` is not removed. Restore canonicalization
uses it directly, and schema 161 -> 162 retains the frozen historical migration
contract and acceptance tests.

Consequence:

One dead Room reader of Workspace embedded parent evidence and legacy BACKLOG
tables is gone without weakening old-backup recovery or upgrade history.
Historical Restore translation/planning and immutable schema migrations remain
explicit H6 blockers rather than being mistaken for runtime authority.

## 2026-09-28 - Restore topology evidence never enters canonical Workspace state

Decision:

Pre-V2 Restore reads Workspace/Context parent and order only from the raw
source bundle. `LegacyHierarchyRestoreTranslator` receives that source
separately from the canonicalized bundle, and the frozen BACKLOG planner
receives an explicit transient Context-parent map. Workspaces synthesized by
`SnapshotRestoreCanonicalizerImpl` are topology-neutral from creation.

Consequence:

Restore can still construct exact H1 and fully account legacy structural
SUBLIST rows, but canonical Workspace state is no longer a temporary legacy
hierarchy carrier. Raw SnapshotBundle members and immutable schema-history
migrations remain classified compatibility input; this decision does not
authorize their physical removal or declare H6 complete.

## 2026-09-28 - Normal Merge never writes legacy hierarchy parent links

Decision:

`MergeLocalDataSourceImpl` no longer writes `ContextParentLink` or
`MainBeaconParentLink` rows in any hierarchy authority mode. The injected
`CURRENT_PRE_CUTOVER` mode remains available for separately classified
bootstrap and exact-System compatibility fixtures, but it is not a legacy
hierarchy transport writer. Pre-V2 hierarchy translation remains Restore-only.

Consequence:

Normal and selective Merge cannot recreate physical legacy parent-link state.
The two DAO bulk-insert methods now have test-fixture callers only, used to seed
the pre-marker database picture for first-activation characterization. Their
removal requires replacing that historical seeding seam; the tables and raw
Restore snapshot fields remain blocked and H6 is not complete.

## 2026-09-28 - Remove production DAO writers for legacy parent-link tables

Decision:

`ContextParentLinkDao.insertAll` and `MainBeaconDao.insertParentLinks` are
removed after the normal-Merge writer closure leaves them with zero production
callers. Tests that characterize marker-gated first activation or legacy
reader behavior seed physical rows through a narrowly scoped test-source SQL
fixture instead of preserving runtime DAO mutation APIs.

Consequence:

Current production code can read bounded historical parent-link evidence but
cannot author it through Room DAOs. This does not remove either table, the
marker-gated reader, Restore snapshot input, or immutable migration history;
those remain separately classified H6 blockers.

## 2026-09-28 - Remove test-only raw Context parent-link DAO inspection

Decision:

`ContextParentLinkDao.getAllRaw` is removed after an exact census finds only
test assertions. Physical retirement assertions now use the bounded
test-source historical-storage helper introduced for legacy row seeding.
`getActiveLinksOrdered` remains because the marker-gated V1 snapshot reader is
still a production first-establishment dependency.

The reader cannot yet be retired: migration 174 -> 175 creates H1 tables but
does not materialize them, and migration 177 -> 178 creates an empty activation
marker table without writing a marker.

Consequence:

No generic raw Context-link inspection remains in the production DAO surface,
while supported marker-less databases preserve their one-shot transactional
capture. Removing that capture stack requires a replacement H1 establishment
contract for fresh install and every supported upgrade; it is not authorized
by this slice.

## 2026-09-28 - Modern Android neutralizes embedded Main Beacon topology

Decision:

Current Android full backup, local/Wi-Fi delta and selective-import output
project every `MainBeaconSnapshot` with `parentBeaconId = null` and `order = 0`.
Production V2 merge applies the same projection before persistence. Restore may
read the raw pre-V2 values only while deriving H1, then removes them from its
canonical output. Beacon identity and semantic fields, Group order and Group
membership order are unchanged.

Consequence:

Embedded Beacon parent/order can no longer accumulate through modern Android
transport or current V2 merge. The fields remain in Room and SnapshotBundle for
bounded raw Restore input and marker-gated first activation, so this decision
does not authorize schema removal or declare H6 complete.

## 2026-09-28 - H6.E1 durable hierarchy establishment origin

**DECIDED / COMPLETE / HOST VERIFIED.**

Marker absence is no longer an ambiguous proxy for first-establishment source.
Schema 179 introduces local-only `hierarchy_establishment_origin` for GENERAL
with three states:

- `FRESH_NATIVE`
- `LEGACY_UPGRADE_REQUIRES_CAPTURE`
- `ESTABLISHED`

Migration 178 -> 179 performs lineage classification only. It does not inspect
Workspace/Context/MainBeacon topology and does not materialize H1. A supported
upgraded database without an activation marker is classified
`LEGACY_UPGRADE_REQUIRES_CAPTURE`; activation marker v1 or v2 classifies the
database `ESTABLISHED`.

A database created directly at the current schema does not execute 178 -> 179,
so the production Room creation callback explicitly seeds `FRESH_NATIVE`.
Restore preserves both the activation marker and establishment-origin metadata
as local control-plane state rather than SnapshotBundle data.

The current activation transaction remains the establishment executor for this
slice and atomically transitions origin to `ESTABLISHED`. This decision does
not retire `CanonicalV1HierarchySnapshotReader`; H6.E2-E5 must first introduce
a source-neutral H2 input and distinct fresh-native versus bounded
legacy-upgrade establishment sources without duplicating the deterministic H2
algorithm.

## 2026-09-28 - H6.E2 source-neutral H2 establishment input

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

The deterministic H2 occurrence engine has one source-neutral semantic input:
`CanonicalHierarchyEstablishmentInput`. It expresses canonical parent routes,
additional occurrence routes, stable source identities, operational-owner
projection and Group membership/scope evidence without making persisted V1
Workspace/MainBeacon/link storage names the shared builder contract.

`CanonicalV1HierarchySnapshotReader` remains the finite persisted-V1
establishment ingress adapter. `LegacyHierarchyRestoreTranslator` remains the
separate old-backup ingress boundary. Both feed the same builder; neither owns a
second occurrence/provenance or PlacementId algorithm.

The historical occurrence-key vocabulary and deterministic identity algorithm
are frozen. Exact tests preserve occurrence keys, target/parent placement
identity, PRIMARY/LINK classification, sibling order, source authority,
GroupScope and LinkedAppearance. A concrete GENERAL placement fingerprint for
`group:5:group/beacon:2:b1` is
`2207eda1-f439-59b4-bbe3-082ac84dafda`.

Consequence:

H6.E2 changes the semantic boundary only. It does not implement FRESH_NATIVE
hierarchy construction, does not switch activator source selection by
`hierarchy_establishment_origin`, does not retire
`CanonicalV1HierarchySnapshotReader`, does not change Restore compatibility and
does not change Room schema 179 or any migration. H6.E3 is the next unit and
must construct fresh-native evidence for this same source-neutral contract.

## 2026-09-28 - H6.E3 native fresh hierarchy establishment source

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

`FRESH_NATIVE` now has a read-only producer of
`CanonicalHierarchyEstablishmentInput`. Exact reserved System Workspace
identity and canonical ownership are validated from current-schema state;
factory parent relations come exclusively from
`SystemOperationalDefinitions.defaultParentId`. The source rejects missing or
malformed prerequisites and any unexpected pre-establishment ordinary
Workspace, Context, MainBeacon/Group membership, or existing H1 state.

The native source does not read embedded Workspace/Context/MainBeacon topology,
does not construct occurrence keys or PlacementIds, does not choose
PRIMARY/LINK, and does not write H1 or activation control-plane state. Those
semantics remain owned by the single H6.E2 builder/materializer.

Consequence:

Focused Room parity proves native fresh evidence and the historical fresh
factory detour produce exactly equal deterministic H2 snapshots, including
parentage, source authority, placement kind/order, GroupScope and
LinkedAppearance. Production activator source selection is intentionally
unchanged; `CanonicalV1HierarchySnapshotReader` remains active until H6.E4/E5.
Schema stays 179 and Restore behavior is unchanged.

## 2026-09-28 - Finite legacy hierarchy establishment requires explicit lineage authorization

Decision:

Persisted local V1 hierarchy may be read for first establishment only through
`CanonicalLegacyHierarchyEstablishmentSource`, and only when the durable
`hierarchy_establishment_origin` for GENERAL is exactly
`LEGACY_UPGRADE_REQUIRES_CAPTURE` and no hierarchy authority activation marker
exists.

`FRESH_NATIVE`, `ESTABLISHED`, missing or unknown origin, and any existing
activation marker must fail closed before physical V1 hierarchy evidence is
read. No topology heuristic may repair or infer origin.

The physical `CanonicalV1HierarchySnapshotReader` remains a bounded compatibility
reader and maps persisted V1 evidence into source-neutral
`CanonicalHierarchyEstablishmentInput`. The shared deterministic H2 builder
remains the sole owner of occurrence keys, PlacementIds, PRIMARY/LINK,
ordering, GroupScope and LinkedAppearance semantics.

H6.E4 does not change coordinator routing. `CanonicalHierarchyAuthorityActivator`
continues its existing direct reader path until H6.E5 performs the coordinated
origin-based source cutover. Restore-only legacy translation remains a separate
boundary.

Reason:

Durable origin classification must authorize legacy evidence explicitly so
marker-less fresh databases cannot accidentally treat persisted compatibility
shape as hierarchy authority, while supported upgraded databases retain one
finite exact-capture path.

Consequence:

H6.E5 may route `FRESH_NATIVE` to
`CanonicalFreshHierarchyEstablishmentSource` and
`LEGACY_UPGRADE_REQUIRES_CAPTURE` to
`CanonicalLegacyHierarchyEstablishmentSource` without introducing a second H2
semantic engine or reopening V1 after activation.

## 2026-09-29 - H6.E5 origin-aware establishment coordinator cutover

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

The activation marker has absolute precedence over establishment origin and
source selection. When a marker exists, the coordinator never enters either
establishment source. Marker v1 performs only the bounded embedded-Workspace
topology neutralization and marker-v2 upgrade; marker v2 is an establishment
no-op. Both converge local origin metadata to `ESTABLISHED` without recapture
or H1 rematerialization.

With no marker, durable origin selects exactly one source:

- `FRESH_NATIVE` -> `CanonicalFreshHierarchyEstablishmentSource`;
- `LEGACY_UPGRADE_REQUIRES_CAPTURE` ->
  `CanonicalLegacyHierarchyEstablishmentSource`;
- `ESTABLISHED`, missing or invalid origin -> fail closed.

Both legal inputs pass through the same
`CanonicalV1HierarchySnapshotBuilder` and
`CanonicalV1HierarchyMaterializer`. Materialization, embedded-Workspace
topology neutralization, marker v2 and origin `ESTABLISHED` commit in one Room
transaction. Any source/materialization failure rolls the transaction back and
does not create a successful activation marker.

Consequence:

`CanonicalHierarchyAuthorityActivator` no longer directly depends on
`CanonicalV1HierarchySnapshotReader`. Fresh/current installation no longer
performs the persisted-V1 hierarchy establishment detour. Supported legacy
upgrades still retain one finite durable-origin-authorized compatibility read
through `CanonicalLegacyHierarchyEstablishmentSource`; therefore this decision
does not claim that every runtime V1 read is gone. Restore/raw SnapshotBundle,
immutable migrations, schema 179 and Epic A remain unchanged. H6.E6 must census
post-cutover startup/local bridge references before any removal.

## 2026-09-29 - H6.E6a retires only proven zero-production-caller APIs

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

Post-cutover cleanup removes only APIs whose refreshed repository-wide census
proves zero production callers: the `CanonicalV1HierarchySnapshotReader`
snapshot convenience wrappers and resulting builder dependency, the unused
`ContextParentLinkDao` DI provider, and declaration-only MainBeacon embedded
parent/order mutators.

Reader tests now explicitly compose
`readEstablishmentInputInCurrentTransaction()` with the shared frozen H2
builder. This preserves the architectural boundary that the reader owns only
physical legacy evidence and the builder owns hierarchy semantics.

Consequence:

The finite origin-authorized legacy establishment bridge remains supported and
unchanged. `ContextParentLinkDao.getActiveLinksOrdered()`,
`MainBeaconDao.getAllParentLinksSync()`, raw Restore evidence, immutable
migrations, schema 179 and physical legacy storage remain. H6.E6b is the next
bounded slice and may retire exact-System embedded topology writes only for
`FRESH_NATIVE` establishment.

## 2026-09-29 - H6.E6b makes fresh System ownership topology-neutral

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

`SystemWorkspaceMaterializer` resolves marker/origin control-plane state at its
narrow ownership boundary. With no marker, `FRESH_NATIVE` creates exact-System
Workspace rows with `parentWorkspaceId = null` and `workspaceOrder = 0`;
factory structure remains in `SystemOperationalDefinitions` and is consumed by
`CanonicalFreshHierarchyEstablishmentSource`. The finite
`LEGACY_UPGRADE_REQUIRES_CAPTURE` branch preserves the historical embedded
factory/Context evidence needed by `CanonicalV1HierarchySnapshotReader`.
Marker presence takes precedence and cannot re-author embedded topology.

Consequence:

Fresh/current establishment has no intermediate V1 Workspace-topology write.
Missing, malformed or marker-less `ESTABLISHED` origin fails before System
ownership writes, and fresh origin cannot consume Context-era System evidence.
The shared H2 builder/materializer, Restore, `CURRENT_PRE_CUTOVER`, schema 179
and physical Workspace columns remain unchanged. H6.E6c is the next bounded
compatibility slice.

## 2026-09-29 - H6.E6c production runtime no longer selects CURRENT_PRE_CUTOVER

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

Production hierarchy runtime no longer carries a global authority selector or
compatibility shim between CURRENT_PRE_CUTOVER and V2. Normal runtime
repositories, merge, bootstrap and System materialization execute canonical
H1/V2 behavior directly.

Historical compatibility remains explicit and finite. In particular,
`LegacyHierarchyRestoreTranslator` may still consume raw pre-V2 Restore
evidence, and narrowly scoped historical tests may name the old epoch. Those
surfaces do not select production hierarchy authority.

Consequence:

There is no production runtime path that may re-enable legacy GENERAL topology
by choosing CURRENT_PRE_CUTOVER. This does not remove physical Workspace
parent/order columns, the finite origin-authorized legacy-establishment reader,
raw Restore input, or immutable migration history.

## 2026-09-29 - H6.E6d Workspace embedded topology is retired from current runtime

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

Current production Workspace hierarchy semantics are fully decoupled from
`Workspace.parentWorkspaceId` and `Workspace.workspaceOrder`.

`CanonicalWorkspaceRepository` treats a requested parent target only as the
semantic counterpart of an exact H1 parent occurrence and persists new
Workspace rows with `parentWorkspaceId = null` and `workspaceOrder = 0`.
Ordinary `CanonicalWorkspaceBootstrapper` has no Workspace parent/order
dependency. Production V2 merge normalizes incoming Workspace topology before
canonical persistence and validation.

`SystemWorkspaceMaterializer` keeps historical topology only in the finite
`LEGACY_COMPATIBILITY` establishment branch. `POST_ACTIVATION` validates
established canonical System ownership before any legacy evidence lookup, while
`FRESH_NATIVE_NEUTRAL` creates neutral Workspace rows and cannot consume
Context-era evidence.

The finite local legacy reader may still read persisted Workspace parent/order
only under `LEGACY_UPGRADE_REQUIRES_CAPTURE`. Raw pre-V2 Restore continues to
read historical Workspace topology directly from source input, derives H1, and
neutralizes canonical Workspace output. Activation retains
`WorkspaceDao.neutralizeEmbeddedTopology()` as the one-way storage-invariant
boundary.

Verification:

The final production census found no current-runtime Workspace topology
consumer, no target-only role-child API, and no production
`validateEmbeddedWorkspaceTopology = true`. Schema remains 179,
migration 178 -> 179 is unchanged, and `git diff --check` is clean. Focused
materializer verification and the broader Workspace/activation/legacy-
establishment/Restore HOST gate are green.

Consequence:

Physical Workspace parent/order columns are now historical compatibility
storage, not current runtime hierarchy state. They are not yet physically
removed. Remaining blockers are finite legacy-upgrade evidence, raw historical
Restore/transport shape, immutable migration history, Desktop/shared
compatibility and Epic A.

The next H6 slice should decouple the historical Workspace transport/Restore
DTO from Room `WorkspaceEntity`, allowing old-backup input to remain supported
without requiring current persistence shape to expose embedded topology.

## 2026-09-29 - H6.E6e historical Workspace transport is decoupled from Room persistence

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

`SnapshotBundle.workspaces` uses the dedicated `WorkspaceSnapshot` transport
contract rather than Room `WorkspaceEntity`.

The historical JSON keys `parentWorkspaceId` and `workspaceOrder` remain on
that transport DTO solely so supported raw pre-V2 Restore can deserialize old
payloads and reconstruct exact canonical H1 before persistence. Current Android
full backup, canonical sync, Wi-Fi delta and selective-import output emit those
fields as `null` / `0`. Canonical merge/payload persistence neutralizes incoming
Workspace topology before writing Room state.

Historical Workspace JSON that predates `provenance` / `sourceContextId`
remains supported. Gson may bypass Kotlin constructor defaults for absent
fields, so the transport projection explicitly normalizes that historical shape
to `CONTEXT_BACKED` with same-id `sourceContextId` before persistence.

Selective import derives hierarchy closure from canonical H1 and never walks
embedded Workspace parent chains.

Reason:

Raw backup compatibility and current Room persistence have different lifetimes.
Keeping the Room entity itself as the historical wire contract would force
obsolete hierarchy fields to remain coupled to current persistence even though
H1 is already the sole GENERAL structural authority.

Consequence:

Historical Restore compatibility can remain supported without making
`WorkspaceEntity` the old-backup schema. The finite local
`LEGACY_UPGRADE_REQUIRES_CAPTURE` reader is unchanged and may still consume
physical Workspace parent/order once under durable origin authorization.
Schema remains 179; migration 178 -> 179 and physical Workspace parent/order
columns/indexes are unchanged.

Physical removal is not authorized by E6e. It waits on explicit closure of the
finite supported-upgrade window, raw historical Restore compatibility,
immutable migration/cross-client constraints and the separately tracked Epic A
dependencies.

## 2026-09-29 - H6.E6f retains historical Workspace topology at the Restore boundary

**DECIDED / CENSUS COMPLETE / NO SAFE RETIREMENT.**

Decision:

Keep `WorkspaceSnapshot.parentWorkspaceId` and `workspaceOrder` as bounded raw
Restore input. `LegacyHierarchyRestoreTranslator` is their only production
structural reader. For a supported pre-H1 Workspace-era payload, the parent
field supplies canonical route evidence and the order field supplies
deterministic sibling ordering to the single shared H2 builder. Workspace
evidence takes precedence over same-id Context primary-route evidence;
`ContextParentLinkSnapshot` remains independent additional-appearance evidence.

A complete canonical H1/GroupScope/LinkedAppearance triplet is authoritative
and does not permit legacy Workspace topology to reinterpret it. A pre-v177 H1
payload without linked-appearance provenance may read the raw topology only to
recover that provenance after proving exact structural equality with native H1.
Conflicting evidence fails rather than rewriting H1.

The compatibility window is currently identified by payload shape, not a
numeric format cutoff. Neither `FullAppBackup.backupSchemaVersion` nor
`SnapshotBundle.version` selects a minimum supported hierarchy epoch, and
SnapshotBundle V2 contains both pre-H1 and current H1 generations. Therefore
wire-field deletion is not authorized until a separate backup-support decision
defines the retirement boundary.

Consequence:

Current Android full backup, canonical sync, Wi-Fi delta and selective-import
producers remain topology-neutral, and normal merge/persistence ignores and
neutralizes raw Workspace topology. Desktop/shared uses its separate
Context-shaped snapshot contract and is not a semantic reader of these exact
Workspace fields. The local origin-authorized legacy establishment reader,
Room columns, schema 179, migrations and Restore implementation are unchanged.

## 2026-09-29 - H6.E6g makes historical Restore support and malformed topology explicit

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

Do not invent a numeric historical-backup cutoff where the importer has none.
The supported hierarchy-generation predicate remains payload-shape based.

The Restore hierarchy generations are explicitly classified as follows:

1. **Pre-H1 legacy structural payload.** Legacy Workspace/Context/MainBeacon
   structural evidence may be translated through the single frozen H2 builder.
   For same-id Workspace/Context primary-route evidence, Workspace wins.
   Additional Context/Beacon parent-link rows remain additional-route evidence.
2. **Native H1 without linked-appearance provenance.** Native H1 remains the
   authority. Legacy evidence may be consulted only to recover missing sparse
   provenance, and only after exact structural equality with reconstructed H1.
   Equality includes sibling order. Divergence is rejected.
3. **Complete native H1 + GroupScope + LinkedAppearance.** The canonical triplet
   is authoritative. Legacy Workspace topology is consumed/neutralized but may
   not reinterpret canonical hierarchy.
4. **Desktop import.** Desktop continues to use its separate Context-shaped
   snapshot/import contract. It is not a semantic owner of the Android
   `WorkspaceSnapshot.parentWorkspaceId/workspaceOrder` compatibility fields.

Malformed historical topology is not described by one blanket fail-closed rule.
The compatibility vocabulary is:

- `MUST_REJECT`: duplicate Workspace/Context/source-mapping identities,
  ambiguous PRIMARY evidence, invalid canonical H1, or pre-v177
  native-vs-reconstructed structural divergence;
- `MAY_PROMOTE_TO_ROOT`: a missing or deleted historical canonical parent;
- `MAY_NORMALIZE`: sparse, negative or duplicate legacy sibling order through
  deterministic sorting followed by dense canonical sibling ordering;
- `MAY_DROP_LEGACY_EVIDENCE`: self/unresolvable additional routes and malformed
  route evidence that cannot establish non-ambiguous authority.

The current frozen builder behavior for a closed/rootless Workspace primary
parent cycle is now characterized: Restore does not invent a PRIMARY occurrence
to repair the cycle. This is compatibility behavior, not a new repair policy.

Verification:

Three focused historical Restore characterization cases are HOST green:

- missing Workspace parent projects deterministically as a root;
- a closed Workspace parent cycle does not invent PRIMARY authority;
- negative/duplicate/sparse raw Workspace order deterministically produces
  dense sibling order independent of source-list ordering.

The same HOST run passed production Kotlin compilation and unit-test
compilation after repairing stale explicit-authority arguments in existing
policy/Restore call sites. `git diff --check` is clean.

Consequence:

H6.E6g changes the explicit contract and regression coverage, not production
Restore semantics. Current Android producers remain topology-neutral. The
finite local `LEGACY_UPGRADE_REQUIRES_CAPTURE` path, raw historical Restore,
Room schema 179, migration history and physical Workspace parent/order storage
remain intact.

`WorkspaceSnapshot.parentWorkspaceId` and `workspaceOrder` cannot be retired
while the currently supported shape-based pre-H1 and pre-v177 compatibility
generations remain accepted. Any future narrowing of that support window is a
separate product decision and must be explicit before wire or schema removal.

## 2026-09-29 - H6.E6h separates MainBeacon historical topology from current ordering

**DECIDED / COMPLETE / HOST VERIFIED.**

Treat `MainBeacon.parentBeaconId` and `MainBeaconParentLink` as bounded
historical GENERAL-hierarchy evidence, but retain `beacon_order` as current
local Beacon collection ordering. Do not infer that all three share one
retirement lifetime.

The local parent-link table remains readable only by the origin-authorized
finite establishment source. The raw `MainBeaconParentLinkSnapshot` collection
remains independently accepted by Restore. Current backup/delta/selective
producers emit no parent links and neutralize embedded Beacon topology; normal
V2 merge persists neutral values. Because these contracts are separate, generic
`MainBeaconParentLink` entity/snapshot conversion is not a current production
API and is removed.

Complete canonical H1 remains authoritative. Pre-H1 Beacon parent/order and
additional-link evidence is consumed by the shared frozen H2 builder; pre-v177
linked-provenance recovery remains exact-parity gated. Missing historical
parents may produce root LINK projection without inventing PRIMARY authority,
closed parent cycles produce no occurrences, and anomalous raw order is
deterministically sorted and densified. Duplicate source identity, missing
canonical target/mapping, ambiguous PRIMARY evidence, invalid H1 and parity
divergence remain rejection cases.

No MainBeacon physical field/table is removed. Group order, Group membership
and operational-owner relations remain semantic and are unaffected. The next
bounded cleanup is atomic post-establishment neutralization of embedded Beacon
parents and local parent-link rows; `beacon_order`, raw Restore evidence, the
finite pre-marker reader, immutable migrations and schema 179 remain.

## 2026-09-29 - H6.E6i activation marker v3 proves Beacon-neutral established storage

**DECIDED / COMPLETE / HOST VERIFIED.**

Activation marker versions are storage-invariant generations:

- v1 proves H1 authority establishment;
- v2 additionally proves Workspace embedded topology neutralization;
- v3 additionally proves every local MainBeacon embedded parent is null and
  `main_beacon_parent_links` is empty, while preserving `beacon_order`.

An existing v1 or v2 marker authorizes only transactional invariant convergence,
never establishment-source capture. The activator bulk-neutralizes Workspace
and MainBeacon embedded topology, clears local Beacon parent-link rows, upgrades
the marker to v3 and converges origin to `ESTABLISHED` in one transaction. A v3
marker is the cheap established fast path.

For marker-less legacy establishment, the finite reader consumes MainBeacon
parent/order/link evidence before H2 materialization. Only after successful H1
materialization does the same transaction neutralize the historical storage and
write marker v3 plus `ESTABLISHED`. A failure during link clearing rolls back H1,
Workspace/Beacon neutralization, marker and origin changes. Fresh validation
remains strict and is not replaced by scrubbing.

This decision changes local post-establishment storage only. Raw
`MainBeaconSnapshot` / `MainBeaconParentLinkSnapshot` Restore evidence remains
supported, unestablished legacy databases can still be captured, `beacon_order`
and Group/owner semantics remain current, schema remains 179, and no historical
migration changes.

## 2026-09-29 - H6.E6j retires established-runtime Beacon raw-parent seams

**DECIDED / COMPLETE / HOST VERIFIED.**

After marker v3, established runtime must not read or preserve
`MainBeacon.parentBeaconId`.

Core Level presentation/editor parent identity comes only from the exact H1
occurrence. Metadata save always persists `parentBeaconId = null`. Repository
metadata update requires both stored and incoming embedded parent state to be
null; stale physical topology fails closed instead of being preserved.

Nested V2 create still accepts `parentBeaconId` only together with exact
`parentPlacementId` to validate that the selected H1 parent occurrence resolves
to the intended Beacon target. The stored Beacon row remains neutral.

Focused `MainBeaconV2CreateRoomTest`,
`CoreLevelV2EditorOccurrenceTest`, and `:app:compileExpLocalKotlin` are HOST
green. A Room regression directly injects stale `parent_beacon_id` and proves
metadata update rejects without changing Beacon or H1.

Production raw-parent reads now remain only in the finite pre-marker legacy
establishment reader and raw historical Restore translator. Schema remains 179.

## 2026-09-30 - H6.E6k-B1 adds an explicit hierarchy transport generation marker

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

`SnapshotBundle` owns a nullable hierarchy-specific wire marker,
`hierarchyFormatVersion`. It is independent of `SnapshotBundle.version`,
`FullAppBackup.backupSchemaVersion`, Room schema version and the local hierarchy
activation-marker version.

`CURRENT_HIERARCHY_FORMAT_VERSION = 1` means the payload carries the complete
canonical hierarchy transport generation:

- `hierarchyPlacements`;
- `hierarchyPlacementGroupScopes`;
- `hierarchyPlacementLinkedAppearances`.

All three members must be present, including authoritative empty collections.
An explicit current marker with any missing stream is invalid. Any unknown
explicit hierarchy-format version fails closed.

Marker absence preserves the existing historical shape-based compatibility
contract. Marker-less pre-H1, partial-provenance H1 and complete-H1 historical
payloads continue through the H6.E6g Restore rules. B1 therefore introduces no
backup-retention cutoff and does not retrofit old payloads with synthetic
explicit versions.

Current canonical producers emit the marker only when they carry the complete
hierarchy generation. Full backup emits version 1. A hierarchy-bearing
canonical Wi-Fi delta emits version 1 together with all three streams.
Partial deltas that do not carry hierarchy remain marker-less. Selective import
validates any explicit source marker, clears it while exact closure is rebuilt,
and preserves it only when the resulting payload still contains the complete
triplet.

Restore and normal merge validate the explicit hierarchy format before any
historical compatibility interpretation. Therefore an explicit-current payload
cannot be silently repaired from raw Workspace/Context/MainBeacon topology, and
a future explicit hierarchy generation cannot accidentally enter the legacy
reconstruction path.

Consequence:

The earlier convention that complete H1-triplet presence alone identified the
current transport generation is historical pre-B1 behavior. Payload shape still
controls compatibility routing only when `hierarchyFormatVersion` is absent.

This decision does not remove raw historical topology members, does not retire
`LegacyHierarchyRestoreTranslator`, does not change Room schema 179 or migration
178 -> 179, does not change activation marker v3, and does not close the finite
`LEGACY_UPGRADE_REQUIRES_CAPTURE` local-upgrade path.

H6.E6k-B2 separately owns the product support lifetime of marker-less
historical backups. H6.E6k-L separately owns local direct-upgrade-window
closure.

## 2026-09-30 - H6.E6k-B2 adopts staged retirement for historical hierarchy backups

**DECIDED / IMPLEMENTED / HOST VERIFIED.**

Decision:

ForwardApp adopts staged retirement for marker-less historical hierarchy
backup generations.

The long-term supported hierarchy-backup universe is:

- `CURRENT_CANONICAL`: explicit `hierarchyFormatVersion = 1` plus complete
  H1 + GroupScope + LinkedAppearance;
- `HISTORICAL_CANONICAL`: marker-less but complete
  H1 + GroupScope + LinkedAppearance.

The transitional compatibility universe is:

- `LEGACY_PRE_H1`;
- `LEGACY_EARLY_H1` (H1 present, GroupScope absent);
- `LEGACY_PRE_V177` (H1 + GroupScope present, LinkedAppearance absent).

These A/B/C generations remain supported Restore inputs today but are
deprecated compatibility formats. H6.E6k-B2 does not reject them and does not
change their H6.E6g reconstruction, normalization, parity, or malformed-input
semantics.

Their eventual retirement is not automatic. Removal requires a separate
explicitly recorded compatibility-window closure decision. No cutoff may be
inferred from `SnapshotBundle.version`, `FullAppBackup.backupSchemaVersion`,
Room schema version, or merely from the existence of H6.E6k-B1.

D remains supported historical canonical at this H6 boundary. Marker absence
alone is not a deprecation signal when the complete canonical triplet is
present.

The migration bridge is:

A/B/C backup
-> current compatibility Restore
-> canonical current database
-> next full backup emits `hierarchyFormatVersion = 1`
   plus H1 + GroupScope + LinkedAppearance.

H6.E6k-B2a encodes this decision in one pure
`HierarchyBackupGeneration` classifier. `SnapshotRestoreCanonicalizerImpl`
classifies once at ingress and passes the classification to
`LegacyHierarchyRestoreTranslator`.

Explicit malformed current payloads and unsupported future explicit hierarchy
versions remain fail-closed under the H6.E6k-B1 contract.

A real Room acceptance characterization proves the legacy-to-current-export
bridge. Focused generation-classification, historical Restore, Room acceptance,
and `:app:compileExpLocalKotlin` verification are HOST green.

B2a does not create a new user-facing warning framework. The current import API
has no structured non-fatal compatibility-warning result channel, so
deprecation is represented machine-readably by the classifier and durably
documented. A user-facing warning may be added separately if a suitable
result/UX channel is introduced.

This decision removes no historical raw fields and does not retire
`LegacyHierarchyRestoreTranslator`. It does not modify schema 179, migration
178 -> 179, activation marker v3, or the finite
`LEGACY_UPGRADE_REQUIRES_CAPTURE` local-upgrade path.

H6.E6k-L remains a separate open product/engineering boundary and is the next
recommended H6 task.

## 2026-09-30 - H6 targets migration-time establishment before physical hierarchy cleanup

**DECIDED / FEASIBILITY PROVEN / NOT YET IMPLEMENTED.**

H6 physical cleanup must not silently reduce the currently proven continuous
direct-upgrade capability from schema 100. The preferred architectural target
is migration-time establishment at a future migration boundary after the
existing chain has converged every source database to the schema-179
compatibility shape.

Migration code will not implement hierarchy semantics in SQL. A migration
evidence adapter will produce `CanonicalHierarchyEstablishmentInput`; the same
`CanonicalV1HierarchySnapshotBuilder` used at runtime remains the sole owner of
occurrence keys, deterministic PlacementIds, PRIMARY/LINK choice, sibling
order, GroupScope and LinkedAppearance semantics. A separate migration
persistence adapter may own SQL reads, validation, writes, topology
neutralization and activation-state transition only.

This target requires explicit migration-safe prerequisite convergence because
Room migrations finish before `Application.onCreate()`: exact System Workspace
ownership and MainBeacon/MainBeaconGroup canonical ManagedSubject/CUT_OVER
mappings cannot be assumed to have been produced by runtime bootstrap. It also
requires a separate native branch for a marker-less `FRESH_NATIVE` schema-179
database that upgrades before its first successful startup establishment.

L2 bridge-release adoption may be operationally useful but is not a correctness
boundary. If the migration-time adapters cannot preserve exact parity safely,
the project must return for an explicit support-floor decision rather than
silently choosing a destructive cutoff. L3a registers no migration and leaves
schema 179, historical Restore, Epic A and physical legacy storage unchanged.

## 2026-09-30 - H6 migration-time establishment prototype proves exact runtime parity

**ACCEPTED AS PROTOTYPE EVIDENCE / NOT YET A REGISTERED MIGRATION.**

H6.E6k-L3b proves that migration-time establishment can preserve the currently
proven direct-upgrade capability without a second hierarchy semantics engine.
A non-registered `SupportSQLiteDatabase` prototype converges exact-System and
MainBeacon/Group canonical targets, emits source-neutral establishment input,
invokes the same `CanonicalV1HierarchySnapshotBuilder`, persists the canonical
triplet, neutralizes legacy topology, and records marker v3 plus `ESTABLISHED`.

Exact comparison against the runtime path is green for an exported schema-150
skipped-release fixture, a richer schema-178 hierarchy fixture and a
marker-less fresh schema-179 fixture. The comparison includes deterministic
PlacementIds, parentage, PRIMARY/LINK, order, GroupScope, LinkedAppearance,
CUT_OVER mappings, control-plane state and topology neutralization. The
prototype also proves pristine/exact-rerun/divergence behavior and transaction
rollback after canonical writes and after topology neutralization.

This evidence authorizes a separate production migration design/review slice;
it does not itself authorize schema 180, register a migration or drop physical
legacy storage.

## 2026-09-30 - H6.E6k-L3c promotes migration-time establishment into a dormant production kernel

**DECIDED / COMPLETE / HOST VERIFIED.**

Decision:

Promote the successful H6.E6k-L3b migration prototype into one production
migration-time hierarchy establishment kernel, but do not register a Room
migration yet.

The production architecture is:

`CanonicalHierarchyMigrationEstablisher`
-> `CanonicalHierarchyMigrationPrerequisiteAdapter`
-> `CanonicalHierarchyMigrationEvidenceReader`
-> `CanonicalV1HierarchySnapshotBuilder`
-> `CanonicalHierarchyMigrationPersistenceAdapter`.

The existing `CanonicalV1HierarchySnapshotBuilder` remains the sole hierarchy
semantic engine. Migration code owns only schema-179 prerequisite convergence,
raw evidence adaptation, persistence, validation, topology neutralization and
control-plane writes. Shared snapshot/materialization validation is reused.

The former duplicate test-only prototype implementation is removed. Tests now
exercise the production components directly.

Exact HOST parity proves the production kernel against the current runtime
establishment path for:

- exported schema 150 after skipped-release convergence to schema 179;
- a rich schema-178 fixture with Workspace routes, Beacon routes, Group
  provenance, operational ownership and nontrivial ordering;
- direct migration-reader equality with runtime legacy-source evidence;
- marker-less `FRESH_NATIVE`;
- marker v1 invariant convergence to v3 without source recapture;
- marker v2 invariant convergence to v3 without source recapture;
- marker v3 inert rerun;
- exact canonical rerun;
- structurally divergent H1 rejection;
- rollback after H1 persistence and after topology neutralization.

The production kernel has no runtime caller and no registered migration caller.
Schema remains 179. No `MIGRATION_179_180` is created by L3c.

Physical Room classification after a future successful kernel execution:

- `Workspace.parentWorkspaceId`: drop candidate;
- `Workspace.workspaceOrder`: drop candidate;
- `context_parent_links`: drop candidate after capture;
- `MainBeacon.parent_beacon_id`: drop candidate;
- `main_beacon_parent_links`: drop candidate after capture;
- `Context.parentId` / `goal_order`: keep, blocked by Epic A;
- `MainBeacon.beacon_order`: keep as current flat-list/create ordering.

Historical Snapshot/backup fields have a different lifetime from current Room
storage. B2 continues to govern A/B/C/D/CURRENT wire compatibility; physical
Room retirement does not itself retire historical DTO members.

The future registered migration must execute the production establishment
kernel against the converged schema-179 compatibility shape before any physical
drop, require marker-v3 and `ESTABLISHED`, then perform the explicitly reviewed
table rebuild/drop sequence inside Room's migration transaction.

The L3d acceptance matrix includes schema 150, schema 178, marker-less legacy
179, marker-less fresh 179, marker v1, v2 and v3, corrupt/missing origins,
divergent H1, invalid targets and injected rollback failures.

Schema 100 remains only the lowest proven continuous registered migration floor.
Schema 150 remains the oldest exported representative data-parity fixture.
L3c does not claim schema-100 data parity without a representative fixture.

Consequence:

H6.E6k-L is not yet complete. H6.E6k-L3d is the next bounded task and owns the
real future Room migration plus physical cleanup verification.

## 2026-10-01 - H6.E6k-L3d registers schema 180 and retires proven local hierarchy storage

**DECIDED / COMPLETE / HOST VERIFIED / REAL HISTORICAL DB VERIFIED / LIVE UI
SMOKE VERIFIED.**

Decision:

Register `MIGRATION_179_180` and move current Room schema to 180.

The migration executes the existing production migration-time establishment
kernel against the converged schema-179 compatibility shape before any
destructive hierarchy cleanup. It requires activation marker v3 plus
`ESTABLISHED`, then performs only the physical retirement set previously
authorized by L3c.

Schema 180 removes:

- `Workspace.parentWorkspaceId`;
- `Workspace.workspaceOrder`;
- their parent/order indexes;
- `context_parent_links`;
- `MainBeacon.parent_beacon_id`;
- `main_beacon_parent_links`.

Schema 180 retains:

- `MainBeacon.beacon_order` as current flat-list/create ordering;
- `Context.parentId` / `goal_order` under Epic A;
- historical Snapshot/backup DTO compatibility under B2;
- immutable historical migration definitions.

The migration continues to reuse the frozen shared H2 builder through
`CanonicalHierarchyMigrationEstablisher`; no second hierarchy semantics engine
is introduced.

Physical cleanup does not impose a bridge-release requirement and does not
silently reduce the proven continuous registered upgrade path.

Acceptance includes the L3c automated migration/parity/rollback matrix plus a
real-device historical proof.

The immutable schema-178 production database was restored byte-for-byte and
migrated through 178 -> 180. Synchronous Canonical Orientation bootstrap
completed with materialized=0, compared=4348 and issues=0. The process remained
alive. SQLite quick_check returned ok, foreign_key_check reported zero
violations, the retired physical storage was absent, and `beacon_order` was
preserved.

Manual live application smoke was fully green.

Consequence:

The Workspace/MainBeacon physical hierarchy-storage retirement boundary is
closed.

At this L3d checkpoint H6 itself remained in progress. Deprecated A/B/C historical Restore support,
historical DTO/test compatibility, Desktop/shared cross-client contracts and
Epic A Context persistence retain independent lifetimes and require explicit
future decisions or implementation slices.

## 2026-10-01 - H6.E7 separates post-L3d compatibility ownership

**CENSUS COMPLETE / DECISION REQUIRED FOR H6 CLOSURE.**

Schema-180 runtime contains no semantic reader or writer for the physically
retired Workspace/MainBeacon hierarchy fields or local parent-link tables.
Schema-179 names in current production source are owned by the registered
179 -> 180 migration and immutable upgrade history. The old runtime
`CanonicalLegacyHierarchyEstablishmentSource` and
`CanonicalV1HierarchySnapshotReader` are absent; migration-time establishment
is the sole local historical-capture owner.

Historical wire compatibility is classified separately. B2 generations A/B/C
remain supported deprecated Restore inputs; D and CURRENT remain canonical.
Desktop/shared `parentId` is a cross-client Context contract, Android Context
parent/order is Epic A persistence, and MainBeacon/Group ordering remains
current semantic state. None is evidence of surviving V1 GENERAL runtime
authority.

Decision consequence:

H6 is not complete under the current roadmap. A separate accepted decision must
either retire A/B/C or state that this explicit B2 compatibility promise may
outlive H6. That policy decision does not reopen schema 180, L3d, or the proven
direct-upgrade path. Census-proven dead test/runtime-mode scaffolding may be
removed in a bounded E7a cleanup independently.

## 2026-10-01 - B2 historical Restore compatibility may outlive H6

**DECIDED; H6.E7a COMPLETE / HOST VERIFIED.**

Deprecated B2 generations A/B/C remain supported historical Restore inputs and
do not block H6 closure. Their eventual retirement requires a separate explicit
compatibility-window decision. D remains long-term historical canonical and
CURRENT remains strict marker-1 canonical.

This decision does not reopen schema 180, `MIGRATION_179_180`, migration-time
establishment, or physical Workspace/MainBeacon retirement. Desktop/shared
Context contracts, Epic A Context persistence, immutable migration history and
current Beacon/Group ordering retain independent ownership.

H6.E7a removes only census-proven dead scaffolding: removed-table Room link
entities and entity/snapshot mappers, stale selective-import local-link output,
and the unselectable `CURRENT_PRE_CUTOVER` production authority selector.
Historical link snapshots and B2 Restore behavior remain supported. The next
H6 step is a final closure checkpoint, not another implementation slice.

## 2026-10-01 - H6 Canonical Hierarchy physical and compatibility migration is closed

**DECIDED / COMPLETE / HOST VERIFIED / DURABLE.**

H6 is complete in its defined Android GENERAL hierarchy scope. Canonical H1 is
the sole runtime structural read/write authority. Schema 180 contains no
Workspace embedded parent/order, MainBeacon embedded parent, or local
Context/MainBeacon parent-link tables. Supported skipped-release databases
establish/converge H1 inside `MIGRATION_179_180` before physical retirement.

The final census found no runtime V1 selector, V1 fallback/rematerialization,
legacy local reader/source, unknown owner, or unowned H6 residue. Remaining
legacy-looking surfaces have explicit owners:

- migration-time establishment and old SQL are migration/immutable history;
- A/B/C are supported deprecated B2 Restore inputs and may outlive H6;
- D and CURRENT remain canonical backup generations;
- Desktop/shared Context parent contracts are cross-client responsibility;
- Context persistence belongs to Epic A;
- Beacon/Group ordering and operational-owner associations remain current
  non-GENERAL semantics.

This closure does not retire historical backup formats, migrate Desktop
hierarchy, complete Epic A, delete immutable migrations, or remove current
non-hierarchy ordering. The next project frontier is Epic A Step 12D, not an H7
or a reopening of schema 180.

## 2026-10-02 - Canonical architecture evolution proceeds in parallel with Context extinction

**DECIDED.**

Adopt `docs/architecture/CANONICAL-ARCHITECTURE-VISION.md` as the durable
strategic north star for the purpose and future evolution of Canonical V1,
Canonical Hierarchy V2, and their product/UI realization.

The Canonical V1 refactor is not interpreted merely as preparation for deleting
Context persistence. Its durable purpose is to separate semantic identity,
operational ownership, structural placement, semantic relation,
planning/commitment, execution/evidence, and presentation so that one technical
container does not become authority for all meanings again.

Terminology is explicit:

- the **canonical semantic graph** is the semantic world of accepted
  `ManagedSubject` identities, currently Orientation and Aspect, plus their
  semantic relations, Aspect taxonomy, and Orientation-to-Aspect membership;
- `WorkspaceBinding` is a separate operational-to-semantic binding world;
- `HierarchyPlacement` is the independent structural/visual occurrence world;
- planning/commitment and execution/evidence remain independently owned domain
  concepts.

The following semantic targets are now accepted:

    OrientationKind.PROJECT
        bounded completable undertaking

    OrientationKind.QUEST
        reusable strategic transformation or challenge

    OrientationKind.THEME
        reusable thematic focus

`QUEST` is not owned by Strategic Arc and `THEME` is not owned by Day.

The accepted planning-scope direction is:

    PlanningScope(kind = DAY)
    PlanningScope(kind = TACTICAL_CYCLE)
    PlanningScope(kind = STRATEGIC_ARC)

These scopes are planning containers, not semantic parents and not
`OrientationKind` values.

Mission, Priority, Focus, and similar scope-local concepts are planning roles.
An Orientation may play such a role without changing semantic identity or
semantic kind.

ForwardApp should provide the standard product operation:

    Transform orientation to...

This reclassifies the same Orientation identity between compatible semantic
kinds. Independently owned canonical relationships, bindings, placements,
planning commitments, history, and provenance are preserved unless an explicit
kind-specific rule requires otherwise.

Current implementation vocabulary `DAY_THEME` and `ARC_QUEST` is treated as
migration evidence toward canonical `THEME` and `QUEST`. This decision does not
silently rewrite persisted schema or wire formats.

The leading Canonical V3 direction is the shared planning / commitment layer:

    PlanningScope
        kind = DAY | TACTICAL_CYCLE | STRATEGIC_ARC

    PlanningCommitment
        scopeId
        orientationId
        role
        order
        priority
        status
        planning metadata

This decision accepts that architectural direction but does not yet declare the
concrete Canonical V3 persistence, lifecycle, transport, migration, or
cross-client contract.

It also does not add a universal relationship table or write API or a new
ManagedSubject subtype.

Before the concrete Canonical V3 planning contract is declared, execute the
evidence-based global census defined in
`docs/architecture/CANONICAL-MODEL-CENSUS.md`.

The census must distinguish:

- implemented canonical capability;
- canonical backend capability not yet productized;
- partial or domain-specific capability;
- compatibility bridges;
- legacy-only surfaces;
- genuinely missing capability;
- unresolved product or architecture decisions.

ForwardApp now has three coordinated strategic tracks:

1. Epic A legacy / Context extinction;
2. canonical architecture evolution beyond the current V1 + V2 foundations;
3. canonical productization and UI/UX.

These tracks are not globally serialized. Architecture or product work may use
already-authoritative canonical V1/V2 foundations while unrelated Context
compatibility remains, provided the slice has explicit ownership, lifecycle,
transport where relevant, authority, and verification boundaries and does not
introduce new legacy authority.

Project semantic identity, Quest semantic identity, Theme semantic identity,
and the Day / Tactical Cycle / Strategic Arc planning-scope direction are no
longer open census questions.

The census instead determines their current implementation mapping, migration
boundaries, specialized planning-store ownership, shared PlanningScope /
PlanningCommitment boundary, relation metadata, common relationship read
projections, and derived relationship context.

The accepted sequence is recorded in `docs/project/ROADMAP.md`.

## 2026-10-02 — Global Canonical Model Census accepted

The evidence-based census in
`docs/architecture/CANONICAL-MODEL-CENSUS.md` is complete.

It establishes:

- canonical semantic, Workspace/capability and H1 foundations already exist;
- generic semantic relations, Aspect membership, WorkspaceBinding and saved
  views are materially backend-complete but not generally productized;
- PROJECT is not implemented as an Orientation identity;
- DAY_THEME -> THEME and ARC_QUEST -> QUEST require data decomposition rather
  than enum-only renames;
- Day, Tactical Cycle and Strategic Arc are specialized planning domains with
  no shared PlanningScope/PlanningCommitment authority;
- the future Canonical V3 boundary is the shared planning/commitment layer;
- a common relationship read projection may unify product reads, but no
  universal relationship write authority is accepted;
- identity-preserving kind transformation needs a guarded command and
  kind-specific migration rules before product exposure;
- Context extinction remains Epic A, H6 remains closed, and Desktop planning
  transport is an explicit cross-client boundary.

The census has no unknown ownership. Remaining open items are explicit
architecture or product decisions listed in its CURRENT results section.

## 2026-10-02 - Canonical V3 planning contract accepted and V3.1 shared-domain foundation established

**DECIDED / V3.0 COMPLETE / V3.1 COMPLETE / VERIFIED.**

`docs/architecture/CANONICAL-PLANNING-CONTRACT-V3.md` is the accepted Canonical
V3 planning contract.

The shared planning core is:

    PlanningScope
    PlanningCommitment

with durable independent identities, scope kinds `DAY`, `TACTICAL_CYCLE` and
`STRATEGIC_ARC`, one Orientation target and one planning role per commitment,
scoped ordering, optional `priorityLevel`, planning status, provenance, version
and tombstone semantics.

Common planning roles include `MISSION`, `PRIORITY` and `FOCUS`. Validated
namespaced domain roles are extensible. Planning role remains independent from
`OrientationKind`, and the `PRIORITY` role is distinct from
`PlanningPriorityLevel`.

V3.1 implements the pure shared-domain foundation in `shared-core-domain`:

- `PlanningScopeId` and `PlanningCommitmentId`;
- `PlanningScopeKind` and `PlanningScopeLifecycle`;
- `PlanningCommitmentStatus` and `PlanningPriorityLevel`;
- `PlanningRoleCode` with common and namespaced roles;
- `PlanningProvenance`;
- `PlanningScope` and `PlanningCommitment`;
- pure validation for record identity, live
  `(scopeId, orientationId, role)` uniqueness, scope/Orientation liveness and
  optional horizon validity;
- deterministic commitment ordering by `(order, id)`.

This slice introduces no Room persistence, database migration, backup/Restore
or sync authority, Day/Tactical/Strategic adapter, Workspace identity,
HierarchyPlacement identity, execution/evidence ownership or Context
dependency.

Focused `PlanningContractTest` JVM verification and shared JS compilation are
green. A repository refresh confirms the isolated V3.1 planning package/test
surface and no forbidden Workspace/H1/Context/execution references.

The next Canonical V3 implementation frontier is **V3.2 canonical
persistence**.

Three accepted domain-cutover gates remain deferred rather than blocking V3.2:

1. free-form TacticalMission to Orientation adoption policy;
2. free-form DayFocusItem/DayTask to Orientation adoption policy;
3. UX policy for deleting an Orientation with live planning commitments.

Canonical V3 work remains independently executable from Epic A Context
extinction. Epic A Step 12D remains `CURRENT / IN PROGRESS`; Step 12E remains
`DECIDED / NOT STARTED`.

## 2026-10-02 - Canonical V3.2 persistence established

**DECIDED / COMPLETE / VERIFIED.**

Canonical V3.2 establishes dormant Android persistence for the accepted V3
planning core.

Room schema 181 adds:

- `planning_scopes`;
- `planning_commitments`;
- additive `MIGRATION_180_181`;
- canonical planning DAO/repository registration.

`CanonicalPlanningRepository` is the persistence authority for the dormant V3
store. It enforces:

- live uniqueness by `(scopeId, orientationId, role)` transactionally;
- live scope and Orientation target validation;
- explicit tombstone and restore operations;
- scope tombstoning of live commitments without deleting semantic targets;
- no implicit restoration;
- deterministic role-scoped ordering by `(order, commitmentId)`;
- immutable scope kind and created-at identity across revisions.

PlanningCommitment uses physical references to PlanningScope and canonical
Orientation storage with no destructive cascades. Tombstoned historical
commitments may coexist with a live replacement, so no ordinary SQL UNIQUE
constraint incorrectly models live-only uniqueness.

V3.2 performs no historical Day/Tactical/Strategic migration, no domain
adapter/cutover, no dual-write, and no backup/Restore/sync/Desktop/UI
integration. Existing specialized planning stores remain authoritative.

Focused migration acceptance, Room repository tests and affected production
compilation are green. Repository review confirms the existing-file changes
are limited to planning DAO registration, migration registration, planning
entities and schema version 181.

The next Canonical V3 frontier is **V3.3 cross-client transport**.

Epic A Step 12D remains independently `CURRENT / IN PROGRESS`; Step 12E remains
`DECIDED / NOT STARTED`.

## 2026-10-02 - Canonical V3.3 cross-client transport established

**DECIDED / COMPLETE / HOST VERIFIED.**

Canonical V3 Planning transport is now established across Android,
shared/Desktop and Wi-Fi boundaries without activating Day, Tactical or
Strategic canonical planning authority.

The transport envelope is explicitly versioned:

    planningFormatVersion = 1
    planningScopes
    planningCommitments

The contract distinguishes:

- absent marker plus absent collections:
  canonical Planning is not provided by that source generation;
- marker 1 plus explicit empty collections:
  canonical Planning is provided and authoritatively empty.

Partial collection presence, unsupported versions and malformed stable codes
fail closed.

Full backup exports canonical Planning only from canonical V3 persistence.
Specialized Day/Tactical/Strategic stores are not synthesized into V3 records.

Restore validates Planning before destructive replacement. When Planning is
absent, existing canonical Planning is preserved as required by the Restore
boundary. Explicit empty clears canonical Planning authoritatively. Populated
input validates PlanningScope and Orientation dependency closure.

Normal merge uses deterministic record-version semantics:

- missing local record -> incoming accepted;
- newer incoming version -> incoming accepted;
- older incoming version -> local retained;
- equal version and identical content -> idempotent;
- equal version and divergent content -> fail closed.

Live commitments require a live PlanningScope, live canonical Orientation,
valid stable role code and unique live `(scopeId, orientationId, role)`.

Wi-Fi transport includes Planning dirty state, tombstones and required
dependency closure. ACK identity is exact durable PlanningScopeId or
PlanningCommitmentId plus captured version. Closure-only dependencies are not
spuriously acknowledged, and stale ACK cannot mark a newer local version as
synced.

Planning persistence and transport use explicit stable scalar codes rather than
enum ordinals or enum-name reflection for scope kind, lifecycle, priority,
commitment status and provenance.

Shared/Desktop contracts preserve the Planning marker, nullable collections,
stable scalar fields, provenance, priority and tombstones without silent field
loss.

Selective import deliberately strips the Planning marker and collections until
a dedicated Planning selection surface is accepted. It does not implicitly
import Planning participation through Orientation selection.

V3.3 introduces no Day, Tactical or Strategic adapter/cutover, no runtime
dual-write and no migration from specialized planning stores.

The next Canonical V3 frontier is **V3.4 Day adapter/cutover**.

Epic A Step 12D remains independently `CURRENT / IN PROGRESS`; Step 12E remains
`DECIDED / NOT STARTED`.

## 2026-10-03 - V3.4a Day authority census and Theme prerequisite established

**DECIDED / V3.4a COMPLETE / HOST VERIFIED / V3.4 CUTOVER NOT ACTIVATED.**

The V3.4 Day authority census is complete with `UNKNOWN=0`.

`DayPlan.id` is the durable canonical `PlanningScopeId` for the future DAY
scope. Day calendar date remains Day-specific state and may initialize the
shared scope horizon without becoming scope identity.

The accepted lifecycle projection is:

- `PLANNED -> DRAFT`;
- `IN_PROGRESS -> ACTIVE`;
- `COMPLETED -> CLOSED`;
- `MISSED -> CLOSED`;
- `ARCHIVED -> ARCHIVED`.

`COMPLETED` versus `MISSED` remains a Day-domain outcome rather than shared
PlanningScope lifecycle.

The V3.4a pure mapper is verified but intentionally has no production caller and
performs no persistence. Schema remains 181 and specialized Day stores remain
runtime authority.

The Theme prerequisite is now precisely classified.

`ThemeDefinitionEntity` already projects deterministically through
`LegacyOrientationSourceType.THEME_DEFINITION` to a canonical Orientation
shadow. Canonical bootstrap persists ManagedSubject, Orientation, assessment
and durable legacy-source mapping for this projection.

However, ThemeDefinition mappings are materialized as `MATERIALIZED`, not
`CUT_OVER`, and there is no Theme-specific authority bridge. Current Day Theme
runtime writes continue to author Theme common fields through
`ThemeDefinitionEntity`.

Therefore the missing prerequisite is not Theme identity creation. It is
identity-preserving Theme semantic-authority cutover.

The accepted semantic target is reusable `OrientationKind.THEME`, not a
Day-owned semantic kind. Theme authority cutover must preserve the existing
canonical subject identity, establish canonical Orientation ownership of common
semantic fields, and retain Theme-specific state such as color/icon,
carry-forward and archived/presentation behavior in typed Theme extension
ownership.

Only after Theme authority is established may V3.4 safely materialize
`DAY.THEME` PlanningCommitments against those semantic identities.

A further V3.4 prerequisite remains: typed Day scope extension
persistence/transport for calendar association, Day-specific outcome, planned
budget and any other parity-proven Day-only planning state.

Free-form DayFocusItem and DayTask Orientation adoption remains explicitly
deferred. No hidden Orientation or commitment may be created for those records.

V3.4 remains CURRENT / IN PROGRESS with runtime cutover not activated.
V3.5 Tactical adapter/cutover remains NOT STARTED.

Epic A Step 12D remains independently CURRENT / IN PROGRESS; Step 12E remains
DECIDED / NOT STARTED.

## 2026-10-03 - Reusable Theme semantic authority cut over to canonical Orientation

**DECIDED / COMPLETE / HOST VERIFIED.**

Reusable Theme semantic authority is now canonical Orientation authority.

Existing `THEME_DEFINITION:<id>` deterministic semantic identities are preserved.
No replacement ManagedSubject or Orientation identity is created.

The finite authority transition is:

    MATERIALIZED -> CUT_OVER
    DAY_THEME -> THEME

performed in place on the existing canonical subject identity. `DAY_THEME`
remains accepted compatibility input vocabulary; `OrientationKind.THEME` is the
post-cutover canonical semantic kind.

Canonical Orientation owns common Theme semantic facts:

- identity;
- title;
- description;
- semantic liveness/deletion;
- semantic version/sync authority.

ThemeDefinition remains typed Theme extension and compatibility projection for
Theme-specific state including color, icon, carry-forward and archived behavior.
Compatibility common-field projection does not become an independent semantic
version or sync authority.

Day-local Theme participation remains independently owned by Day Theme state,
including budget, ordering and active state. Assignment documents remain
Day-domain state. Existing activity references remain execution-reference
identity and are not rewritten as Orientation ids.

`ThemeOrientationBridge` is the runtime authority seam. Reads compose canonical
semantic fields with Theme extension state. Common-field writes update canonical
semantic authority and project compatibility columns only as a derived copy.
New Themes establish deterministic canonical `THEME` rows and a `CUT_OVER`
mapping immediately in the caller transaction.

Canonical bootstrap performs guarded, idempotent promotion of existing Theme
shadows and recognizes already cut-over Themes without reasserting stale
ThemeDefinition common fields. Ambiguous/missing/conflicting identity state
fails closed.

Canonical Orientation transport/merge/sync owns semantic Theme conflict
resolution after cutover. Theme extension transport remains responsible only for
extension/Day-domain state and cannot overwrite the canonical semantic winner.

No PlanningScope, PlanningCommitment or DAY planning authority is activated by
this Track B slice. H1 identities require no rewrite because subject identity is
unchanged.

The Theme prerequisite for V3.4 is therefore closed.

The next V3.4 slice is **V3.4b typed Day scope extension persistence +
transport**, followed by deterministic DAY scope migration, eligible
`DAY.THEME` commitments, parity proof and atomic Day read/write cutover.

V3.5 Tactical adapter/cutover remains NOT STARTED.

Epic A Step 12D remains independently CURRENT / IN PROGRESS; Step 12E remains
DECIDED / NOT STARTED.

## 2026-10-03 - Epic A Step 12D Android-local Context consumer boundary is closed

**DECIDED / COMPLETE / HOST VERIFIED / DURABLE.**

Epic A Step 12D closes at an ownership boundary, not at zero textual Context
references.

The final Android-local production census has `UNKNOWN=0`. Every surviving
Context dependency has an explicit reason to exist: compatibility,
external ingress, migration/retirement machinery, owner migration, or future
physical 12E residue.

The ordinary creator frontier remains closed. Production caller counts are zero
for:

    createContextWithId()
    ensureSubcontextByRole()

The final retired-API caller frontier is also zero for:

    getContextByIdFlow()
    getContextByIdStream()
    getSubprojectsByParentIdFlow()

Canonical presentation/projector seams now own the migrated local presentation
surface. GENERAL hierarchy remains H1-owned. Workspace tags remain canonical
Workspace/WorkspaceTagRef authority. Exact reserved System operational identity
remains shell-free Workspace authority.

Known safe local dead APIs and dependencies have been removed. No remaining
evidence-proven `MIGRATE_NOW` Android-local cut is known.

Surviving Context mutation is intentional and classified. It includes live
compatibility mutation, explicit owner-migration fields, lifecycle/tombstone
machinery, canonical facades with legacy names, and external ingress storage.

The ContextSettings census remains authoritative and has no blanket retirement
cut. Additional owner-migration prerequisites include
`defaultViewModeName`, `isAttachmentsExpanded`,
`contextStatus`/`contextStatusText`, `isCompleted`, the ContextScreen legacy
project read model, ContextStructure/ContextConfiguration ownership, and the
DayManagement `valueImportance` compatibility read.

External Context ingress is explicitly handed forward as a physical-retirement
gate. Backup, Restore, merge, sync, Wi-Fi, selective import and related
Context-shaped ingress surfaces must be retired or translated before the
physical Context schema disappears.

Therefore Step 12D is complete even though Context persistence still exists.
Its completion criterion is exhausted safe Android-local migration plus complete
ownership classification, not premature table deletion.

Step 12E is **NEXT / NOT STARTED**. It owns the physical persistence/FK/schema
extinction boundary and must begin with a gate census before destructive schema
work.

Canonical V3 remains an independent parallel track. V3.4 is still in progress,
with V3.4b typed Day scope extension persistence + transport as its next bounded
slice.

## 2026-10-03 - V3.4b typed Day scope extension established

**DECIDED / COMPLETE / HOST VERIFIED.**

Canonical V3.4b establishes typed Day-specific PlanningScope extension
persistence and transport without activating Day runtime authority.

Database schema 182 adds `day_planning_scope_extensions`, keyed by the same
durable `PlanningScopeId` and FK-constrained to `planning_scopes`.

The extension owns only Day-specific scope facts:

- normalized calendar-day start millis;
- nullable Day outcome `COMPLETED` / `MISSED`;
- nullable planned budget in minutes;
- canonical record timestamps/version/tombstone/sync metadata.

Shared PlanningScope continues to own common identity, kind, lifecycle, title
and horizon. Current-day selection remains application state. Execution
evidence remains outside canonical Planning. Day Theme participation,
assignments, free-form focus items and free-form tasks are not absorbed into the
extension.

Planning transport advances from format v1 to format v2:

- v1 carries authoritative scopes + commitments and no Day extension authority;
- v2 carries scopes + commitments + typed Day extension collection;
- explicit empty collections are authoritative empty;
- malformed partial v2 envelopes fail closed.

Backup exports only canonical extension rows and does not synthesize them from
legacy DayPlan. Restore persists scopes before extensions and validates DAY
scope dependency. Merge uses deterministic record-version semantics with
equal-version divergence failing closed. Wi-Fi carries required scope closure
and ACKs Day extension by exact scope-id/version without spuriously ACKing
dependency-only scopes. Shared/Desktop transport preserves the extension without
requiring Day UI. Selective import continues to strip all canonical Planning
state.

The 181->182 migration is additive and dormant. It creates no PlanningScope,
PlanningCommitment or extension rows. Existing DayPlan remains current runtime
authority after V3.4b.

The next V3.4 slice is **V3.4c deterministic DAY scope + extension migration,
eligible `DAY.THEME` commitment migration, parity proof and atomic Day
read/write authority cutover**.

Free-form DayFocusItem and DayTask Orientation adoption remains deferred.

Epic A remains independent: Step 12D is COMPLETE / HOST VERIFIED / DURABLE and
Step 12E is NEXT / NOT STARTED.

## 2026-10-03 - Epic A Step 12E.0 physical Context extinction gate map established

**DECIDED / CENSUS COMPLETE / UNKNOWN=0 / PHYSICAL REMOVAL NOT STARTED.**

The current Room baseline is schema 182.

The current Context-family physical persistence set is:

    contexts
    context_tag_refs
    context_structures
    context_structure_items
    contexts_fts

The physical database dependency graph is narrower than the runtime semantic
graph. `context_tag_refs.context_id` has a real FK to `contexts.id`;
`context_structure_items.contextStructureId` has a real FK to
`context_structures.id`; `contexts_fts` is FTS4 external-content storage backed
by `contexts`.

`contexts_fts` has no production runtime consumer and no semantic owner
migration requirement. It is the first safe physical-retirement candidate.

`context_tag_refs` is not yet removable because `SystemWorkspaceTagSeed` still
consumes legacy System Context tags and retires reserved-System ContextTagRef
rows as part of finite migration behavior.

`context_structures` and `context_structure_items` remain live runtime and
transport state. Canonical System capability ownership has not yet eliminated
legacy ContextConfiguration compatibility outputs, ordinary structure/config
ownership, structure-item consumers or their backup/merge/sync contracts.

`contexts` remains the final physical drop. It still participates in live scalar
compatibility ownership, DayManagement valueImportance lookup, transitional
presentation/tombstone evidence, canonical migration/bootstrap machinery, and
inbound Context-shaped compatibility.

Current Android full backup no longer authors ordinary Context rows, but
ContextSnapshot remains live as inbound compatibility shape. Restore/merge
canonicalization still consumes it, and Desktop/shared can still produce legacy
Context-shaped payload. Wire compatibility must therefore be separated from
local physical Context persistence before the table can disappear.

The dependency-ordered implementation plan is:

    12E.1  retire contexts_fts
    12E.2  close ordinary Context scalar ownership
    12E.3  retire ContextConfiguration compatibility/runtime ownership
    12E.4  retire ContextStructureItem product/runtime semantics
    12E.5  retire Context projector/bootstrap/migration dependence
    12E.6  retire Context-family local transport persistence
    12E.7  retire Context tag physical state
    12E.8  drop context_structure_items -> context_structures
    12E.9  final ContextDao/entity/contexts extinction

Historical immutable migrations are not treated as live blockers merely because
they mention Context.

Schema numbers are not reserved ahead of implementation. Each physical
migration slice must refresh AppDatabase, migration registration, exported
schemas and parallel Canonical V3 work before choosing the next free version.

The immediate Epic A frontier is **12E.1 retire dead Context FTS**.

Canonical V3 remains independent. V3.4b is complete / HOST verified and V3.4c
deterministic Day authority migration/cutover is the current V3 frontier.

## 2026-10-04 - Epic A 12E.1 through 12E.2c authority checkpoint

**DECIDED / COMPLETE THROUGH 12E.2c / HOST VERIFIED.**

Epic A Step 12E remains in progress. Current Room schema is 187.

12E.1 retired dead `contexts_fts` physical storage and synchronization triggers.

12E.2a established canonical Workspace Presentation Preferences authority for
`defaultViewModeName`, `isAttachmentsExpanded`, and `showCheckboxes`. Legacy
Context copies are compatibility/Restore residue only.

12E.2b established canonical Orientation Assessment runtime authority for
importance/impact. Workspace-only, Aspect, deleted, non-cut-over and
MATERIALIZED Context mappings do not expose fabricated Orientation assessment
authority.

12E.2c establishes the final scoring ownership model:

    OrientationAssessment
        importance / impact / effort / cost / risk / evaluationState

    ScoringPolicy
        policy + formula version
        semantic coordinates
        default weights

    OrientationScoringOverride
        exact legacy importance/impact coordinates
        per-subject weights

    OrientationScore
        benefit / penalty / raw / display
        DERIVED ONLY

`calculateOrientationScoreFromCoordinates()` is the sole mathematical scoring
authority.

Legacy Goal and Context scalar scoring fields may remain physically and may be
read by compatibility UI or transport projections. They are not canonical
semantic authority.

Workspace-only and Aspect Contexts must not receive a fake Orientation scoring
aggregate.

Canonical scoring activation is finite and fail-closed. Canonical scoring
transport covers backup, sync payload, ACK, merge, Restore, Wi-Fi, selective
import and payload validation.

Schema progression for these current slices is:

    182 -> 183   contexts_fts retirement
    184 -> 185   Workspace Presentation Preferences
    185 -> 186   Orientation effort/cost/risk/evaluationState
    186 -> 187   scoring overrides + scoring authority state

Schema 183 -> 184 belongs to the independent Canonical V3 Day-planning track.

The next Epic A slice must begin from a fresh remaining-Context authority and
blocker census. Candidate domains include project-realization state,
completion/lifecycle, `relatedLinks`, ContextConfiguration/ContextStructure,
Context-shaped transport residue, Context tags, structure tables and final
Context persistence.

Do not combine those domains solely to reduce Context column count.

The known `HierarchyPlacementCanonicalDeltaTest` failure concerning
`projected.order == 0L` is unrelated hierarchy-contract drift and is not
evidence against the 12E.2 authority migrations.


## 2026-10-05 - Schema-189 authority integration checkpoint

**DECIDED / CURRENT SOURCE INTEGRATED.**

Canonical V3.4 Day planning authority cutover is **COMPLETE / HOST VERIFIED**.

After activation:

    PlanningScope(DAY)
        identity / title / lifecycle

    DayPlanningScopeExtension
        calendar association / Day outcome / planned budget

    PlanningCommitment(DAY.THEME)
        eligible Theme membership / order / active planning state

Free-form DayFocusItem and DayTask remain specialized Day state. Reflection,
actual progress, activity records, metrics and other execution/evidence remain
outside canonical Planning. Missing required canonical state after activation is
an integrity failure rather than a silent fallback.

The next Canonical V3 frontier is **V3.5 Tactical adapter/cutover**.

Epic A authority work is HOST verified through 12E.2c. The current repository
has additionally advanced to Room schema **189**.

Schema 187->188 retires normalized Context tag compatibility persistence:

    DROP TABLE IF EXISTS context_tag_refs

Canonical tag authority remains `workspace_tag_refs`. Historical `Context.tags`
may still exist as explicit compatibility/Restore ingress, but no local
`context_tag_refs` table remains in schema 188+.

Schema 188->189 retires Context ownership from local EXECUTION_LOG persistence.
The migration first proves that every legacy locator has a valid non-conflicting
Workspace owner, converges eligible legacy rows, validates canonical Workspace
ownership, then rebuilds `context_execution_logs` with:

    workspaceId TEXT NOT NULL
    FOREIGN KEY(workspaceId) REFERENCES workspaces(id)

and no persisted `contextId` column.

The migration fails closed before authority conversion when a legacy
EXECUTION_LOG owner is missing, locators conflict, or a live row would be owned
by a deleted Workspace. The source acceptance contract also verifies rollback
to schema 188 on those invalid inputs.

These schema-188/189 facts are current source truth. This checkpoint inspection
did not find current XML execution reports for the corresponding acceptance
tests, so this decision does not manufacture a new `HOST VERIFIED` claim for
those two migrations. That status requires explicit host evidence.

Physical table names do not themselves define semantic authority.
`context_execution_logs` may retain its historical table name while its persisted
owner is exclusively Workspace-native.

Current physical Context-family core remaining after the FTS and normalized-tag
retirements includes:

    contexts
    context_structures
    context_structure_items

Further Context extinction must continue from fresh semantic/dependency evidence.
Do not delete compatibility locators merely because their names contain
`contextId`, and do not preserve Context-row ownership merely because an old
wire/UI shape still uses Context vocabulary.

The known `HierarchyPlacementCanonicalDeltaTest` projected-order regression is
unrelated hierarchy-contract drift and is not evidence against these authority
cuts.

## 2026-10-05 - V3.5a Tactical scope foundation and mission adoption boundary

**DECIDED / V3.5a COMPLETE / HOST VERIFIED / V3.5 CUTOVER NOT ACTIVATED.**

The Tactical planning census is complete with `UNKNOWN=0`.
`TacticalIteration.id` is preserved as the durable canonical
`PlanningScopeId(TACTICAL_CYCLE)`. Its title, lifecycle, horizon and common
metadata map directly to `PlanningScope`; iteration type, `weekKey`, and
`closedAt` belong to typed `TacticalPlanningScopeExtension` state.

The shared extension contract, pure mapping, validation, and focused tests are
implemented. Schema remains 189. No Tactical scope, commitment, authority
marker, runtime reader/writer, or transport authority is activated by V3.5a.

Complete Tactical mission commitment migration requires an explicit semantic
target boundary. Manual missions remain subject to the already accepted
select/create-Orientation-or-retain-specialized product decision. Backlog
sources are heterogeneous and do not persist participant kind/Orientation id;
ARC_QUEST sources depend on QUEST semantic authority; PREVIOUS_WEEK can inherit
only an already resolved prior target. Title, Context id, Workspace id,
operational project routing, and legacy mission id are not accepted substitutes
for Orientation identity.

The next V3.5 work must resolve that bounded adoption/source contract, add
typed Tactical extension persistence/transport, and only then perform finite,
transactional, marker-last scope and eligible-commitment activation. Until
then specialized Tactical storage remains production authority.

## 2026-10-05 - V3.5b legacy TacticalMission adoption identity and typed source resolution

**DECIDED / IMPLEMENTATION PARTIAL / HOST VERIFIED / CUTOVER NOT ACTIVATED.**

Finite legacy migration will adopt every MANUAL TacticalMission into its own
dedicated canonical Orientation. Identity is deterministic and one-to-one:

    LegacySubjectRef(TACTICAL_MISSION, mission.id)
        -> canonical UUIDv5 subject id

New post-cutover manual mission authoring must explicitly select an existing
Orientation or create a new Orientation with an explicit semantic kind. It must
not silently create hidden subjects.

The identity/provenance and typed source-resolution layer is implemented. It
resolves canonical Orientation backlog targets, validates slot ownership,
inherits PREVIOUS_WEEK identity without cloning, and resolves source-backed
ArcQuest through canonical source mappings. Non-Orientation backlog content is
explicitly unadopted, and manual ArcQuest remains a QUEST prerequisite.

Automatic MANUAL Orientation creation is intentionally not implemented yet.
The current Orientation vocabulary has no neutral mission/intent kind, while
GOAL, DIRECTION, PROJECT, and QUEST carry different accepted semantics. Picking
one merely to satisfy the Planning FK would violate the canonical contract.
That semantic vocabulary decision is the next bounded V3.5 prerequisite.

Schema remains 189. No Tactical Planning rows, authority marker, dual-write,
runtime reader/writer cutover, or UI behavior is introduced.

## 2026-10-05 - V3.5c INTENT semantic authority accepted

**DECIDED / COMPLETE / HOST VERIFIED / TACTICAL PLANNING CUTOVER NOT ACTIVATED.**

`OrientationKind.INTENT` is accepted as reusable canonical semantic vocabulary
for standalone purposeful intent. It is not Tactical-specific.
`PlanningRole.MISSION` remains a separate planning axis.

Finite legacy MANUAL TacticalMission migration adopts each mission one-to-one
into its own deterministic canonical INTENT Orientation:

    LegacySubjectRef(TACTICAL_MISSION, mission.id)
        -> canonical UUIDv5 subject/orientation id
        -> Orientation(kind = INTENT)
        -> LegacySubjectMapping(
               sourceType = TACTICAL_MISSION,
               sourceId = mission.id,
               state = CUT_OVER
           )

The operation creates the complete canonical Orientation aggregate when absent
and is idempotent for an already-valid deterministic CUT_OVER aggregate.
Rerunning migration does not overwrite later canonical semantic edits.

Competing provenance, divergent deterministic occupancy, unsupported mapping
state, deleted legacy input, tombstoned canonical target, or a non-INTENT target
at the deterministic MANUAL identity fail closed.

`TacticalMissionOrientationResolver` remains read-only. A MANUAL mission that
still needs finite migration is represented by `MANUAL_ADOPTION_REQUIRED`;
adoption is not hidden inside normal reads.

No ordinary production Tactical runtime caller invokes the adoption primitive.
V3.5c activates no `PlanningScope(TACTICAL_CYCLE)`, no `PlanningCommitment`,
no Tactical Planning authority marker, no dual-write, and no reader/writer
cutover. Specialized Tactical runtime authority remains current.

Generic canonical Orientation transport preserves the stable kind string and
requires no Tactical-specific INTENT transport branch. Room schema remains 189.

HOST verification is green for the resolver/adopter boundary and for
`:app:compileExpLocalKotlin`, `:shared-core-data-models:compileKotlinJs`, and
`:shared-core-domain:compileKotlinJs`.

The next bounded V3.5 semantic prerequisite is canonical QUEST authority for
manual `ARC_QUEST`. Tactical extension persistence/transport and deterministic
marker-last scope/eligible-commitment activation follow that prerequisite.


## 2026-10-06 - V3.5d reusable QUEST semantic authority cut over from manual ARC_QUEST

**DECIDED / COMPLETE / SCOPED HOST VERIFIED / TACTICAL PLANNING CUTOVER NOT ACTIVATED.**

Reusable `OrientationKind.QUEST` semantic authority is now canonical
Orientation authority for MANUAL ArcQuest identity.

The finite authority transition preserves the existing deterministic identity:

    LegacySubjectRef(ARC_QUEST, quest.id)
        -> same canonical subject/orientation id
        -> ARC_QUEST -> QUEST
        -> MATERIALIZED -> CUT_OVER

`LegacyOrientationSourceType.ARC_QUEST` remains durable provenance and
`OrientationKind.ARC_QUEST` remains compatibility vocabulary. Neither is
post-cutover semantic authority.

Canonical QUEST owns common semantic identity, title, description, semantic
liveness/deletion, Orientation lifecycle and assessment authority. ArcQuest
retains Strategic-specific extension state including `arcKey`, ordering,
Strategic status and source-link metadata. ArcQuest status is not promoted into
canonical Orientation lifecycle; initial QUEST lifecycle is unset.

`QuestOrientationBridge` is the runtime authority seam for MANUAL ArcQuest.
New MANUAL rows establish canonical QUEST plus CUT_OVER mapping immediately.
Common-field edits and deletion follow canonical semantic authority. Source-
backed ArcQuest rows continue to reference their existing semantic source and
must not manufacture duplicate QUEST identities.

Canonical bootstrap performs guarded idempotent promotion of existing
MATERIALIZED ArcQuest shadows. Identity, assessment and revision history are
preserved. After CUT_OVER, canonical common fields, lifecycle and assessment
win; compatibility common-field drift is repaired from canonical state rather
than reasserted into it.

`TacticalMissionOrientationResolver` now resolves MANUAL ArcQuest through its
durable `ARC_QUEST` source mapping and requires canonical
`OrientationKind.QUEST`. The former `QUEST_AUTHORITY_REQUIRED` semantic
prerequisite is retired. Source-backed ArcQuest resolution remains source-
specific and does not clone semantic identity.

No Room schema change is required for this semantic-authority cutover. Generic
canonical Orientation transport continues to carry the stable kind string and
existing canonical aggregate state.

Focused host evidence is green:

- `QuestOrientationBridgeRoomTest`: 5/5;
- `QuestOrientationCutoverTest`: 6/6;
- `TacticalMissionOrientationResolverTest`: 8/8;
- total focused app coverage: 19/19;
- `:shared-core-data-models:jvmTest`: PASS;
- `:shared-core-domain:jvmTest`: PASS.

The broader `:app:testProdDebugUnitTest` gate compiles the QUEST slice but is not
globally green: 1281 tests ran with 76 failures outside the three focused
QUEST/Tactical suites. This decision therefore records scoped host verification
rather than claiming a full-suite green baseline.

V3.5 remains IN PROGRESS. The QUEST semantic prerequisite is closed. The next
bounded Tactical frontier is typed Tactical extension persistence/transport,
followed by deterministic finite migration, parity proof and marker-last
PlanningScope/eligible-commitment authority activation. Specialized Tactical
planning remains current until that explicit cutover.


## 2026-10-06 - V3.5e Tactical scope-extension persistence and transport

**DECIDED / COMPLETE / HOST VERIFIED / TACTICAL PLANNING CUTOVER NOT ACTIVATED.**

Tactical-cycle-only scope state is canonically represented by the typed
one-to-one `TacticalPlanningScopeExtension`:

    scopeId -> PlanningScope(kind = TACTICAL_CYCLE)
    type    -> TIMEBOXED | OPEN_ENDED
    weekKey
    closedAt
    independent canonical record metadata

`weekKey` is a calendar/compatibility locator, never scope identity.
`closedAt` is Tactical audit state and does not replace shared scope lifecycle.
Mission participation, streams, slots, project routing, attachments, execution,
metrics, and current-cycle UI selection remain outside this extension.

Schema 190 adds `tactical_planning_scope_extensions` with a non-cascading FK to
`planning_scopes`. Migration 189->190 is additive and dormant: it reads no
`TacticalIteration`, creates no canonical Tactical scope or commitment, and
writes no authority marker.

Canonical Planning transport format v3 adds
`tacticalPlanningScopeExtensions`. V1 common-only and V2 Day-extension payloads
remain supported. V3 requires an explicit Tactical extension collection:
`null` is unsupported/absent and `[]` is authoritative empty. Restore orders
scope before extension; merge uses record versions and rejects equal-version
divergence; Wi-Fi includes required scope dependency closure while ACK remains
exact to extension id/version and does not ACK closure-only scopes. Planning
remains excluded from selective import.

No production Tactical planning reader or writer consumes the new repository,
and no legacy-to-canonical export synthesis exists. Specialized Tactical
runtime authority remains current until deterministic materialization, parity
proof, and finite marker-last activation complete V3.5.

## 2026-10-06 - V3.5f Tactical Planning materialization is finite, exact and marker-last

**DECIDED / COMPLETE / HOST VERIFIED / ORDINARY RUNTIME CUTOVER PENDING.**

Room schema 191 adds `tactical_planning_authority_state` as local cutover
control state. It is not Planning domain data and must not participate in
backup, Restore, merge, Wi-Fi, selective import, or cross-client transport.

Finite activation materializes canonical Tactical Planning from the current
specialized source picture:

- `TacticalIteration.id` is reused as `PlanningScopeId(TACTICAL_CYCLE)`;
- each scope receives its typed `TacticalPlanningScopeExtension`;
- each eligible resolved TacticalMission receives one deterministic UUIDv5
  `PlanningCommitment(role=MISSION)`;
- commitment provenance is `TACTICAL_MISSION / mission.id`;
- legitimate heterogeneous unresolved source rows remain explicit typed
  deferrals rather than receiving fabricated semantic identities.

MANUAL INTENT adoption and QUEST preparation execute inside the same outer Room
transaction. Planning writes are parity-checked before the marker is inserted.
The marker is the terminal write. If marker insertion fails, all preceding
semantic/planning mutations in that activation transaction roll back.

Parity is whole-set exact for Tactical-owned canonical state. Extra
`TACTICAL_CYCLE` scopes, Tactical extension rows, MISSION-role commitments, or
`TACTICAL_MISSION`-provenance commitments fail closed. A marker-present rerun is
inert only after the same exact parity proof.

V3.5f does not route ordinary Tactical readers or writers through canonical
Planning and therefore does not create a runtime dual-write phase. Specialized
Tactical persistence remains runtime authority until V3.5g explicitly admits
canonical adapters.

HOST evidence is 23/23 focused PASS. App production Kotlin, shared-core-domain
JS, and desktop-data compile gates pass. The unrelated broad app unit baseline
remains 1306 tests / 78 failures / 4 skipped.

## 2026-10-06 - V3.5g Tactical runtime canonical authority cutover

**DECIDED / COMPLETE / HOST VERIFIED / DURABLE.**

V3.5g completes Canonical V3.5 without changing Room schema 191.

After the local V3.5f authority marker is present, ordinary Tactical planning
runtime authority is canonical:

- Tactical cycle identity/title/lifecycle/horizon -> `PlanningScope(TACTICAL_CYCLE)`;
- cycle-only metadata -> `TacticalPlanningScopeExtension`;
- eligible mission participant identity -> canonical Orientation;
- eligible mission membership/order/priority/status/tombstone ->
  `PlanningCommitment(role=MISSION)`.

Ordinary runtime readers and writers route through canonical Tactical adapters.
Missing required canonical state is an integrity failure. There is no
post-activation specialized planning fallback and no planning dual-write phase.

Typed heterogeneous unresolved `CONTEXT_BACKLOG_ITEM` and
`SLOT_BACKLOG_ITEM` cases remain explicit specialized-only deferrals. This does
not authorize fallback for canonical-eligible missions.

Fresh MANUAL mission authoring creates an explicit reusable INTENT Orientation.
The finite legacy MANUAL adopter is migration-only and is not part of normal
runtime authoring.

Deleting an eligible mission tombstones its commitment and does not delete its
Orientation. Mission reorder authority is commitment `order`; `orderInWeek` is
the compatibility projection. Legacy `mission_order` is not canonical planning
authority.

`TacticalMission` remains a required bounded compatibility/domain carrier for
Tactical-only state and Android full-snapshot compatibility. Canonical
Planning/Orientation common fields are projected back into existing carrier rows
after canonical Restore/merge ingress. Projection preserves Tactical-only fields
and never fabricates a missing TacticalMission carrier. Canonical MISSION state
without the required carrier fails closed.

The local Tactical authority marker is control-plane state only and is not
backup, Restore, merge, Wi-Fi, shared or Desktop transport.

Full Android `SnapshotBundle` transports both canonical Planning and specialized
TacticalMission carrier rows, so Android Restore/merge/Wi-Fi can admit canonical
Planning and then refresh the carrier.

Desktop/shared Planning transport has no TacticalMission carrier. Therefore the
Desktop-to-Android conversion seam rejects live MISSION commitments fail-closed
instead of inventing an incomplete TacticalMission row. Shared Android planning
import preserves V1 common-only, V2 Day-extension and V3 Tactical-extension
generation semantics.

Verification boundary:

- focused Tactical authority suites: 45/45 PASS;
- shared Android Planning importer V1/V2/V3 regression: PASS;
- Desktop Planning transport regression and live-MISSION carrier rejection: PASS;
- `:app:compileProdDebugKotlin`: PASS;
- `:app:compileProdDebugUnitTestKotlin`: PASS;
- broad app unit baseline: 1323 tests / 78 failures / 4 skipped, unchanged
  historical failure count after adding two V3.5g projection regressions.

Consequence:

Canonical V3.5 Tactical adapter/cutover is closed. The next Canonical V3
frontier is V3.6 Strategic adapter/cutover. Tactical specialized persistence may
be physically retired only under a future explicit V3.8 compatibility-retirement
decision.

## 2026-10-06 - V3.6a Strategic identity and participation mapping

**DECIDED / COMPLETE / HOST VERIFIED / STRATEGIC RUNTIME NOT ACTIVATED.**

There is no legacy StrategicArc aggregate or durable arc id. An exact nonblank
`arcKey` group therefore deterministically initializes one independent
`PlanningScopeId(STRATEGIC_ARC)` using a dedicated UUIDv5 namespace. `arcKey`
is retained in typed `StrategicPlanningScopeExtension` compatibility/horizon
state and is not an alternate scope identity.

Legacy groups initialize a live ACTIVE scope with nullable title and horizon.
This is an explicit migration initialization, not an inference that `arcKey`
means active. No calendar bounds are fabricated because existing month-shaped
keys have no accepted timezone boundary and future arcs may be non-month-shaped.

ArcQuest participation uses common role `FOCUS`. MANUAL rows reuse their
deterministic CUT_OVER QUEST Orientation. CONTEXT, MISSION, BEACON and
BEACON_GROUP rows reuse their existing source Orientation; missing source
adoption remains typed deferred state. ArcQuest status maps only to commitment
status and never to Orientation lifecycle.

Commitment identity is deterministic UUIDv5 over scope id, ArcQuest id and
FOCUS. Multiple live rows resolving to the same `(scope, orientation, FOCUS)`
are integrity failures and are not collapsed. Current-arc selection remains
ViewModel/application state. Linked ids, generated artifacts, tags,
presentation, routing and execution/evidence remain specialized.

V3.6a adds pure models, validation, mapping and tests only. Room schema remains
191 and no Strategic persistence, marker, transport, runtime cutover,
dual-write or fallback is introduced.

## 2026-10-07 - V3.6b Strategic extension persistence is dormant and Planning transport v4 is explicit

**DECIDED / COMPLETE / HOST VERIFIED / STRATEGIC RUNTIME NOT ACTIVATED.**

Room schema 192 adds `strategic_planning_scope_extensions`, keyed by canonical
Strategic PlanningScope id and retaining the exact unnormalized
`legacyArcKey`. The physical FK guarantees scope existence; canonical
repository/transport validation additionally requires a live
`PlanningScope(kind=STRATEGIC_ARC)`.

Canonical Planning transport format v4 adds the nullable wire member
`strategicPlanningScopeExtensions`. For a v4 payload the member is mandatory:
`[]` means supported and authoritatively empty. V1-v3 remain readable and do
not claim Strategic extension authority. This preserves the distinction between
unsupported absence and exact empty replacement.

Full backup exports persisted canonical Strategic extensions only and never
derives them from ArcQuest. Restore replaces the collection exactly after its
PlanningScope dependencies; merge uses canonical version ordering and rejects
equal-version divergence. Wi-Fi delta includes required scope closure, while
ACK marks only the exact extension scope-id/version and never ACKs a closure-only
scope. Shared/Desktop transport preserves the typed record; selective import
continues to strip all Planning state.

This slice creates no Strategic scopes, commitments or authority marker and
does not alter ordinary Strategic readers/writers. Specialized Strategic
runtime authority remains current until deterministic materialization, parity
and marker-last activation.

## 2026-10-07 - V3.6c Strategic establishment is deterministic, set-exact, transactional and marker-last

**DECIDED / COMPLETE / HOST VERIFIED / ORDINARY RUNTIME CUTOVER PENDING.**

Schema 193 adds the singleton local-only
`strategic_planning_authority_state`. It is control-plane state and is not part
of backup, Restore, merge, Wi-Fi, shared/Desktop, or selective-import payload.

The finite establishment transaction groups exact nonblank ArcQuest `arcKey`
values and uses the V3.6a deterministic mapping unchanged. It materializes one
STRATEGIC_ARC scope plus typed extension per group and one FOCUS commitment per
eligible participation. Semantic targets are existing canonical Orientations;
QUEST/Tactical prerequisite preparation occurs inside the same outer Room
transaction. Supported missing source adoption remains typed deferred state;
malformed/conflicting state and duplicate live `(scope, orientation, FOCUS)`
participation fail closed.

Parity is set-exact over all STRATEGIC_ARC scopes, all Strategic extensions,
and Strategic-owned FOCUS/ARC_QUEST-provenance commitments. Unexpected owned
rows fail activation. Semantic preparation, canonical writes, parity, and
marker insertion are one transaction, with marker insertion the final mutation.
Any later failure rolls back preparation and materialization. Marker-present
reruns first prove exact parity and never overwrite divergence.

Restore and merge continue transporting only canonical Planning data and invoke
the same local establishment/admission boundary inside their transactions. The
ordinary Strategic read/write path remains specialized until V3.6d; V3.6c adds
no ordinary dual-write, read repair, or legacy fallback.

## 2026-10-07 - Strategic runtime authority is canonical with explicit deferred composition

After the local Strategic marker is active, ordinary Strategic scope reads use
`PlanningScope(STRATEGIC_ARC)` plus `StrategicPlanningScopeExtension`; eligible
participation uses `PlanningCommitment(role=FOCUS)`; semantic common fields use
Orientation. `ArcQuest` remains only a required compatibility/Strategic-only
carrier and an explicit owner for legitimately deferred participation.

Canonical facts project one-way to the carrier. Missing canonical state fails
closed and is never rebuilt from ArcQuest during a read. Participation removal
does not delete semantic Orientation. `currentArcKey`, operational links,
artifacts, execution/evidence and presentation remain outside Planning.

Planning v4 Restore/merge establishes or revalidates the local-only marker from
canonical structure, then refreshes compatibility projection. Post-activation
admission intentionally does not compare mutable canonical facts to stale
legacy copies as if those copies remained authority.

## 2026-10-07 - Product reads use one Orientation node with independent canonical edges

**DECIDED / V3.7a COMPLETE / HOST VERIFIED.**

Product read identity is the live canonical Orientation, never a Planning
commitment, Workspace, hierarchy occurrence or compatibility carrier. Planning
membership, Workspace binding, Aspect membership, semantic relation and
hierarchy appearance are separate edges that may all describe the same
Orientation without duplicating it.

The shared product projector consumes one bulk canonical snapshot and performs
no writes. It requires typed extension closure for every live Planning scope,
validates all live endpoints and fails closed on missing or divergent canonical
references. Current Day/Tactical/Strategic selection enters only as application
state and derives `isCurrentScope`; no persisted current/badge Boolean is added.

Android already has bulk reactive sources for every input. The next runtime
slice must combine them once per revision and share the result, rather than
performing per-card DAO reads. Domain adapters remain authoritative where Day,
Tactical or Strategic specialized carrier state is required. Context-shaped
search/presentation and other compatibility reads are catalogued for bounded
consumer cutover and later V3.8 physical retirement.

## 2026-10-08 - V3.7b product reads are bulk reactive and semantic search is Orientation-owned

**DECIDED / COMPLETE / HOST VERIFIED.**

Android product-facing canonical reads use one shared bulk reactive seam:
`CanonicalProductReadRepository`. The Room source subscribes once to each
canonical collection needed by the V3.7a snapshot, constructs one persistence
frame, and shares it through application scope. Per-Orientation convenience
reads and Planning-membership indicators derive from that shared state; they do
not introduce N+1 DAO queries.

`currentScopeIds` remains application/domain selection state. It is supplied to
the product read at projection time and derives `isCurrentScope`; no persisted
current-scope or membership-badge Boolean is authorized.

The universal product read does not absorb specialized Day, Tactical or
Strategic authority. `CanonicalDayPlanningAdapter`,
`CanonicalTacticalPlanningAdapter`, `CanonicalTacticalMissionAdapter`, and
`CanonicalStrategicPlanningAdapter` remain the correct seams for specialized
carrier, execution, routing, evidence and other domain-only state.

Global Search semantic Orientation results are owned by canonical
`ManagedSubject + OrientationNode`. Search result identity is Orientation id.
Title and description are semantic searchable content. Workspace name/id may
decorate a result and provide navigation but do not create a semantic match.
Planning, Workspace, hierarchy, Aspect and relation multiplicity never duplicate
the Orientation result.

CUT_OVER legacy GOAL and CONTEXT mappings suppress their corresponding legacy
semantic search representations. If canonical product state is broken or a
canonical semantic node is tombstoned, search fails closed for that semantic
identity rather than falling back to legacy Goal/Context authority. Specialized
non-semantic search records such as attachments continue independently.

No Room schema or Planning transport change is required. Room remains schema
193 and Planning transport remains v4. Remaining Goal/Context search paths and
Context-shaped presentation are compatibility/physical-retirement concerns for
later bounded work, not competing semantic authority.

Final HOST evidence is green. One combined focused app run passes the product
Room source/N+1 contract, product repository and Planning-membership behavior,
and bounded semantic `SearchRepositoryTest`. The final mandatory compile bundle
passes `:shared-core-domain:compileKotlinJs`, `:app:compileProdDebugKotlin`, and
`:app:compileProdDebugUnitTestKotlin`.

Earlier host-memory resource-admission refusals happened before Gradle startup
and therefore remain infrastructure history rather than code/test failures.
V3.7b is closed. V3.7c is a separate future bounded slice.

## 2026-10-09 - Ordinary product semantic reads are canonical-only

**DECIDED / V3.7c AND OVERALL V3.7 COMPLETE / HOST VERIFIED / DURABLE.**

Ordinary semantic product reads resolve through canonical Orientation. A
Goal-shaped DTO may survive for command/domain compatibility, but its common
meaning is projected one-way from the unique live CUT_OVER GOAL Orientation;
missing, deleted, duplicate or wrong-kind canonical state fails closed and may
not fall back to the Goal copy.

Global Search does not query Goal as a semantic result source. Orientation id
is the only semantic result identity, while attachments, Links and other
specialized records remain independently searchable. Link hierarchy
decoration comes from canonical H1; `Context.parentId` is not ordinary product
hierarchy authority. Context-shaped UI presentation may survive only as a
one-way projection from canonical Workspace/common owners plus specialized
carrier state.

The Android read architecture remains bulk and shared: consumer projections do
not add per-item Orientation, Workspace, Planning or hierarchy DAO queries.
Day, Tactical and Strategic domain adapters remain authoritative for their
specialized state. Physical compatibility/FK retirement is explicitly deferred
to V3.8. Schema remains 193 and Planning transport remains v4.

## 2026-10-16 - CREATE-CRASH reactive snapshot boundary accepted

**DECIDED / EXP RUNTIME ACCEPTED.** Where a canonical UI projection joins
several Room tables, independent Flow payloads are not a valid coherent
snapshot. The Quest and Day Theme creation paths now use Room table
invalidation as the observation signal and read all required projection
inputs inside one `AppDatabase.withTransaction`. Structural integrity
requirements remain strict; missing canonical rows or compatibility
carriers must not be disguised by fallback or relaxed checks.

This stabilization did not modify authoritative write ownership or
schema 198. UI input-focus dismissal after Strategic Quest submission
is a presentation behavior, independent of persistence success; the
ViewModel's write remains asynchronous.

Completed Orientation bootstrap short-circuiting is **not** accepted as
a general waiver of compatibility-repair requirements. Its independently
failing Theme repair contract remains unresolved and requires a
separate bounded task that accounts for startup performance.
