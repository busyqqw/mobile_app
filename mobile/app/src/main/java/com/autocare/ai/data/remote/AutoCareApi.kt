package com.autocare.ai.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

interface AutoCareApi {
    @POST("diagnose")
    suspend fun diagnose(
        @Body request: DiagnoseRequestDto,
        @Header("X-Gemini-Api-Key") geminiApiKey: String? = null,
    ): Response<DiagnoseResponseDto>
}
