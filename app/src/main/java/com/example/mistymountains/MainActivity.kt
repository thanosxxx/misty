package com.example.mistymountains

import android.Manifest
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var statusLabel: TextView
    private lateinit var windLabel: TextView
    private lateinit var windSlider: SeekBar
    private val modeButtons = mutableMapOf<SceneMode, Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestLocationPermissionIfNeeded()

        val root = FrameLayout(this)

        // Fullscreen interactive live preview (swipe left/right to test parallax)
        val preview = ParallaxView(this, autoDrift = false)
        root.addView(preview)

        // Bottom control & test-run panel
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.argb(215, 20, 28, 25))
            setPadding(36, 26, 36, 40)
        }

        statusLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#F4E3B2"))
            gravity = Gravity.CENTER
        }
        panel.addView(statusLabel)

        // Row 1: Scene Mode Test Buttons (Cloudy Default, Sunny, Night, Live Weather)
        val modeRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 8)
        }
        val modeRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 16)
        }

        val allModes = listOf(SceneMode.CLOUDY, SceneMode.SUNNY, SceneMode.NIGHT, SceneMode.LIVE)
        allModes.forEachIndexed { idx, mode ->
            val btn = Button(this).apply {
                text = mode.label
                textSize = 12f
                isAllCaps = false
                setPadding(24, 12, 24, 12)
                setOnClickListener {
                    WeatherRepository.setSelectedMode(this@MainActivity, mode)
                    if (mode == SceneMode.LIVE) {
                        statusLabel.text = "Fetching live weather..."
                        WeatherRepository.refreshIfStale(this@MainActivity, force = true) {
                            runOnUiThread { updateUiState() }
                        }
                    }
                    updateUiState()
                }
            }
            modeButtons[mode] = btn
            if (idx < 2) {
                modeRow1.addView(btn)
                if (idx == 0) modeRow1.addView(TextView(this).apply { width = 16 })
            } else {
                modeRow2.addView(btn)
                if (idx == 2) modeRow2.addView(TextView(this).apply { width = 16 })
            }
        }
        panel.addView(modeRow1)
        panel.addView(modeRow2)

        // Row 2: Wind Force Test Slider (0 to 60 km/h)
        windLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#D8E2DC"))
            gravity = Gravity.CENTER
        }
        panel.addView(windLabel)

        windSlider = SeekBar(this).apply {
            max = 60
            progress = WeatherRepository.getManualWind(this@MainActivity).toInt()
            setPadding(24, 8, 24, 18)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        // Switch to simulated mode automatically if user drags wind slider while in Live mode
                        if (WeatherRepository.getSelectedMode(this@MainActivity) == SceneMode.LIVE) {
                            WeatherRepository.setSelectedMode(this@MainActivity, SceneMode.CLOUDY)
                        }
                        WeatherRepository.setManualWind(this@MainActivity, progress.toFloat())
                        updateUiState()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(windSlider)

        // Row 3: Apply to System (Set Wallpaper / Set Screensaver)
        val applyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val screensaverBtn = Button(this).apply {
            text = "Set Screensaver"
            isAllCaps = false
            setBackgroundColor(Color.parseColor("#7F4F24"))
            setTextColor(Color.WHITE)
            setPadding(28, 16, 28, 16)
            setOnClickListener { openScreensaverSettings() }
        }

        val spacer = TextView(this).apply { width = 20 }

        val wallpaperBtn = Button(this).apply {
            text = "Set Wallpaper"
            isAllCaps = false
            setBackgroundColor(Color.parseColor("#2D6A4F"))
            setTextColor(Color.WHITE)
            setPadding(28, 16, 28, 16)
            setOnClickListener { openLiveWallpaperPicker() }
        }

        applyRow.addView(screensaverBtn)
        applyRow.addView(spacer)
        applyRow.addView(wallpaperBtn)
        panel.addView(applyRow)

        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        root.addView(panel, params)
        setContentView(root)

        updateUiState()
    }

    private fun updateUiState() {
        val state = WeatherRepository.getEffectiveWeather(this)
        statusLabel.text = state.statusText
        windSlider.progress = state.windKmh.toInt().coerceIn(0, 60)
        windLabel.text = if (state.mode == SceneMode.LIVE) {
            "Live Wind Speed: ${state.windKmh.toInt()} km/h (drag slider to test manually)"
        } else {
            "Test Wind Force: ${state.windKmh.toInt()} km/h (trees, lake waves & clouds)"
        }

        for ((mode, btn) in modeButtons) {
            val active = (mode == state.mode)
            btn.setBackgroundColor(
                if (active) Color.parseColor("#40916C") else Color.parseColor("#344E41")
            )
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#B7E4C7"))
        }
    }

    private fun requestLocationPermissionIfNeeded() {
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (coarse != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION),
                101
            )
        }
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
