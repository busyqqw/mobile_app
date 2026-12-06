package com.autocare.ai.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

interface AutoCareApi {
    @GET("health")
    suspend fun health(
        @Header("X-Gemini-Api-Key") geminiApiKey: String? = null,
    ): Response<HealthResponseDto>

    @POST("diagnose")
    suspend fun diagnose(
        @Body request: DiagnoseRequestDto,
        @Header("X-Gemini-Api-Key") geminiApiKey: String? = null,
    ): Response<DiagnoseResponseDto>
}
