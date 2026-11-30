package io.rebble.libpebblecommon.database

import androidx.room.Room
import androidx.room.RoomDatabase
import io.rebble.libpebblecommon.connection.AppContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.OsFamily
import kotlin.native.Platform

internal actual fun getDatabaseBuilder(ctx: AppContext): RoomDatabase.Builder<Database> {
    val directory = databaseDirectory()
    migrateFromDocuments(directory)
    return Room.databaseBuilder<Database>(
        name = "$directory/$DATABASE_FILENAME",
    )
}

/**
 * iOS apps keep their databases in Documents, but on macOS that directory is TCC-protected: asking
 * for access during startup pops a consent prompt that cannot be shown before the app has a window,
 * so the app deadlocks on first launch from a new signature. Application Support has no such gate.
 */
@OptIn(ExperimentalNativeApi::class)
private fun databaseDirectory(): String {
    if (Platform.osFamily != OsFamily.MACOSX) return documentDirectory()
    val support = NSFileManager.defaultManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )?.path ?: error("no Application Support directory")
    val bundleId = NSBundle.mainBundle.bundleIdentifier ?: "coredevices.coreapp.macos"
    val directory = "$support/$bundleId"
    NSFileManager.defaultManager.createDirectoryAtPath(
        path = directory,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    return directory
}

/** Moves a database left in Documents by an older build, once. */
@OptIn(ExperimentalNativeApi::class)
private fun migrateFromDocuments(directory: String) {
    if (Platform.osFamily != OsFamily.MACOSX) return
    val fileManager = NSFileManager.defaultManager
    if (fileManager.fileExistsAtPath("$directory/$DATABASE_FILENAME")) return
    val from = documentDirectory()
    listOf("", "-wal", "-shm").forEach { suffix ->
        val old = "$from/$DATABASE_FILENAME$suffix"
        if (fileManager.fileExistsAtPath(old)) {
            fileManager.moveItemAtPath(old, "$directory/$DATABASE_FILENAME$suffix", error = null)
        }
    }
}

private fun documentDirectory(): String {
    val documentDirectory = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = false,
        error = null,
    )
    return requireNotNull(documentDirectory?.path)
}
