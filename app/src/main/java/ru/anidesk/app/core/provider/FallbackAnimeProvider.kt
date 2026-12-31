package ru.anidesk.app.core.provider

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import ru.anidesk.app.core.network.AnixartApi
import ru.anidesk.app.core.network.DubbersResponse
import ru.anidesk.app.core.network.EpisodesResponse
import ru.anidesk.app.core.network.PageableResponse
import ru.anidesk.app.core.network.ProfileResponse
import ru.anidesk.app.core.network.Release
import ru.anidesk.app.core.network.ReleaseResponse
import ru.anidesk.app.core.network.SourcesResponse
import ru.anidesk.app.core.settings.SettingsStore
import ru.anidesk.app.player.SourceParsers

class AnixartProvider(api: AnixartApi) : AnimeProvider by api

class FallbackAnimeProvider(
    private val primary: AnixartApi,
    private val secondary: YummyAnimeProvider,
    private val mappingStore: TitleMappingStore,
    private val manager: FallbackManager,
    private val settingsStore: SettingsStore,
) : AnimeProvider by AnixartProvider(primary) {

    override val activeProvider: ProviderKind
        get() = manager.activeProvider.value

    override val fallbackActive: StateFlow<Boolean>
        get() = manager.fallbackActive

    val anixart: AnimeProvider
        get() = AnixartProvider(primary)

    val yummy: YummyAnimeProvider
        get() = secondary

    override var token: String?
        get() = primary.token ?: secondary.authToken()
        set(value) {
            primary.token = value
        }

    override fun canonicalId(releaseId: Int): Int = mappingStore.canonicalId(releaseId)

    override suspend fun resolveStream(episodeUrl: String, sourceName: String): Map<String, String> =
        SourceParsers.parse(episodeUrl, sourceName)

    private suspend fun selectedAccount(): AccountSource {
        val active = AccountSource.from(settingsStore.activeAccount.first())
        val hasAnixart = primary.token != null
        val hasYummy = secondary.authToken() != null
        return when {
            active == AccountSource.YUMMY && hasYummy -> AccountSource.YUMMY
            active == AccountSource.ANIXART && hasAnixart -> AccountSource.ANIXART
            hasAnixart -> AccountSource.ANIXART
            hasYummy -> AccountSource.YUMMY
            else -> active
        }
    }

    override suspend fun profile(id: Int): ProfileResponse =
        when (selectedAccount()) {
            AccountSource.ANIXART -> primary.profile(id)
            AccountSource.YUMMY -> secondary.profile(id)
        }

    override suspend fun history(page: Int): PageableResponse<Release> =
        when (selectedAccount()) {
            AccountSource.ANIXART -> primary.history(page)
            AccountSource.YUMMY -> secondary.history(page)
        }

    override suspend fun favorites(page: Int): PageableResponse<Release> =
        when (selectedAccount()) {
            AccountSource.ANIXART -> primary.favorites(page)
            AccountSource.YUMMY -> secondary.favorites(page)
        }

    private suspend fun accountForRelease(releaseId: Int): AccountSource {
        val active = selectedAccount()
        if (releaseId >= TitleMappingStore.YUMMY_ID_BASE && secondary.authToken() != null) {
            return AccountSource.YUMMY
        }
        return active
    }

    override suspend fun addFavorite(releaseId: Int) {
        when (accountForRelease(releaseId)) {
            AccountSource.ANIXART -> primary.addFavorite(releaseId)
            AccountSource.YUMMY -> secondary.addFavorite(releaseId)
        }
    }

    override suspend fun removeFavorite(releaseId: Int) {
        when (accountForRelease(releaseId)) {
            AccountSource.ANIXART -> primary.removeFavorite(releaseId)
            AccountSource.YUMMY -> secondary.removeFavorite(releaseId)
        }
    }

    override suspend fun addToHistory(releaseId: Int, sourceId: Int, position: Int) {
        when (accountForRelease(releaseId)) {
            AccountSource.ANIXART -> primary.addToHistory(releaseId, sourceId, position)
            AccountSource.YUMMY -> secondary.addToHistory(releaseId, sourceId, position)
        }
    }

    override suspend fun deleteFromHistory(releaseId: Int) {
        when (accountForRelease(releaseId)) {
            AccountSource.ANIXART -> primary.deleteFromHistory(releaseId)
            AccountSource.YUMMY -> secondary.deleteFromHistory(releaseId)
        }
    }

    override suspend fun searchReleases(page: Int, query: String): List<Release> =
        manager.execute(
            operation = "searchReleases",
            primary = { primary.searchReleases(page, query).also(::rememberReleases) },
            secondary = { secondary.searchReleases(page, query) },
            isEmpty = { it.isEmpty() },
        )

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
    ): PageableResponse<Release> =
        manager.execute(
            operation = "filterReleases",
            primary = {
                primary.filterReleases(
                    page = page,
                    sort = sort,
                    statusId = statusId,
                    categoryId = categoryId,
                    country = country,
                    startYear = startYear,
                    endYear = endYear,
                    season = season,
                    genres = genres,
                    types = types,
                    ageRatings = ageRatings,
                ).also { rememberReleases(it.content) }
            },
            secondary = {
                secondary.filterReleases(
                    page = page,
                    sort = sort,
                    statusId = statusId,
                    categoryId = categoryId,
                    country = country,
                    startYear = startYear,
                    endYear = endYear,
                    season = season,
                    genres = genres,
                    types = types,
                    ageRatings = ageRatings,
                )
            },
            isEmpty = { it.content.isEmpty() },
        )

    override suspend fun releaseInfo(id: Int): ReleaseResponse =
        manager.execute(
            operation = "releaseInfo",
            primary = {
                primary.releaseInfo(anixartReleaseId(id)).also { response ->
                    response.release?.let(::rememberRelease)
                }
            },
            secondary = { secondary.releaseInfo(id) },
            isEmpty = { it.release == null },
        )

    override suspend fun getDubbers(releaseId: Int): DubbersResponse =
        manager.execute(
            operation = "getDubbers",
            primary = { primary.getDubbers(anixartReleaseId(releaseId)) },
            secondary = { secondary.getDubbers(releaseId) },
            isEmpty = { it.types.isEmpty() },
        )

    override suspend fun getDubberSources(releaseId: Int, dubberId: Int): SourcesResponse =
        manager.execute(
            operation = "getDubberSources",
            primary = { primary.getDubberSources(anixartReleaseId(releaseId), dubberId) },
            secondary = { secondary.getDubberSources(releaseId, dubberId) },
            isEmpty = { it.sources.isEmpty() },
        )

    override suspend fun getEpisodes(
        releaseId: Int,
        dubberId: Int,
        sourceId: Int,
        sort: Int,
    ): EpisodesResponse =
        manager.execute(
            operation = "getEpisodes",
            primary = { primary.getEpisodes(anixartReleaseId(releaseId), dubberId, sourceId, sort) },
            secondary = { secondary.getEpisodes(releaseId, dubberId, sourceId, sort) },
            isEmpty = { response -> response.episodes.isEmpty() || response.episodes.all { it.url.isBlank() } },
        )

    override fun close() {
        primary.close()
        secondary.close()
    }

    private fun anixartReleaseId(releaseId: Int): Int =
        if (releaseId >= TitleMappingStore.YUMMY_ID_BASE) {
            mappingStore.anixartId(releaseId) ?: releaseId
        } else {
            releaseId
        }

    private fun rememberReleases(releases: List<Release>) {
        releases.forEach(::rememberRelease)
    }

    private fun rememberRelease(release: Release) {
        mappingStore.rememberAnixartTitle(
            anixartId = release.id,
            title = release.titleRu.ifBlank { release.titleOriginal.ifBlank { release.title } },
            year = release.year.toIntOrNull(),
            episodes = release.episodesTotal ?: release.episodesReleased,
        )
    }
}
