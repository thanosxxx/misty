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
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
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
    private lateinit var thunderSoundCheck: CheckBox
    private val modeButtons = mutableMapOf<SceneMode, Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestLocationPermissionIfNeeded()

        val root = FrameLayout(this)

        // Fullscreen interactive live preview with thunder audio enabled in sandbox
        val preview = ParallaxView(this, autoDrift = false, enableAudio = true)
        root.addView(preview)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.argb(220, 20, 28, 25))
            setPadding(32, 24, 32, 36)
        }

        statusLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#F4E3B2"))
            gravity = Gravity.CENTER
        }
        panel.addView(statusLabel)

        // Horizontal scrollable strip of all 7 weather modes for instant testing
        val scrollStrip = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 16, 0, 12)
        }
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val allModes = listOf(
            SceneMode.CLOUDY,
            SceneMode.SUNNY,
            SceneMode.NIGHT,
            SceneMode.RAIN,
            SceneMode.STORM,
            SceneMode.SNOW,
            SceneMode.LIVE
        )

        allModes.forEachIndexed { idx, mode ->
            val btn = Button(this).apply {
                text = mode.label
                textSize = 12f
                isAllCaps = false
                setPadding(24, 10, 24, 10)
                setOnClickListener {
                    WeatherRepository.setSelectedMode(this@MainActivity, mode)
                    if (mode == SceneMode.STORM && WeatherRepository.isThunderSoundEnabled(this@MainActivity)) {
                        ThunderSoundPlayer.playThunder(intensity = 0.85f)
                    } else if (mode == SceneMode.LIVE) {
                        statusLabel.text = "Fetching live weather..."
                        WeatherRepository.refreshIfStale(this@MainActivity, force = true) {
                            runOnUiThread { updateUiState() }
                        }
                    }
                    updateUiState()
                }
            }
            modeButtons[mode] = btn
            modeRow.addView(btn)
            if (idx < allModes.lastIndex) {
                modeRow.addView(TextView(this).apply { width = 12 })
            }
        }
        scrollStrip.addView(modeRow)
        panel.addView(scrollStrip)

        // Wind Force Test Slider + Thunder Sound Toggle
        windLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#D8E2DC"))
            gravity = Gravity.CENTER
        }
        panel.addView(windLabel)

        windSlider = SeekBar(this).apply {
            max = 60
            progress = WeatherRepository.getManualWind(this@MainActivity).toInt()
            setPadding(24, 6, 24, 8)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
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

        thunderSoundCheck = CheckBox(this).apply {
            text = "Thunder Audio in Preview"
            textSize = 12f
            setTextColor(Color.parseColor("#D8E2DC"))
            isChecked = WeatherRepository.isThunderSoundEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, isChecked ->
                WeatherRepository.setThunderSoundEnabled(this@MainActivity, isChecked)
            }
        }
        panel.addView(thunderSoundCheck)

        // Apply Buttons
        val applyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }

        val screensaverBtn = Button(this).apply {
            text = "Set Screensaver"
            isAllCaps = false
            setBackgroundColor(Color.parseColor("#7F4F24"))
            setTextColor(Color.WHITE)
            setPadding(28, 14, 28, 14)
            setOnClickListener { openScreensaverSettings() }
        }

        val spacer = TextView(this).apply { width = 20 }

        val wallpaperBtn = Button(this).apply {
            text = "Set Wallpaper"
            isAllCaps = false
            setBackgroundColor(Color.parseColor("#2D6A4F"))
            setTextColor(Color.WHITE)
            setPadding(28, 14, 28, 14)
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
            "Live Wind: ${state.windKmh.toInt()} km/h (drag slider to override)"
        } else {
            "Test Wind Force: ${state.windKmh.toInt()} km/h"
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
