package app.shamelaepub.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.shamelaepub.MainActivity
import app.shamelaepub.R
import app.shamelaepub.Sharing
import app.shamelaepub.library.LibraryEntry
import app.shamelaepub.library.LibraryStore
import app.shamelaepub.util.ArabicFormat.FILE
import app.shamelaepub.util.ArabicFormat.ar
import app.shamelaepub.util.ArabicFormat.count

object Notifications {
    const val PROGRESS_ID = 1
    private const val RESULT_ID = 2 // with a tag per book, so results never replace one another
    private const val CH_PROGRESS = "progress"
    private const val CH_RESULT = "result"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, "التنزيل الجاري", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RESULT, "الكتب الجاهزة", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    private fun openApp(context: Context, tab: String? = null): PendingIntent = PendingIntent.getActivity(
        context,
        tab.hashCode(),
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .apply { if (tab != null) putExtra(MainActivity.EXTRA_TAB, tab) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun progress(context: Context, state: ConversionState): Notification {
        val s = state.current
        val cancel = PendingIntent.getService(
            context,
            0,
            Intent(context, ConversionService::class.java).setAction(ConversionService.ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val waiting = state.waiting.size
        val title = (s?.job?.displayTitle ?: "تنزيل كتاب") + if (waiting > 0) " (+${ar(waiting)})" else ""
        val fraction = s?.fraction
        return NotificationCompat.Builder(context, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.accent))
            .setContentTitle(title)
            .setContentText(s?.text ?: "جارٍ التحضير…")
            .setProgress(100, ((fraction ?: 0f) * 100).toInt(), fraction == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context))
            .addAction(0, "إلغاء", cancel)
            .build()
    }

    fun updateProgress(context: Context, s: ConversionState) = notify(context, PROGRESS_ID, progress(context, s))

    private fun tag(bookId: Int) = "book-$bookId"

    /** Clear a book's result, e.g. when it is deleted (its buttons would point at nothing). */
    fun dismiss(context: Context, bookId: Int) = NotificationManagerCompat.from(context).cancel(tag(bookId), RESULT_ID)

    fun done(context: Context, library: LibraryStore, entry: LibraryEntry) {
        if (MainActivity.visible) return dismiss(context, entry.bookId) // the app itself says so
        val files = library.files(entry)
        // Request codes are per book too: PendingIntents that differ only in extras are the same one.
        val open = PendingIntent.getActivity(
            context, entry.bookId * 2, Sharing.openIntent(context, files.first()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val share = PendingIntent.getActivity(
            context, entry.bookId * 2 + 1, Sharing.shareIntent(context, files, entry.title),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = if (files.size > 1) "${entry.displayTitle} · ${count(files.size, FILE)}" else entry.displayTitle
        notify(
            context,
            RESULT_ID,
            result(context, "الكتاب جاهز", text, MainActivity.TAB_LIBRARY)
                .addAction(0, if (files.size > 1) "فتح الجزء الأول" else "فتح", open)
                .addAction(0, "مشاركة", share)
                .build(),
            tag(entry.bookId),
        )
    }

    fun failed(context: Context, failure: Failure) {
        if (MainActivity.visible) return // shown in the app, with a retry button
        notify(
            context,
            RESULT_ID,
            result(context, "تعذر تنزيل ${failure.job.displayTitle}", failure.text, null).build(),
            tag(failure.job.bookId),
        )
    }

    private fun result(context: Context, title: String, text: String, tab: String?) =
        NotificationCompat.Builder(context, CH_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.accent))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context, tab))

    private fun notify(context: Context, id: Int, n: Notification, tag: String? = null) {
        if (android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(context).notify(tag, id, n)
        }
    }
}
