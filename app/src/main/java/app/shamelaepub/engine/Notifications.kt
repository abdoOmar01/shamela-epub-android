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
import app.shamelaepub.util.ArabicFormat.ar

object Notifications {
    const val PROGRESS_ID = 1
    private const val RESULT_ID = 2
    private const val CH_PROGRESS = "progress"
    private const val CH_RESULT = "result"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, "التحويل الجاري", NotificationManager.IMPORTANCE_LOW)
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

    fun progress(context: Context, s: ConversionState.Running?): Notification {
        val cancel = PendingIntent.getService(
            context,
            0,
            Intent(context, ConversionService::class.java).setAction(ConversionService.ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val title = s?.let { "تحويل الكتاب ${ar(it.job.bookId)}" + if (it.queued > 0) " (+${ar(it.queued)})" else "" }
            ?: "تحويل كتاب"
        val fraction = s?.fraction
        return NotificationCompat.Builder(context, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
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

    fun updateProgress(context: Context, s: ConversionState.Running) = notify(context, PROGRESS_ID, progress(context, s))

    fun done(context: Context, library: LibraryStore, entry: LibraryEntry) {
        val files = entry.files.map { library.file(entry, it) }
        val open = PendingIntent.getActivity(
            context, 10, Sharing.openIntent(context, files.first()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val share = PendingIntent.getActivity(
            context, 11, Sharing.shareIntent(context, files, entry.title),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = if (files.size > 1) "${entry.displayTitle} · ${ar(files.size)} ملفات" else entry.displayTitle
        notify(
            context,
            RESULT_ID,
            NotificationCompat.Builder(context, CH_RESULT)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("الكتاب جاهز")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(openApp(context, MainActivity.TAB_LIBRARY))
                .addAction(0, if (files.size > 1) "فتح الجزء الأول" else "فتح", open)
                .addAction(0, "مشاركة", share)
                .build(),
        )
    }

    fun failed(context: Context, job: ConversionJob, message: String) = notify(
        context,
        RESULT_ID,
        NotificationCompat.Builder(context, CH_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("تعذر تحويل الكتاب ${ar(job.bookId)}")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build(),
    )

    private fun notify(context: Context, id: Int, n: Notification) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED || android.os.Build.VERSION.SDK_INT < 33
        ) {
            NotificationManagerCompat.from(context).notify(id, n)
        }
    }
}
