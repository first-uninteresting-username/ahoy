package io.github.first_uninteresting_username.ahoy.data

import android.Manifest
import android.accounts.Account
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import android.provider.ContactsContract
import android.provider.ContactsContract.AggregationExceptions
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.util.Log
import io.github.first_uninteresting_username.ahoy.logic.VContact
import io.github.first_uninteresting_username.ahoy.logic.VValue
import io.github.first_uninteresting_username.ahoy.logic.numberKey
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

data class PhoneNumber(val number: String, val label: String, val isDefault: Boolean)

data class Contact(
    val id: Long,
    val lookupKey: String,
    val name: String,
    /** "Last, First", for sorting and display when the user prefers it. */
    val nameByLast: String,
    val photo: String?,
    val starred: Boolean,
    val numbers: List<PhoneNumber> = emptyList(),
)

/** Contacts indexed by number, so the call log can name its callers without a query per row. */
class ContactBook(val contacts: List<Contact>, private val countryIso: String) {
    private val byNumber = contacts.flatMap { c -> c.numbers.map { numberKey(it.number) to (it.number to c) } }
        .groupBy({ it.first }, { it.second })

    fun find(number: String): Contact? {
        if (number.isEmpty()) return null
        return byNumber[numberKey(number)]?.firstOrNull { (candidate, _) ->
            candidate == number || PhoneNumberUtils.areSamePhoneNumber(candidate, number, countryIso)
        }?.second
    }
}

fun countryIso(context: Context): String {
    val telephony = context.getSystemService(TelephonyManager::class.java)
    return telephony?.networkCountryIso?.takeIf { it.isNotEmpty() }
        ?: telephony?.simCountryIso?.takeIf { it.isNotEmpty() }
        ?: Locale.getDefault().country
}

/** The kinds of contact field the app shows and edits, with the provider columns behind them. */
enum class Field(val mime: String, val column: String, val title: String, val types: List<Int>, val single: Boolean = false) {
    PHONE(
        Phone.CONTENT_ITEM_TYPE, Phone.NUMBER, "Phone",
        listOf(Phone.TYPE_MOBILE, Phone.TYPE_HOME, Phone.TYPE_WORK, Phone.TYPE_MAIN, Phone.TYPE_OTHER),
    ),
    EMAIL(
        Email.CONTENT_ITEM_TYPE, Email.ADDRESS, "Email",
        listOf(Email.TYPE_HOME, Email.TYPE_WORK, Email.TYPE_MOBILE, Email.TYPE_OTHER),
    ),
    ADDRESS(
        StructuredPostal.CONTENT_ITEM_TYPE, StructuredPostal.FORMATTED_ADDRESS, "Address",
        listOf(StructuredPostal.TYPE_HOME, StructuredPostal.TYPE_WORK, StructuredPostal.TYPE_OTHER),
    ),
    COMPANY(Organization.CONTENT_ITEM_TYPE, Organization.COMPANY, "Company", emptyList(), single = true),
    WEBSITE(Website.CONTENT_ITEM_TYPE, Website.URL, "Website", emptyList()),
    BIRTHDAY(Event.CONTENT_ITEM_TYPE, Event.START_DATE, "Birthday", emptyList(), single = true),
    NOTE(Note.CONTENT_ITEM_TYPE, Note.NOTE, "Note", emptyList(), single = true),
    ;

    fun typeLabel(context: Context, type: Int, custom: String?): String = when (this) {
        PHONE -> Phone.getTypeLabel(context.resources, type, custom)
        EMAIL -> Email.getTypeLabel(context.resources, type, custom)
        ADDRESS -> StructuredPostal.getTypeLabel(context.resources, type, custom)
        else -> title
    }.toString()
}

@Serializable
data class DataRow(
    val field: Field,
    val value: String,
    val type: Int = 0,
    val label: String? = null,
    /** Provider row, or null for a row the user just added. */
    val id: Long? = null,
    val rawId: Long? = null,
)

data class RawContact(val id: Long, val account: ContactAccount, val writable: Boolean)

/** Where a contact is stored. Null type and name mean this device only. */
@Serializable
data class ContactAccount(val type: String? = null, val name: String? = null)

data class ContactDetails(
    val contact: Contact,
    val rows: List<DataRow>,
    val raws: List<RawContact>,
    val given: String,
    val family: String,
    val nameRowId: Long?,
    val nameRawId: Long?,
    val fullPhoto: String?,
)

