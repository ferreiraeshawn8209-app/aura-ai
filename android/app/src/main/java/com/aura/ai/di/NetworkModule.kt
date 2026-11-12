package com.aura.ai.di

import com.aura.ai.data.remote.ollama.OllamaApi
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Singleton
    @Provides
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    @Singleton
    @Provides
    fun provideOkHttpClient(): OkHttpClient {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            redactHeader("Authorization")
            // OkHttp 4.12's logger cannot redact query values. Keep request
            // URLs (including Gmail search terms) out of logs entirely.
            level = HttpLoggingInterceptor.Level.NONE
        }

        return OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            // Never downgrade a request carrying credentials from HTTPS to HTTP.
            // Local Ollama HTTP URLs are still allowed when configured directly.
            .followSslRedirects(false)
            .connectTimeout(30, TimeUnit.SECONDS)
            // Ollama may take longer than 30 seconds to produce the first
            // token while a local model is loading or running on CPU. Let the
            // chat request's configured timeout govern long generations.
            .readTimeout(10, TimeUnit.MINUTES)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Singleton
    @Provides
    fun provideOllamaApi(okHttpClient: OkHttpClient, json: Json): OllamaApi {
        val ollamaClient = OllamaHttpTimeoutPolicy.withFastConnectionTimeout(okHttpClient)
        val contentType = "application/json".toMediaType()
        val retrofit = Retrofit.Builder()
            .baseUrl("http://localhost:11434/")
            .client(ollamaClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
        return retrofit.create(OllamaApi::class.java)
    }
}
