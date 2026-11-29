package com.example.mistymountains

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)

        // Interactive swipe-controlled preview inside the app (autoDrift = false so you can test swiping!)
        val preview = ParallaxView(this, autoDrift = false)
        root.addView(preview)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(190, 24, 34, 30))
            setPadding(40, 28, 40, 44)
        }

        val title = TextView(this).apply {
            text = "Swipe Left or Right to Preview Parallax"
            textSize = 16f
            setTextColor(Color.parseColor("#F4E3B2"))
            gravity = Gravity.CENTER
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 0)
        }

        val screensaverBtn = Button(this).apply {
            text = "Set Screensaver"
            setBackgroundColor(Color.parseColor("#7F4F24"))
            setTextColor(Color.WHITE)
            setPadding(28, 18, 28, 18)
            setOnClickListener { openScreensaverSettings() }
        }

        val spacer = TextView(this).apply { width = 20 }

        val wallpaperBtn = Button(this).apply {
            text = "Set Wallpaper"
            setBackgroundColor(Color.parseColor("#2D6A4F"))
            setTextColor(Color.WHITE)
            setPadding(28, 18, 28, 18)
            setOnClickListener { openLiveWallpaperPicker() }
        }

        btnRow.addView(screensaverBtn)
        btnRow.addView(spacer)
        btnRow.addView(wallpaperBtn)

        panel.addView(title)
        panel.addView(btnRow)

        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        root.addView(panel, params)
        setContentView(root)
    }

    private fun openScreensaverSettings() {
        try {
            startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
        }
    }

    private fun openLiveWallpaperPicker() {
        try {
            val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    ComponentName(this@MainActivity, ParallaxWallpaperService::class.java)
                )
            }
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        }
    }
}
