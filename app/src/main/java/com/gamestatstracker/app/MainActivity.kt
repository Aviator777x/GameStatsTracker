package com.gamestatstracker.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, TrackerService::class.java).apply {
                putExtra("RESULT_CODE", result.resultCode)
                putExtra("DATA", result.data)
            }
            startForegroundService(serviceIntent)
            Toast.makeText(this, "Tracker started! Open Roblox or Fortnite.", Toast.LENGTH_LONG).show()
        }
    }

    private val importCsvLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            val text = contentResolver.openInputStream(it)?.bufferedReader()?.readText() ?: ""
            CsvManager.importCsv(this, text)
            Toast.makeText(this, "CSV Imported!", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val tokenInput = EditText(this).apply { hint = "GitHub Token (ghp_...)" }
        val ownerInput = EditText(this).apply { hint = "GitHub Username" }
        val repoInput = EditText(this).apply { hint = "GitHub Repo Name" }

        val startBtn = Button(this).apply {
            text = "1. Start Top-Right FPS & Screen Tracker"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else {
                    val pm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    screenCaptureLauncher.launch(pm.createScreenCaptureIntent())
                }
            }
        }

        val viewCsvBtn = Button(this).apply {
            text = "2. View / Export Local CSV"
            setOnClickListener {
                val path = CsvManager.getCsvFile(this@MainActivity).absolutePath
                Toast.makeText(this@MainActivity, "Saved at: $path", Toast.LENGTH_LONG).show()
            }
        }

        val importBtn = Button(this).apply {
            text = "3. Import CSV File"
            setOnClickListener { importCsvLauncher.launch("text/*") }
        }

        val githubBtn = Button(this).apply {
            text = "4. Upload CSV to GitHub"
            setOnClickListener {
                thread {
                    val ok = CsvManager.uploadToGitHub(
                        this@MainActivity,
                        tokenInput.text.toString(),
                        ownerInput.text.toString(),
                        repoInput.text.toString()
                    )
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, if (ok) "Uploaded to GitHub!" else "Upload failed", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        layout.addView(startBtn)
        layout.addView(viewCsvBtn)
        layout.addView(importBtn)
        layout.addView(tokenInput)
        layout.addView(ownerInput)
        layout.addView(repoInput)
        layout.addView(githubBtn)
        setContentView(layout)
    }
}
