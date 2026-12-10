package com.aura.ai.di

import com.aura.ai.agent.task.RoomTaskCheckpointStore
import com.aura.ai.agent.task.TaskCheckpointStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Binds the database-backed task checkpoint store used by the orchestrator and the chat screen. */
@Module
@InstallIn(SingletonComponent::class)
abstract class TaskRecoveryModule {
    @Binds
    @Singleton
    abstract fun bindTaskCheckpointStore(store: RoomTaskCheckpointStore): TaskCheckpointStore
}
