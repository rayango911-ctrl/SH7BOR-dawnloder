package com.sh7bor.downloader

import android.app.*
import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Environment
import android.provider.MediaStore
import androidx.work.*
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.*

const val QUEUED = 0
const val RUNNING = 1
const val PAUSED = 2
const val DONE = 3
const val FAILED = 4

fun partFile(c: Context, id: Long) = File(c.filesDir, "$id.part")

fun schedule(c: Context, id: Long, wifiOnly: Boolean) {
    val net = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
    WorkManager.getInstance(c).enqueueUniqueWork("dl$id", ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf("id" to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build())
            .build())
}

fun stop(c: Context, id: Long) { WorkManager.getInstance(c).cancelUniqueWork("dl$id") }

class DownloadWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    private val dao = HistoryDb.get(c).dao()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getLong("id", 0)
        val d = dao.download(id) ?: return@withContext Result.success()
        if (d.state == PAUSED) return@withContext Result.success()
        try {
            runCatching { setForeground(notice(id, d.name)) }
            dao.state(id, RUNNING)
            fetch(d)
            withContext(NonCancellable) { publish(d) }
            Result.success()
        } catch (e: CancellationException) {
            withContext(NonCancellable) { dao.requeue(id) }
            throw e
        } catch (e: Exception) {
            val again = e is IOException && runAttemptCount < 5
            dao.state(id, if (again) QUEUED else FAILED)
            if (again) Result.retry() else Result.failure()
        }
    }

    private suspend fun fetch(d: Download) {
        val part = partFile(applicationContext, d.id)
        var have = if (d.validator != null) part.length() else 0L
        if (d.total > 0 && have == d.total) return
        val c = URL(d.url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("Accept-Encoding", "identity")
            if (have > 0) {
                c.setRequestProperty("Range", "bytes=$have-")
                c.setRequestProperty("If-Range", d.validator)
            }
            val code = c.responseCode
            if (code == 416) { part.delete(); throw IOException("range rejected") }
            if (code >= 500 || code == 408 || code == 429) throw IOException("server $code")
            check(code == 200 || code == 206) { "HTTP $code" }
            if (code == 206) check(c.getHeaderField("Content-Range")?.startsWith("bytes $have-") == true)
            else have = 0
            val total = if (c.contentLengthLong >= 0) have + c.contentLengthLong else -1L
            val tag = c.getHeaderField("ETag")?.takeUnless { it.startsWith("W/") }
                ?: c.getHeaderField("Last-Modified")
            if (have == 0L) part.delete() // never pair old bytes with a new validator
            dao.meta(d.id, tag, total)
            c.inputStream.use { input ->
                FileOutputStream(part, have > 0).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var mark = System.nanoTime()
                    var markBytes = have
                    while (true) {
                        val n = input.read(buf)
                        currentCoroutineContext().ensureActive()
                        if (n < 0) break
                        out.write(buf, 0, n)
                        have += n
                        val dt = System.nanoTime() - mark
                        if (dt > 1_000_000_000) {
                            dao.progress(d.id, have, (have - markBytes) * 1_000_000_000 / dt)
                            mark = System.nanoTime()
                            markBytes = have
                        }
                    }
                }
            }
            if (total >= 0 && have != total) throw IOException("incomplete")
            dao.progress(d.id, have, 0)
        } finally { c.disconnect() }
    }

    private suspend fun publish(d: Download) {
        val audio = d.mime.startsWith("audio/")
        val store = if (audio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val dir = if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val cr = applicationContext.contentResolver
        val uri = cr.insert(store, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, d.name)
            put(MediaStore.MediaColumns.MIME_TYPE, d.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/SH7BOR")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }) ?: throw IOException("MediaStore insert failed")
        val part = partFile(applicationContext, d.id)
        try {
            cr.openOutputStream(uri)!!.use { out -> part.inputStream().use { it.copyTo(out) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { cr.delete(uri, null, null); throw e }
        dao.finished(d.id, uri.toString())
        part.delete()
    }

    private fun notice(id: Long, name: String): ForegroundInfo {
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("dl", "Downloads", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(applicationContext, "dl")
            .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(name).build()
        return ForegroundInfo(id.toInt(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
}
