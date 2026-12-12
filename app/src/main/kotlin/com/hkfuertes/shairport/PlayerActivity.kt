package com.hkfuertes.shairport

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.abs

/**
 * Artwork with song, artist and album beside it and a progress bar along the bottom, over
 * [AmbientView]. No buttons: tap to pause or play, swipe left for the next song and right for the
 * previous one. The sender's volume buttons work through VolumeSync.
 */
class PlayerActivity : Activity() {
    private lateinit var ambient: AmbientView
    private lateinit var art: ImageView
    private lateinit var songTitle: TextView
    private lateinit var artist: TextView
    private lateinit var album: TextView
    private lateinit var progressBar: ProgressBar
    private val handler = Handler(Looper.getMainLooper())
    private val progress = NowPlaying.Progress()
    private var artPath: String? = null
    private var playing = false
    private var duration = 0L

    private val gestures by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true

            override fun onSingleTapUp(e: MotionEvent) = send(if (playing) NowPlaying.PAUSE else NowPlaying.PLAY)

            override fun onFling(first: MotionEvent?, last: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                val dx = last.x - (first ?: return false).x
                // Mostly sideways and a fair distance, so a shaky tap or a vertical swipe does nothing.
                if (abs(dx) < window.decorView.width / 8 || abs(dx) < abs(last.y - first.y)) return false
                return send(if (dx < 0) NowPlaying.NEXT else NowPlaying.PREVIOUS)
            }
        })
    }

    /** Ignored unless the sender can be controlled. */
    private fun send(command: Int): Boolean {
        if (PlayerState.data.getBoolean(NowPlaying.KEY_REMOTE)) PlayerState.remote(command)
        return true
    }

    override fun onTouchEvent(event: MotionEvent) = gestures.onTouchEvent(event) || super.onTouchEvent(event)

    private val tick = object : Runnable {
        override fun run() {
            showProgress()
            // Fast while playing so the bar glides; nothing moves otherwise.
            handler.postDelayed(this, if (playing) 50L else 500L)
        }
    }

    /** Nothing has played for a while: stop holding the screen on. */
    private val sleep = Runnable { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        volumeControlStream = AudioManager.STREAM_MUSIC
        setContentView(build())
    }

    override fun onStart() {
        super.onStart()
        PlayerState.visible = true
        PlayerState.listener = ::show
        show()
        handler.post(tick)
    }

    override fun onStop() {
        PlayerState.visible = false
        PlayerState.listener = null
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
        if (known) progressBar.progress = (position.coerceAtMost(duration) * BAR_STEPS / duration).toInt()
    }

    private fun text(size: Float, alpha: Int, lines: Int) = TextView(this).apply {
        textSize = size
        setTextColor(Color.argb(alpha, 255, 255, 255))
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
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
            max = BAR_STEPS
            // Own drawable: the theme's draws a thin line whatever the view's height.
            progressDrawable = LayerDrawable(
                arrayOf(
                    ColorDrawable(0x55FFFFFF),
                    ClipDrawable(ColorDrawable(Color.WHITE), Gravity.START, ClipDrawable.HORIZONTAL),
                ),
            ).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
            }
        }

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            // The bottom padding keeps the text a little above the artwork's middle.
            setPadding(margin, 0, 0, short / 5)
            val wide = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            for (view in listOf(songTitle, artist, album)) addView(view, LinearLayout.LayoutParams(wide))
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
            val bar = FrameLayout.LayoutParams(MATCH_PARENT, short / 96, Gravity.BOTTOM)
            bar.setMargins(margin, 0, margin, margin)
            addView(progressBar, bar)
        }
    }

    private companion object {
        const val BAR_STEPS = 10_000 // finer than the screen has pixels
        const val IDLE_MS = 5 * 60_000L
    }
}
