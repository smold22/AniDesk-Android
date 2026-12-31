package ru.anidesk.app.core.provider

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ru.anidesk.app.core.network.Dubber
import ru.anidesk.app.core.network.DubbersResponse
import ru.anidesk.app.core.network.Episode
import ru.anidesk.app.core.network.EpisodesResponse
import ru.anidesk.app.core.network.LoginResponse
import ru.anidesk.app.core.network.PageableResponse
import ru.anidesk.app.core.network.Profile
import ru.anidesk.app.core.network.ProfileResponse
import ru.anidesk.app.core.network.ProfileToken
import ru.anidesk.app.core.network.Release
import ru.anidesk.app.core.network.ReleaseResponse
import ru.anidesk.app.core.network.ReleaseStatus
import ru.anidesk.app.core.network.Source
import ru.anidesk.app.core.network.SourcesResponse
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore

class YummyAnimeProvider(
    private val mappingStore: TitleMappingStore,
    private val authStore: YummyAuthStore,
) : FallbackSource {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        coerceInputValues = true
    }

    private val client = HttpClient(OkHttp) {
        expectSuccess = true
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpRequestRetry) {
            maxRetries = 2
            retryIf { _, response -> response.status.value in 500..599 }
            retryOnExceptionIf { _, cause ->
                cause is ConnectException ||
                    cause is UnknownHostException ||
                    cause is NoRouteToHostException ||
                    cause is SocketTimeoutException ||
                    cause is IOException
            }
            exponentialDelay(base = 2.0, baseDelayMs = 500, maxDelayMs = 2_000)
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 20_000
            requestTimeoutMillis = 40_000
            socketTimeoutMillis = 40_000
        }
    }

    private val videoCache = ConcurrentHashMap<Int, CachedVideos>()
    private val detailsCache = ConcurrentHashMap<Int, CachedDetails>()
    private val descriptionCache = ConcurrentHashMap<Int, String>()
    private val authMutex = Mutex()

    fun authToken(): String? = authStore.token

    fun clearAuth() {
        authStore.clear()
    }

    private fun requireToken(): String =
        authStore.token ?: throw IllegalStateException("Войдите в аккаунт YummyAnime")

    private fun HttpRequestBuilder.applyYummyHeaders(token: String? = null) {
        header("User-Agent", USER_AGENT)
        header("X-Application", APPLICATION_TOKEN)
        header("Lang", "ru")
        if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
    }

    override suspend fun signIn(login: String, password: String): LoginResponse {
        val response = client.post("$YANI_BASE_URL/profile/login") {
            applyYummyHeaders()
            expectSuccess = false
            contentType(ContentType.Application.Json)
            setBody(YaniLoginBody(login = login.trim(), password = password))
        }
        val raw = response.bodyAsText()
        if (!response.status.isSuccess()) {
            val error = runCatching { json.decodeFromString<YaniErrorBody>(raw) }.getOrNull()
            val captcha = response.status.value == 420 || error?.errorCode == 420 ||
                error?.error.orEmpty().contains("капч", ignoreCase = true) ||
                error?.error.orEmpty().contains("captcha", ignoreCase = true)
            throw IllegalStateException(
                when {
                    captcha -> "YummyAnime требует подтверждение капчей"
                    else -> error?.error?.takeIf { it.isNotBlank() }
                        ?: error?.errorTitle?.takeIf { it.isNotBlank() }
                        ?: "YummyAnime: HTTP ${response.status.value}"
                },
            )
        }
        val loginResponse = json.decodeFromString<YaniLoginResponse>(raw).response
        val token = loginResponse.token
        if (token.isBlank()) {
            val error = runCatching { json.decodeFromString<YaniErrorBody>(raw) }.getOrNull()
            throw IllegalStateException(
                error?.error?.takeIf { it.isNotBlank() }
                    ?: error?.errorTitle?.takeIf { it.isNotBlank() }
                    ?: if (!loginResponse.success) "Неверный логин или пароль" else "YummyAnime не вернул токен"
            )
        }
        val profile = get<YaniProfileResponse>("/profile", authenticated = true, explicitToken = token).response
        if (profile.id <= 0) throw IllegalStateException("YummyAnime не вернул профиль")
        val avatar = profile.avatars?.bestUrl().orEmpty()
        authStore.save(token, profile.id, profile.nickname, avatar)
        return LoginResponse(
            code = 0,
            profile = Profile(id = profile.id, login = profile.nickname, avatar = avatar),
            profileToken = ProfileToken(token = token),
        )
    }

    override suspend fun profile(id: Int): ProfileResponse {
        val token = requireToken()
        val dto = get<YaniProfileResponse>("/profile", authenticated = true).response
        val avatar = dto.avatars?.bestUrl().orEmpty()
        authStore.save(token, dto.id, dto.nickname, avatar)
        return ProfileResponse(
            code = 0,
            profile = Profile(id = dto.id, login = dto.nickname, avatar = avatar),
            isMyProfile = true,
        )
    }

    override suspend fun history(page: Int): PageableResponse<Release> {
        val token = requireToken()
        val safePage = page.coerceAtLeast(0)
        val rows = get<YaniWrapList<YaniWatchHistoryItem>>("/video/watch-history", authenticated = true) {
            parameter("limit", PAGE_SIZE)
            parameter("offset", safePage * PAGE_SIZE)
        }.response
        val releases = enrichReleases(rows.distinctBy { it.animeId }.map { item ->
            val canonical = mappingStore.canonicalForYummy(item.animeId, item.title)
            mappingStore.anixartId(canonical)?.let { anixartId ->
                mappingStore.link(anixartId = anixartId, yummyId = item.animeId, title = item.title)
            }
            val poster = item.poster?.bestUrl().orEmpty()
            Release(id = canonical, titleRu = item.title, poster = poster, image = poster)
        })
        return PageableResponse(
            code = 0,
            content = releases,
            currentPage = safePage,
            totalPageCount = if (rows.size < PAGE_SIZE) safePage + 1 else Int.MAX_VALUE,
            totalCount = releases.size,
        )
    }

    override suspend fun favorites(page: Int): PageableResponse<Release> {
        val token = requireToken()
        val userId = authStore.profileId.takeIf { it > 0 } ?: throw IllegalStateException("Профиль YummyAnime не загружен")
        val safePage = page.coerceAtLeast(0)
        val rows = try {
            get<YaniWrapList<YaniUserAnimeItem>>(
                "/users/$userId/lists/$FAVORITES_LIST_ID",
                authenticated = true,
            ).response
        } catch (e: Exception) {
            android.util.Log.w("YummyDebug", "favorites userId=$userId failed: ${e.javaClass.simpleName}: ${e.message}")
            throw e
        }.sortedByDescending { it.date ?: 0L }.distinctBy { it.animeId }
        android.util.Log.d("YummyDebug", "favorites userId=$userId rows=${rows.size} first=${rows.firstOrNull()}")
        val slice = rows.drop(safePage * PAGE_SIZE).take(PAGE_SIZE)
        val releases = enrichReleases(slice.mapNotNull { item ->
            val animeId = item.animeId ?: return@mapNotNull null
            val canonical = mappingStore.canonicalForYummy(animeId, item.title, item.year)
            mappingStore.anixartId(canonical)?.let { anixartId ->
                mappingStore.link(anixartId = anixartId, yummyId = animeId, title = item.title, year = item.year)
            }
            val poster = item.poster?.bestUrl().orEmpty()
            Release(
                id = canonical,
                titleRu = item.title,
                poster = poster,
                image = poster,
                year = item.year?.toString().orEmpty(),
                grade = item.rating ?: 0.0,
            )
        })
        return PageableResponse(
            code = 0,
            content = releases,
            currentPage = safePage,
            totalPageCount = if ((safePage + 1) * PAGE_SIZE >= rows.size) safePage + 1 else Int.MAX_VALUE,
            totalCount = rows.size,
        )
    }

    override suspend fun addFavorite(releaseId: Int) {
        setFavorite(releaseId, enabled = true)
    }

    override suspend fun removeFavorite(releaseId: Int) {
        setFavorite(releaseId, enabled = false)
    }

    private suspend fun refreshAuthToken(): String = authMutex.withLock {
        val current = requireToken()
        val raw = client.get("$YANI_BASE_URL/profile/token") {
            applyYummyHeaders(current)
        }.bodyAsText().trim()
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull()
        val rootObject = root as? JsonObject
        val responseNode = rootObject?.get("response") ?: rootObject?.get("token") ?: root
        val fresh = when (responseNode) {
            is JsonPrimitive -> if (responseNode.isString) responseNode.content else ""
            is JsonObject -> (responseNode["token"] as? JsonPrimitive)
                ?.takeIf { it.isString }
                ?.content
                .orEmpty()
            else -> if (root == null && raw.isNotBlank() && !raw.startsWith("{") && !raw.startsWith("[")) raw else ""
        }.trim()
        if (fresh.isBlank()) throw IllegalStateException("YummyAnime не обновил токен")
        authStore.save(fresh, authStore.profileId, authStore.login, authStore.avatar)
        fresh
    }

    private suspend fun mutateAuthenticated(request: suspend (String) -> Unit) {
        val token = requireToken()
        try {
            request(token)
        } catch (e: ClientRequestException) {
            if (e.response.status.value != 401) throw e
            request(refreshAuthToken())
        }
    }

    private suspend fun setFavorite(releaseId: Int, enabled: Boolean) {
        val yummyId = resolveYummyId(releaseId)
            ?: throw NoSuchElementException("YummyAnime id not found for release $releaseId")
        val path = "$YANI_BASE_URL/anime/$yummyId/list/fav"
        mutateAuthenticated { token ->
            if (enabled) {
                client.put(path) {
                    applyYummyHeaders(token)
                    contentType(ContentType.Application.Json)
                    setBody(YaniFavoriteBody(System.currentTimeMillis() / 1_000L))
                }
            } else {
                client.delete(path) {
                    applyYummyHeaders(token)
                }
            }
        }
    }

    override suspend fun addToHistory(releaseId: Int, sourceId: Int, position: Int) {
        val token = requireToken()
        val videoId = runCatching {
            loadVideos(releaseId).firstOrNull { it.position == position }?.videoId
        }.getOrNull() ?: return
        client.put("$YANI_BASE_URL/video/$videoId") {
            applyYummyHeaders(token)
            contentType(ContentType.Application.Json)
            setBody(YaniPutVideoBody(time = 0, duration = 0))
        }
    }

    override suspend fun deleteFromHistory(releaseId: Int) {
        val token = requireToken()
        val ids = runCatching { loadVideos(releaseId).map { it.videoId } }.getOrNull().orEmpty()
        val affected = ids + listOfNotNull(resolveYummyId(releaseId))
        if (affected.isNotEmpty()) {
            client.delete("$YANI_BASE_URL/video") {
                applyYummyHeaders(token)
                contentType(ContentType.Application.Json)
                setBody(YaniDeleteVideosBody(affected.distinct()))
            }
        }
    }

    override suspend fun searchReleases(page: Int, query: String): List<Release> {
        val items = get<YaniWrapList<YaniListItem>>("/anime") {
            if (query.isNotBlank()) parameter("q", query)
            parameter("sort", "top")
            parameter("sort_forward", true)
            parameter("limit", PAGE_SIZE)
            parameter("offset", page.coerceAtLeast(0) * PAGE_SIZE)
        }.response
        items.forEach { if (it.description.isNotBlank()) descriptionCache[it.animeId] = it.description }
        return enrichReleases(items.map { it.toRelease() })
    }

    override suspend fun filterReleases(
        page: Int,
        sort: Int,
        statusId: Int?,
        categoryId: Int?,
        country: String?,
        startYear: Int?,
        endYear: Int?,
        season: Int?,
        genres: List<String>,
        types: List<Int>,
        ageRatings: List<Int>,
    ): PageableResponse<Release> {
        val safePage = page.coerceAtLeast(0)
        val countryGenres = yaniCountry(country)
        val rawItems = get<YaniWrapList<YaniListItem>>("/anime") {
            parameter("sort", yaniSort(sort))
            parameter("sort_forward", yaniSortForward(sort))
            parameter("limit", PAGE_SIZE)
            parameter("offset", safePage * PAGE_SIZE)
            yaniStatus(statusId)?.let { parameter("status", it) }
            yaniCategory(categoryId)?.let { parameter("types", it) }
            (countryGenres + genres.mapNotNull { yaniGenreId(it) }).forEach { parameter("genres", it) }
            startYear?.let { parameter("from_year", it) }
            endYear?.let { parameter("to_year", it) }
            yaniSeason(season)?.let { parameter("season", it) }
            ageRatings.forEach { parameter("min_age", it) }
        }.response
        rawItems.forEach { if (it.description.isNotBlank()) descriptionCache[it.animeId] = it.description }
        val items = rawItems.filter { matchesCountry(it, country) }
        val lastPage = rawItems.size < PAGE_SIZE
        return PageableResponse(
            code = 0,
            content = enrichReleases(items.map { it.toRelease() }),
            currentPage = safePage,
            totalPageCount = if (lastPage) safePage + 1 else Int.MAX_VALUE,
            totalCount = items.size,
        )
    }

    override suspend fun releaseInfo(id: Int): ReleaseResponse {
        val yummyId = resolveYummyId(id)
            ?: throw NoSuchElementException("YummyAnime id not found for release $id")
        val details = get<YaniDetailsResponse>("/anime/$yummyId").response
        val animeId = details.animeId ?: yummyId
        val row = mappingStore.canonicalForYummy(
            yummyId = animeId,
            title = details.title,
            year = details.year,
            episodes = details.episodes?.count,
            malId = details.remoteIds?.myAnimeListId,
        )
        mappingStore.anixartId(row)?.let { anixartId ->
            mappingStore.link(
                anixartId = anixartId,
                yummyId = animeId,
                title = details.title,
                year = details.year,
                episodes = details.episodes?.count,
                malId = details.remoteIds?.myAnimeListId,
            )
        }
        val release = details.toRelease(row, descriptionCache[animeId].orEmpty())
        val listState = if (authStore.token != null) {
            runCatching {
                get<YaniListStateResponse>("/anime/$animeId/list", authenticated = true).response
            }.getOrNull()
        } else {
            null
        }
        return ReleaseResponse(
            code = 0,
            release = release.copy(isFavorite = listState?.isFavorite ?: false),
        )
    }

    override suspend fun getDubbers(releaseId: Int): DubbersResponse {
        val videos = loadVideos(releaseId)
        val dubbers = videos
            .distinctBy { it.dubbing }
            .map { video ->
                Dubber(
                    id = stableId(video.dubbing),
                    name = video.dubbing,
                    isSub = video.dubbing.contains("суб", ignoreCase = true),
                    episodeCount = videos.count { it.dubbing == video.dubbing },
                )
            }
            .sortedByDescending { it.episodeCount }
        return DubbersResponse(code = 0, types = dubbers)
    }

    override suspend fun getDubberSources(releaseId: Int, dubberId: Int): SourcesResponse {
        val videos = loadVideos(releaseId).filter { stableId(it.dubbing) == dubberId }
        val sources = videos
            .distinctBy { it.player }
            .map { video ->
                Source(
                    id = stableId(video.player),
                    name = video.player,
                    episodeCount = videos.count { it.player == video.player },
                )
            }
            .sortedWith(compareBy<Source> { playerPriority()(it.name) }.thenBy { it.name })
        return SourcesResponse(code = 0, sources = sources)
    }

    override suspend fun getEpisodes(
        releaseId: Int,
        dubberId: Int,
        sourceId: Int,
        sort: Int,
    ): EpisodesResponse {
        val videos = loadVideos(releaseId)
            .filter { stableId(it.dubbing) == dubberId && stableId(it.player) == sourceId }
            .sortedBy { it.position }
        val episodes = videos.map { video ->
            Episode(
                id = video.videoId.toLong(),
                position = video.position,
                name = "Серия ${video.position}",
                url = video.url,
                iframe = true,
            )
        }
        return EpisodesResponse(code = 0, episodes = episodes)
    }

    fun canonicalId(releaseId: Int): Int = mappingStore.canonicalId(releaseId)

    private fun resolveYummyId(releaseId: Int): Int? {
        val canonical = mappingStore.canonicalId(releaseId)
        mappingStore.yummyId(canonical)?.let { return it }
        if (canonical >= TitleMappingStore.YUMMY_ID_BASE) {
            return canonical - TitleMappingStore.YUMMY_ID_BASE
        }
        val row = mappingStore.rowByCanonical(canonical) ?: return null
        if (row.title.isNotBlank()) {
            mappingStore.findByMetadata(row.title, row.year, row.episodes)?.yummyId?.let { return it }
        }
        return null
    }

    private suspend fun loadVideos(releaseId: Int): List<VideoEntry> {
        val yummyId = resolveYummyId(releaseId)
            ?: throw NoSuchElementException("YummyAnime id not found for release $releaseId")
        val cached = videoCache[yummyId]
        if (cached != null && System.currentTimeMillis() - cached.at < CACHE_TTL_MS) {
            return cached.videos
        }
        val response = get<YaniVideosResponse>("/anime/$yummyId/videos")
        val videos = response.response.mapNotNull { video ->
            val position = video.number.trim().substringBefore('-').substringBefore('.').toIntOrNull()
                ?: return@mapNotNull null
            if (video.iframeUrl.isBlank()) return@mapNotNull null
            val dubbing = video.data.dubbing.ifBlank { "Озвучка" }
            val player = video.data.player.ifBlank { "Kodik" }
            VideoEntry(
                videoId = video.videoId,
                dubbing = dubbing,
                player = player,
                position = position,
                url = video.iframeUrl,
            )
        }
        videoCache[yummyId] = CachedVideos(videos, System.currentTimeMillis())
        return videos
    }

    private suspend inline fun <reified T> get(
        path: String,
        authenticated: Boolean = false,
        explicitToken: String? = null,
        block: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {},
    ): T = client.get("$YANI_BASE_URL$path") {
        applyYummyHeaders(if (authenticated) explicitToken ?: authStore.token else null)
        block()
    }.body()

    private suspend fun enrichReleases(releases: List<Release>): List<Release> {
        val semaphore = Semaphore(4)
        return coroutineScope {
            releases.map { release ->
                async(Dispatchers.IO) {
                    if (release.episodesTotal != null && release.grade > 0.0) return@async release
                    val yummyId = resolveYummyId(release.id) ?: return@async release
                    val cached = detailsCache[yummyId]?.takeIf {
                        System.currentTimeMillis() - it.at < DETAILS_CACHE_TTL_MS
                    }
                    val details = cached ?: semaphore.acquire().let {
                        try {
                            runCatching { get<YaniDetailsResponse>("/anime/$yummyId").response }
                                .onFailure { android.util.Log.w("YummyDebug", "enrich $yummyId failed: ${it.javaClass.simpleName}: ${it.message}") }
                                .getOrNull()
                                ?.let { d ->
                                    CachedDetails(
                                        aired = d.episodes?.aired,
                                        count = d.episodes?.count,
                                        grade = d.rating?.average ?: 0.0,
                                        status = d.animeStatus?.title,
                                        malId = d.remoteIds?.myAnimeListId,
                                        shikimoriId = d.remoteIds?.shikimoriId,
                                        at = System.currentTimeMillis(),
                                    ).also { detailsCache[yummyId] = it }
                                }
                        } finally {
                            semaphore.release()
                        }
                    }
                    val row = mappingStore.rowByCanonical(release.id)
                    val episodes = details?.count?.takeIf { it > 0 } ?: row?.episodes?.takeIf { it > 0 }
                    val aired = details?.aired?.takeIf { it > 0 }
                    android.util.Log.d("YummyDebug", "enrich id=${release.id} yummy=$yummyId count=${details?.count} aired=${details?.aired} grade=${details?.grade} rowEp=${row?.episodes}")
                    if (details != null && (episodes != null || details.malId != null)) {
                        mappingStore.canonicalForYummy(
                            yummyId = yummyId,
                            title = release.titleRu,
                            year = release.year.toIntOrNull(),
                            episodes = episodes,
                            malId = details.malId,
                        )
                    }
                    release.copy(
                        episodesReleased = aired ?: release.episodesReleased?.takeIf { it > 0 },
                        episodesTotal = episodes ?: release.episodesTotal?.takeIf { it > 0 },
                        grade = if (release.grade > 0.0) release.grade else (details?.grade ?: 0.0),
                        status = details?.status?.let { ReleaseStatus(name = it) } ?: release.status,
                    )
                }
            }.map { it.await() }
        }
    }

    private fun YaniListItem.toRelease(): Release {
        val cached = detailsCache[animeId]?.takeIf {
            System.currentTimeMillis() - it.at < DETAILS_CACHE_TTL_MS
        }
        val row = mappingStore.rowByCanonical(mappingStore.canonicalForYummy(animeId, title, year))
        val canonical = mappingStore.canonicalForYummy(
            yummyId = animeId,
            title = title,
            year = year,
            episodes = cached?.count ?: row?.episodes,
            malId = cached?.malId ?: remoteIds?.myAnimeListId,
        )
        mappingStore.anixartId(canonical)?.let { anixartId ->
            mappingStore.link(anixartId = anixartId, yummyId = animeId, title = title, year = year)
        }
        return Release(
            id = canonical,
            titleRu = title,
            poster = poster?.bestUrl().orEmpty(),
            image = poster?.bestUrl().orEmpty(),
            year = year?.toString().orEmpty(),
            description = description,
            rating = rating?.average ?: 0.0,
            grade = cached?.grade ?: 0.0,
            episodesReleased = cached?.aired?.takeIf { it > 0 },
            episodesTotal = cached?.count?.takeIf { it > 0 } ?: row?.episodes?.takeIf { it > 0 },
            status = cached?.status?.let { ReleaseStatus(name = it) } ?: animeStatus?.title?.let { ReleaseStatus(name = it) },
        )
    }

    private fun YaniDetails.toRelease(canonicalId: Int, fallbackDescription: String = ""): Release = Release(
        id = canonicalId,
        titleRu = title,
        titleAlt = otherTitles.joinToString(", "),
        poster = poster?.bestUrl().orEmpty(),
        image = poster?.bestUrl().orEmpty(),
        description = description.ifBlank { fallbackDescription },
        year = year?.toString().orEmpty(),
        genres = genres.joinToString(", ") { it.title },
        country = when {
            genres.any { isNonJapanese(it) } -> "Не японское"
            genres.isNotEmpty() -> "Япония"
            else -> ""
        },
        director = creators.joinToString(", ") { it.title },
        studio = studios.joinToString(", ") { it.title },
        rating = rating?.average ?: 0.0,
        grade = rating?.average ?: 0.0,
        status = animeStatus?.title?.let { ReleaseStatus(name = it) },
        ageRating = minAge?.value ?: 0,
        episodesReleased = episodes?.aired?.takeIf { it > 0 },
        episodesTotal = episodes?.count?.takeIf { it > 0 },
        screenshots = emptyList(),
    )

    private fun YaniPoster.bestUrl(): String {
        val raw = fullsize ?: mega ?: big ?: medium ?: small ?: return ""
        return if (raw.startsWith("//")) "https:$raw" else raw
    }

    private fun playerPriority(): (String) -> Int = { name ->
        val lower = name.lowercase()
        when {
            lower.contains("aksor") -> 0
            lower.contains("cvh") -> 1
            lower.contains("kodik") -> 2
            lower.contains("alloha") -> 4
            else -> 3
        }
    }

    private fun yaniSort(sort: Int): String = when (sort) {
        1 -> "rating"
        2 -> "year"
        3 -> "views"
        else -> "id"
    }

    private fun yaniSortForward(sort: Int): Boolean = sort != 0

    private fun yaniStatus(statusId: Int?): String? = when (statusId) {
        1 -> "released"
        2 -> "ongoing"
        3 -> "announcement"
        else -> null
    }

    private fun yaniCategory(categoryId: Int?): String? = when (categoryId) {
        1 -> "tv"
        2 -> "movie"
        3 -> "ova"
        else -> null
    }

    private fun yaniCountry(country: String?): List<String> = when (country?.trim()) {
        "Китай" -> listOf("107")
        else -> emptyList()
    }

    private fun matchesCountry(item: YaniListItem, country: String?): Boolean = when (country?.trim()) {
        "Япония" -> item.genres.none { isNonJapanese(it) }
        "Китай" -> item.genres.any { isNonJapanese(it) }
        else -> true
    }

    private fun isNonJapanese(genre: YaniGenre): Boolean =
        genre.id == 101 || genre.id == 107 ||
            genre.alias.equals("ne-yaponskoe", ignoreCase = true) ||
            genre.alias.equals("chinese3d", ignoreCase = true)

    private fun yaniSeason(season: Int?): String? = when (season) {
        1 -> "winter"
        2 -> "spring"
        3 -> "summer"
        4 -> "fall"
        else -> null
    }

    private fun yaniGenreId(name: String): String? = YANI_GENRES[name.trim().lowercase()]

    private fun stableId(name: String): Int {
        var hash = 0
        for (char in name) {
            hash = 31 * hash + char.code
        }
        return (hash and 0x7fffffff) % 900_000_000 + 100_000_000
    }

    fun close() {
        client.close()
    }

    private data class VideoEntry(
        val videoId: Int,
        val dubbing: String,
        val player: String,
        val position: Int,
        val url: String,
    )

    private data class CachedVideos(
        val videos: List<VideoEntry>,
        val at: Long,
    )

    private data class CachedDetails(
        val aired: Int?,
        val count: Int?,
        val grade: Double,
        val status: String?,
        val malId: Int?,
        val shikimoriId: Int?,
        val at: Long,
    )

    @Serializable
    private data class YaniWrapList<T>(
        val response: List<T> = emptyList(),
    )

    @Serializable
    private data class YaniListItem(
        @SerialName("anime_id") val animeId: Int,
        val title: String = "",
        val description: String = "",
        val poster: YaniPoster? = null,
        val rating: YaniRating? = null,
        val year: Int? = null,
        val genres: List<YaniGenre> = emptyList(),
        @SerialName("anime_status") val animeStatus: YaniNamed? = null,
        @SerialName("remote_ids") val remoteIds: YaniRemoteIds? = null,
    )

    @Serializable
    private data class YaniGenre(
        val id: Int? = null,
        val alias: String = "",
        val title: String = "",
    )

    @Serializable
    private data class YaniDetailsResponse(
        val response: YaniDetails = YaniDetails(),
    )

    @Serializable
    private data class YaniDetails(
        @SerialName("anime_id") val animeId: Int? = null,
        val title: String = "",
        val description: String = "",
        val poster: YaniPoster? = null,
        val year: Int? = null,
        val rating: YaniRating? = null,
        @SerialName("other_titles") val otherTitles: List<String> = emptyList(),
        @SerialName("anime_status") val animeStatus: YaniNamed? = null,
        val genres: List<YaniGenre> = emptyList(),
        val studios: List<YaniNamed> = emptyList(),
        val creators: List<YaniNamed> = emptyList(),
        @SerialName("min_age") val minAge: YaniAge? = null,
        val episodes: YaniEpisodesCount? = null,
        @SerialName("remote_ids") val remoteIds: YaniRemoteIds? = null,
    )

    @Serializable
    private data class YaniPoster(
        val small: String? = null,
        val medium: String? = null,
        val big: String? = null,
        val fullsize: String? = null,
        val mega: String? = null,
    )

    @Serializable
    private data class YaniRating(val average: Double? = null)

    @Serializable
    private data class YaniNamed(val title: String = "")

    @Serializable
    private data class YaniAge(val value: Int? = null)

    @Serializable
    private data class YaniEpisodesCount(val count: Int? = null, val aired: Int? = null)

    @Serializable
    private data class YaniRemoteIds(
        @SerialName("myanimelist_id") val myAnimeListId: Int? = null,
        @SerialName("shikimori_id") val shikimoriId: Int? = null,
    )

    @Serializable
    private data class YaniVideosResponse(
        val response: List<YaniVideo> = emptyList(),
    )

    @Serializable
    private data class YaniVideo(
        @SerialName("video_id") val videoId: Int = 0,
        val data: YaniVideoData = YaniVideoData(),
        val number: String = "",
        @SerialName("iframe_url") val iframeUrl: String = "",
    )

    @Serializable
    private data class YaniVideoData(
        val player: String = "",
        val dubbing: String = "",
    )

    @OptIn(ExperimentalSerializationApi::class)
    @Serializable
    private data class YaniLoginBody(
        val login: String,
        val password: String,
        @EncodeDefault
        @SerialName("need_json") val needJson: Boolean = true,
    )

    @Serializable
    private data class YaniLoginResponse(val response: YaniLoginToken = YaniLoginToken())

    @Serializable
    private data class YaniLoginToken(val success: Boolean = false, val token: String = "")

    @Serializable
    private data class YaniErrorBody(
        val error: String = "",
        @SerialName("error_title") val errorTitle: String = "",
        @SerialName("error_code") val errorCode: Int? = null,
    )

    @Serializable
    private data class YaniProfileResponse(val response: YaniProfile = YaniProfile())

    @Serializable
    private data class YaniProfile(
        val id: Int = 0,
        val nickname: String = "",
        val avatars: YaniPoster? = null,
    )

    @Serializable
    private data class YaniWatchHistoryItem(
        @SerialName("anime_id") val animeId: Int = 0,
        val title: String = "",
        val poster: YaniPoster? = null,
    )

    @Serializable
    private data class YaniUserAnimeItem(
        @SerialName("anime_id") val animeId: Int? = null,
        val title: String = "",
        val poster: YaniPoster? = null,
        val year: Int? = null,
        val rating: Double? = null,
        val date: Long? = null,
    )

    @Serializable
    private data class YaniFavoriteBody(val date: Long)

    @Serializable
    private data class YaniListStateResponse(
        val response: YaniListState = YaniListState(),
    )

    @Serializable
    private data class YaniListState(
        val list: Int? = null,
        @SerialName("is_favorite") val isFavorite: Boolean = false,
    )

    @Serializable
    private data class YaniPutVideoBody(
        val time: Int,
        val duration: Int,
        val times: List<Int> = emptyList(),
    )

    @Serializable
    private data class YaniDeleteVideosBody(
        @SerialName("video_ids") val videoIds: List<Int>,
    )

    companion object {
        const val YANI_BASE_URL = "https://api.yani.tv"
        private const val FAVORITES_LIST_ID = 4
        const val APPLICATION_TOKEN = "ze645twqfeql6l1u"
        const val USER_AGENT = "AniDesk/1.5.6 (Android; YummyAnime fallback)"
        private val YANI_GENRES = mapOf(
            "альтернативная история" to "72",
            "альтернативная реальность" to "43",
            "ангелы" to "44",
            "андроиды" to "26",
            "антивойна" to "73",
            "антиутопия" to "74",
            "баскетбол" to "92",
            "безумие" to "110",
            "бисёнэн" to "2",
            "боевые искусства" to "64",
            "божества" to "45",
            "вампиры" to "46",
            "ведьмы" to "47",
            "вестерн" to "13",
            "виртуальная реальность" to "61",
            "военная тематика" to "76",
            "война" to "75",
            "воры" to "19",
            "гарем (для девочек)" to "96",
            "гарем" to "77",
            "гендерная интрига" to "102",
            "демоны" to "48",
            "детектив" to "14",
            "дзёсэй" to "4",
            "драконы" to "49",
            "драма" to "15",
            "зомби" to "50",
            "игры" to "104",
            "инопланетные расы" to "38",
            "искусственный интеллект" to "29",
            "искусство" to "78",
            "исторический" to "80",
            "исэкай" to "106",
            "киберпанк" to "81",
            "киборги" to "39",
            "китайское 3d" to "107",
            "комедия" to "16",
            "космос" to "40",
            "кулинария" to "82",
            "любовный треугольник" to "34",
            "магия" to "51",
            "манга" to "99",
            "мафия/якудза" to "20",
            "махо-сёдзё" to "5",
            "меха" to "25",
            "мистика" to "31",
            "мотоциклы" to "108",
            "музыка" to "79",
            "не японское" to "101",
            "нелинейный сюжет" to "85",
            "ниндзя" to "65",
            "охотники за головами" to "21",
            "параллельный мир" to "62",
            "пародия" to "17",
            "перестрелки" to "66",
            "пилотируемые роботы" to "27",
            "пираты" to "22",
            "повседневность" to "86",
            "политика" to "87",
            "полицейские" to "88",
            "полулюди" to "97",
            "постапокалиптика" to "89",
            "преступный мир" to "18",
            "призраки" to "52",
            "приключения" to "32",
            "прокси бои" to "67",
            "психология" to "98",
            "путешествия во времени" to "41",
            "романтика" to "33",
            "русалки" to "53",
            "русские в аниме" to "90",
            "самураи" to "68",
            "сверхъестественное" to "103",
            "силовые костюмы" to "28",
            "современное фэнтези" to "54",
            "спорт" to "91",
            "сражения на мечах" to "69",
            "стимпанк" to "93",
            "суккубы" to "55",
            "суперспособности" to "70",
            "сэйнэн" to "10",
            "сёдзё" to "6",
            "сёдзё-ай" to "7",
            "сёнэн" to "8",
            "сёнэн-ай" to "9",
            "тайный заговор" to "94",
            "темное фэнтези" to "56",
            "темные эльфы" to "57",
            "террористы" to "23",
            "трансформеры" to "30",
            "триллер" to "35",
            "убийцы" to "24",
            "ужасы" to "36",
            "фантастика" to "37",
            "феи" to "58",
            "фэнтези" to "42",
            "хулиганы" to "109",
            "целый фэнтези мир" to "59",
            "школьная жизнь" to "95",
            "экшен" to "63",
            "эльфы" to "60",
            "эротика" to "100",
            "этти" to "11",
            "бисёнен" to "2",
            "дзёсей" to "4",
            "сёдзе" to "6",
            "сёдзе-ай" to "7",
            "сёнен" to "8",
        )
        private const val PAGE_SIZE = 20
        private const val CACHE_TTL_MS = 3 * 60 * 1000L
        private const val DETAILS_CACHE_TTL_MS = 30 * 60 * 1000L
    }
}
