package com.island.dynamic.di

import android.content.Context
import androidx.room.Room
import com.island.dynamic.data.local.db.AgentDao
import com.island.dynamic.data.local.db.AiChatDao
import com.island.dynamic.data.local.db.AppRuleDao
import com.island.dynamic.data.local.db.ClipboardDao
import com.island.dynamic.data.local.db.HabitDao
import com.island.dynamic.data.local.db.IslandDatabase
import com.island.dynamic.data.local.db.NoteDao
import com.island.dynamic.data.local.db.NotificationHistoryDao
import com.island.dynamic.data.local.db.ShelfDao
import com.island.dynamic.data.local.db.TodoDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
        prettyPrint = true
    }

    @Provides
    @Singleton
    fun provideIslandDatabase(
        @ApplicationContext context: Context
    ): IslandDatabase = Room.databaseBuilder(
        context,
        IslandDatabase::class.java,
        "island_database"
    ).addMigrations(IslandDatabase.MIGRATION_1_2)
        .fallbackToDestructiveMigration()
        .build()

    @Provides
    fun provideNotificationHistoryDao(db: IslandDatabase): NotificationHistoryDao =
        db.notificationHistoryDao()

    @Provides
    fun provideAppRuleDao(db: IslandDatabase): AppRuleDao =
        db.appRuleDao()

    @Provides
    fun provideTodoDao(db: IslandDatabase): TodoDao = db.todoDao()

    @Provides
    fun provideNoteDao(db: IslandDatabase): NoteDao = db.noteDao()

    @Provides
    fun provideClipboardDao(db: IslandDatabase): ClipboardDao = db.clipboardDao()

    @Provides
    fun provideHabitDao(db: IslandDatabase): HabitDao = db.habitDao()

    @Provides
    fun provideAiChatDao(db: IslandDatabase): AiChatDao = db.aiChatDao()

    @Provides
    fun provideAgentDao(db: IslandDatabase): AgentDao = db.agentDao()

    @Provides
    fun provideShelfDao(db: IslandDatabase): ShelfDao = db.shelfDao()
}
