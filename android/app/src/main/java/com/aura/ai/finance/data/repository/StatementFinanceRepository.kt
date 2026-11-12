package com.aura.ai.finance.data.repository

import com.aura.ai.core.security.SecureStorage
import com.aura.ai.finance.domain.Account
import com.aura.ai.finance.domain.Transaction
import com.aura.ai.finance.domain.repository.IFinanceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ImportSummary(val imported: Int, val skipped: Int)

/** Stores user-imported statement rows locally in encrypted app storage until FNB API access is ready. */
@Singleton
class StatementFinanceRepository @Inject constructor(
    private val secureStorage: SecureStorage,
    private val json: Json,
) : IFinanceRepository {

    fun importedTransactions(): List<Transaction> = runCatching {
        secureStorage.getSecret(STATEMENT_TRANSACTIONS)?.let {
            json.decodeFromString(ListSerializer(Transaction.serializer()), it)
        }.orEmpty()
    }.getOrDefault(emptyList())

    fun importCsv(csv: String): Result<ImportSummary> = runCatching {
        val rows = parseCsv(csv)
        require(rows.size >= 2) { "The selected file has no transaction rows." }
        val headers = rows.first().mapIndexed { index, value -> normalizeHeader(value) to index }.toMap()
        val dateColumn = findHeader(headers, "date", "transactiondate", "bookingdate", "valuedate", "postingdate")
            ?: error("Could not find a Date column in this CSV.")
        val descriptionColumn = findHeader(headers, "description", "narrative", "details", "reference", "transactiondescription")
            ?: error("Could not find a Description or Details column in this CSV.")
        val amountColumn = findHeader(headers, "amount", "value", "transactionamount")
        val debitColumn = findHeader(headers, "debit", "debitamount")
        val creditColumn = findHeader(headers, "credit", "creditamount")
        require(amountColumn != null || debitColumn != null || creditColumn != null) {
            "Could not find Amount, Debit, or Credit columns in this CSV."
        }

        var skipped = 0
        val parsed = rows.drop(1).mapNotNull { row ->
            runCatching {
                val date = row.getOrNull(dateColumn)?.let(::parseDate) ?: error("missing date")
                val description = row.getOrNull(descriptionColumn)?.trim().orEmpty().ifBlank { error("missing description") }
                val amount = when {
                    amountColumn != null -> row.getOrNull(amountColumn)?.let(::parseAmount) ?: error("missing amount")
                    else -> {
                        val credit = creditColumn?.let { row.getOrNull(it)?.let(::parseAmount) } ?: 0.0
                        val debit = debitColumn?.let { row.getOrNull(it)?.let(::parseAmount) } ?: 0.0
                        credit - debit
                    }
                }
                Transaction(
                    id = UUID.randomUUID().toString(),
                    accountId = IMPORTED_ACCOUNT_ID,
                    description = description,
                    amount = amount,
                    category = categorize(description, amount),
                    timestamp = date,
                    status = "COMPLETED",
                )
            }.onFailure { skipped++ }.getOrNull()
        }
        require(parsed.isNotEmpty()) { "No transaction rows could be read. Check the file's date, description and amount columns." }
        val previous = importedTransactions()
        val known = previous.mapTo(mutableSetOf()) { transactionKey(it) }
        val unique = parsed.filter { known.add(transactionKey(it)) }
        secureStorage.saveSecret(
            STATEMENT_TRANSACTIONS,
            json.encodeToString(ListSerializer(Transaction.serializer()), previous + unique),
        )
        ImportSummary(imported = unique.size, skipped = skipped + (parsed.size - unique.size))
    }

    override suspend fun getAccounts(): Result<List<Account>> =
        Result.failure(IllegalStateException("FNB account balances are not connected yet. Import a statement to review transactions."))

    override suspend fun getAccount(accountId: String): Result<Account> =
        Result.failure(IllegalStateException("FNB account details are not connected yet."))

    override suspend fun getTransactions(accountId: String, limit: Int): Result<List<Transaction>> =
        Result.success(importedTransactions().filter { it.accountId == accountId }.take(limit))

    override suspend fun getTransactionsByCategory(category: String): Result<List<Transaction>> =
        Result.success(importedTransactions().filter { it.category.equals(category, ignoreCase = true) })

    override fun watchAccounts(): Flow<List<Account>> = flowOf(emptyList())

    override fun watchTransactions(accountId: String): Flow<List<Transaction>> =
        flowOf(importedTransactions().filter { it.accountId == accountId })

    private fun parseCsv(input: String): List<List<String>> {
        val text = input.removePrefix("\uFEFF")
        val delimiter = listOf(',', ';', '\t').maxByOrNull { char -> text.lineSequence().firstOrNull().orEmpty().count { it == char } } ?: ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        while (index < text.length) {
            val char = text[index]
            when {
                char == '"' && quoted && text.getOrNull(index + 1) == '"' -> { field.append('"'); index++ }
                char == '"' -> quoted = !quoted
                char == delimiter && !quoted -> { row.add(field.toString().trim()); field.clear() }
                (char == '\n' || char == '\r') && !quoted -> {
                    row.add(field.toString().trim()); field.clear()
                    if (row.any(String::isNotBlank)) rows.add(row)
                    row = mutableListOf()
                    if (char == '\r' && text.getOrNull(index + 1) == '\n') index++
                }
                else -> field.append(char)
            }
            index++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString().trim())
            if (row.any(String::isNotBlank)) rows.add(row)
        }
        return rows
    }

    private fun normalizeHeader(value: String) = value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

    private fun findHeader(headers: Map<String, Int>, vararg names: String): Int? =
        names.firstNotNullOfOrNull(headers::get)

    private fun parseAmount(raw: String): Double {
        var value = raw.trim().replace("R", "", ignoreCase = true).replace("ZAR", "", ignoreCase = true).replace(" ", "")
        val parenthesized = value.startsWith("(") && value.endsWith(")")
        value = value.trim('(', ')').replace(",", "")
        val number = value.toDoubleOrNull() ?: error("invalid amount")
        return if (parenthesized) -kotlin.math.abs(number) else number
    }

    private fun parseDate(raw: String): Long {
        val value = raw.trim()
        runCatching { return Instant.parse(value).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(value).toInstant().toEpochMilli() }
        runCatching { return LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        for (pattern in listOf("dd/MM/yyyy", "d/M/yyyy", "yyyy/MM/dd", "dd-MM-yyyy", "d-M-yyyy", "yyyyMMdd")) {
            runCatching {
                val format = SimpleDateFormat(pattern, Locale.ROOT).apply { isLenient = false }
                return format.parse(value)?.time ?: error("invalid date")
            }
        }
        error("invalid date")
    }

    private fun categorize(description: String, amount: Double): String {
        val text = description.lowercase(Locale.ROOT)
        return when {
            amount >= 0 && listOf("salary", "payroll", "income", "deposit").any(text::contains) -> "Income"
            listOf("fee", "charge", "commission").any(text::contains) -> "Bank fees"
            listOf("fuel", "petrol", "diesel", "engen", "shell", "bp ").any(text::contains) -> "Fuel"
            listOf("shop", "market", "grocery", "food", "restaurant").any(text::contains) -> "Food"
            listOf("rent", "rates", "electricity", "water", "municipal").any(text::contains) -> "Business expenses"
            amount >= 0 -> "Income"
            else -> "Uncategorised"
        }
    }

    private fun transactionKey(transaction: Transaction) =
        "${transaction.timestamp}|${transaction.description.lowercase(Locale.ROOT)}|${"%.2f".format(Locale.ROOT, transaction.amount)}"

    private companion object {
        const val STATEMENT_TRANSACTIONS = "fnb_imported_transactions"
        const val IMPORTED_ACCOUNT_ID = "fnb_statement_import"
    }
}
