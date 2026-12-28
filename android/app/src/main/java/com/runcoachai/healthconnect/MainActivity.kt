package com.runcoachai.healthconnect

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.records.PowerRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.lifecycleScope
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var details: TextView
    private var healthClient: HealthConnectClient? = null

    private val requestedPermissions = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(SpeedRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(StepsCadenceRecord::class),
        HealthPermission.getReadPermission(PowerRecord::class),
        HealthPermission.getReadPermission(Vo2MaxRecord::class)
    )

    private val permissionLauncher = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.contains(HealthPermission.getReadPermission(ExerciseSessionRecord::class))) {
            readRecentWorkouts()
        } else {
            status.text = "Tilgang til treningsøkter ble ikke gitt. Du kan endre tillatelser i Health Connect."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val title = TextView(this).apply {
            text = "RunCoach AI · Samsung / Health Connect"
            textSize = 22f
        }
        status = TextView(this).apply {
            text = "Klar til å kontrollere Health Connect."
            textSize = 16f
        }
        details = TextView(this).apply {
            text = "Ingen treningsøkter er lest ennå."
            textSize = 14f
        }
        val connectButton = Button(this).apply {
            text = "Koble til Health Connect"
            setOnClickListener { connectHealthConnect() }
        }
        val refreshButton = Button(this).apply {
            text = "Oppdater treningsøkter"
            setOnClickListener { readRecentWorkouts() }
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
            addView(title)
            addView(status)
            addView(connectButton)
            addView(refreshButton)
            addView(details)
        }
        setContentView(ScrollView(this).apply { addView(content) })
    }

    private fun connectHealthConnect() {
        val sdkStatus = HealthConnectClient.getSdkStatus(
            this,
            HealthConnectClient.DEFAULT_PROVIDER_PACKAGE_NAME
        )
        if (sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
            status.text = "Health Connect er ikke tilgjengelig ennå. Installer eller oppdater Health Connect på Motorola, og prøv igjen."
            return
        }

        healthClient = HealthConnectClient.getOrCreate(this)
        lifecycleScope.launch {
            try {
                val granted = healthClient!!.permissionController.getGrantedPermissions()
                val missing = requestedPermissions - granted
                if (missing.isEmpty()) {
                    status.text = "Health Connect er koblet til."
                    readRecentWorkouts()
                } else {
                    permissionLauncher.launch(missing)
                }
            } catch (error: Exception) {
                status.text = "Kunne ikke kontrollere tillatelser: ${error.localizedMessage}"
            }
        }
    }

    private fun readRecentWorkouts() {
        val client = healthClient ?: run {
            connectHealthConnect()
            return
        }
        lifecycleScope.launch {
            try {
                val granted = client.permissionController.getGrantedPermissions()
                val exercisePermission = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
                if (exercisePermission !in granted) {
                    status.text = "Trykk «Koble til Health Connect» og gi tilgang til treningsøkter."
                    return@launch
                }

                val end = Instant.now()
                val start = end.minus(90, ChronoUnit.DAYS)
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = ExerciseSessionRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(start, end),
                        pageSize = 100
                    )
                )
                val sessions = response.records.sortedByDescending { it.startTime }
                status.text = "Health Connect fungerer. Fant ${sessions.size} treningsøkter siste 90 dager."
                details.text = if (sessions.isEmpty()) {
                    "Ingen treningsøkter funnet. Kontroller at Samsung Health er installert på Motorola, at klokken er synkronisert, og at Samsung Health deler treningsdata med Health Connect."
                } else {
                    sessions.joinToString(separator = "\n\n") { session ->
                        val date = session.startTime.toString().take(16).replace("T", " ")
                        val minutes = ChronoUnit.MINUTES.between(session.startTime, session.endTime)
                        "${session.exerciseType}: ${date} · ${minutes} min"
                    }
                }
            } catch (error: Exception) {
                status.text = "Lesing feilet: ${error.localizedMessage}"
            }
        }
    }
}
