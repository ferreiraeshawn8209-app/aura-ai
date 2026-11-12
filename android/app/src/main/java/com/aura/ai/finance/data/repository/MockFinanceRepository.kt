package com.aura.ai.finance.data.repository

import com.aura.ai.finance.domain.Account
import com.aura.ai.finance.domain.Transaction
import com.aura.ai.finance.domain.repository.IFinanceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

class MockFinanceRepository @Inject constructor() : IFinanceRepository {
    override suspend fun getAccounts(): Result<List<Account>> {
        return Result.failure(Exception("FNB is not connected. Add accounts manually or connect an eligible FNB business integration."))
    }

    override suspend fun getAccount(accountId: String): Result<Account> {
        return Result.failure(Exception("Real finance provider not configured"))
    }

    override suspend fun getTransactions(accountId: String, limit: Int): Result<List<Transaction>> {
        return Result.failure(Exception("Real finance provider not configured"))
    }

    override suspend fun getTransactionsByCategory(category: String): Result<List<Transaction>> {
        return Result.failure(Exception("Real finance provider not configured"))
    }

    override fun watchAccounts(): Flow<List<Account>> = flowOf(emptyList())

    override fun watchTransactions(accountId: String): Flow<List<Transaction>> = flowOf(emptyList())
}
