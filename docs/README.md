# ForwardApp Documentation Registry

This file is authoritative for the structure and status of ForwardApp
documentation.

Do not infer authority from filename, age, detail, or apparent confidence.

## Status model

Documentation may have one of these roles:

- `CANONICAL` - authoritative for its declared subject.
- `CURRENT` - confirmed description of implemented state.
- `DECIDED` - accepted direction or decision.
- `PROPOSED` - recommendation that has not been accepted.
- `REFERENCE` - useful information that is not authoritative.
- `HISTORICAL` - preserved context from an earlier state of the project.
- `MIXED` - not yet fully classified.

Code and current persisted contracts are stronger evidence of implementation
state than plans or historical analysis.

## Canonical project documents

### Engineering policy

`../AGENTS.md`

Authoritative for repository engineering rules, build ownership, code
organization, refactoring limits, and documentation maintenance.

### Project constitution

`governance/PROJECT-CONSTITUTION.md`
- `CANONICAL`
- Cross-cutting architecture epochs, authority classification, migration-lane
  separation, and cutover discipline. Mandatory for architecture,
  persistence, migration, hierarchy, and legacy-extinction work.

### Web-chat workflow

`governance/WEBCHAT.md`

Authoritative for ChatGPT web workflow and AI CLI Bridge usage.

### Project memory

`project/STATE.md`
- `CANONICAL`
- What is confirmed to be true now.

`project/ROADMAP.md`
- `CANONICAL`
- Accepted medium and long-term direction.

`project/BACKLOG.md`
- `CANONICAL`
- Technical debt, deferred work, unresolved questions, and ideas.

`project/NEXT.md`
- `CANONICAL`
- Small executable continuation state for work likely to resume soon.

`project/DECISIONS.md`
- `CANONICAL`
- Accepted decisions and their rationale.

## Focused documentation

`sync/architecture/WIFI-SYNC-NEXT-GENERATION.md`
- `PROPOSED` working plan for memory-bounded Android Wi-Fi sync, staged
  full exchange and incremental delivery per peer.

`sync/architecture/WIFI-INCREMENTAL-DELIVERY.md`
- `PROPOSED` directional checkpoint and replay contract for Android peers,
  including change capture, restore, retention and rollout gates.

`distribution/GITHUB-APK-RELEASES.md`
- APK release setup, versioning, and the Obtainium update channel.

`ui/MAIN-SCREEN-DOCK-PARITY.md`
- `CURRENT` implemented main-screen UI structure / control inventory and HOST
  evidence; full device functional parity acceptance is explicitly pending.
- Single global dock, contextual composers/menus, exact handler dispositions,
  draft/inset boundaries and mandatory physical verification matrix. Not a
  domain, hierarchy, persistence or transport authority.

The following directories contain subsystem documentation:

- `sync/`
- `recurrence/`
- `data/`
- `contexts/`
- `navigation/`
- `attachments/`
- `ai/`
- `ui/`
- `desktop/`
- `architecture/`

`sync/architecture/SYNC-DIAGNOSTICS.md`
- `CURRENT` implementation; focused CI verified, device acceptance pending.
- Authenticated Android sync diagnostic report, local/remote file sharing,
  redaction boundary, bounded format and UI entry points.

### Canonical architecture evolution

`architecture/CANONICAL-ARCHITECTURE-VISION.md`
- `DECIDED`
- Project-wide motivation and north star for Canonical V1, Canonical Hierarchy
  V2, post-V2 architecture evolution, and canonical product/UI development.
  Defines the separation between semantic, operational-binding, structural,
  commitment, execution/evidence, and presentation worlds.

`architecture/CANONICAL-MODEL-CENSUS.md`
- `DECIDED`; census state `COMPLETE` (2026-10-02)
- Evidence-backed global V1/V2 implementation and product-exposure map. It
  classifies existing canonical capability, specialized planning domains,
  Project/Theme/Quest migration boundaries, productization candidates, and
  the concrete planning/commitment boundary for future Canonical V3 design.

`architecture/CANONICAL-PLANNING-CONTRACT-V3.md`
- `DECIDED`
- Accepted shared planning contract for durable Day, Tactical Cycle, and
  Strategic Arc scopes, Orientation commitments, planning roles, domain
  extensions, lifecycle, transport, and staged migration boundaries. V3.0
  contract acceptance is complete; persistence and production migration remain
  separately authorized.

`architecture/CANONICAL-TACTICAL-PLANNING-CENSUS-V3.md`
- `CURRENT`; V3.5a-c `COMPLETE / HOST VERIFIED`; V3.5d QUEST prerequisite
  `COMPLETE / SCOPED HOST VERIFIED`; V3.5e typed Tactical extension
  persistence/transport `COMPLETE / HOST VERIFIED`
- Evidence-backed Tactical scope and participant authority map. Records the
  identity-preserving TacticalIteration scope mapping, deterministic
  MANUAL -> INTENT adoption, canonical QUEST authority for MANUAL ArcQuest,
  typed Tactical extension boundary, and the remaining persistence/transport
  plus marker-last activation frontier.

