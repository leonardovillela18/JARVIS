package br.com.jarvis.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.android.apksig.ApkVerifier
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.FilterOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class UpdateStatus {
    Idle, Checking, Current, Available, Downloading, Ready, Verifying, Installing, InstallerOpened, Installed, InstallPermission,
    NoRelease, Unavailable, Offline, Timeout, WifiRequired, IntegrityError, StorageError, InstallerError, Canceled,
}

data class UpdateState(
    val installedVersion: String,
    val installedCode: Long,
    val configured: Boolean,
    val automatic: Boolean,
    val wifiOnly: Boolean,
    val checkedAt: Long,
    val latest: UpdateRelease? = null,
    val history: List<UpdateRelease> = emptyList(),
    val progress: Float = 0f,
    val status: UpdateStatus = UpdateStatus.Idle,
    val downloaded: Boolean = false,
)

class UpdateEngine private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("jarvis_ota", Context.MODE_PRIVATE)
    private val pm = context.packageManager
    private val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).identity()
    private val repository = pm.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        .metaData?.getString("br.com.jarvis.update.REPOSITORY").orEmpty()
    private val client = repository.takeIf { repositoryPattern.matches(it) }?.let(::ReleaseClient)
    private val gson = Gson()
    private val downloadFolder = File(context.cacheDir, "verified-updates")
    private val lock = Mutex()
    private val confirmation = MutableStateFlow<Intent?>(null)
    val installConfirmation = confirmation.asStateFlow()

    private val mutable = MutableStateFlow(UpdateState(
        installed.name.orEmpty(), installed.code, client != null, prefs.getBoolean("automatic", true),
        prefs.getBoolean("wifi", true), prefs.getLong("checkedAt", 0),
    ))
    val state = mutable.asStateFlow()

    init {
        val history = (0..4).mapNotNull { index ->
            prefs.getString("history.$index", null)?.let { raw ->
                runCatching { parseRelease(raw, context.packageName) }.getOrNull()
            }
        }
        val latest = prefs.getString("latest", null)?.let { raw ->
            runCatching { parseRelease(raw, context.packageName) }.getOrNull()
        }
        val downloaded = latest?.run { versionCode > installed.code && apkFile(this).isFile } == true
        mutable.update { it.copy(history = history, latest = latest, downloaded = downloaded) }
    }

    fun setAutomatic(value: Boolean) {
        prefs.edit().putBoolean("automatic", value).apply()
        mutable.update { it.copy(automatic = value) }
        schedule()
    }

    fun setWifiOnly(value: Boolean) {
        prefs.edit().putBoolean("wifi", value).apply()
        mutable.update { it.copy(wifiOnly = value) }
    }

    fun schedule() {
        if (client == null) return
        val manager = WorkManager.getInstance(context)
        if (!state.value.automatic) {
            manager.cancelUniqueWork("jarvis-update-check")
            return
        }
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        manager.enqueueUniquePeriodicWork("jarvis-update-check", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    suspend fun check(onlyAutomatic: Boolean = false): Boolean = lock.withLock {
        if (client == null || onlyAutomatic && !state.value.automatic) return@withLock true
        if (state.value.status in setOf(UpdateStatus.Installing, UpdateStatus.InstallerOpened)) return@withLock true
        if (onlyAutomatic && System.currentTimeMillis() - prefs.getLong("lastSuccess", 0) in 0 until 15 * 60_000L) {
            return@withLock true
        }
        status(UpdateStatus.Checking)
        try {
            val text = client.read("latest/download/jarvis-update.json") { input, _, _ ->
                val buffer = ByteArray(24 * 1024 + 1)
                var length = 0
                while (length < buffer.size) {
                    val read = input.read(buffer, length, buffer.size - length)
                    if (read < 0) break
                    length += read
                }
                if (length == buffer.size) throw InvalidUpdate()
                buffer.decodeToString(0, length, throwOnInvalidSequence = true)
            }
            val latest = parseRelease(text, context.packageName)
            val history = (listOf(latest) + state.value.history).distinctBy { it.versionCode }
                .sortedByDescending { it.versionCode }.take(5)
            val checkedAt = System.currentTimeMillis()
            val downloaded = latest.versionCode > installed.code && apkFile(latest).isFile
            withContext(Dispatchers.IO) {
                downloadFolder.listFiles()?.filter { it != apkFile(latest) || !downloaded }?.forEach { it.delete() }
            }
            prefs.edit().putLong("checkedAt", checkedAt).putLong("lastSuccess", checkedAt)
                .putString("latest", gson.toJson(Metadata(latest)))
                .apply { history.forEachIndexed { index, release -> putString("history.$index", gson.toJson(Metadata(release))) } }
                .apply()
            mutable.update {
                it.copy(latest = latest, history = history, checkedAt = checkedAt, downloaded = downloaded,
                    status = when {
                        downloaded -> UpdateStatus.Ready
                        latest.versionCode > installed.code -> UpdateStatus.Available
                        else -> UpdateStatus.Current
                    })
            }
            true
        } catch (error: CancellationException) {
            status(UpdateStatus.Canceled)
            throw error
        } catch (error: Exception) {
            val checkedAt = System.currentTimeMillis()
            prefs.edit().putLong("checkedAt", checkedAt).apply()
            mutable.update { it.copy(checkedAt = checkedAt, status = failure(error)) }
            !error.isTemporaryNetworkError()
        }
    }

    suspend fun download() = lock.withLock {
        val transport = client ?: return@withLock
        val latest = state.value.latest?.takeIf { it.versionCode > installed.code } ?: return@withLock
        val wifiOnly = state.value.wifiOnly
        val network = if (wifiOnly) wifiNetwork() else null
        if (wifiOnly && network == null) {
            status(UpdateStatus.WifiRequired)
            return@withLock
        }
        val part = try {
            withContext(Dispatchers.IO) {
                File.createTempFile("jarvis-", ".apk", context.cacheDir)
            }
        } catch (_: IOException) {
            status(UpdateStatus.StorageError)
            return@withLock
        }
        mutable.update { it.copy(status = UpdateStatus.Downloading, progress = 0f) }
        try {
            transport.read("download/jarvis-${latest.versionCode}/jarvis.apk", network) { input, size, call ->
                if (size >= 0 && size != latest.bytes) throw InvalidUpdate()
                val destination = try { part.outputStream() } catch (error: IOException) { throw StorageError(error) }
                destination.use { output ->
                    val protectedOutput = object : FilterOutputStream(output) {
                        override fun write(buffer: ByteArray, offset: Int, length: Int) {
                            try {
                                output.write(buffer, offset, length)
                            } catch (error: IOException) {
                                throw StorageError(error)
                            }
                        }
                    }
                    verifyBytes(input, latest, protectedOutput, beforeRead = {
                        if (call.isCanceled()) throw IOException("Canceled")
                        if (network != null && wifiNetwork() != network) throw WifiRequired()
                    }, onProgress = { total ->
                        mutable.update { it.copy(progress = total.toFloat() / latest.bytes) }
                    })
                }
            }
            withContext(Dispatchers.IO) {
                verifyArchive(part, latest)
                ensureActive()
                downloadFolder.mkdirs()
                if (!part.renameTo(apkFile(latest))) throw StorageError()
            }
            mutable.update { it.copy(downloaded = true, status = UpdateStatus.Ready) }
        } catch (error: CancellationException) {
            status(UpdateStatus.Canceled)
            throw error
        } catch (error: Exception) {
            status(failure(error))
        } finally {
            part.delete()
        }
    }

    suspend fun installationIntent(): Intent? = lock.withLock {
        val latest = state.value.latest?.takeIf { state.value.downloaded } ?: return@withLock null
        if (!pm.canRequestPackageInstalls()) {
            status(UpdateStatus.InstallPermission)
            return@withLock Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        }
        status(UpdateStatus.Verifying)
        val file = apkFile(latest)
        try {
            withContext(Dispatchers.IO) {
                if (file.length() != latest.bytes) throw InvalidUpdate()
                file.inputStream().use { stream ->
                    verifyBytes(stream, latest, beforeRead = { ensureActive() })
                }
                verifyArchive(file, latest)
            }
        } catch (error: CancellationException) {
            status(UpdateStatus.Canceled)
            throw error
        } catch (_: Exception) {
            mutable.update { it.copy(downloaded = false, status = UpdateStatus.IntegrityError) }
            file.delete()
            return@withLock null
        }
        try {
            status(UpdateStatus.Installing)
            withContext(Dispatchers.IO) { stageInstallation(file, latest.bytes) }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            status(UpdateStatus.InstallerError)
        }
        null
    }

    private suspend fun stageInstallation(file: File, size: Long) {
        val installer = pm.packageInstaller
        val previous = prefs.getInt("installSession", -1)
        if (previous != -1 && installer.getSessionInfo(previous) != null) installer.abandonSession(previous)
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(size)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, size).use { target ->
                    file.inputStream().use { source ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            kotlin.coroutines.coroutineContext.ensureActive()
                            val read = source.read(buffer)
                            if (read < 0) break
                            target.write(buffer, 0, read)
                        }
                    }
                    session.fsync(target)
                }
                val callback = Intent(context, UpdateInstallReceiver::class.java)
                    .setAction(INSTALL_RESULT)
                    .setData(Uri.parse("jarvis-update://session/$id"))
                val pending = PendingIntent.getBroadcast(context, id, callback, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                if (!prefs.edit().putInt("installSession", id).commit()) throw StorageError()
                session.commit(pending.intentSender)
            }
        } catch (error: Exception) {
            runCatching { installer.abandonSession(id) }
            prefs.edit().remove("installSession").apply()
            if (error is CancellationException) status(UpdateStatus.Canceled)
            throw error
        }
    }

    fun takeConfirmation(): Intent? = confirmation.getAndUpdate { null }

    fun installerFailed() {
        val id = prefs.getInt("installSession", -1)
        if (id != -1) runCatching { pm.packageInstaller.abandonSession(id) }
        status(UpdateStatus.InstallerError)
    }

    internal fun installResult(intent: Intent) {
        val id = intent.data?.lastPathSegment?.toIntOrNull() ?: return
        if (intent.action != INSTALL_RESULT || id != prefs.getInt("installSession", -1)) return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val prompt = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (prompt == null) installerFailed() else {
                    status(UpdateStatus.InstallerOpened)
                    confirmation.value = prompt
                }
            }
            PackageInstaller.STATUS_SUCCESS -> finishInstallation(UpdateStatus.Installed)
            PackageInstaller.STATUS_FAILURE_ABORTED -> finishInstallation(UpdateStatus.Canceled)
            else -> finishInstallation(UpdateStatus.InstallerError)
        }
    }

    private fun finishInstallation(result: UpdateStatus) {
        prefs.edit().remove("installSession").apply()
        confirmation.value = null
        status(result)
    }

    private fun status(value: UpdateStatus) {
        mutable.update { it.copy(status = value) }
    }

    private fun wifiNetwork(): Network? {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val active = manager.activeNetwork ?: return null
        return active.takeIf {
            manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private fun apkFile(release: UpdateRelease) =
        File(downloadFolder, "jarvis-${release.versionCode}-${release.sha256}.apk")

    private fun verifyArchive(file: File, release: UpdateRelease) {
        val archive = pm.getPackageArchiveInfo(file.absolutePath, 0)
            ?: throw InvalidUpdate()
        val verification = ApkVerifier.Builder(file).setMinCheckedPlatformVersion(29).build().verify()
        if (!verification.isVerified) throw InvalidUpdate()
        val certificates = verification.signerCertificates.map { it.encoded.sha256() }.toSet()
        verifyIdentity(installed, ApkIdentity(archive.packageName, archive.longVersionCode, archive.versionName, certificates), release)
    }

    private fun failure(error: Exception) = when (error) {
        is NoRelease -> UpdateStatus.NoRelease
        is ReleaseUnavailable -> UpdateStatus.Unavailable
        is InterruptedIOException -> UpdateStatus.Timeout
        is WifiRequired -> UpdateStatus.WifiRequired
        is StorageError -> UpdateStatus.StorageError
        is IOException -> UpdateStatus.Offline
        else -> UpdateStatus.IntegrityError
    }

    private fun PackageInfo.identity() = ApkIdentity(
        packageName, longVersionCode, versionName,
        signingInfo?.apkContentsSigners.orEmpty().map { it.toByteArray().sha256() }.toSet(),
    )

    private data class Metadata(
        val schema: Int, val packageName: String, val versionCode: Long, val versionName: String,
        val sha256: String, val bytes: Long, val notes: String,
    ) {
        constructor(release: UpdateRelease) : this(
            1, release.packageName, release.versionCode, release.versionName,
            release.sha256, release.bytes, release.notes,
        )
    }

    private class StorageError(cause: IOException? = null) : IOException(cause)

    companion object {
        private const val INSTALL_RESULT = "br.com.jarvis.update.INSTALL_RESULT"
        @Volatile private var instance: UpdateEngine? = null

        fun get(context: Context): UpdateEngine = instance ?: synchronized(this) {
            instance ?: UpdateEngine(context.applicationContext).also { instance = it }
        }
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        UpdateEngine.get(context).installResult(intent)
    }
}

class UpdateCheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val completed = UpdateEngine.get(applicationContext).check(onlyAutomatic = true)
        return if (completed || runAttemptCount >= 2) Result.success() else Result.retry()
    }
}
