package com.childrentv.launcher.data

import androidx.core.util.AtomicFile
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Atomic JSON configuration store with `.bak` fallback recovery on corruption (REQ-057, REQ-058).
 *
 * Kept strictly isolated from [CrashGuard] so main config corruption never blocks crash recovery.
 */
class AtomicConfigStore(
    private val storageDir: File,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }

    private val primaryFile: File = File(storageDir, PRIMARY_FILE_NAME)
    private val backupFile: File = File(storageDir, BACKUP_FILE_NAME)
    private val atomicPrimary = AtomicFile(primaryFile)
    private val atomicBackup = AtomicFile(backupFile)

    @Synchronized
    fun load(): LauncherPersistedState {
        val primary = readFromAtomic(atomicPrimary)
        return when {
            primary != null -> primary
            else -> {
                val backup = readFromAtomic(atomicBackup)
                if (backup != null) {
                    writeToAtomic(atomicPrimary, backup)
                    backup
                } else {
                    LauncherPersistedState()
                }
            }
        }
    }

    @Synchronized
    fun save(state: LauncherPersistedState) {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        val bytes = json.encodeToString(LauncherStateDto.serializer(), state.toDto()).toByteArray(Charsets.UTF_8)
        writeBytes(atomicPrimary, bytes)
        writeBytes(atomicBackup, bytes)
    }

    private fun readFromAtomic(target: AtomicFile): LauncherPersistedState? =
        runCatching {
            if (!target.baseFile.exists()) return null
            val raw = target.readFully().toString(Charsets.UTF_8)
            json.decodeFromString(LauncherStateDto.serializer(), raw).toDomain()
        }.getOrNull()

    private fun writeToAtomic(
        target: AtomicFile,
        state: LauncherPersistedState,
    ) {
        val bytes = json.encodeToString(LauncherStateDto.serializer(), state.toDto()).toByteArray(Charsets.UTF_8)
        writeBytes(target, bytes)
    }

    private fun writeBytes(
        target: AtomicFile,
        bytes: ByteArray,
    ) {
        val out = target.startWrite()
        try {
            out.write(bytes)
            out.flush()
            target.finishWrite(out)
        } catch (
            @Suppress("TooGenericExceptionCaught")
            e: Throwable,
        ) {
            target.failWrite(out)
            throw e
        }
    }

    companion object {
        private const val PRIMARY_FILE_NAME = "launcher_state_v1.json"
        private const val BACKUP_FILE_NAME = "launcher_state_v1.backup.json"
    }
}
