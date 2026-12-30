package com.multiagenttool.android.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.multiagenttool.android.MainActivity
import com.multiagenttool.android.R
import com.multiagenttool.android.state.PendingRequest
import com.multiagenttool.android.state.RequestTexts

/**
 * One local notification for every waiting permission request. It has no buttons: a tap opens the
 * card, and the answer is given there.
 */
class PermissionNotifier(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)
    // Not announced a second time, also when the user swiped the notification away.
    private val announced = mutableSetOf<Long>()

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "İzin istekleri", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    fun update(pending: List<PendingRequest>) {
        val ids = pending.map { it.request.id }.toSet()
        val shown = manager.activeNotifications.filter { it.tag == TAG }.map { it.id }.toSet()
        shown.filter { it.toLong() !in ids }.forEach { manager.cancel(TAG, it) }
        announced.retainAll(ids)
        if (!manager.areNotificationsEnabled()) return

        for (item in pending) {
            val id = item.request.id
            if (!announced.add(id) || id.toInt() in shown) continue
            manager.notify(TAG, id.toInt(), build(item))
        }
    }

    private fun build(item: PendingRequest): Notification {
        val question = RequestTexts.question(item.request.action)
        val target = RequestTexts.visibleTarget(item.request.target)
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_CARD_ID, item.cardId)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val open = PendingIntent.getActivity(
            context,
            item.request.id.toInt(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // Commands and paths are not shown on a locked screen.
        val onLockScreen = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Bir ajan izin bekliyor")
            .build()

        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("İzin bekliyor: ${item.cardTitle}")
            .setContentText(question)
            .setStyle(Notification.BigTextStyle().bigText("$question\n$target"))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(onLockScreen)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
    }

    private companion object {
        const val CHANNEL = "permission_requests"
        const val TAG = "permission"
    }
}
