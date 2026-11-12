package com.aura.ai.di

import com.aura.ai.coding.data.repository.GitHubCodingRepository
import com.aura.ai.coding.domain.repository.ICodingRepository
import com.aura.ai.finance.data.repository.StatementFinanceRepository
import com.aura.ai.finance.domain.repository.IFinanceRepository
import com.aura.ai.trading.data.repository.BinanceDemoTradingRepository
import com.aura.ai.trading.domain.repository.ITradingRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ExternalIntegrationModule {
    @Binds
    @Singleton
    abstract fun bindFinanceRepository(impl: StatementFinanceRepository): IFinanceRepository

    @Binds
    @Singleton
    abstract fun bindTradingRepository(impl: BinanceDemoTradingRepository): ITradingRepository

    @Binds
    @Singleton
    abstract fun bindCodingRepository(impl: GitHubCodingRepository): ICodingRepository
}
