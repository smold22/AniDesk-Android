package ru.anidesk.app.core.provider

import ru.anidesk.app.core.network.DubbersResponse
import ru.anidesk.app.core.network.EpisodesResponse
import ru.anidesk.app.core.network.LoginResponse
import ru.anidesk.app.core.network.PageableResponse
import ru.anidesk.app.core.network.ProfileResponse
import ru.anidesk.app.core.network.Release
import ru.anidesk.app.core.network.ReleaseResponse
import ru.anidesk.app.core.network.SourcesResponse

interface FallbackSource {
    suspend fun signIn(login: String, password: String): LoginResponse
    suspend fun profile(id: Int): ProfileResponse
    suspend fun history(page: Int): PageableResponse<Release>
    suspend fun favorites(page: Int): PageableResponse<Release>
    suspend fun addFavorite(releaseId: Int)
    suspend fun removeFavorite(releaseId: Int)
    suspend fun addToHistory(releaseId: Int, sourceId: Int, position: Int)
    suspend fun deleteFromHistory(releaseId: Int)

    suspend fun searchReleases(page: Int, query: String): List<Release>

    suspend fun filterReleases(
        page: Int,
        sort: Int = 0,
        statusId: Int? = null,
        categoryId: Int? = null,
        country: String? = null,
        startYear: Int? = null,
        endYear: Int? = null,
        season: Int? = null,
        genres: List<String> = emptyList(),
        types: List<Int> = emptyList(),
        ageRatings: List<Int> = emptyList(),
    ): PageableResponse<Release>

    suspend fun releaseInfo(id: Int): ReleaseResponse
    suspend fun getDubbers(releaseId: Int): DubbersResponse
    suspend fun getDubberSources(releaseId: Int, dubberId: Int): SourcesResponse
    suspend fun getEpisodes(
        releaseId: Int,
        dubberId: Int,
        sourceId: Int,
        sort: Int = 1,
    ): EpisodesResponse
}
