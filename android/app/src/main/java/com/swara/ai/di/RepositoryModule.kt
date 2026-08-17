package com.swara.ai.di

import com.swara.ai.data.local.HealthRepositoryImpl
import com.swara.ai.data.local.LearningRepositoryImpl
import com.swara.ai.data.local.MemoryRepositoryImpl
import com.swara.ai.data.local.NotesRepositoryImpl
import com.swara.ai.data.local.SettingsRepositoryImpl
import com.swara.ai.data.local.TravelRepositoryImpl
import com.swara.ai.data.remote.StreamingChatRepositoryImpl
import com.swara.ai.data.local.VisionRepositoryImpl
import com.swara.ai.domain.health.HealthRepository
import com.swara.ai.domain.learning.LearningRepository
import com.swara.ai.domain.repository.MemoryRepository
import com.swara.ai.domain.repository.NotesRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.repository.StreamingChatRepository
import com.swara.ai.domain.repository.VisionRepository
import com.swara.ai.domain.smarthome.SmartHomeProvider
import com.swara.ai.domain.smarthome.StubSmartHomeProvider
import com.swara.ai.domain.travel.TravelRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds @Singleton
    abstract fun bindStreamingChatRepository(impl: StreamingChatRepositoryImpl): StreamingChatRepository

    @Binds @Singleton
    abstract fun bindMemoryRepository(impl: MemoryRepositoryImpl): MemoryRepository

    @Binds @Singleton
    abstract fun bindNotesRepository(impl: NotesRepositoryImpl): NotesRepository

    @Binds @Singleton
    abstract fun bindVisionRepository(impl: VisionRepositoryImpl): VisionRepository

    // Phase 38 — Learning Assistant
    @Binds @Singleton
    abstract fun bindLearningRepository(impl: LearningRepositoryImpl): LearningRepository

    // Phase 39 — Health & Fitness
    @Binds @Singleton
    abstract fun bindHealthRepository(impl: HealthRepositoryImpl): HealthRepository

    // Phase 40 — Travel Assistant
    @Binds @Singleton
    abstract fun bindTravelRepository(impl: TravelRepositoryImpl): TravelRepository

    // Phase 41 — Smart Home (stub)
    @Binds @Singleton
    abstract fun bindSmartHomeProvider(impl: StubSmartHomeProvider): SmartHomeProvider
}
