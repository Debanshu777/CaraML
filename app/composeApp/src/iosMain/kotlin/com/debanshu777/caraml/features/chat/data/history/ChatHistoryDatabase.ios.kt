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
internal fun openChatHistoryDatabase(): ChatHistoryDatabase {
    val files = NSFileManager.defaultManager
    val directory = checkNotNull(
        files.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask, null, true, null)
            ?.URLByAppendingPathComponent("ChatHistory", isDirectory = true),
    )
    check(files.createDirectoryAtURL(directory, true, null, null))
    // Exclude the directory so the SQLite journal and WAL inherit the same policy as the database.
    check(directory.setResourceValue(NSNumber.numberWithBool(true), NSURLIsExcludedFromBackupKey, null))
    val path = checkNotNull(directory.URLByAppendingPathComponent(CHAT_HISTORY_FILE)?.path)
    return Room.databaseBuilder<ChatHistoryDatabase>(name = path).buildChatHistory()
}
