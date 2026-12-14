package com.cocoashield.app.data.remote

import com.cocoashield.app.BuildConfig
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

data class CaseRemoteDto(
    @SerializedName("id") val id: String?,
    @SerializedName("diagnosis") val diagnosis: String?,
    @SerializedName("disease") val disease: String?,
    @SerializedName("confidence") val confidence: Double?,
    @SerializedName("certainty") val certainty: Double?,
    @SerializedName("created_at") val createdAt: String?,
    @SerializedName("date") val date: String?,
    @SerializedName("location") val location: String?,
    @SerializedName("farmer") val farmer: String?,
    @SerializedName("severity") val severity: String?,
    @SerializedName("image") val image: String?,
    @SerializedName("lat") val lat: Double?,
    @SerializedName("lng") val lng: Double?,
    @SerializedName("prescription") val prescription: String?,
    @SerializedName("status") val status: String?
)

data class PredictRequest(
    @SerializedName("image") val image: String,
    @SerializedName("location") val location: String,
    @SerializedName("region") val region: String,
    @SerializedName("farmer") val farmer: String,
    @SerializedName("lat") val lat: Double,
    @SerializedName("lng") val lng: Double
)

data class PredictResponse(
    @SerializedName("success") val success: Boolean? = null,
    @SerializedName("model") val model: String? = null,
    @SerializedName("details") val details: PredictDetailsPayload? = null,
    @SerializedName("caseData") val caseData: CaseDataPayload? = null
)

data class PredictDetailsPayload(
    @SerializedName("scientific_name") val scientificName: String? = null,
    @SerializedName("severity") val severity: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("treatment") val treatment: String? = null
)

data class CaseDataPayload(
    @SerializedName("id") val id: String? = null,
    @SerializedName("diagnosis") val diagnosis: String? = null,
    @SerializedName("confidence") val confidence: Double? = null,
    @SerializedName("severity") val severity: String? = null,
    @SerializedName("prescription") val prescription: String? = null
)

data class SyncCasePayload(
    @SerializedName("id") val id: String,
    @SerializedName("disease") val disease: String,
    @SerializedName("diagnosis") val diagnosis: String,
    @SerializedName("certainty") val certainty: Int,
    @SerializedName("confidence") val confidence: Int,
    @SerializedName("severity") val severity: String,
    @SerializedName("location") val location: String,
    @SerializedName("farmer") val farmer: String,
    @SerializedName("lat") val lat: Double,
    @SerializedName("lng") val lng: Double,
    @SerializedName("treatment") val treatment: String,
    @SerializedName("prescription") val prescription: String,
    @SerializedName("image") val image: String,
    @SerializedName("photo") val photo: String
)

interface CocoaShieldApi {
    @GET("api/cases")
    suspend fun getCases(): List<CaseRemoteDto>

    @POST("api/cases")
    suspend fun createCase(@Body payload: SyncCasePayload): Response<Any>

    @DELETE("api/cases/{id}")
    suspend fun deleteCase(@Path("id") id: String): Response<Any>

    @POST("api/predict")
    suspend fun predict(@Body request: PredictRequest): PredictResponse

    companion object {
        const val BASE_URL = "https://cocoashield-backend.onrender.com/"

        fun create(): CocoaShieldApi {
            val logging = HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BASIC
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            }

            val client = OkHttpClient.Builder()
                .addInterceptor(logging)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .build()

            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(CocoaShieldApi::class.java)
        }
    }
}
