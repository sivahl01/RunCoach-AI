package com.runcoachai.healthconnect

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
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
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.GoogleAuthProvider
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var authStatus: TextView
    private lateinit var auth: FirebaseAuth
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
        auth = FirebaseAuth.getInstance()

        val title = TextView(this).apply {
            text = "RunCoach AI"
            textSize = 26f
        }
        authStatus = TextView(this).apply {
            textSize = 15f
        }
        val loginButton = Button(this).apply {
            text = "Logg inn med Google"
            setOnClickListener { signInWithGoogle() }
        }
        val logoutButton = Button(this).apply {
            text = "Logg ut"
            setOnClickListener {
                auth.signOut()
                updateAuthStatus()
            }
        }
        status = TextView(this).apply {
            text = "Treningskilder\nGarmin Connect synkroniseres via RunCoach-kontoen. Galaxy Watch og andre klokker kan dele økter via Health Connect."
            textSize = 16f
        }
        details = TextView(this).apply {
            text = "Ingen treningsøkter er lest ennå."
            textSize = 14f
        }
        val connectButton = Button(this).apply {
            text = "Koble til Samsung Health / Health Connect"
            setOnClickListener { connectHealthConnect() }
        }
        val refreshButton = Button(this).apply {
            text = "Synkroniser treningsøkter nå"
            setOnClickListener { readRecentWorkouts() }
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
            addView(title)
            addView(authStatus)
            addView(loginButton)
            addView(logoutButton)
            addView(status)
            addView(connectButton)
            addView(refreshButton)
            addView(details)
        }
        setContentView(ScrollView(this).apply { addView(content) })
        updateAuthStatus()
    }

    private fun updateAuthStatus() {
        val user = auth.currentUser
        authStatus.text = if (user == null) {
            "Ikke innlogget. Logg inn før treningsdata senere synkroniseres."
        } else {
            "Innlogget: ${user.email ?: user.uid}"
        }
    }

    private fun signInWithGoogle() {
        lifecycleScope.launch {
            try {
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setServerClientId(getString(R.string.default_web_client_id))
                    .setFilterByAuthorizedAccounts(false)
                    .setAutoSelectEnabled(false)
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()
                val result = CredentialManager.create(this@MainActivity)
                    .getCredential(this@MainActivity, request)
                val credential = result.credential

                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    val firebaseCredential = GoogleAuthProvider.getCredential(
                        googleCredential.idToken,
                        null
                    )
                    auth.signInWithCredential(firebaseCredential)
                        .addOnCompleteListener(this@MainActivity) { task ->
                            if (task.isSuccessful) {
                                updateAuthStatus()
                            } else {
                                authStatus.text = "Firebase-innlogging feilet: ${task.exception?.localizedMessage}"
                            }
                        }
                } else {
                    authStatus.text = "Google ga en innloggingstype appen ikke støtter."
                }
            } catch (error: Exception) {
                authStatus.text = "Google-innlogging feilet: ${error.localizedMessage}"
            }
        }
    }

    private fun connectHealthConnect() {
        val sdkStatus = HealthConnectClient.getSdkStatus(
            this,
            "com.google.android.apps.healthdata"
        )
        if (sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
            status.text = "Health Connect er ikke tilgjengelig ennå. Installer eller oppdater Health Connect, og prøv igjen."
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
                details.text = if (sessions.isEmpty()) {
                    "Ingen treningsøkter funnet. Kontroller at datakilden deler treningsdata med Health Connect."
                } else {
                    sessions.joinToString(separator = "\n\n") { session ->
                        val date = session.startTime.toString().take(16).replace("T", " ")
                        val minutes = ChronoUnit.MINUTES.between(session.startTime, session.endTime)
                        "${session.exerciseType}: ${date} · ${minutes} min"
                    }
                }

                val user = auth.currentUser
                if (user == null) {
                    status.text = "Fant ${sessions.size} økter. Logg inn med Google for å synkronisere dem til RunCoach AI."
                    return@launch
                }

                if (sessions.isEmpty()) {
                    status.text = "Health Connect fungerer. Ingen nye treningsøkter å synkronisere."
                    return@launch
                }

                val collection = FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(user.uid)
                    .collection("sessions")
                val writes = sessions.map { session ->
                    val recordId = session.metadata.id
                    val type = when (session.exerciseType) {
                        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Løping"
                        ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Sykling"
                        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Gåtur"
                        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Styrke"
                        else -> "Annet"
                    }
                    val date = session.startTime.toString().take(10)
                    val minutes = ChronoUnit.SECONDS.between(session.startTime, session.endTime) / 60.0
                    val data = hashMapOf<String, Any>(
                        "id" to "hc_$recordId",
                        "type" to type,
                        "date" to date,
                        "mins" to minutes,
                        "source" to "health_connect",
                        "notes" to "Health Connect",
                        "startTime" to session.startTime.toEpochMilli(),
                        "endTime" to session.endTime.toEpochMilli(),
                        "healthConnectRecordId" to recordId
                    )
                    collection.document("hc_$recordId").set(data, SetOptions.merge())
                }
                Tasks.whenAllComplete(writes).addOnCompleteListener { completed ->
                    val successful = writes.count { it.isSuccessful }
                    val failed = writes.size - successful
                    status.text = if (failed == 0) {
                        "Synkronisering fullført: $successful treningsøkter lagret i RunCoach AI."
                    } else {
                        "Synkronisert: $successful. Feilet: $failed. Kontroller internett og prøv igjen."
                    }
                }
            } catch (error: Exception) {
                status.text = "Lesing feilet: ${error.localizedMessage}"
            }
        }
    }
}
