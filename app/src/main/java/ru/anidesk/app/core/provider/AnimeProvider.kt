package ru.anidesk.app.core.provider

import kotlinx.coroutines.flow.StateFlow
import ru.anidesk.app.core.network.AnixartApi
import ru.anidesk.app.core.network.Article
import ru.anidesk.app.core.network.CollectionCommentNotification
import ru.anidesk.app.core.network.CollectionResponse
import ru.anidesk.app.core.network.CodeResponse
import ru.anidesk.app.core.network.CreateCollectionRequest
import ru.anidesk.app.core.network.DubbersResponse
import ru.anidesk.app.core.network.EditImageResponse
import ru.anidesk.app.core.network.EpisodeNotification
import ru.anidesk.app.core.network.EpisodesResponse
import ru.anidesk.app.core.network.FriendNotification
import ru.anidesk.app.core.network.LoginResponse
import ru.anidesk.app.core.network.MyCollectionCommentNotification
import ru.anidesk.app.core.network.NotificationCountResponse
import ru.anidesk.app.core.network.NotificationPreferenceResponse
import ru.anidesk.app.core.network.NotificationStatusPreferencesRequest
import ru.anidesk.app.core.network.NotificationTypePreferencesRequest
import ru.anidesk.app.core.network.PageableResponse
import ru.anidesk.app.core.network.ProfileResponse
import ru.anidesk.app.core.network.Release
import ru.anidesk.app.core.network.ReleaseCommentNotification
import ru.anidesk.app.core.network.ReleaseResponse
import ru.anidesk.app.core.network.RelatedReleaseNotification
import ru.anidesk.app.core.network.ScheduleResponse
import ru.anidesk.app.core.network.SignUpResponse
import ru.anidesk.app.core.network.SourcesResponse
import ru.anidesk.app.core.network.Type
import ru.anidesk.app.core.network.UserCollection
import ru.anidesk.app.core.network.VerifyResponse
import ru.anidesk.app.player.SourceParsers

interface AnimeProvider {
    var baseUrl: String
    var token: String?

    val activeProvider: ProviderKind
        get() = ProviderKind.ANIXART

    val fallbackActive: StateFlow<Boolean>
        get() = FallbackState.Inactive

    fun canonicalId(releaseId: Int): Int = releaseId

    fun close()

    suspend fun resolveStream(episodeUrl: String, sourceName: String): Map<String, String> =
        SourceParsers.parse(episodeUrl, sourceName)

    suspend fun signIn(login: String, password: String): LoginResponse
    suspend fun signUp(login: String, email: String, password: String): SignUpResponse
    suspend fun signUpVerify(
        login: String,
        email: String,
        password: String,
        hash: String,
        code: String,
    ): VerifyResponse
    suspend fun signInWithVk(vkAccessToken: String): LoginResponse
    suspend fun signUpWithVk(login: String, email: String, vkAccessToken: String): SignUpResponse
    suspend fun verifyVk(
        login: String,
        email: String,
        vkAccessToken: String,
        hash: String,
        code: String,
    ): VerifyResponse
    suspend fun restorePassword(login: String): SignUpResponse
    suspend fun restorePasswordVerify(
        login: String,
        password: String,
        hash: String,
        code: String,
    ): VerifyResponse

    suspend fun profile(id: Int): ProfileResponse
    suspend fun releaseInfo(id: Int): ReleaseResponse
    suspend fun relatedReleases(relatedId: Int, page: Int): PageableResponse<Release>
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
    suspend fun getDubbers(releaseId: Int): DubbersResponse
    suspend fun getDubberSources(releaseId: Int, dubberId: Int): SourcesResponse
    suspend fun getEpisodes(
        releaseId: Int,
        dubberId: Int,
        sourceId: Int,
        sort: Int = 1,
    ): EpisodesResponse
    suspend fun markEpisodeAsWatched(releaseId: Int, sourceId: Int, position: Int): Unit
    suspend fun addToHistory(releaseId: Int, sourceId: Int, position: Int): Unit
    suspend fun addFavorite(releaseId: Int): Unit
    suspend fun removeFavorite(releaseId: Int): Unit
    suspend fun addToProfileList(releaseId: Int, type: Int): Unit
    suspend fun removeFromProfileList(releaseId: Int, type: Int): Unit

    suspend fun feedLatest(page: Int): PageableResponse<Article>
    suspend fun schedule(): ScheduleResponse
    suspend fun searchReleases(page: Int, query: String): List<Release>
    suspend fun history(page: Int): PageableResponse<Release>
    suspend fun deleteFromHistory(releaseId: Int): Unit
    suspend fun profileList(type: Int, page: Int, sort: Int = 1): PageableResponse<Release>
    suspend fun favorites(page: Int): PageableResponse<Release>
    suspend fun episodeUpdates(typeId: Int, page: Int): PageableResponse<Release>
    suspend fun types(): List<Type>
    suspend fun discoverWatching(page: Int): PageableResponse<Release>
    suspend fun discoverRecommendations(page: Int): PageableResponse<Release>

    suspend fun notificationCount(): NotificationCountResponse
    suspend fun notificationEpisodes(page: Int): PageableResponse<EpisodeNotification>
    suspend fun notificationRelatedReleases(page: Int): PageableResponse<RelatedReleaseNotification>
    suspend fun notificationFriends(page: Int): PageableResponse<FriendNotification>
    suspend fun notificationReleaseComments(page: Int): PageableResponse<ReleaseCommentNotification>
    suspend fun notificationCollectionComments(page: Int): PageableResponse<CollectionCommentNotification>
    suspend fun notificationMyCollectionComments(page: Int): PageableResponse<MyCollectionCommentNotification>
    suspend fun readNotifications(): Unit
    suspend fun removeAllNotifications(): Unit
    suspend fun notificationPreferences(): NotificationPreferenceResponse
    suspend fun editNotificationPreference(type: String): Unit
    suspend fun editNotificationStatusPreferences(statuses: List<Int>): Unit
    suspend fun editNotificationTypePreferences(types: List<Int>): Unit
    suspend fun popularTypeIds(): List<Int>

    suspend fun collections(page: Int): PageableResponse<UserCollection>
    suspend fun createCollection(
        title: String,
        description: String = "",
        isPrivate: Boolean = false,
        releases: List<Int> = emptyList(),
    ): CollectionResponse
    suspend fun updateCollection(
        id: Int,
        title: String,
        description: String = "",
        isPrivate: Boolean = false,
        releases: List<Int> = emptyList(),
    ): CollectionResponse
    suspend fun collection(id: Int): UserCollection?
    suspend fun uploadCollectionImage(
        id: Int,
        bytes: ByteArray,
        fileName: String = "cover.jpg",
        mimeType: String = "image/jpeg",
    ): EditImageResponse
    suspend fun collectionReleases(id: Int, page: Int): PageableResponse<Release>
    suspend fun collectionReleaseAdd(id: Int, releaseId: Int): CodeResponse
    suspend fun deleteCollection(id: Int): CodeResponse
    suspend fun profileCollections(id: Int, page: Int): PageableResponse<UserCollection>
}

fun AnixartApi.asAnimeProvider(): AnimeProvider = this
