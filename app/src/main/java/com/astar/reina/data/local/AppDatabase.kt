package com.astar.reina.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteTable
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec

/**
 * v1 (Fase 1): caché de traducciones y favoritos. v2 (Fase 2): caché de OCR.
 * v3 (Fase 3): historial de traducciones manuales y «Continuar leyendo».
 * v4 (Fase 4): consumo de cuota de los proveedores en la nube.
 * v5: se elimina la tabla `reading` («Continuar leyendo») con su contenido.
 * Los cambios llegan con AutoMigration (los esquemas se exportan a app/schemas).
 */
@Database(
    entities = [
        TranslationCacheEntity::class, BookmarkEntity::class, OcrCacheEntity::class,
        HistoryEntity::class, QuotaUsageEntity::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5, spec = AppDatabase.DropReading::class),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun translationCacheDao(): TranslationCacheDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun ocrCacheDao(): OcrCacheDao
    abstract fun historyDao(): HistoryDao
    abstract fun quotaUsageDao(): QuotaUsageDao

    @DeleteTable(tableName = "reading")
    class DropReading : AutoMigrationSpec

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "reina.db").build()
    }
}
