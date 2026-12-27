package com.debanshu777.caraml.features.chat.data.history

import androidx.room.Room
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.numberWithBool

@OptIn(ExperimentalForeignApi::class)
internal fun chatHistoryDirectory(): String {
    val files = NSFileManager.defaultManager
    val directory = checkNotNull(
        files.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask, null, true, null)
            ?.URLByAppendingPathComponent("ChatHistory", isDirectory = true),
    )
    check(files.createDirectoryAtURL(directory, true, null, null))
    // Exclude the directory so the SQLite journal and WAL inherit the same policy as the database.
    check(directory.setResourceValue(NSNumber.numberWithBool(true), NSURLIsExcludedFromBackupKey, null))
    return checkNotNull(directory.path)
}

internal fun openChatHistoryDatabase(): ChatHistoryDatabase =
    Room.databaseBuilder<ChatHistoryDatabase>(name = "${chatHistoryDirectory()}/$CHAT_HISTORY_FILE").buildChatHistory()