`architecture/CANONICAL-STRATEGIC-PLANNING-CENSUS-V3.md`
- `CURRENT`; V3.6a-V3.6d and overall V3.6 `COMPLETE / HOST VERIFIED / DURABLE`
- Evidence-backed Strategic authority map and pure deterministic mapping
  contract: exact `arcKey` grouping to independent STRATEGIC_ARC scope ids,
  typed Strategic extension ownership, FOCUS commitment participation,
  canonical QUEST/source-Orientation reuse, and explicit specialized/runtime
  stop boundaries. Schema 192 and Planning transport v4 provide typed Strategic
  extension persistence; schema 193 adds local marker-last activation after
  set-exact eligible/deferred parity, then ordinary canonical Strategic runtime
  admission with no legacy fallback or competing planning dual-write.

`architecture/CANONICAL-PRODUCT-READ-CENSUS-V3.md`
- `CURRENT`; V3.7a-V3.7c and overall V3.7 `COMPLETE / HOST VERIFIED / DURABLE`
- Product-facing ownership matrix and pure canonical graph projection contract.
  Orientation remains the unique semantic node; Planning, Workspace, Aspect,
  relation and hierarchy state remain independent edges. Records the bulk
  reactive/no-N+1 assembly boundary and zero ordinary legacy semantic or
  hierarchy-authority reads after consumer closure.

`architecture/CANONICAL-COMPATIBILITY-RETIREMENT-V3.md`
- `CURRENT`; V3.8a `COMPLETE / READ-ONLY / UNKNOWN=0`, V3.8b
  `COMPLETE / HOST VERIFIED / DURABLE`
- Tracks schema-194 retirement of `list_items` and `backlog_orders`,
  canonical Workspace BACKLOG authority, historical Restore-only
  compatibility and remaining Context-FK stop boundary.

### Orientation and Workspace refactor

`architecture/orientation-workspace-refactor/PROPOSAL.md`
- `DECIDED`
- Target domain model separating Orientations, configurable Workspaces,
  first-class Aspects, placements, planning, and execution.

`architecture/orientation-workspace-refactor/PLAN.md`
- `DECIDED`
- Detailed incremental migration and feature-preservation plan for the proposed
  Orientation and Workspace refactor.

`architecture/orientation-workspace-refactor/RULES.md`
- `DECIDED`
- Implementation invariants for semantic identity, capabilities, relations,
  assessment history, attribution, queries, migration, and UI authorization.

`architecture/orientation-workspace-refactor/BASELINE.md`
- `CURRENT`
- Verified Phase 0 inventory of current entities, relationships, capabilities,
  navigation contracts, version boundaries, and Desktop sync ownership that a
  future refactor must preserve.

`architecture/orientation-workspace-refactor/baseline-scenarios.json`
- `CURRENT`
- Machine-readable preservation assertions and representative fixture
  scenarios for migration and cross-client comparison.

`architecture/orientation-workspace-refactor/DOMAIN-CONTRACT.md`
- `DECIDED`
- Accepted v1 decisions for domain vocabulary, identity, assessment, relations,
  Workspace capabilities, attribution, filtering, and legacy mapping.

`architecture/orientation-workspace-refactor/domain-contract-v1.json`
- `DECIDED` with historical v1 identifiers
- Machine-readable value sets and contract matrices corresponding to the
  accepted Phase 1 domain contract. Its original `ARTIFACT` and context
  `JOURNAL` registry entries are historical evidence only and are superseded
  by the 2026-09-03 schema-165 hard-removal decision.

`architecture/orientation-workspace-refactor/HIERARCHY-PLACEMENT-CONTRACT-V2.md`
- `DECIDED`
- Accepted Canonical V2 target for the independent structural/visual
  hierarchy. Defines `HierarchyPlacement`, V1/V2 authority boundaries,
  invariants, and H0-H6 cutover stages. P2 is CURRENT production authority.

`architecture/orientation-workspace-refactor/H6-LEGACY-STRUCTURAL-STORAGE-AUDIT.md`
- `CURRENT / COMPLETE`
- Evidence baseline and dependency-ordered retirement plan for surviving
  Canonical V1/legacy structural storage and APIs after H5 closure.


`architecture/orientation-workspace-refactor/PHASE2-IMPLEMENTATION.md`
- `CURRENT`
- Implemented shared KMP Orientation contracts, domain validators, Filter AST
  semantics, and Android read-only compatibility projections. It explicitly
  records that current persistence and UI authority are unchanged.

`architecture/orientation-workspace-refactor/PHASE3-IMPLEMENTATION.md`
- `CURRENT`
- Implemented Room schema 150 canonical shadow persistence, deterministic
  legacy UUIDv5 mappings, idempotent/divergence-blocking bootstrap, atomic
  SnapshotBundle collections, Android exact-version sync acknowledgement, and
  Desktop Android-read-only ownership. Runtime/UI authority remains legacy.

