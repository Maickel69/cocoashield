package com.cocoashield.app.data.remote

import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class AppVersionInfo(
    @SerializedName("versionCode") val versionCode: Int = 1,
    @SerializedName("versionName") val versionName: String = "1.0.0",
    @SerializedName("apkUrl") val apkUrl: String = "",
    @SerializedName("releaseNotes") val releaseNotes: String = "",
    @SerializedName("mandatory") val mandatory: Boolean = false,
    @SerializedName("publishedAt") val publishedAt: String? = null
)

data class GitHubReleaseAsset(
    @SerializedName("name") val name: String = "",
    @SerializedName("browser_download_url") val browserDownloadUrl: String = ""
)

data class GitHubReleaseDto(
    @SerializedName("tag_name") val tagName: String = "",
    @SerializedName("body") val body: String = "",
    @SerializedName("published_at") val publishedAt: String? = null,
    @SerializedName("assets") val assets: List<GitHubReleaseAsset> = emptyList()
)

interface UpdateApi {
    @Headers("Cache-Control: no-cache, no-store, must-revalidate", "Pragma: no-cache")
    @GET("https://raw.githubusercontent.com/Maickel69/cocoashield/master/apps/movil-kotlin/version.json")
    suspend fun getMasterVersionJson(@Query("_t") timestamp: Long = System.currentTimeMillis()): AppVersionInfo

    @Headers("Cache-Control: no-cache, no-store, must-revalidate", "Pragma: no-cache")
    @GET("https://api.github.com/repos/Maickel69/cocoashield/releases/latest")
    suspend fun getLatestRelease(@Query("_t") timestamp: Long = System.currentTimeMillis()): GitHubReleaseDto

    @Headers("Cache-Control: no-cache, no-store, must-revalidate", "Pragma: no-cache")
    @GET("https://github.com/Maickel69/cocoashield/releases/latest/download/version.json")
    suspend fun checkLatestVersion(@Query("_t") timestamp: Long = System.currentTimeMillis()): AppVersionInfo

    companion object {
        private const val GITHUB_BASE = "https://github.com/"

        fun create(): UpdateApi {
            val client = OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .build()

            return Retrofit.Builder()
                .baseUrl(GITHUB_BASE)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(UpdateApi::class.java)
        }
    }
}
