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

Full peer exchanges measure three local phases: full snapshot preparation,
file decoding, and application merge. The technical journal and shared
report show the elapsed milliseconds, highest sampled process Java heap in
bytes, and sample count for each phase that returned control. Sampling runs
at phase entry, approximately every 100 ms during the phase, and at exit.
It uses the process-wide Java heap, so concurrent app work may contribute and
brief peaks can fall between samples. Sampling excludes peer and network
waits. Each result is persisted when the corresponding phase ends so results
from earlier phases remain available if the process later dies. Older
reports omit the optional measurements. Focused app-prod tests for collection,
journal persistence, report parsing and full-exchange behavior passed in
[48304742734](https://github.com/phoenixway/forwardapp-android/actions/runs/48304742734)
on `a86bf25d3`. Physical acceptance requires reports from both updated phones,
with one full exchange initiated by each phone on the same dataset.

Release reports and local event storage pin their JSON field names. The
reader also accepts the compact v1 layout emitted by affected release builds
and re-shares those reports with the canonical field names.

The merge measurement can include up to six durations in `mergeStepMillis`:
preparation, ingress validation and planning, Room mutation and its checks,
projection and relationship validation, recurrence reconciliation and final
checks, and post-merge preparation. Each boundary uses monotonic elapsed
time. The breakdown records reached steps on failure and excludes network
waits. Finishing the Room transaction is counted in the last in-transaction
step. It does not change merge ordering, data authority, or commit behavior.
Focused app-prod tests for compact report and journal compatibility, phase
boundaries, rollback and recurring Realizes passed on `2fc9244fe` in
[48319080456](https://github.com/phoenixway/forwardapp-android/actions/runs/48319080456).
Verification of the minified APK and the breakdown on physical phones is pending.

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

## Outgoing exchange lifecycle

The process-local full-exchange coordinator owns live `QUEUED` / `RUNNING`
state, keyed by normalized peer address, for both manual and automatic calls.
It serializes exchanges across peers. Concurrent calls for the same peer
observe the existing result and do not create a second transfer or journal
entry. Cancelling an observer does not cancel the owner; owner cancellation
is reported to observers as an interrupted exchange without cancelling their
own automatic scheduling loop.

Only the owner records `queued` before acquiring the exchange mutex, then
`running` on transfer admission. Success, failure and cancellation close the
owner's journal entry, including cancellation while queued. Listener-side
incoming import/export records remain distinct diagnostics, outside this
outgoing coordinator. This is not a durable work queue.

Before first read or write, the journal singleton reconciles unfinished
`queued` / `running` records from its previous process lifetime to `cancelled`.
Recovery runs once under a mutex before admitting new entries, so later
collectors and requests cannot interrupt live entries from this process.
Completed records are preserved. Recovery leaves the unknown finish timestamp
unset and explains that completion time is unknown; it does not infer a sync
result or resume data mutation.

The peer card derives busy state from the live coordinator, not journal
history. Manual sync remains visible and enabled between scheduled automatic
rounds. It is disabled for that peer while queued or running, with the
corresponding button label. The global auto-sync switch alone does not
disable manual sync. App-prod compilation and the four focused lifecycle suites
passed run `47352976356` on `f6fd2e0fd`; physical UI acceptance is pending.
