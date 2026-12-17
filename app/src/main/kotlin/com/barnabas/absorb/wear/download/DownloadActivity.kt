package com.barnabas.absorb.wear.download

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.barnabas.absorb.wear.R

/** Puts a running download on the watch face and in the recent apps, with [status] beside it. */
internal fun NotificationCompat.Builder.asOngoingActivity(
    context: Context,
    notificationId: Int,
    openApp: PendingIntent,
    status: String,
): Notification {
    setOngoing(true)
    OngoingActivity.Builder(context.applicationContext, notificationId, this)
        .setStaticIcon(R.drawable.ic_wave)
        .setTouchIntent(openApp)
        .setStatus(Status.Builder().addTemplate(status).build())
        .build()
        .apply(context.applicationContext)
    return build()
}