`architecture/orientation-workspace-refactor/PHASE4-IMPLEMENTATION.md`
- `CURRENT`
- Implemented non-UI Main Beacon/Main Beacon Group ownership cutover: canonical
  common fields and tombstones, typed ordered Group membership, transactional
  legacy projections, Desktop compatibility ingress, and unchanged UI.

`architecture/orientation-workspace-refactor/PHASE5-NON-UI-IMPLEMENTATION.md`
- `CURRENT`
- Implemented canonical Aspect lifecycle/hierarchy commands, ordered and
  primary membership, Context compatibility-Workspace binding, and
  non-destructive classification preview. Aspect UI remains unimplemented.

`architecture/orientation-workspace-refactor/PHASE6-FOUNDATION-IMPLEMENTATION.md`
- `CURRENT`
- Implemented Room schema 151 canonical Workspace identity, Context-backed
  compatibility projection and diagnostics, capability projection, atomic
  Android transport, and Desktop read-only ownership. Context runtime/UI
  authority remains unchanged.

`architecture/orientation-workspace-refactor/DIRECTION-CAPABILITY-AUDIT.md`
- `CURRENT` for the verified legacy boundary and `PROPOSED` for the precise
  canonical cutover shape.
- Records the heterogeneous semantic-Direction/Workspace-link row model,
  ordering, auto-link, clipboard, lifecycle, and bidirectional Desktop sync
  constraints that must be split before DIRECTION authority cutover.

`architecture/orientation-workspace-refactor/REMAINING-CAPABILITIES-RESEARCH.md`
- `CURRENT` for the verified source inventory and legacy ownership defects;
  `PROPOSED` for target contracts and migration order.
- Classifies the remaining capabilities as owned collections, placements,
  documents, policies, or presentation; records per-capability migration gates
  and the Android-first continuation after DIRECTION.

`architecture/orientation-workspace-refactor/KEY-PROBLEMS-CAPABILITY-AUDIT.md`
- `CURRENT` for the verified legacy payload boundary and implemented shared
  typed model/config/parser/planner foundation; `PROPOSED` for persistence and
  authority cutover.
- Defines normalized Problem/ref ownership, fail-closed accounting, accepted
  `dateTime` removal, and the safe parallel boundary with DIRECTION.

`architecture/orientation-workspace-refactor/INBOX-CAPABILITY-AUDIT.md`
- `CURRENT` for the verified legacy ownership/cache boundary and implemented
  shared typed model/config/planner foundation; `PROPOSED` for persistence and
  authority cutover.
- Separates canonical Inbox content and owner-visibility config from the local
  rebuildable hashtag association projection.

`architecture/orientation-workspace-refactor/INBOX-SORTING-CAPABILITY-AUDIT.md`
- `CURRENT` for the verified legacy policy boundary and implemented shared
  typed config/parser/planner foundation; `PROPOSED` for persistence, apply
  command, and authority cutover.
- Defines sorting as cross-capability policy with command-scoped target
  dependencies rather than content or an unconditional Inbox dependency.

`architecture/orientation-workspace-refactor/BACKLOG-CAPABILITY-AUDIT.md`
- `CURRENT` for the corrected runtime/order audit and implemented shared typed
  model/config/validator/planner foundation; `PROPOSED` for persistence and
  authority cutover.
- Defines BACKLOG as ordered explicit typed placement, keeps target content in
  its owning domain, retires rebuildable hashtag/hierarchy projections, and
  accounts for `BacklogOrder` without preserving it as order authority.

`architecture/orientation-workspace-refactor/BACKLOG-CUTOVER-PLAN.md`
- `DECIDED` for the staged Android persistence/runtime/transport migration and
  feature-preservation gates.
- Separates the canonical-only schema/repository foundation from the later
  atomic Context-backed hard cutover because `list_items` has broad runtime,
  projection, clipboard, tactical, and transport consumers.

These directories currently contain a mixture of current, historical,
proposed, and reference material.

A document in one of these directories is NOT automatically canonical merely
because it is detailed or recently modified.

When a focused document becomes authoritative for a subsystem, register it
explicitly in this file.

## Legacy and mixed areas

`universal/`
- `MIXED`
- Older notes, prompts, manuals, mechanisms, and ideas.
- Do not treat as current project state without verification.

`desktop/`
- `MIXED`
- Parent-repository material concerning desktop/shared work.
- The actual `apps/day-goals-desktop/` application is a separate Git repository.

`architecture/`
- `REFERENCE`
- Consolidated legacy architecture/reference material.
- Content must be revalidated before being promoted to current architecture.

## Archive

`archive/`
- `HISTORICAL`
- Preserved plans, analyses, code snapshots, and obsolete agent policies.
- Archive material must never override canonical project state.

## Rule for unclassified documents

Until a document is explicitly registered as canonical/current/decided,
treat it as reference material.

For substantial architecture or implementation questions:

1. read the relevant canonical project memory;
2. inspect focused documentation;
3. verify important current facts against repository code when necessary;
4. report conflicts instead of silently merging them.
