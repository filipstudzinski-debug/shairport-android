package com.hkfuertes.shairport

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView

/**
 * Artwork, song, artist, album, progress, transport buttons and volume over [AmbientView]. The
 * slider is Android's music volume, which VolumeSync links with the sender's (AirPlay 2: both ways).
 */
class PlayerActivity : Activity() {
    private lateinit var ambient: AmbientView
    private lateinit var art: ImageView
    private lateinit var songTitle: TextView
    private lateinit var artist: TextView
    private lateinit var album: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var controls: LinearLayout
    private lateinit var playPause: ImageButton
    private lateinit var volume: SeekBar
    private lateinit var audio: AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val progress = NowPlaying.Progress()
    private var artPath: String? = null
    private var playing = false
    private var duration = 0L

    private val tick = object : Runnable {
        override fun run() {
            showProgress()
            handler.postDelayed(this, 500)
        }
    }

    /** Nothing has played for a while: stop holding the screen on. */
    private val sleep = Runnable { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = showVolume()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        volumeControlStream = AudioManager.STREAM_MUSIC
        audio = getSystemService(AudioManager::class.java)
        setContentView(build())
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(volumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(volumeReceiver, filter)
        }
        PlayerState.visible = true
        PlayerState.listener = ::show
        show()
        showVolume()
        handler.post(tick)
    }

    override fun onStop() {
        PlayerState.visible = false
        PlayerState.listener = null
        unregisterReceiver(volumeReceiver)
        handler.removeCallbacksAndMessages(null)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        @Suppress("DEPRECATION") // the replacement needs API 30
        if (hasFocus) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    private fun show() {
        val data = PlayerState.data
        val state = data.getInt(NowPlaying.KEY_STATE)
        val name = data.getString(MediaMetadata.METADATA_KEY_TITLE).takeIf { state >= PlaybackState.STATE_PAUSED }
        playing = state == PlaybackState.STATE_PLAYING
        progress.update(data.getLong(NowPlaying.KEY_POSITION, -1), playing, SystemClock.elapsedRealtime())
        duration = if (name == null) 0 else data.getLong(MediaMetadata.METADATA_KEY_DURATION)

        songTitle.text = name ?: getString(R.string.player_waiting)
        line(artist, data.getString(MediaMetadata.METADATA_KEY_ARTIST).takeIf { name != null })
        line(album, data.getString(MediaMetadata.METADATA_KEY_ALBUM).takeIf { name != null })
        showArt(data.getString(MediaMetadata.METADATA_KEY_ART_URI)?.removePrefix("file://").takeIf { name != null })

        controls.visibility = if (name != null && data.getBoolean(NowPlaying.KEY_REMOTE)) View.VISIBLE else View.GONE
        playPause.setImageResource(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
        showProgress()

        handler.removeCallbacks(sleep)
        if (playing) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else handler.postDelayed(sleep, IDLE_MS)
    }

    private fun line(view: TextView, text: String?) {
        view.text = text
        view.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    private fun showArt(path: String?) {
        if (path == artPath) return
        artPath = path
        val bitmap = path?.let(::decode)
        if (bitmap == null) {
            art.setImageResource(R.drawable.ic_airplay_audio)
            art.scaleType = ImageView.ScaleType.CENTER
            ambient.colors = AmbientColors.pick(IntArray(0))
            return
        }
        art.scaleType = ImageView.ScaleType.CENTER_CROP
        art.setImageBitmap(bitmap)
        val small = Bitmap.createScaledBitmap(bitmap, 48, 48, true)
        val pixels = IntArray(48 * 48)
        small.getPixels(pixels, 0, 48, 0, 0, 48, 48)
        ambient.colors = AmbientColors.pick(pixels)
    }

    /** At most about 800 px a side: artwork can be far larger than a small screen or 1 GB of RAM likes. */
    private fun decode(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 800) sample *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun showProgress() {
        var position = progress.position
        if (position >= 0 && playing) position += SystemClock.elapsedRealtime() - progress.at
        val known = duration > 0 && position >= 0
        progressBar.visibility = if (known) View.VISIBLE else View.INVISIBLE
        if (known) progressBar.progress = (position.coerceAtMost(duration) * 1000 / duration).toInt()
    }

    private fun showVolume() {
        volume.max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volume.progress = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun text(size: Float, alpha: Int, lines: Int) = TextView(this).apply {
        textSize = size
        setTextColor(Color.argb(alpha, 255, 255, 255))
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun button(icon: Int, label: Int, action: () -> Unit) = ImageButton(this).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        setBackgroundResource(android.R.drawable.list_selector_background)
        contentDescription = getString(label)
        setOnClickListener { action() }
    }

    /** Sized from the screen's height, so it fits the Echo Show 5's 960x480 whatever its density. */
    private fun build(): View {
        val metrics = resources.displayMetrics
        val short = minOf(metrics.widthPixels, metrics.heightPixels)
        val margin = short / 16
        val side = short * 5 / 8
        val unit = short / metrics.scaledDensity / 100 // 1% of the height, in sp

        ambient = AmbientView(this)
        art = ImageView(this).apply {
            setBackgroundColor(0x33000000)
            imageTintList = null
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) =
                    outline.setRoundRect(0, 0, view.width, view.height, side / 20f)
            }
            setImageResource(R.drawable.ic_airplay_audio)
            scaleType = ImageView.ScaleType.CENTER
        }
        songTitle = text(unit * 8, 255, 2).apply { typeface = Typeface.DEFAULT_BOLD }
        artist = text(unit * 6, 220, 1)
        album = text(unit * 5, 160, 1)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = ColorStateList.valueOf(Color.WHITE)
        }
        playPause = button(android.R.drawable.ic_media_pause, R.string.now_playing_pause) {
            PlayerState.remote(if (playing) NowPlaying.PAUSE else NowPlaying.PLAY)
        }
        controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            val size = LinearLayout.LayoutParams(short / 6, short / 7)
            addView(button(android.R.drawable.ic_media_previous, R.string.now_playing_previous) { PlayerState.remote(NowPlaying.PREVIOUS) }, size)
            addView(playPause, size)
            addView(button(android.R.drawable.ic_media_next, R.string.now_playing_next) { PlayerState.remote(NowPlaying.NEXT) }, size)
        }
        volume = SeekBar(this).apply {
            progressTintList = ColorStateList.valueOf(Color.WHITE)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            contentDescription = getString(R.string.player_volume)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    if (fromUser) audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(margin, 0, 0, 0)
            val wide = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            for (view in listOf(songTitle, artist, album, progressBar, controls, volume)) addView(view, LinearLayout.LayoutParams(wide))
        }
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(margin, margin, margin, margin)
            addView(art, LinearLayout.LayoutParams(side, side))
            addView(details, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }
        return FrameLayout(this).apply {
            addView(ambient, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(row, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
    }

    private companion object {
        const val IDLE_MS = 5 * 60_000L
    }
}
