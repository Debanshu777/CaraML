package com.debanshu777.caraml.features.chat.data.history

import androidx.room.Room

internal fun openChatHistoryDatabase(path: String): ChatHistoryDatabase =
    Room.databaseBuilder<ChatHistoryDatabase>(name = path).buildChatHistory()
