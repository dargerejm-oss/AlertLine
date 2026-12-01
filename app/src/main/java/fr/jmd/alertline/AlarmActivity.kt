package fr.jmd.alertline

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Écran d'alarme plein écran : clignote en rouge/noir, son qui boucle, vibration, jusqu'à arrêt. */
class AlarmActivity : Activity() {

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var flashOn = false
    private lateinit var root: LinearLayout
    private var visual = true
    private val flash = object : Runnable {
        override fun run() {
            if (visual) {
                flashOn = !flashOn
                root.setBackgroundColor(if (flashOn) Color.RED else Color.BLACK)
            }
            handler.postDelayed(this, 400)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true); setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val name = intent.getStringExtra("name") ?: "Alerte"
        val count = intent.getIntExtra("count", 0)
        val threshold = intent.getIntExtra("threshold", 0)
        val ruleId = intent.getLongExtra("ruleId", 0L)
        val app = intent.getStringExtra("app") ?: ""
        val sound = intent.getBooleanExtra("sound", true)
        visual = intent.getBooleanExtra("visual", true)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(if (visual) Color.RED else Color.DKGRAY)
        }
        root.addView(TextView(this).apply {
            text = "⚠ ALERTE"; textSize = 40f; setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = name; textSize = 32f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, 32, 0, 16)
        })
        root.addView(TextView(this).apply {
            text = "$count notifications ${Rule.appLabel(this@AlarmActivity, app)} (seuil : $threshold)"
            textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        })
        val detail = intent.getStringExtra("detail") ?: ""
        if (detail.isNotEmpty()) root.addView(TextView(this).apply {
            text = "« $detail »"; textSize = 18f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        })
        root.addView(Button(this).apply {
            text = "RAPPELER DANS 5 MIN"; textSize = 20f; setAllCaps(false)
            setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
            background = Ui.rounded(this@AlarmActivity, Color.rgb(255, 143, 0), 24f)
            setOnClickListener { snooze(ruleId) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 110))
            .apply { topMargin = Ui.dp(this@AlarmActivity, 36) })
        root.addView(Button(this).apply {
            text = "ARRÊTER L'ALARME"; textSize = 28f; setAllCaps(false)
            setTextColor(Color.rgb(198, 40, 40)); setTypeface(null, Typeface.BOLD)
            background = Ui.rounded(this@AlarmActivity, Color.WHITE, 24f)
            setOnClickListener { stopAndClose(ruleId) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 150))
            .apply { topMargin = Ui.dp(this@AlarmActivity, 40) })
        setContentView(root)

        if (visual) handler.post(flash)
        if (sound) startSound()
        startVibration()
    }

    private fun startSound() {
        // son choisi pour cette alerte, sinon le son d'alarme du téléphone
        val chosen = intent.getStringExtra("ringtone")?.takeIf { it.isNotEmpty() }?.let { android.net.Uri.parse(it) }
        val uri = chosen
            ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        player = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            setDataSource(this@AlarmActivity, uri)
            isLooping = true
            prepare()
            start()
        }
    }

    private fun startVibration() {
        val vib = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        val pattern = longArrayOf(0, 800, 400, 800, 400)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } else {
            @Suppress("DEPRECATION") vib.vibrate(pattern, 0)
        }
    }

    /** Relance la même alarme dans 5 minutes (avec le même message). */
    private fun snooze(ruleId: Long) {
        val am = getSystemService(android.app.AlarmManager::class.java)
        val i = android.content.Intent(this, SnoozeReceiver::class.java).putExtras(intent)
        val pi = android.app.PendingIntent.getBroadcast(
            this, ruleId.toInt() + 100_000, i,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 5 * 60_000L, pi)
        Alarm.cancel(this, ruleId)
        android.widget.Toast.makeText(this, "Alarme relancée dans 5 minutes", android.widget.Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun stopAndClose(ruleId: Long) {
        Alarm.cancel(this, ruleId)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(flash)
        player?.runCatching { stop(); release() }
        player = null
        (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.cancel()
        super.onDestroy()
    }
}
