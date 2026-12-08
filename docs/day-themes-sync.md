# Day Themes sync contract

Status: CURRENT

This document describes the current cross-client Day Theme persistence and sync
contract. Canonical project state remains authoritative in
`docs/project/STATE.md`.

## Canonical ownership

Current Day Theme state is represented by three canonical collections:

- `themeDefinitions`
- `dayThemes`
- `dayThemeAssignmentDocuments`

They are the runtime, persistence, backup/restore, merge, and sync authority.

There is no current single-document Day Theme source of truth.

## Android persistence

Android Room stores canonical Day Theme state in:

- `theme_definitions`
- `day_themes`
- `day_theme_assignment_documents`

Database migration 146 -> 147 introduced these canonical tables.

Migration 147 -> 148 added the versioned
`day_theme_canonical_bootstrap_state` marker used by
`CanonicalDayThemeBootstrapper`.

The bootstrap converts legacy Day Theme document state into the canonical trio
transactionally and only once for the current bootstrap version.

## Legacy `day_theme_documents`

`day_theme_documents` is not current runtime authority.

It remains only as an intentional legacy migration/bootstrap boundary for old
persisted data.

Current production flows must not project canonical Day Theme state back into
`day_theme_documents` merely to preserve the obsolete representation.

Desktop follows the same rule:

- canonical backups contain the canonical trio;
- `dayThemeDocuments` is cleared after canonical parsing/migration;
- old backups without canonical Day Theme state may be migrated through the
  legacy adapter;
- after ingress, the canonical trio owns state.

## SnapshotBundle and sync transport

SnapshotBundle v2 transports the canonical trio through:

- `themeDefinitions`
- `dayThemes`
- `dayThemeAssignmentDocuments`

Canonical presence is all-or-none. A payload containing only part of the trio
is malformed and must not be silently interpreted as canonical state.

Canonical Day Theme delta sync also uses the trio. Legacy
`dayThemeDocuments` is empty on the current canonical sync path.

## Merge and freshness

Canonical Day Theme merge uses entity freshness rather than the legacy atomic
document representation.

The accepted hierarchy is:

1. higher `version`;
2. when versions are equal, newer `updatedAt`;
3. when both are equal, tombstone state wins over live state.

DayPlan-id remapping is handled when the same logical day is reconciled across
different physical DayPlan ids.

## Dirty state and acknowledgement

Dirty state is tracked across all three canonical collections.

Push acknowledgement is exact-version acknowledgement: only the same entity
version that was actually sent may be marked synced. A newer local edit made
while an older version is in flight must remain dirty.

Desktop exposes the aggregate canonical pending count as `Themes` in Sync
Center. The field name used by some compatibility UI code may still contain the
historical `dayThemeDocuments` term, but that label does not imply legacy
storage authority.

## Verified acceptance

The current canonical path has been verified through:

- real Room migration 146 -> 147 -> 148;
- real `CanonicalDayThemeBootstrapper`;
- bootstrap idempotence;
- foreign-key and SQLite integrity checks;
- Desktop -> Android canonical sync;
- Android edits pulled back to Desktop;
- live delta propagation;
- exact-version acknowledgement closure.

The final live acknowledgement check observed:

    Themes 0
      -> one canonical Day Theme edit
    Themes 1
      -> Push / successful cross-client sync
    Themes 0

Therefore the canonical Day Theme trio is accepted for current cross-client
round-trip, delta, and acknowledgement behavior.

## Compatibility rule

Legacy `day_theme_documents` is migration/bootstrap ingress only.

Current ownership is:

    legacy day_theme_documents
            |
            | migration / bootstrap ingress only
            v
    themeDefinitions
    dayThemes
    dayThemeAssignmentDocuments
            |
            | canonical runtime / persistence / sync
            v
    Desktop <-> SnapshotBundle v2 <-> Android

## Versioned carry rules

The Day Theme definition extension owns an optional `carryRule`. Its existing
definition revision versions the dated decisions together with the carry switch. Enabling
carry captures the selected DayPlan and its start time plus the day's budget and
order. A decision applies after that plan and replaces decisions on or after its date. Earlier decisions stay in effect on earlier days. Opening later days resolves the same
defaults and the original Planning participation on either device, even if
the devices opened different intermediate days. An absent source is pending.
A manual budget edit affects only its Day Theme occurrence. Pause or remove an
individual occurrence to skip that day. Turning off the switch stops new
materialization. Already materialized days keep their facts.

Definitions with an absent rule retain their historical behavior until the
carry switch is explicitly changed. A newer legacy payload which omits the rule
preserves the local rule and switch. Restore uses the state in the backup.
The same rule revision with divergent authored intent is a conflict.
Existing task assignments and Planning commitments keep their current owners.
Rule-generated days use the policy's source participation as provenance.
They do not copy that source's mutable composition relationships to every
future day. Legacy carry retains its prior composition behavior.

For existing automatic version-one Day Themes, Merge accepts different recorded
origins only when both complete Day Theme occurrences agree, all corresponding
Planning content agrees, and a strictly earlier chain of same-theme Planning
participations proves that one origin descends from the other. The closest
proven source wins on both peers. Independent or unverifiable histories remain
conflicts. These records are semantic and outside hierarchy ownership.
