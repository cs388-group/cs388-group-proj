package com.example.legisly.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.legisly.MainActivity
import com.example.legisly.R

/**
 * Creates the notification channel and posts district-change
 * notifications for the bill feed.
 */
object NotificationHelper {

    private const val CHANNEL_ID = "bill_alerts"
    private const val NOTIFICATION_ID = 1001

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Bill alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts when your legislative district changes"
        }

        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true
        }
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun postDistrictChangeNotification(
        context: Context,
        districtLabel: String,
        representativeNames: List<String>,
        matchingBills: List<com.example.legisly.models.Bill>
    ) {
        if (!canPostNotifications(context)) {
            return
        }

        val representativeText = if (representativeNames.isEmpty()) {
            districtLabel
        } else {
            "$districtLabel — ${representativeNames.joinToString(", ")}"
        }

        val billText = if (matchingBills.isEmpty()) {
            "Bills from your new area are in your feed."
        } else {
            val count = matchingBills.size
            val first = matchingBills.first()
            "$count bills match your interests, including ${first.number}: ${first.title}"
        }

        val openAppIntent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_location)
            .setContentTitle("Your legislative district changed")
            .setContentText("$representativeText. $billText")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("$representativeText. $billText")
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }
}
