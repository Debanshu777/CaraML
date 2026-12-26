package com.debanshu777.caraml.features.chat.data.history

import android.content.Context
import androidx.room.Room

internal fun openChatHistoryDatabase(context: Context): ChatHistoryDatabase =
    Room.databaseBuilder<ChatHistoryDatabase>(
        context = context.applicationContext,
        name = context.noBackupFilesDir.resolve(CHAT_HISTORY_FILE).absolutePath,
    ).buildChatHistory()
