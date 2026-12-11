package ru.slartus.boostbuddy.data.repositories

import io.ktor.client.call.body
import kotlinx.serialization.Serializable
import ru.slartus.boostbuddy.data.api.BoostyApi
import ru.slartus.boostbuddy.utils.fetchOrError

internal class ProfileRepository(
    private val boostyApi: BoostyApi,
    private val settings: SettingsRepository,
) {
    suspend fun playbackAccountId(): String? {
        val local = settings.playbackAccount() ?: return null
        local.id?.let { return it }
        if (getProfile().isFailure) return null
        return settings.playbackAccount()?.takeIf { it.generation == local.generation }?.id
    }

    suspend fun getProfile(allowTokenRefresh: Boolean = true): Result<Profile> {
        val generation = settings.playbackAccount()?.generation
        return fetchOrError {
            val response: ProfileResponse = boostyApi.current(allowTokenRefresh).body()

            Profile(
                id = response.id ?: error("wrong data"),
                blogUrl = response.blogUrl,
                name = response.name,
                avatarUrl = response.avatarUrl,
            )
        }.onSuccess { profile ->
            generation?.let { settings.rememberPlaybackAccount(it, profile.id) }
        }
    }
}

data class Profile(
    val id: String,
    val blogUrl: String?,
    val name: String?,
    val avatarUrl: String?,
)

@Serializable
private data class ProfileResponse(
    val id: String? = null,
    val blogUrl: String? = null,
    val name: String? = null,
    val avatarUrl: String? = null,
)