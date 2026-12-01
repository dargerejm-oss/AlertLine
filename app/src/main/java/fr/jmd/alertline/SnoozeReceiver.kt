package fr.jmd.alertline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Relance une alarme mise en veille (bouton « Rappeler dans 5 min »). */
class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val ruleId = intent.getLongExtra("ruleId", 0L)
        val rule = Store.rules(ctx).firstOrNull { it.id == ruleId } ?: return
        if (!rule.enabled) return
        Alarm.fire(ctx, rule, intent.getIntExtra("count", 0), intent.getStringExtra("app") ?: rule.app,
            intent.getStringExtra("detail") ?: "")
    }
}