/** An edit in progress. [id] is null for a new contact. */
@Serializable
data class ContactDraft(
    val id: Long? = null,
    val given: String = "",
    val family: String = "",
    val rows: List<DataRow> = emptyList(),
    val account: ContactAccount = ContactAccount(),
    val newPhoto: String? = null,
    val removePhoto: Boolean = false,
)

class ContactStore(private val context: Context, scope: CoroutineScope) {
    private val resolver = context.contentResolver
    private val flow = ProviderFlow(
        context, scope, ContactsContract.AUTHORITY_URI,
        canRead = ::readable, empty = ContactBook(emptyList(), ""), load = ::loadBook,
    )

    /** Null until loaded. */
    val book = flow.state
    fun refresh() = flow.refresh()
    fun readable() = context.granted(Manifest.permission.READ_CONTACTS)

    private fun loadBook(): ContactBook {
        val numbers = mutableMapOf<Long, MutableList<PhoneNumber>>()
        resolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone.CONTACT_ID, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY),
            null, null, "${Phone.IS_SUPER_PRIMARY} DESC, ${Phone._ID}",
        )?.use { c ->
            while (c.moveToNext()) {
                val number = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                val list = numbers.getOrPut(c.getLong(0)) { mutableListOf() }
                // Linked accounts often repeat a number with other spacing.
                if (list.any { PhoneNumberUtils.stripSeparators(it.number) == PhoneNumberUtils.stripSeparators(number) }) continue
                val label = Field.PHONE.typeLabel(context, c.getInt(2), c.getString(3))
                list += PhoneNumber(number, label, c.getInt(4) != 0)
            }
        }
        val contacts = queryContacts(null, null).map { it.copy(numbers = numbers[it.id].orEmpty()) }
        return ContactBook(contacts, countryIso(context))
    }

    private fun queryContacts(selection: String?, args: Array<String>?): List<Contact> = resolver.query(
        Contacts.CONTENT_URI,
        arrayOf(
            Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY,
            Contacts.DISPLAY_NAME_ALTERNATIVE, Contacts.PHOTO_THUMBNAIL_URI, Contacts.STARRED,
        ),
        selection, args, null,
    )?.use { c ->
        buildList {
            while (c.moveToNext()) {
                val name = c.getString(2)?.takeIf { it.isNotBlank() } ?: "No name"
                add(Contact(c.getLong(0), c.getString(1), name, c.getString(3) ?: name, c.getString(4), c.getInt(5) != 0))
            }
        }
    }.orEmpty()

    /** Resolves a contact URI from another app to a contact ID. */
    suspend fun resolve(uri: Uri): Long? = withContext(Dispatchers.IO) {
        runCatching {
            val contact = if (uri.pathSegments.firstOrNull() == "raw_contacts") {
                RawContacts.getContactLookupUri(resolver, uri)
            } else {
                uri
            }
            contact?.let { resolver.query(it, arrayOf(Contacts._ID), null, null, null) }
                ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        }.getOrNull()
    }

    suspend fun details(id: Long): ContactDetails? = withContext(Dispatchers.IO) {
        runCatching { loadDetails(id) }.onFailure { Log.w(TAG, "Can't load contact", it) }.getOrNull()
    }

    private fun loadDetails(id: Long): ContactDetails? {
        val contact = queryContacts("${Contacts._ID} = ?", arrayOf("$id")).firstOrNull() ?: return null
        val raws = resolver.query(
            RawContacts.CONTENT_URI, arrayOf(RawContacts._ID, RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME),
            "${RawContacts.CONTACT_ID} = ? AND ${RawContacts.DELETED} = 0", arrayOf("$id"), RawContacts._ID,
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val account = ContactAccount(c.getString(1), c.getString(2))
                    add(RawContact(c.getLong(0), account, writable(account)))
                }
            }
        }.orEmpty()
        val writable = raws.filter { it.writable }.map { it.id }

        val rows = mutableListOf<DataRow>()
        val numbers = mutableListOf<PhoneNumber>()
        var given = ""
        var family = ""
        var nameRow: Long? = null
        var nameRaw: Long? = null
        var fullPhoto: String? = null
        resolver.query(
            Data.CONTENT_URI,
            arrayOf(
                Data._ID, Data.RAW_CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3,
                Data.IS_SUPER_PRIMARY, Contacts.PHOTO_URI,
            ),
            "${Data.CONTACT_ID} = ?", arrayOf("$id"), "${Data.IS_SUPER_PRIMARY} DESC, ${Data._ID}",
        )?.use { c ->
            while (c.moveToNext()) {
                val rowId = c.getLong(0)
                val rawId = c.getLong(1)
                val mime = c.getString(2)
                fullPhoto = c.getString(7)
                if (mime == StructuredName.CONTENT_ITEM_TYPE) {
                    // Show and edit the first name that can be written; else the first there is.
                    if (nameRow == null || (nameRaw !in writable && rawId in writable)) {
                        nameRow = rowId
                        nameRaw = rawId
                        given = c.getString(4).orEmpty()
                        family = c.getString(5).orEmpty()
                    }
                    continue
                }
                val field = Field.entries.firstOrNull { it.mime == mime } ?: continue
                val value = c.getString(3)?.takeIf { it.isNotBlank() } ?: continue
                val type = c.getInt(4)
                if (field == Field.BIRTHDAY && type != Event.TYPE_BIRTHDAY) continue
                rows += DataRow(field, value, type, c.getString(5), rowId, rawId)
                if (field == Field.PHONE) {
                    numbers += PhoneNumber(value, field.typeLabel(context, type, c.getString(5)), c.getInt(6) != 0)
                }
            }
        }
        return ContactDetails(contact.copy(numbers = numbers), rows, raws, given, family, nameRow, nameRaw, fullPhoto)
    }

    private fun writable(account: ContactAccount): Boolean {
        if (account.type == null || account.type == RawContacts.getLocalAccountType(context)) return true
        return ContentResolver.getSyncAdapterTypes().any {
            it.authority == ContactsContract.AUTHORITY && it.accountType == account.type && it.supportsUploading()
        }
    }

    /** Accounts a new contact can go to, the system's default first. */
    suspend fun accounts(): List<ContactAccount> = withContext(Dispatchers.IO) {
        val used = runCatching {
            resolver.query(
                RawContacts.CONTENT_URI, arrayOf(RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME),
                "${RawContacts.DELETED} = 0", null, null,
            )?.use { c ->
                buildSet { while (c.moveToNext()) add(ContactAccount(c.getString(0), c.getString(1))) }
            }
        }.getOrNull().orEmpty().filter(::writable)
        (listOf(defaultAccount()) + ContactAccount() + used).distinct()
    }

    @Suppress("DEPRECATION") // The replacement needs API 36.
    private fun defaultAccount(): ContactAccount = runCatching {
        val account: Account? = if (Build.VERSION.SDK_INT >= 36) {
            RawContacts.DefaultAccount.getDefaultAccountForNewContacts(resolver).account
        } else {
            ContactsContract.Settings.getDefaultAccount(resolver)
        }
        account?.let { ContactAccount(it.type, it.name) }
    }.getOrNull() ?: ContactAccount()

    /** Saves a draft and returns the contact's ID, or null if the provider refused. */
    suspend fun save(draft: ContactDraft): Long? = withContext(Dispatchers.IO) {
        runCatching {
            val before = draft.id?.let { checkNotNull(loadDetails(it)) { "Contact is gone" } }
            val ops = ArrayList<ContentProviderOperation>()
            // New rows go to the first raw contact that can be written. A contact that only exists in
            // read-only accounts (messaging apps) gets a new raw contact, linked to the old one.
            val target = before?.raws?.firstOrNull { it.writable }
            val creating = target == null
            if (creating) ops += insertRaw(if (before == null) draft.account else defaultAccount())

            fun insertRow(mime: String): ContentProviderOperation.Builder =
                ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.MIMETYPE, mime).apply {
                    if (target == null) withValueBackReference(Data.RAW_CONTACT_ID, 0) else withValue(Data.RAW_CONTACT_ID, target.id)
                }

            val editableName = before?.nameRowId?.takeIf { before.nameRawId in before.raws.filter { r -> r.writable }.map { r -> r.id } }
            val nameChanged = before == null || before.given != draft.given || before.family != draft.family
            if (nameChanged) {
                val op = if (editableName != null) update(editableName) else insertRow(StructuredName.CONTENT_ITEM_TYPE)
                ops += op.withValue(StructuredName.GIVEN_NAME, draft.given.trim())
                    .withValue(StructuredName.FAMILY_NAME, draft.family.trim()).build()
            }

            val oldRows = before?.rows.orEmpty().associateBy { it.id }
            for (row in draft.rows) {
                val value = row.value.trim()
                when {
                    row.id != null && value.isEmpty() -> ops += delete(row.id)
                    row.id != null -> if (oldRows[row.id] != row) ops += update(row.id).fill(row, value).build()
                    value.isNotEmpty() -> ops += insertRow(row.field.mime).fill(row, value).build()
                }
            }
            val kept = draft.rows.mapNotNull { it.id }.toSet()
            val writableRaws = before?.raws.orEmpty().filter { it.writable }.map { it.id }
            before?.rows.orEmpty().filter { it.id !in kept && it.rawId in writableRaws }.forEach { ops += delete(it.id!!) }

            if (draft.removePhoto && draft.newPhoto == null) {
                writableRaws.forEach { raw ->
                    ops += ContentProviderOperation.newDelete(Data.CONTENT_URI).withSelection(
                        "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
                        arrayOf("$raw", Photo.CONTENT_ITEM_TYPE),
                    ).build()
                }
            }
            if (creating && before != null) {
                ops += ContentProviderOperation.newUpdate(AggregationExceptions.CONTENT_URI)
                    .withValue(AggregationExceptions.TYPE, AggregationExceptions.TYPE_KEEP_TOGETHER)
                    .withValue(AggregationExceptions.RAW_CONTACT_ID1, before.raws.first().id)
                    .withValueBackReference(AggregationExceptions.RAW_CONTACT_ID2, 0)
                    .build()
            }

            val results = if (ops.isEmpty()) emptyArray() else resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            val rawId = target?.id ?: ContentUris.parseId(checkNotNull(results[0].uri))
            draft.newPhoto?.let { writePhoto(rawId, scaledJpeg(it.toUri())) }
            contactIdOf(rawId)
        }.onFailure { Log.w(TAG, "Can't save contact", it) }.getOrNull().also { refresh() }
    }

    private fun insertRaw(account: ContactAccount) = ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
        .withValue(RawContacts.ACCOUNT_TYPE, account.type)
        .withValue(RawContacts.ACCOUNT_NAME, account.name)
        .build()

    private fun update(rowId: Long) =
        ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI, rowId))

    private fun delete(rowId: Long) =
        ContentProviderOperation.newDelete(ContentUris.withAppendedId(Data.CONTENT_URI, rowId)).build()

    private fun ContentProviderOperation.Builder.fill(row: DataRow, value: String) = apply {
        withValue(row.field.column, value)
        if (row.field.types.isNotEmpty()) {
            withValue(Data.DATA2, row.type)
            withValue(Data.DATA3, row.label)
        }
        if (row.field == Field.BIRTHDAY) withValue(Event.TYPE, Event.TYPE_BIRTHDAY)
    }

    private fun contactIdOf(rawId: Long): Long? = resolver.query(
        ContentUris.withAppendedId(RawContacts.CONTENT_URI, rawId), arrayOf(RawContacts.CONTACT_ID), null, null, null,
    )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    private fun writePhoto(rawId: Long, jpeg: ByteArray) {
        val uri = ContentUris.withAppendedId(RawContacts.CONTENT_URI, rawId).buildUpon()
            .appendPath(RawContacts.DisplayPhoto.CONTENT_DIRECTORY).build()
        resolver.openAssetFileDescriptor(uri, "rw")?.use { file -> file.createOutputStream().use { it.write(jpeg) } }
    }

    private fun scaledJpeg(uri: Uri): ByteArray {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = minOf(info.size.width, info.size.height)
            val scale = minOf(1f, 720f / side)
            val width = (info.size.width * scale).toInt().coerceAtLeast(1)
            val height = (info.size.height * scale).toInt().coerceAtLeast(1)
            decoder.setTargetSize(width, height)
            val square = minOf(width, height)
            val left = (width - square) / 2
            val top = (height - square) / 2
            decoder.crop = android.graphics.Rect(left, top, left + square, top + square)
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    suspend fun star(id: Long, starred: Boolean) = change {
        val values = android.content.ContentValues().apply { put(Contacts.STARRED, if (starred) 1 else 0) }
        resolver.update(ContentUris.withAppendedId(Contacts.CONTENT_URI, id), values, null, null)
    }

    suspend fun delete(contact: Contact) = change {
        resolver.delete(Contacts.getLookupUri(contact.id, contact.lookupKey), null, null)
    }

    private suspend fun change(block: () -> Unit) = withContext(Dispatchers.IO) {
        runCatching(block).onFailure { Log.w(TAG, "Can't change contact", it) }.isSuccess.also { refresh() }
    }

    /** Writes every contact to [target] as vCards. Returns how many were written. */
    suspend fun export(target: Uri): Int? = withContext(Dispatchers.IO) {
        runCatching {
            val contacts = queryContacts(null, null)
            checkNotNull(resolver.openOutputStream(target, "wt")).use { out ->
                for (contact in contacts) {
                    checkNotNull(resolver.openAssetFileDescriptor(vcardUri(contact), "r")).use { file ->
                        file.createInputStream().use { it.copyTo(out) }
                    }
                }
            }
            contacts.size
        }.onFailure { Log.w(TAG, "Can't export", it) }.getOrNull()
    }

    fun vcardUri(contact: Contact): Uri = Uri.withAppendedPath(Contacts.CONTENT_VCARD_URI, contact.lookupKey)

    /** Adds [cards] as new contacts in the default account. Returns how many were added. */
    suspend fun import(cards: List<VContact>): Int = withContext(Dispatchers.IO) {
        val account = defaultAccount()
        var imported = 0
        for (card in cards) {
            runCatching {
                val results = resolver.applyBatch(ContactsContract.AUTHORITY, importOps(card, account))
                card.photo?.let { photo ->
                    // A photo Android can't decode shouldn't cost the contact.
                    runCatching { writePhoto(ContentUris.parseId(results[0].uri!!), photo) }
                        .onFailure { Log.w(TAG, "Can't import a photo", it) }
                }
                imported++
            }.onFailure { Log.w(TAG, "Can't import a contact", it) }
        }
        refresh()
        imported
    }

    private fun importOps(card: VContact, account: ContactAccount): ArrayList<ContentProviderOperation> {
        val ops = arrayListOf(insertRaw(account))
        fun row(mime: String) = ContentProviderOperation.newInsert(Data.CONTENT_URI)
            .withValueBackReference(Data.RAW_CONTACT_ID, 0).withValue(Data.MIMETYPE, mime)
        val name = row(StructuredName.CONTENT_ITEM_TYPE)
        if (listOf(card.given, card.family, card.middle).any { it.isNotBlank() }) {
            name.withValue(StructuredName.GIVEN_NAME, card.given)
                .withValue(StructuredName.FAMILY_NAME, card.family)
                .withValue(StructuredName.MIDDLE_NAME, card.middle)
                .withValue(StructuredName.PREFIX, card.prefix)
                .withValue(StructuredName.SUFFIX, card.suffix)
        } else {
            name.withValue(StructuredName.DISPLAY_NAME, card.formatted)
        }
        if (card.hasName) ops += name.build()
        if (card.organization.isNotBlank() || card.title.isNotBlank()) {
            ops += row(Organization.CONTENT_ITEM_TYPE).withValue(Organization.COMPANY, card.organization)
                .withValue(Organization.TITLE, card.title).build()
        }
        fun add(field: Field, values: List<VValue>, type: (Set<String>) -> Int = { 0 }) = values.forEach {
            ops += row(field.mime).fill(DataRow(field, it.value, type(it.types)), it.value).build()
        }
        add(Field.PHONE, card.phones) { t ->
            when {
                "FAX" in t -> if ("WORK" in t) Phone.TYPE_FAX_WORK else Phone.TYPE_FAX_HOME
                "CELL" in t -> Phone.TYPE_MOBILE
                "WORK" in t -> Phone.TYPE_WORK
                "HOME" in t -> Phone.TYPE_HOME
                "MAIN" in t -> Phone.TYPE_MAIN
                else -> Phone.TYPE_OTHER
            }
        }
        add(Field.EMAIL, card.emails) { t ->
            if ("WORK" in t) Email.TYPE_WORK else if ("HOME" in t) Email.TYPE_HOME else Email.TYPE_OTHER
        }
        add(Field.ADDRESS, card.addresses) { t ->
            if ("WORK" in t) StructuredPostal.TYPE_WORK else if ("HOME" in t) StructuredPostal.TYPE_HOME else StructuredPostal.TYPE_OTHER
        }
        add(Field.WEBSITE, card.websites.map { VValue(it, emptySet()) })
        add(Field.BIRTHDAY, listOf(card.birthday).filter { it.isNotBlank() }.map { VValue(it, emptySet()) })
        add(Field.NOTE, listOf(card.note).filter { it.isNotBlank() }.map { VValue(it, emptySet()) })
        return ops
    }

    /** Looks a caller up directly, for when the app was just started by an incoming call. */
    fun lookup(number: String): Contact? {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        val id = resolver.query(uri, arrayOf(ContactsContract.PhoneLookup.CONTACT_ID), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: return null
        return queryContacts("${Contacts._ID} = ?", arrayOf("$id")).firstOrNull()
    }

    private companion object {
        const val TAG = "Ahoy"
    }
}
