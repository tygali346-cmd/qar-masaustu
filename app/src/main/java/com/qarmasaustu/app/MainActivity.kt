package com.qarmasaustu.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial

class MainActivity : AppCompatActivity(), SnowStateRepository.Listener {

    private lateinit var btnToggleSnow: MaterialButton
    private lateinit var btnBlizzard: MaterialButton
    private lateinit var btnPlow: MaterialButton
    private lateinit var btnOverlayPerm: MaterialButton
    private lateinit var btnAccessPerm: MaterialButton

    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvAccessStatus: TextView
    private lateinit var tvIconCount: TextView
    private lateinit var tvIntensityValue: TextView
    private lateinit var tvSizeValue: TextView

    private lateinit var switchHomeOnly: SwitchMaterial
    private lateinit var switchShakeClear: SwitchMaterial
    private lateinit var switchIconAccum: SwitchMaterial
    private lateinit var seekIntensity: SeekBar
    private lateinit var seekSize: SeekBar

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        startSnowService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        SnowStateRepository.loadPrefs(this)
        bindViews()
        setupListeners()
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        SnowStateRepository.addListener(this)
        refreshUi()
    }

    override fun onPause() {
        SnowStateRepository.removeListener(this)
        super.onPause()
    }

    private fun bindViews() {
        btnToggleSnow = findViewById(R.id.btnToggleSnow)
        btnBlizzard = findViewById(R.id.btnBlizzard)
        btnPlow = findViewById(R.id.btnPlow)
        btnOverlayPerm = findViewById(R.id.btnOverlayPerm)
        btnAccessPerm = findViewById(R.id.btnAccessPerm)

        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        tvAccessStatus = findViewById(R.id.tvAccessStatus)
        tvIconCount = findViewById(R.id.tvIconCount)
        tvIntensityValue = findViewById(R.id.tvIntensityValue)
        tvSizeValue = findViewById(R.id.tvSizeValue)

        switchHomeOnly = findViewById(R.id.switchHomeOnly)
        switchShakeClear = findViewById(R.id.switchShakeClear)
        switchIconAccum = findViewById(R.id.switchIconAccum)
        seekIntensity = findViewById(R.id.seekIntensity)
        seekSize = findViewById(R.id.seekSize)

        switchHomeOnly.isChecked = SnowStateRepository.homeScreenOnly
        switchShakeClear.isChecked = SnowStateRepository.shakeToClear
        switchIconAccum.isChecked = SnowStateRepository.accumulateOnIcons
        seekIntensity.progress = SnowStateRepository.snowIntensity
        seekSize.progress = SnowStateRepository.flakeSizePercent
    }

    private fun setupListeners() {
        btnOverlayPerm.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        btnAccessPerm.setOnClickListener {
            Toast.makeText(
                this,
                "Yüklənmiş tətbiqlər içindən 'Qar Masaüstü'nü seçib aktiv et",
                Toast.LENGTH_LONG
            ).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnToggleSnow.setOnClickListener {
            if (SnowStateRepository.isRunning) {
                val stop = Intent(this, SnowOverlayService::class.java).apply {
                    action = SnowOverlayService.ACTION_STOP
                }
                startService(stop)
            } else {
                if (!Settings.canDrawOverlays(this)) {
                    Toast.makeText(
                        this,
                        "Əvvəlcə 'Ekranın Üstündə Göstər' icazəsini ver",
                        Toast.LENGTH_SHORT
                    ).show()
                    btnOverlayPerm.performClick()
                    return@setOnClickListener
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    startSnowService()
                }
            }
        }

        btnBlizzard.setOnClickListener {
            if (!SnowStateRepository.isRunning) {
                Toast.makeText(this, "Əvvəlcə qarı başlat", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(this, SnowOverlayService::class.java).apply {
                action = SnowOverlayService.ACTION_TOGGLE_BLIZZARD
            }
            startService(intent)
        }

        btnPlow.setOnClickListener {
            if (!SnowStateRepository.isRunning) {
                Toast.makeText(this, "Əvvəlcə qarı başlat", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            SnowStateRepository.requestPlow()
        }

        switchHomeOnly.setOnCheckedChangeListener { _, isChecked ->
            SnowStateRepository.homeScreenOnly = isChecked
            SnowStateRepository.savePrefs(this)
            if (isChecked && !SnowStateRepository.isAccessibilityConnected) {
                Toast.makeText(
                    this,
                    "Bu seçim üçün 'İkonları Tanıma' xidmətini də aktiv et",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        switchShakeClear.setOnCheckedChangeListener { _, isChecked ->
            SnowStateRepository.shakeToClear = isChecked
            SnowStateRepository.savePrefs(this)
        }

        switchIconAccum.setOnCheckedChangeListener { _, isChecked ->
            SnowStateRepository.accumulateOnIcons = isChecked
            SnowStateRepository.savePrefs(this)
        }

        seekIntensity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val clamped = progress.coerceIn(10, 100)
                tvIntensityValue.text = "$clamped%"
                if (fromUser) {
                    SnowStateRepository.snowIntensity = clamped
                    SnowStateRepository.savePrefs(this@MainActivity)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) = Unit
            override fun onStopTrackingTouch(sb: SeekBar?) = Unit
        })

        seekSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val clamped = progress.coerceIn(20, 100)
                tvSizeValue.text = "$clamped%"
                if (fromUser) {
                    SnowStateRepository.flakeSizePercent = clamped
                    SnowStateRepository.savePrefs(this@MainActivity)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) = Unit
            override fun onStopTrackingTouch(sb: SeekBar?) = Unit
        })
    }

    private fun startSnowService() {
        val start = Intent(this, SnowOverlayService::class.java).apply {
            action = SnowOverlayService.ACTION_START
        }
        ContextCompat.startForegroundService(this, start)
    }

    override fun onStateChanged() {
        runOnUiThread { refreshUi() }
    }

    private fun refreshUi() {
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasAccess = SnowStateRepository.isAccessibilityConnected
        val running = SnowStateRepository.isRunning
        val blizzard = SnowStateRepository.isBlizzard

        tvOverlayStatus.text = if (hasOverlay) "Aktiv" else "Tələb olunur"
        tvOverlayStatus.setBackgroundResource(if (hasOverlay) R.drawable.bg_badge_ok else R.drawable.bg_badge_warn)

        tvAccessStatus.text = if (hasAccess) "Aktiv" else "Söndürülüb"
        tvAccessStatus.setBackgroundResource(if (hasAccess) R.drawable.bg_badge_ok else R.drawable.bg_badge_warn)

        tvIconCount.text = if (hasAccess) {
            "Tanınan ekran obyektləri: ${SnowStateRepository.iconLedges.size}"
        } else {
            "İkonların üstünə qar yığılması üçün Əlçatanlıq (Accessibility) icazəsini aktiv et"
        }

        btnToggleSnow.text = if (running) "⏹ Qarı Dayandır" else "❄️ Qarı Başlat"
        btnBlizzard.text = if (blizzard) "❄️ Çovğun: AÇIQ" else "🌨️ Çovğun"

        tvIntensityValue.text = "${SnowStateRepository.snowIntensity}%"
        tvSizeValue.text = "${SnowStateRepository.flakeSizePercent}%"
    }
}
