package com.aura.ai.communications

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ContactPhone(val number: String, val label: String)
data class ContactMatch(val id: String, val name: String)

sealed interface ContactLookup {
    data class Found(val name: String, val phone: ContactPhone) : ContactLookup
    data class Ambiguous(val choices: List<String>) : ContactLookup
    data object NoPermission : ContactLookup
    data object NotFound : ContactLookup
    data object NoPhoneNumber : ContactLookup
    data class Failed(val message: String) : ContactLookup
}

/** Resolves a user-named contact only when a contact-action tool is explicitly invoked. */
@Singleton
class PhoneContactRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    suspend fun lookup(name: String, phoneType: String = "", phoneEnding: String = ""): ContactLookup = withContext(Dispatchers.IO) {
        val query = name.trim()
        if (query.isBlank()) return@withContext ContactLookup.NotFound
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return@withContext ContactLookup.NoPermission
        }

        runCatching {
            val candidates = findContacts(query)
            if (candidates.isEmpty()) return@withContext ContactLookup.NotFound
            val selector = phoneType.trim()
            val ending = phoneEnding.filter(Char::isDigit).takeLast(MAX_PHONE_ENDING_DIGITS)
            val exact = candidates.filter { it.name.equals(query, ignoreCase = true) }
            val contacts = exact.ifEmpty { candidates }.map { it to findPhones(it.id) }
            if (contacts.all { it.second.isEmpty() }) return@withContext ContactLookup.NoPhoneNumber

            val constrained = contacts.filter { (_, phones) ->
                phones.any { phone ->
                    (selector.isBlank() || phone.label.contains(selector, ignoreCase = true)) &&
                        (ending.isBlank() || phone.number.filter(Char::isDigit).endsWith(ending))
                }
            }
            val selected = if (selector.isBlank() && ending.isBlank()) contacts else constrained.ifEmpty { contacts }
            if (selected.size != 1) {
                val choices = selected.flatMap { (contact, phones) ->
                    val matching = phones.filter { phone ->
                        (selector.isBlank() || phone.label.contains(selector, ignoreCase = true)) &&
                            (ending.isBlank() || phone.number.filter(Char::isDigit).endsWith(ending))
                    }.ifEmpty { phones }
                    if (matching.isEmpty()) listOf(contact.name)
                    else matching.map { phone -> contactChoice(contact.name, phone) }
                }.distinct()
                return@withContext ContactLookup.Ambiguous(choices.take(MAX_CONTACT_CHOICES))
            }

            val (contact, phones) = selected.single()
            val filtered = phones.filter { phone ->
                (selector.isBlank() || phone.label.contains(selector, ignoreCase = true)) &&
                    (ending.isBlank() || phone.number.filter(Char::isDigit).endsWith(ending))
            }
            if (filtered.size == 1) return@withContext ContactLookup.Found(contact.name, filtered.single())

            val choices = (filtered.ifEmpty { phones }).map { phone -> contactChoice(contact.name, phone) }.distinct()
            ContactLookup.Ambiguous(choices.take(MAX_CONTACT_CHOICES))
        }.getOrElse { ContactLookup.Failed(it.message ?: "Android could not read Contacts.") }
    }

    private fun contactChoice(name: String, phone: ContactPhone): String {
        val digits = phone.number.filter(Char::isDigit)
        return "$name · ${phone.label} ending ${digits.takeLast(MAX_PHONE_ENDING_DIGITS)}"
    }

    private fun findContacts(query: String): List<ContactMatch> {
        val matches = mutableListOf<ContactMatch>()
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME),
            "${ContactsContract.Contacts.DISPLAY_NAME} LIKE ?",
            arrayOf("%$query%"),
            "${ContactsContract.Contacts.DISPLAY_NAME} COLLATE NOCASE ASC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME)
            while (cursor.moveToNext() && matches.size < MAX_CONTACT_CHOICES) {
                val displayName = cursor.getString(nameColumn).orEmpty()
                if (displayName.isNotBlank()) matches += ContactMatch(cursor.getString(idColumn), displayName)
            }
        }
        return matches
    }

    private fun findPhones(contactId: String): List<ContactPhone> {
        val phones = mutableListOf<ContactPhone>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
            ),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId),
            null,
        )?.use { cursor ->
            val numberColumn = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val typeColumn = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TYPE)
            val labelColumn = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LABEL)
            while (cursor.moveToNext()) {
                val number = cursor.getString(numberColumn)?.trim().orEmpty()
                if (number.isNotBlank()) {
                    val type = cursor.getInt(typeColumn)
                    val customLabel = cursor.getString(labelColumn)
                    val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, type, customLabel).toString()
                    phones += ContactPhone(number, label)
                }
            }
        }
        return phones.distinctBy { it.number }
    }

    private companion object {
        const val MAX_CONTACT_CHOICES = 30
        const val MAX_PHONE_ENDING_DIGITS = 4
    }
}
