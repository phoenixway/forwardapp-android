package com.romankozak.forwardappmobile.sync

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.interfaces.sync.IContentProvider
import com.romankozak.forwardappmobile.core.data.models.sync.FullAppBackup
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.SettingsContent
import com.romankozak.forwardappmobile.core.data.models.sync.decodeCanonicalSnapshotRoot
import com.romankozak.forwardappmobile.shared.contracts.contexts.WorkspaceImportDescriptor
import com.romankozak.forwardappmobile.shared.contracts.contexts.WorkspaceImportSourceMode
import com.romankozak.forwardappmobile.shared.contracts.contexts.WorkspaceSnapshotFormat
import com.romankozak.forwardappmobile.shared.domain.contexts.WorkspaceSnapshotResolver
import com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource
import com.romankozak.forwardappmobile.sync.datasource.SnapshotRestoreCanonicalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber

data class ResolvedImportBundle(
    val snapshotBundle: SnapshotBundle,
    val descriptor: WorkspaceImportDescriptor,
)

@Singleton
class SyncFileService @Inject constructor(
    private val contentProvider: IContentProvider,
    private val localDataSource: FullBackupLocalDataSource,
    private val mergeRepository: MergeRepository,
    private val restoreCanonicalizer: SnapshotRestoreCanonicalizer,
    private val restoreRepository: SnapshotRestoreRepository,
    @ApplicationContext private val context: Context,
) {
    private val tag = "SyncFileService"
    private val workspaceSnapshotResolver = WorkspaceSnapshotResolver(Json { ignoreUnknownKeys = true })
    private val desktopWorkspaceSnapshotSyncAdapter = DesktopWorkspaceSnapshotSyncAdapter()

    private val wifiSnapshotGson = GsonBuilder()
        .registerTypeAdapter(Long::class.java, LongDeserializer())
        .create()

    private val gson = GsonBuilder()
        .registerTypeAdapterFactory(com.romankozak.forwardappmobile.core.data.models.sync.SubjectConversionSnapshotAdapter())
        .registerTypeAdapter(Long::class.java, LongDeserializer())
        .create()

    private val wifiEnvelopeWriter by lazy { WifiSnapshotEnvelopeWriter(gson) }

    private val backupDeviceTag by lazy {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.takeIf { it.isNotBlank() }
        val identifier = androidId ?: run {
            val preferences = context.getSharedPreferences("backup_file_identity", Context.MODE_PRIVATE)
            preferences.getString("id", null) ?: UUID.randomUUID().toString().also {
                preferences.edit().putString("id", it).apply()
            }
        }
        MessageDigest.getInstance("SHA-256")
            .digest("forwardapp-backup:$identifier".toByteArray(Charsets.UTF_8))
            .take(5).joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private fun backupFileName(prefix: String): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
        return "${prefix}_${backupDeviceTag}_$timestamp.json"
    }

    // === Legacy Methods (V1) ===

    suspend fun exportFullBackupToFile(): Result<String> = withContext(Dispatchers.IO) {
        Timber.tag(tag).d( "Attempting to export full backup to file.")
        try {
            val json = createFullBackupJsonString()
            val name = backupFileName("forward_full_backup")

            contentProvider.saveFile(name, json).fold(
                onSuccess = {
                    Timber.tag(tag).i("Full backup successfully exported to file: $name")
                    Result.success("Файл бекапу успішно збережено")
                },
                onFailure = { Result.failure(it) }
            )
        } catch (e: Exception) {
            Timber.tag(tag).e( "Error exporting full backup", e)
            Result.failure(e)
        }
    }

    val wifiSnapshotDirectory: File
        get() = File(context.cacheDir, "wifi-snapshots")

    suspend fun createFullBackupJsonString(): String = serializeVerifiedBackup(loadFullBackup())

    private suspend fun loadFullBackup(): FullAppBackup {
        val snapshotBundle =
            localDataSource
                .loadFullSnapshotBundle()
                .copy(
                    // Context persistence is Restore/input compatibility only
                    // after the Context Big Cut and is not emitted by current exports.
                    contexts = emptyList(),
                )
        val settingsMap = localDataSource.getSettingsSnapshot()

        return FullAppBackup(
            backupSchemaVersion = 2,
            settings = SettingsContent(settingsMap),
            snapshotBundle = snapshotBundle,
        )
    }

    suspend fun writeFullWifiBackup(file: File, onMeasurement: WifiMeasurementListener? = null) =
        withContext(Dispatchers.IO) {
            measureWifiSnapshotPhase(WifiSnapshotPhase.EXPORT, onMeasurement) {
                writeFullWifiBackupJson(file)
                requireWifiSnapshotSize(file.length())
                file.bufferedReader(Charsets.UTF_8).use(::verifyWifiSnapshotWire)
            }
        }

    private suspend fun writeFullWifiBackupJson(file: File) {
        val settings = SettingsContent(localDataSource.getSettingsSnapshot())
        wifiEnvelopeWriter.write(file.wifiSnapshotWriter(), settings, localDataSource::withFullWifiSnapshot)
    }

    suspend fun importFullBackupFromFile(uriString: String): Result<String> =
        withContext(Dispatchers.IO) {
            Timber.tag(tag).d("Attempting to restore full backup from URI: $uriString")
            try {
                val jsonString = contentProvider.readText(uriString).getOrThrow()
                val normalizedJson = sanitizeIncomingBackupJson(jsonString)

                if (normalizedJson.isBlank()) {
                    throw IllegalArgumentException("Backup file is empty")
                }

                val rawRoot = JsonParser.parseString(normalizedJson).asJsonObject
                rawRoot.get("snapshotBundle")?.takeIf { it.isJsonObject }?.asJsonObject?.let {
                    SnapshotBackupWireGuard.requireStableFields(it)
                }
                val backupData = gson.fromJson(normalizedJson, FullAppBackup::class.java)
                val snapshotBundle =
                    requireNotNull(backupData.snapshotBundle) {
                        "Full restore requires a FullAppBackup with snapshotBundle."
                    }
                val rawSnapshotBundle =
                    rawRoot
                        .get("snapshotBundle")
                        ?.takeIf { it.isJsonObject }
                        ?.asJsonObject
                        ?: throw IllegalArgumentException(
                            "FullAppBackup snapshotBundle must be a JSON object.",
                        )

                val restoreInput =
                    normalizeIncomingSnapshotDefaults(
                        CanonicalDayThemeImportGate.requireFullRestoreImportable(
                            rawSnapshotBundle = rawSnapshotBundle,
                            decodedBundle = snapshotBundle,
                        ),
                    )

                if (isEffectivelyEmpty(restoreInput)) {
                    throw IllegalArgumentException(
                        "Backup payload is empty. Refusing to replace current data.",
                    )
                }

                val canonicalBundle = restoreCanonicalizer.canonicalize(restoreInput)

                if (isEffectivelyEmpty(canonicalBundle)) {
                    throw IllegalArgumentException(
                        "Canonical restore payload is empty. Refusing to replace current data.",
                    )
                }

                restoreRepository.replaceWith(canonicalBundle).getOrThrow()

                // Settings are not mutated unless the database replacement succeeded.
                backupData.settings?.settings?.let { settings ->
                    localDataSource.restoreSettings(settings)
                }

                Timber.tag(tag).i(
                    "Full backup successfully restored from URI: $uriString",
                )
                Result.success(
                    "Резервну копію відновлено: ${canonicalBundle.importItemCount()} items",
                )
            } catch (e: Exception) {
                Timber.tag(tag).e(e, "Full backup restore failed.")
                Result.failure(e)
            }
        }

    suspend fun parseBackupFile(uriString: String): Result<FullAppBackup> = withContext(Dispatchers.IO) {
        Timber.tag(tag).d("Parsing backup file from URI: $uriString")
        try {
            val jsonResult = contentProvider.readText(uriString)
            val jsonString = jsonResult.getOrThrow()
            val normalizedJson = sanitizeIncomingBackupJson(jsonString)
            Log.e("FullJsonImport", "parseBackupFile chars=${normalizedJson.length} head=${normalizedJson.take(120)}")

            if (normalizedJson.isBlank()) {
                Timber.tag(tag).w( "Parse failed: Backup file is empty or blank.")
                return@withContext Result.failure(Exception("Backup file is empty"))
            }
            val rawRoot = JsonParser.parseString(normalizedJson).asJsonObject
            rawRoot.get("snapshotBundle")?.takeIf { it.isJsonObject }?.asJsonObject?.let {
                SnapshotBackupWireGuard.requireStableFields(it)
            }
            val backupData = gson.fromJson(normalizedJson, FullAppBackup::class.java)

            backupData.snapshotBundle?.let { snapshotBundle ->
                val rawSnapshotBundle =
                    rawRoot
                        .get("snapshotBundle")
                        ?.takeIf { it.isJsonObject }
                        ?.asJsonObject
                        ?: throw IllegalArgumentException("FullAppBackup snapshotBundle must be a JSON object.")

                CanonicalDayThemeImportGate.requireFullRestoreImportable(
                    rawSnapshotBundle = rawSnapshotBundle,
                    decodedBundle = snapshotBundle,
                )
            }

            Timber.tag(tag).d( "Successfully parsed and validated backup file object.")
            Result.success(backupData)
        } catch (e: Exception) {
            Timber.tag(tag).e( "Failed to parse backup file", e)
            Result.failure(e)
        }
    }

    suspend fun resolveSnapshotBundleForImport(uriString: String): Result<ResolvedImportBundle> = withContext(Dispatchers.IO) {
        Timber.tag(tag).d("Resolving snapshot bundle for import from URI: $uriString")
        try {
            val jsonResult = contentProvider.readText(uriString)
            val jsonString = jsonResult.getOrThrow()
            val normalizedJson = sanitizeIncomingBackupJson(jsonString)
            Result.success(resolveIncomingImportBundle(normalizedJson))
        } catch (e: Exception) {
            Timber.tag(tag).e(e, "Failed to resolve snapshot bundle for import")
            Result.failure(e)
        }
    }

    // === New Snapshot-based Methods (V2) ===

    suspend fun exportFullBackupToFileV2(): Result<String> = withContext(Dispatchers.IO) {
        Timber.tag(tag).d( "Attempting to export snapshot backup to file.")
        try {
            val json = createFullSnapshotJsonString()
            val name = backupFileName("forward_snapshot_backup")

            contentProvider.saveFile(name, json).fold(
                onSuccess = {
                    Timber.tag(tag).i("Full backup successfully exported to file: $name")
                    Result.success("Файл бекапу (V2) успішно збережено")
                },
                onFailure = { Result.failure(it) }
            )
        } catch (e: Exception) {
            Timber.tag(tag).e( "Error exporting snapshot backup", e)
            Result.failure(e)
        }
    }

    suspend fun createFullSnapshotJsonString(): String {
        val snapshotBundle =
            localDataSource
                .loadFullSnapshotBundle()
                .copy(
                    // Keep SnapshotBundle.contexts as a compatibility input shape,
                    // but current Android full exports no longer author it.
                    contexts = emptyList(),
                )
        val settingsMap = localDataSource.getSettingsSnapshot()

        val fullBackup = FullAppBackup(
            backupSchemaVersion = 2,
            settings = SettingsContent(settingsMap),
            snapshotBundle = snapshotBundle,
        )
        return serializeVerifiedBackup(fullBackup)
    }

    private fun serializeVerifiedBackup(backup: FullAppBackup): String {
        val json = gson.toJson(backup)
        verifySerializedSnapshot(JsonParser.parseString(json).asJsonObject)
        return json
    }

    private fun verifySerializedSnapshot(root: com.google.gson.JsonObject) {
        val snapshot = root.getAsJsonObject("snapshotBundle")
        SnapshotBackupWireGuard.requireStableFields(snapshot)
        CanonicalDayThemeImportGate.requireCompleteAssignments(snapshot)
    }

    suspend fun importFullBackupFromFileV2(uriString: String): Result<String> = withContext(Dispatchers.IO) {
        Timber.tag(tag).d( "Attempting to import smart backup (V2) from URI: $uriString")
        try {
            val jsonResult = contentProvider.readText(uriString)
            val jsonString = jsonResult.getOrThrow()
            val normalizedJson = sanitizeIncomingBackupJson(jsonString)
            val backupData = gson.fromJson(normalizedJson, FullAppBackup::class.java)
            val resolvedSnapshotBundle = resolveIncomingImportBundle(normalizedJson).snapshotBundle
            val snapshotBundleToApply =
                normalizeIncomingSnapshotDefaults(resolvedSnapshotBundle)

            if (isEffectivelyEmpty(snapshotBundleToApply)) {
                throw IllegalArgumentException("Backup payload is empty. Nothing to import.")
            }

            mergeRepository.applyServerChanges(snapshotBundleToApply).getOrThrow()

            backupData.settings?.settings?.let {
                localDataSource.restoreSettings(it)
            }

            Timber.tag(tag).i("Smart backup successfully imported and merged from URI: $uriString")
            Result.success("Дані імпортовано: ${snapshotBundleToApply.importItemCount()} items")
        } catch (e: Exception) {
            Timber.tag(tag).e(e, "A critical error occurred during the smart import process.")
            Result.failure(e)
        }
    }

    suspend fun importBackupJsonString(
        jsonString: String,
        restoreSettings: Boolean = true,
        allowEmpty: Boolean = false,
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val (snapshotBundleToApply, settings) = decodeLiveImport(jsonString, restoreSettings)
            Timber.tag("DaySyncImport").d(
                "json import resolved chars=${jsonString.length} ${snapshotBundleToApply.describeDayPayload()}",
            )

            if (isEffectivelyEmpty(snapshotBundleToApply)) {
                if (allowEmpty) return@withContext Result.success(0)
                throw IllegalArgumentException("Backup payload is empty. Nothing to import.")
            }

            mergeRepository.applyServerChanges(snapshotBundleToApply).getOrThrow()
            settings?.let { localDataSource.restoreSettings(it) }

            Result.success(snapshotBundleToApply.importItemCount())
        } catch (e: Exception) {
            Timber.tag(tag).e(e, "A critical error occurred during JSON import.")
            Result.failure(e)
        }
    }

    suspend fun importWifiBackupFile(
        file: File,
        requireEnvelope: Boolean,
        onMeasurement: WifiMeasurementListener? = null,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                if (hasWifiAssessmentArray(file)) {
                    java.io.RandomAccessFile(file, "r").use { input ->
                        withPreparedWifiIndex(file, wifiSnapshotDirectory, onMeasurement = onMeasurement, prepare = { index ->
                            decodeIndexedAssessmentEnvelope(file, input, index, wifiSnapshotGson)
                        }) { snapshot ->
                            applyWifiSnapshot(snapshot, requireEnvelope, onMeasurement, mergeRepository::applyIndexedSnapshot)
                        }
                    }
                } else {
                    val snapshot = measureWifiSnapshotPhase(WifiSnapshotPhase.DECODE, onMeasurement) {
                        decodeWifiBackupFile(file, requireEnvelope)
                    }
                    applyWifiSnapshot(snapshot, requireEnvelope, onMeasurement) { mergeRepository.applyServerChanges(it).getOrThrow() }
                }
                Result.success(Unit)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag(tag).e(error, "Wi-Fi snapshot import failed")
                Result.failure(error)
            }
        }

    private suspend fun applyWifiSnapshot(
        snapshot: SnapshotBundle,
        requireEnvelope: Boolean,
        onMeasurement: WifiMeasurementListener?,
        apply: suspend (SnapshotBundle) -> Unit,
    ) {
        if (requireEnvelope || !snapshot.orientationAssessments.isNullOrEmpty() ||
            !snapshot.orientationAssessmentRevisions.isNullOrEmpty() || !isEffectivelyEmpty(snapshot)) {
            measureWifiSnapshotPhase(WifiSnapshotPhase.MERGE, onMeasurement) {
                if (requireEnvelope) withContext(NonCancellable) { apply(snapshot) } else apply(snapshot)
            }
        }
    }

    private fun decodeWifiBackupFile(file: File, requireEnvelope: Boolean): SnapshotBundle {
        requireWifiSnapshotSize(file.length())
        readWifiSnapshotEnvelope(file, wifiSnapshotGson)?.let { return it }
        if (requireEnvelope) throw WifiSnapshotEnvelopeMissing()
        // A legacy/raw Desktop export still goes through its existing compatibility resolver.
        return decodeLiveImport(file.readText(Charsets.UTF_8), restoreSettings = false).first
    }

    private fun decodeLiveImport(raw: String, restoreSettings: Boolean): Pair<SnapshotBundle, Map<String, String>?> {
        val normalized = normalizeBackupNulls(raw)
        val root = JsonParser.parseString(normalized).asJsonObject
        requireNoLegacyTaskRecurrenceV1(root)
        val bundle = resolveIncomingImportBundle(root) { normalized }.snapshotBundle
        val settings = if (restoreSettings) {
            runCatching { gson.fromJson(root.get("settings"), SettingsContent::class.java)?.settings }.getOrNull()
        } else null
        return bundle to settings
    }

    private fun normalizeIncomingSnapshotDefaults(bundle: SnapshotBundle): SnapshotBundle =
        bundle.copy(
            dayTasks =
                bundle.dayTasks.map { task ->
                    if (task.executionStrictness == null) {
                        task.copy(executionStrictness = "NORMAL")
                    } else {
                        task
                    }
                },
        )

    private fun resolveIncomingImportBundle(normalizedJson: String): ResolvedImportBundle =
        resolveIncomingImportBundle(JsonParser.parseString(normalizedJson).asJsonObject) { normalizedJson }

    private fun resolveIncomingImportBundle(
        jsonObject: com.google.gson.JsonObject,
        compatibilityJson: () -> String,
    ): ResolvedImportBundle {
        val envelope = jsonObject.get("snapshotBundle")?.takeUnless { it.isJsonNull }
        if (envelope != null) {
            require(envelope.isJsonObject) { "FullAppBackup snapshotBundle must be a JSON object." }
            val raw = envelope.asJsonObject
            SnapshotBackupWireGuard.requireStableFields(raw)
            return androidSnapshotImport(raw, gson.fromJson(raw, SnapshotBundle::class.java))
        }

        SnapshotBackupWireGuard.requireStableFields(jsonObject)
        gson.decodeCanonicalSnapshotRoot(jsonObject)?.let { return androidSnapshotImport(jsonObject, it) }
        require(jsonObject.get("e")?.isJsonNull != false) {
            "FullAppBackup snapshotBundle must be a JSON object."
        }
        val desktop = workspaceSnapshotResolver.resolve(compatibilityJson())

        return when {
            desktop?.format == WorkspaceSnapshotFormat.Desktop ->
                ResolvedImportBundle(
                    snapshotBundle =
                        desktopWorkspaceSnapshotSyncAdapter.toSnapshotBundle(desktop.snapshot),
                    descriptor =
                        WorkspaceImportDescriptor(
                            format = WorkspaceSnapshotFormat.Desktop,
                            sourceMode = WorkspaceImportSourceMode.DesktopSnapshot,
                        ),
                )

            hasSnapshotBundleKeys(jsonObject) ->
                androidSnapshotImport(jsonObject, gson.fromJson(jsonObject, SnapshotBundle::class.java))

            else -> error("Unsupported backup format: canonical SnapshotBundle is required.")
        }
    }

    private fun androidSnapshotImport(
        raw: com.google.gson.JsonObject,
        bundle: SnapshotBundle,
    ): ResolvedImportBundle =
        ResolvedImportBundle(
            CanonicalDayThemeImportGate.requireImportable(raw, bundle),
            WorkspaceImportDescriptor(WorkspaceSnapshotFormat.AndroidSnapshotBundleV2, WorkspaceImportSourceMode.SnapshotBundle),
        )

    private fun hasSnapshotBundleKeys(jsonObject: com.google.gson.JsonObject): Boolean {
        return jsonObject.has("contexts") || jsonObject.has("snapshotVersion")
    }

    private fun isEffectivelyEmpty(bundle: SnapshotBundle): Boolean {
        return bundle.importItemCount() == 0
    }

    private fun sanitizeIncomingBackupJson(rawJson: String): String {
        requireNoLegacyTaskRecurrenceV1(rawJson)
        return normalizeBackupNulls(rawJson)
    }

    private fun normalizeBackupNulls(rawJson: String): String =
        rawJson.replace(
            Regex("\"experimentalCapabilityIds\"\\s*:\\s*null"),
            "\"experimentalCapabilityIds\":[]",
        )
}

private fun SnapshotBundle.describeDayPayload(): String {
    val planSample = dayPlans
        .sortedByDescending { it.updatedAt }
        .take(4)
        .joinToString { "${it.id}:${it.date}:v${it.version}:u${it.updatedAt}" }
    val taskSample = dayTasks
        .sortedByDescending { it.updatedAt }
        .take(6)
        .joinToString { "${it.id}:${it.dayPlanId}:v${it.version}:u${it.updatedAt}:${it.title.take(28)}" }
    val focusSample = dayFocusItems
        .sortedByDescending { it.updatedAt }
        .take(4)
        .joinToString { "${it.id}:${it.dayPlanId}:${it.type}:v${it.version}:u${it.updatedAt}" }

    return listOf(
        "plans=${dayPlans.size}",
        "tasks=${dayTasks.size}",
        "focus=${dayFocusItems.size}",
        "runtime=${dayManagementRuntimeState != null}",
        "planSample=$planSample",
        "taskSample=$taskSample",
        "focusSample=$focusSample",
    ).joinToString(" ")
}
