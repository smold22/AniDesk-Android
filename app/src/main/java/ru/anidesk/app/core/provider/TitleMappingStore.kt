package ru.anidesk.app.core.provider

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

class TitleMappingStore(context: Context) : SQLiteOpenHelper(context, "anidesk_title_mapping", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE title_mapping (" +
                "canonical_id INTEGER PRIMARY KEY, " +
                "anixart_id INTEGER UNIQUE, " +
                "yummy_id INTEGER UNIQUE, " +
                "title TEXT NOT NULL DEFAULT '', " +
                "normalized_title TEXT NOT NULL DEFAULT '', " +
                "year INTEGER, " +
                "episodes INTEGER, " +
                "mal_id INTEGER, " +
                "shikimori_id INTEGER, " +
                "updated_at INTEGER NOT NULL DEFAULT 0)",
        )
        db.execSQL("CREATE INDEX idx_title_mapping_normalized ON title_mapping(normalized_title)")
        db.execSQL("CREATE INDEX idx_title_mapping_mal ON title_mapping(mal_id)")
        db.execSQL("CREATE INDEX idx_title_mapping_shikimori ON title_mapping(shikimori_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS title_mapping")
        onCreate(db)
    }

    fun canonicalForAnixart(
        anixartId: Int,
        title: String = "",
        year: Int? = null,
        episodes: Int? = null,
        malId: Int? = null,
        shikimoriId: Int? = null,
    ): Int {
        val existing = anixartId(anixartId)
        if (existing != null) {
            updateMetadata(existing, title, year, episodes, malId, shikimoriId, anixartId = anixartId)
            return existing
        }
        return runCatching {
            writableDatabase.insertOrThrow(
                "title_mapping",
                null,
                values(
                    canonicalId = anixartId,
                    anixartId = anixartId,
                    title = title,
                    year = year,
                    episodes = episodes,
                    malId = malId,
                    shikimoriId = shikimoriId,
                ),
            )
            anixartId
        }.getOrElse {
            queryRow("anixart_id = ?", arrayOf(anixartId.toString()))?.canonicalId ?: anixartId
        }
    }

    fun canonicalForYummy(
        yummyId: Int,
        title: String = "",
        year: Int? = null,
        episodes: Int? = null,
        malId: Int? = null,
    ): Int {
        val existing = queryRow("yummy_id = ?", arrayOf(yummyId.toString()))
        if (existing != null) {
            updateMetadata(existing.canonicalId, title, year, episodes, malId, yummyId = yummyId)
            return existing.canonicalId
        }
        val preferred = YUMMY_ID_BASE + yummyId
        val canonical = if (queryRow("canonical_id = ?", arrayOf(preferred.toString())) == null) {
            preferred
        } else {
            val max = readableDatabase.rawQuery("SELECT MAX(canonical_id) FROM title_mapping", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else YUMMY_ID_BASE
            }
            max + 1
        }
        return runCatching {
            writableDatabase.insertOrThrow(
                "title_mapping",
                null,
                values(
                    canonicalId = canonical,
                    yummyId = yummyId,
                    title = title,
                    year = year,
                    episodes = episodes,
                    malId = malId,
                ),
            )
            canonical
        }.getOrElse {
            queryRow("yummy_id = ?", arrayOf(yummyId.toString()))?.canonicalId ?: canonical
        }
    }

    fun canonicalId(releaseId: Int): Int =
        queryRow("canonical_id = ? OR anixart_id = ?", arrayOf(releaseId.toString(), releaseId.toString()))?.canonicalId
            ?: canonicalForAnixart(releaseId)

    fun rowByCanonical(canonicalId: Int): Row? =
        queryRow("canonical_id = ?", arrayOf(canonicalId.toString()))

    fun anixartId(canonicalId: Int): Int? =
        rowByCanonical(canonicalId)?.anixartId

    fun anixartIdForYummy(yummyId: Int): Int? =
        queryRow("yummy_id = ?", arrayOf(yummyId.toString()))?.anixartId

    fun yummyId(canonicalId: Int): Int? =
        queryRow("canonical_id = ?", arrayOf(canonicalId.toString()))?.yummyId

    fun yummyIdForAnixart(anixartId: Int): Int? =
        queryRow("anixart_id = ?", arrayOf(anixartId.toString()))?.yummyId

    fun link(
        anixartId: Int,
        yummyId: Int,
        title: String = "",
        year: Int? = null,
        episodes: Int? = null,
        malId: Int? = null,
        shikimoriId: Int? = null,
    ) {
        val byAnixart = queryRow("anixart_id = ?", arrayOf(anixartId.toString()))
        if (byAnixart != null) {
            updateMetadata(
                byAnixart.canonicalId,
                title,
                year,
                episodes,
                malId,
                shikimoriId,
                yummyId = yummyId,
            )
            return
        }
        val byYummy = queryRow("yummy_id = ?", arrayOf(yummyId.toString()))
        if (byYummy != null) {
            updateMetadata(
                byYummy.canonicalId,
                title,
                year,
                episodes,
                malId,
                shikimoriId,
                anixartId = anixartId,
            )
            return
        }
        runCatching {
            writableDatabase.insertOrThrow(
                "title_mapping",
                null,
                values(
                    canonicalId = anixartId,
                    anixartId = anixartId,
                    yummyId = yummyId,
                    title = title,
                    year = year,
                    episodes = episodes,
                    malId = malId,
                    shikimoriId = shikimoriId,
                ),
            )
        }
    }

    fun rememberAnixartTitle(
        anixartId: Int,
        title: String,
        year: Int? = null,
        episodes: Int? = null,
        malId: Int? = null,
        shikimoriId: Int? = null,
    ) {
        canonicalForAnixart(anixartId, title, year, episodes, malId, shikimoriId)
    }

    fun findByMalId(malId: Int): Row? =
        queryRow("mal_id = ?", arrayOf(malId.toString()))

    fun findByShikimoriId(shikimoriId: Int): Row? =
        queryRow("shikimori_id = ?", arrayOf(shikimoriId.toString()))

    fun findByMetadata(title: String, year: Int?, episodes: Int?): Row? {
        val normalized = normalizeTitle(title)
        if (normalized.isEmpty()) return null
        val rows = queryRows("normalized_title = ?", arrayOf(normalized))
        return rows.firstOrNull { row ->
            (year == null || row.year == null || row.year == year) &&
                (episodes == null || row.episodes == null || row.episodes == episodes)
        } ?: rows.firstOrNull()
    }

    private fun updateMetadata(
        canonicalId: Int,
        title: String,
        year: Int?,
        episodes: Int?,
        malId: Int?,
        shikimoriId: Int? = null,
        anixartId: Int? = null,
        yummyId: Int? = null,
    ) {
        val row = queryRow("canonical_id = ?", arrayOf(canonicalId.toString())) ?: return
        val cv = ContentValues()
        if (title.isNotBlank()) {
            cv.put("title", title)
            cv.put("normalized_title", normalizeTitle(title))
        }
        if (year != null) cv.put("year", year)
        if (episodes != null) cv.put("episodes", episodes)
        if (malId != null) cv.put("mal_id", malId)
        if (shikimoriId != null) cv.put("shikimori_id", shikimoriId)
        if (anixartId != null && row.anixartId == null) cv.put("anixart_id", anixartId)
        if (yummyId != null && row.yummyId == null) cv.put("yummy_id", yummyId)
        if (cv.size() == 0) return
        cv.put("updated_at", System.currentTimeMillis())
        runCatching { writableDatabase.update("title_mapping", cv, "canonical_id = ?", arrayOf(canonicalId.toString())) }
    }

    private fun values(
        canonicalId: Int,
        anixartId: Int? = null,
        yummyId: Int? = null,
        title: String = "",
        year: Int? = null,
        episodes: Int? = null,
        malId: Int? = null,
        shikimoriId: Int? = null,
    ) = ContentValues().apply {
        put("canonical_id", canonicalId)
        anixartId?.let { put("anixart_id", it) }
        yummyId?.let { put("yummy_id", it) }
        put("title", title)
        put("normalized_title", normalizeTitle(title))
        year?.let { put("year", it) }
        episodes?.let { put("episodes", it) }
        malId?.let { put("mal_id", it) }
        shikimoriId?.let { put("shikimori_id", it) }
        put("updated_at", System.currentTimeMillis())
    }

    private fun queryRow(where: String, args: Array<String>): Row? =
        queryRows(where, args, limit = 1).firstOrNull()

    private fun queryRows(where: String, args: Array<String>, limit: Int = 100): List<Row> =
        runCatching {
            readableDatabase.query(
                "title_mapping",
                COLUMNS,
                where,
                args,
                null,
                null,
                null,
                limit.toString(),
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            Row(
                                canonicalId = cursor.getInt(0),
                                anixartId = if (cursor.isNull(1)) null else cursor.getInt(1),
                                yummyId = if (cursor.isNull(2)) null else cursor.getInt(2),
                                title = cursor.getString(3) ?: "",
                                year = if (cursor.isNull(4)) null else cursor.getInt(4),
                                episodes = if (cursor.isNull(5)) null else cursor.getInt(5),
                                malId = if (cursor.isNull(6)) null else cursor.getInt(6),
                                shikimoriId = if (cursor.isNull(7)) null else cursor.getInt(7),
                            ),
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())

    data class Row(
        val canonicalId: Int,
        val anixartId: Int?,
        val yummyId: Int?,
        val title: String,
        val year: Int?,
        val episodes: Int?,
        val malId: Int?,
        val shikimoriId: Int?,
    )

    companion object {
        const val YUMMY_ID_BASE = 1_000_000_000
        private val COLUMNS = arrayOf(
            "canonical_id",
            "anixart_id",
            "yummy_id",
            "title",
            "year",
            "episodes",
            "mal_id",
            "shikimori_id",
        )

        fun normalizeTitle(raw: String): String {
            val cleaned = raw.lowercase(Locale.getDefault())
                .replace(Regex("[\\[\\](){}«»\"'.,:!?/\\\\|~+*=—–_-]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return cleaned
        }
    }
}
