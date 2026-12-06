package com.astar.reina.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * v1 (Fase 1): caché de traducciones y favoritos. v2 (Fase 2): caché de OCR.
 * v3 (Fase 3): historial de traducciones manuales y «Continuar leyendo».
 * v4 (Fase 4): consumo de cuota de los proveedores en la nube.
 * Las tablas nuevas llegan con AutoMigration (los esquemas se exportan a app/schemas).
 */
@Database(
    entities = [
        TranslationCacheEntity::class, BookmarkEntity::class, OcrCacheEntity::class,
        HistoryEntity::class, ReadingEntity::class, QuotaUsageEntity::class,
    ],
    version = 4,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun translationCacheDao(): TranslationCacheDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun ocrCacheDao(): OcrCacheDao
    abstract fun historyDao(): HistoryDao
    abstract fun readingDao(): ReadingDao
    abstract fun quotaUsageDao(): QuotaUsageDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "reina.db").build()
    }
}
