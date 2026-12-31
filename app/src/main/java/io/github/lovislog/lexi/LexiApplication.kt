package io.github.lovislog.lexi

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class LexiApplication : Application() {
    internal val settings by lazy { ProviderSettings(this) }
    internal val appearance by lazy { AppearanceSettings(this) }
    internal val lookupService by lazy { LookupService() }
    internal val lookupTaskManager by lazy {
        LookupTaskManager(CoroutineScope(SupervisorJob() + Dispatchers.IO), repository::lookupStreaming)
    }
    internal val repository by lazy {
        val database = Room.databaseBuilder(this, LexiDatabase::class.java, "lexi.db")
            .addMigrations(LexiMigration1To2, LexiMigration2To3, LexiMigration3To4)
            .build()
        LexiRepository(database, settings, contentResolver, lookupService)
    }
}
