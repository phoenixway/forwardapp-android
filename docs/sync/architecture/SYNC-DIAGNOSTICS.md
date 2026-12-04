# Android sync diagnostics

Status: CURRENT implementation; focused CI verified; physical acceptance pending.

App-prod compilation and `*SyncDiagnostics*Test,*WifiSyncEventJournalTest` passed
GitHub Actions run `47294899265` on source commit `b003360b9` (2026-12-04).

The device-sync screen can share this phone's diagnostic report from the
journal section. Each saved peer's action menu can fetch its report over
Wi-Fi, preview its source/version and error count, and share that report.
The receiving phone's app must include this endpoint and have its existing
Wi-Fi listener enabled. Local sharing works without network access.

`GET /diagnostics/sync` uses the existing listener and exact current
`X-ForwardApp-Sync-Key` authentication. Missing/wrong keys return 401 before
reading the journal. A 404 from an older peer asks the user to update it.
Fetching diagnostics does not acquire the full-exchange mutex, create a
backup, merge data, or change sync ACK state. There is no automatic upload.

The version-1 JSON envelope has kind `forwardapp-sync-diagnostics`, a creation
timestamp, app version/build, Android version/API, device manufacturer/model,
and the latest 50 local journal events. Events retain peer name/address,
operation mode, stage, outcome, start/end timestamps and safe error category.
New events also record up to 16 timestamped stage transitions and a bounded
stack/cause chain: up to four exception classes with 20 frames each, maximum
8192 characters. Exception messages and suppressed exceptions are omitted
because they can contain keys, SQL bindings or snapshot content. Old records
remain readable without traces/timings; no history is reconstructed.

Diagnostics are device-local metadata (`SEMANTIC_NOT_HIERARCHY`), outside
SnapshotBundle, backup and all domain/hierarchy migration lanes. They never
include pairing configuration, raw logcat, raw debug dumps or the database.
The report retains device and LAN identifiers; sharing is explicitly invoked.

The client rejects responses over 1 MiB, unknown report versions and invalid
reports, and parses only known fields. Connect timeout is 10 seconds and
request timeout is 30 seconds. Redirects are disabled to avoid forwarding
the pairing header. Received reports preserve the remote metadata when shared.

Android sharing writes a uniquely named JSON file under private cache
`sync-diagnostics/`, with a dedicated non-exported FileProvider and a read-only
URI grant. Preparing a report removes cache files older than seven days;
the OS may evict cache files earlier. Fetch errors remain visible in the sync
screen and do not replace the local journal.
