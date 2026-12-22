package com.zenocall.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Arrays
import java.util.concurrent.TimeUnit

object ContactsIndexManager {
    private const val FILE_NAME = "contacts_index.dat"
    private const val TEMP_NAME = "contacts_index.tmp"
    private const val MAGIC_HEADER = 0x564F584B00000001L
    private const val WORK_NAME = "zenocall_contacts_sync"

    @Volatile
    private var cachedHashes: LongArray? = null

    @Volatile
    private var lastFileTimestamp: Long = -1L

    fun hasIndexFile(context: Context): Boolean {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        return file.exists() && file.length() >= 12L
    }

    fun rebuildIndexSync(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) return false

        val hashSet = HashSet<Long>(2048)
        val uris = listOf(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            ContactsContract.CommonDataKinds.Phone.ENTERPRISE_CONTENT_URI,
            Uri.parse("content://icc/adn")
        )

        for (uri in uris) {
            try {
                appCtx.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    if (idx >= 0) {
                        while (cursor.moveToNext()) {
                            val raw = cursor.getString(idx) ?: continue
                            addNumberKeys(raw, hashSet)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        val sorted = hashSet.toLongArray().also { Arrays.sort(it) }
        val targetFile = File(appCtx.filesDir, FILE_NAME)
        val tempFile = File(appCtx.filesDir, TEMP_NAME)
        return try {
            DataOutputStream(FileOutputStream(tempFile).buffered()).use { out ->
                out.writeLong(MAGIC_HEADER)
                out.writeInt(sorted.size)
                for (h in sorted) out.writeLong(h)
            }
            if (targetFile.exists()) targetFile.delete()
            val ok = tempFile.renameTo(targetFile)
            if (ok) {
                cachedHashes = sorted
                lastFileTimestamp = targetFile.lastModified()
            }
            ok
        } catch (_: Exception) {
            cachedHashes = sorted
            false
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }
    fun isNumberInContacts(context: Context, rawIncoming: String): Boolean {
        val appCtx = context.applicationContext
        val keys = extractKeys(rawIncoming)
        if (keys.isEmpty()) return false

        val hashes = getOrLoadHashes(appCtx)
        if (hashes != null && hashes.isNotEmpty()) {
            for (k in keys) {
                if (Arrays.binarySearch(hashes, k) >= 0) return true
            }
        }
        return queryPhoneLookupFallback(appCtx, rawIncoming)
    }

    private fun getOrLoadHashes(context: Context): LongArray? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return cachedHashes
        val mod = file.lastModified()
        val current = cachedHashes
        if (current != null && mod == lastFileTimestamp) return current

        return try {
            DataInputStream(FileInputStream(file).buffered()).use { input ->
                if (input.readLong() != MAGIC_HEADER) return null
                val count = input.readInt()
                if (count < 0 || count > 200_000) return null
                val arr = LongArray(count)
                for (i in 0 until count) arr[i] = input.readLong()
                cachedHashes = arr
                lastFileTimestamp = mod
                arr
            }
        } catch (_: Exception) {
            cachedHashes
        }
    }

    private fun queryPhoneLookupFallback(context: Context, raw: String): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) return false
        val cleaned = sanitizeRawNumber(raw)
        if (cleaned.isEmpty()) return false
        val candidates = if (cleaned.length >= 10 && !cleaned.startsWith("+") && !cleaned.startsWith("0")) {
            listOf(cleaned, "+$cleaned")
        } else {
            listOf(cleaned)
        }
        for (candidate in candidates) {
            try {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(candidate)
                )
                context.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.PhoneLookup._ID),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) return true
                }
            } catch (_: Exception) {
            }
        }
        return false
    }

    fun scheduleBackgroundSync(context: Context) {
        val appCtx = context.applicationContext
        if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val request = OneTimeWorkRequestBuilder<ContactsSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .addContentUriTrigger(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, true)
                    .setTriggerContentUpdateDelay(2, TimeUnit.SECONDS)
                    .setTriggerContentMaxDelay(10, TimeUnit.SECONDS)
                    .build()
            )
            .build()
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun clearLocalIndex(context: Context) {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (file.exists()) file.delete()
        cachedHashes = null
        lastFileTimestamp = -1L
    }

    private fun addNumberKeys(raw: String, out: MutableSet<Long>) {
        for (k in extractKeys(raw)) out.add(k)
    }

    fun extractKeys(raw: String): List<Long> {
        val sanitized = sanitizeRawNumber(raw)
        if (sanitized.isEmpty()) return emptyList()
        val digitsOnly = sanitized.filter { it in '0'..'9' }
        if (digitsOnly.length < 3) return emptyList()

        val result = ArrayList<Long>(6)
        result.add(fnv1a64(digitsOnly))

        val noTrunkZero = digitsOnly.trimStart('0')
        if (noTrunkZero.length >= 3 && noTrunkZero != digitsOnly) {
            result.add(fnv1a64(noTrunkZero))
        }

        if (sanitized.startsWith("+") && digitsOnly.length >= 9) {
            for (ccLen in 1..3) {
                if (digitsOnly.length > ccLen + 6 && digitsOnly[ccLen] == '0') {
                    val fixedIntl = digitsOnly.substring(0, ccLen) + digitsOnly.substring(ccLen + 1)
                    result.add(fnv1a64(fixedIntl))
                }
            }
        }

        if (digitsOnly.length >= 8) {
            result.add(fnv1a64(digitsOnly.takeLast(8)))
            if (digitsOnly.length >= 9) result.add(fnv1a64(digitsOnly.takeLast(9)))
            if (digitsOnly.length >= 10) result.add(fnv1a64(digitsOnly.takeLast(10)))
            if (sanitized.startsWith("+") || sanitized.startsWith("00")) {
                result.add(fnv1a64(digitsOnly.takeLast(7)))
            }
        }
        return result
    }

    private fun sanitizeRawNumber(raw: String): String {
        val limited = raw.take(64)
        if (limited.contains('*') || limited.contains('#')) return ""
        var text = limited
            .replace(Regex("[\\p{Cf}\\p{Z}\\u00A0]"), "")
            .replace("(0)", "")
        val extIdx = text.indexOfAny(charArrayOf(',', ';', '/'))
        if (extIdx >= 0) text = text.substring(0, extIdx)
        text = text.replace(Regex("(?i)(ext|ramal|int)\\d*$"), "")

        val sb = StringBuilder(text.length)
        for (ch in text) {
            val num = Character.getNumericValue(ch)
            when {
                num in 0..9 -> sb.append(('0'.code + num).toChar())
                ch == '+' && sb.isEmpty() -> sb.append('+')
                ch in 'A'..'Z' || ch in 'a'..'z' -> sb.append(ch)
            }
        }
        var normalized = PhoneNumberUtils.convertKeypadLettersToDigits(sb.toString())
        if (normalized.startsWith("00")) normalized = "+" + normalized.substring(2)
        else if (normalized.startsWith("011")) normalized = "+" + normalized.substring(3)
        return normalized
    }

    private fun fnv1a64(text: String): Long {
        var hash = -0x340d631b7bdddcdbL
        for (i in text.indices) {
            hash = hash xor text[i].code.toLong()
            hash *= 0x100000001b3L
        }
        return hash
    }
}

class ContactsSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.READ_CONTACTS)
            == PackageManager.PERMISSION_GRANTED
        ) {
            ContactsIndexManager.rebuildIndexSync(applicationContext)
            ContactsIndexManager.scheduleBackgroundSync(applicationContext)
        }
        return Result.success()
    }
}
