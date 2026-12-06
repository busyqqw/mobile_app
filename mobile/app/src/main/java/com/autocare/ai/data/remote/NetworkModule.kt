package com.autocare.ai.data.remote

import com.autocare.ai.BuildConfig
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.EOFException
import java.io.IOException
import java.util.concurrent.TimeUnit

interface DiagnoseRepository {
    suspend fun analyze(
        baseUrl: String,
        apiKey: String?,
        request: DiagnoseRequestDto,
    ): Result<DiagnoseResult>

    suspend fun checkHealth(
        baseUrl: String,
        apiKey: String?,
    ): Result<HealthStatus>
}

class NetworkDiagnoseRepository : DiagnoseRepository {

    private val gson = Gson()

    // Не логуємо заголовки, щоб X-Gemini-Api-Key ніколи не потрапив у Logcat
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(55, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BASIC
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            },
        )
        .build()

    override suspend fun analyze(
        baseUrl: String,
        apiKey: String?,
        request: DiagnoseRequestDto,
    ): Result<DiagnoseResult> = safeExecute(
        baseUrl = baseUrl,
        call = { api ->
            val cleanKey = sanitizeApiKey(apiKey)
            api.diagnose(request = request, geminiApiKey = cleanKey)
        },
        mapper = { dto -> dto.toDomainOrNull() },
    )

    override suspend fun checkHealth(
        baseUrl: String,
        apiKey: String?,
    ): Result<HealthStatus> = safeExecute(
        baseUrl = baseUrl,
        call = { api ->
            val cleanKey = sanitizeApiKey(apiKey)
            api.health(geminiApiKey = cleanKey)
        },
        mapper = { dto -> dto.toDomainOrNull() },
    )

    private suspend fun <T, R> safeExecute(
        baseUrl: String,
        call: suspend (AutoCareApi) -> Response<T>,
        mapper: (T) -> R?,
    ): Result<R> {
        val normalizedUrl = normalizeBaseUrl(baseUrl)
            ?: return Result.failure(IllegalArgumentException("Вкажіть коректну адресу сервера (http:// або https://)."))

        return try {
            val api = Retrofit.Builder()
                .baseUrl(normalizedUrl)
                .client(okHttpClient)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(AutoCareApi::class.java)

            val response = call(api)
            if (response.isSuccessful) {
                val mapped = response.body()?.let(mapper)
                if (mapped != null) {
                    Result.success(mapped)
                } else {
                    Result.failure(
                        IllegalStateException("Сервер повернув неповну або некоректну відповідь. Спробуйте ще раз."),
                    )
                }
            } else {
                val errorMessage = extractServerErrorMessage(response.errorBody()?.string())
                Result.failure(IllegalStateException(errorMessage))
            }
        } catch (_: JsonParseException) {
            Result.failure(IllegalStateException("Отримано пошкоджений формат відповіді від сервера."))
        } catch (_: MalformedJsonException) {
            Result.failure(IllegalStateException("Отримано пошкоджений формат відповіді від сервера."))
        } catch (_: EOFException) {
            Result.failure(IllegalStateException("Сервер перервав відповідь до її завершення."))
        } catch (_: IOException) {
            Result.failure(
                IllegalStateException(
                    "Не вдалося підключитися до сервера. Перевірте, чи запущений бекенд і правильність адреси.",
                ),
            )
        } catch (_: IllegalArgumentException) {
            Result.failure(
                IllegalArgumentException(
                    "API-ключ або URL містить неприпустимі символи. Перевірте налаштування підключення.",
                ),
            )
        } catch (_: Exception) {
            Result.failure(IllegalStateException("Не вдалося виконати запит. Спробуйте ще раз."))
        }
    }

    private fun sanitizeApiKey(rawKey: String?): String? {
        val cleaned = rawKey
            ?.replace("\r", "")
            ?.replace("\n", "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null

        val hasInvalidHttpHeaderChars = cleaned.any { ch -> ch.code < 0x20 || ch.code > 0x7E }
        if (hasInvalidHttpHeaderChars) {
            throw IllegalArgumentException("Invalid header characters in API key")
        }
        return cleaned
    }

    private fun extractServerErrorMessage(rawErrorBody: String?): String {
        if (!rawErrorBody.isNullOrBlank()) {
            try {
                val parsed = gson.fromJson(rawErrorBody, ErrorResponseDto::class.java)
                val serverMsg = parsed?.message?.trim()
                if (!serverMsg.isNullOrEmpty()) {
                    return serverMsg
                }
            } catch (_: Exception) {
                // Ігноруємо пошкоджений JSON помилки та повертаємо безпечне повідомлення нижче
            }
        }
        return "Сервер повернув помилку під час обробки запиту. Спробуйте пізніше."
    }

    companion object {
        fun normalizeBaseUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                return null
            }
            return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        }
    }
}
