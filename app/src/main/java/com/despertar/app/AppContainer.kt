package com.despertar.app

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.room.withTransaction
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.*

@Serializable data class Verse(val reference: String, val text: String)
@Serializable data class Bible(val version: Int, val verses: List<Verse>)
@Serializable private data class Line(val text: String, val category: Category, val question: Boolean)
@Serializable private data class Voice(val version: Int, val items: List<Line>)

private val Context.store by preferencesDataStore("preferences")
private val key = stringPreferencesKey("settings")

class Despertar : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
    }
}

object AppContainer {
    lateinit var app: Application
        private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val db by lazy { Room.databaseBuilder(app, LibraryDb::class.java, "despertar.db")
        .addMigrations(migration1To2, migration2To3).build() }
    val scripture by lazy { db.scripture() }
    val dao by lazy { db.library() }
    val prefs by lazy { app.getSharedPreferences("runtime", Context.MODE_PRIVATE) }
    val settings by lazy { app.store.data.map { p -> p[key]?.let { codec.decodeFromString<Settings>(it) } ?: Settings() } }
    val libraryReady = MutableStateFlow(false)
    val ready = CompletableDeferred<Unit>()
    val loadError = MutableStateFlow(false)

    fun init(application: Application) {
        app = application
        scope.launch {
            try {
                install()
                ready.complete(Unit)
            } catch (e: Exception) {
                loadError.value = true
                ready.completeExceptionally(e)
                return@launch
            }
            startServices()
        }
    }

    suspend fun update(change: (Settings) -> Settings) {
        app.store.edit { p ->
            val current = p[key]?.let { codec.decodeFromString<Settings>(it) } ?: Settings()
            p[key] = codec.encodeToString(change(current))
        }
    }

    private suspend fun install() {
        val version = 2
        fun read(name: String) = app.assets.open(name).bufferedReader().use { it.readText() }
        Canon.load(read("canon.json"))
        if (prefs.getInt("pack", 0) < version) {
            val voice = codec.decodeFromString<Voice>(read("voz.json"))
            require(voice.version == 1)
            db.withTransaction {
                dao.seed(voice.items.map { line ->
                    Quote(id = stableId("voz:${line.text}"), text = line.text,
                        kind = if (line.question) Kind.QUESTION else Kind.QUOTE,
                        categories = listOf(line.category), source = Source.BUILTIN)
                })
            }
        }
        libraryReady.value = true
        val manifests = app.assets.list("").orEmpty().filter { it.endsWith(".manifest.json") }.sorted()
        require("rv1909.manifest.json" in manifests)
        for (file in manifests) {
            val edition = codec.decodeFromString<Translation>(read(file))
            require(file == "${edition.id}.manifest.json" && edition.license == "Public Domain")
            if (scripture.manifest(edition.id) != edition) {
                app.assets.open("${edition.id}.json").bufferedReader().use { importTranslation(edition, it) }
            }
        }
        prefs.edit().putInt("pack", version).apply()
    }

    suspend fun pick(cats: Set<Category> = emptySet(), kind: Kind? = null,
                     favorites: Boolean = false, avoid: String? = null): Quote? {
        ready.await()
        return db.withTransaction {
            // Sample kinds independently so the large Bible doesn't crowd out other content.
            val kinds = kind?.let { listOf(it) } ?: Kind.entries.shuffled()
            val filters = cats.map { it.name }.ifEmpty { listOf("") }.shuffled()
            val recent = listOfNotNull(avoid) + dao.recent()
            val pool = mutableListOf<Quote>()
            for (type in kinds) for (cat in filters) {
                val rows = dao.sample(cat, type.name, favorites)
                pool.addAll(rows)
                if (rows.any { it.id !in recent }) break
            }
            choose(pool.distinctBy { it.id }, recent, cats, kind, favorites)?.also {
                dao.mark(it.id, System.currentTimeMillis())
            }?.resolved()
        }
    }

    suspend fun today(next: Boolean = false): String {
        ready.await()
        val day = LocalDate.now().toString()
        val source = settings.first().reader.daily
        if (!next && source == prefs.getInt("dailySource", 0) && prefs.getString("day", "") == day) {
            val old = prefs.getString("today", "").orEmpty()
            if (dao.find(old)?.hidden == false) return old
        }
        val id = (dailyVerse(source) ?: pick(kind = Kind.VERSE))?.id.orEmpty()
        prefs.edit().putInt("dailySource", source).putString("day", day).putString("today", id).apply()
        return id
    }

    suspend fun memorize(q: Quote) = db.withTransaction {
        if (q.memorize) dao.removeCard(q.id) else dao.save(MemorizeCard(q.id))
        dao.learn(q.id, !q.memorize)
    }
}
