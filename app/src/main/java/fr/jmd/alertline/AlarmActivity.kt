package fr.jmd.alertline

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.speech.tts.TextToSpeech
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/** Écran d'alarme plein écran : clignote en rouge/noir, son qui boucle, vibration, jusqu'à arrêt. */
class AlarmActivity : Activity() {

    companion object {
        const val REPEAT_MS = 2 * 60_000L   // la sonnerie revient toutes les 2 minutes
        const val REPEAT_MAX = 15           // puis s'arrête d'elle-même (30 minutes)
    }

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var flashOn = false
    private lateinit var root: LinearLayout
    private var visual = true
    private var tts: TextToSpeech? = null
    private var vibrate = true
    private var flashOpt = false
    private var rampOpt = true
    private var readAloud = true
    private var camId: String? = null
    private var torchOn = false
    private var vol = 0.3f
    /** Lampe torche qui clignote (option « flash »). */
    private val torch = object : Runnable {
        override fun run() {
            torchOn = !torchOn
            setTorch(torchOn)
            handler.postDelayed(this, 300)
        }
    }
    /** Le son monte doucement pendant une dizaine de secondes, puis reste au maximum. */
    private val ramp = object : Runnable {
        override fun run() {
            vol = minOf(1f, vol + 0.07f)
            player?.setVolume(vol, vol)
            if (vol < 1f) handler.postDelayed(this, 700)
        }
    }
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
        vibrate = intent.getBooleanExtra("vibrate", true)
        flashOpt = intent.getBooleanExtra("flash", false)
        rampOpt = intent.getBooleanExtra("ramp", true)
        readAloud = intent.getBooleanExtra("read", true)
        if (!rampOpt) vol = 1f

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
        Alarm.photo?.let { bmp ->
            root.addView(android.widget.ImageView(this).apply {
                setImageBitmap(bmp)
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(v: android.view.View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) }
                }
                clipToOutline = true
            }, LinearLayout.LayoutParams(Ui.dp(this, 150), Ui.dp(this, 150)).apply { topMargin = Ui.dp(this@AlarmActivity, 16) })
        }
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
        if (sound || readAloud) maxAlarmVolume()
        if (sound) startSound()
        if (readAloud) speak("Alarme $name. " + detail.ifEmpty { "$count notifications." })
        if (vibrate) startVibration()
        if (flashOpt) handler.post(torch)
        scheduleRepeat(ruleId, REPEAT_MS)   // l'alarme revient dans 2 min si personne n'arrête
    }

    private fun setTorch(on: Boolean) {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            if (camId == null) camId = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            camId?.let { cm.setTorchMode(it, on) }
        } catch (_: Exception) {}
    }

    /** Remet le volume « alarme » d'Android au maximum (il est séparé du volume sonnerie). */
    private fun maxAlarmVolume() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (_: Exception) {}
    }

    /** Dit l'alarme à voix haute (sur le volume alarme), après quelques secondes de sonnerie. */
    private fun speak(text: String) {
        try {
            tts = TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.FRENCH
                    tts?.setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    handler.postDelayed({ tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "alertline") }, 3500)
                }
            }
        } catch (_: Exception) {}
    }

    private fun snoozeIntent(ruleId: Long): android.app.PendingIntent {
        val i = Intent(this, SnoozeReceiver::class.java).putExtras(intent)
        return android.app.PendingIntent.getBroadcast(
            this, ruleId.toInt() + 100_000, i,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
    }

    /** Programme la prochaine sonnerie (répétition ou « rappeler »), au plus REPEAT_MAX fois. */
    private fun scheduleRepeat(ruleId: Long, delayMs: Long) {
        if (Store.bumpRepeat(this, ruleId) > REPEAT_MAX) return
        val am = getSystemService(android.app.AlarmManager::class.java)
        am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, snoozeIntent(ruleId))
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
            setVolume(vol, vol)
            prepare()
            start()
        }
        if (rampOpt) handler.postDelayed(ramp, 700)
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
        am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 5 * 60_000L, snoozeIntent(ruleId))
        Alarm.cancel(this, ruleId)
        android.widget.Toast.makeText(this, "Alarme relancée dans 5 minutes", android.widget.Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun stopAndClose(ruleId: Long) {
        // arrêt voulu : on annule la répétition programmée
        getSystemService(android.app.AlarmManager::class.java).cancel(snoozeIntent(ruleId))
        Store.resetRepeat(this, ruleId)
        Alarm.cancel(this, ruleId)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(flash)
        handler.removeCallbacks(ramp)
        handler.removeCallbacks(torch)
        if (flashOpt) setTorch(false)
        tts?.runCatching { stop(); shutdown() }
        tts = null
        player?.runCatching { stop(); release() }
        player = null
        (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.cancel()
        super.onDestroy()
    }
}
