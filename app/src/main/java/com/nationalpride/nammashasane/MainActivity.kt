package com.nationalpride.nammashasane

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

// CORE GOOGLE AI SDK IMPORTS
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content

class MainActivity : AppCompatActivity() {

    private lateinit var map: MapView
    // !!! PASTE YOUR KEY HERE !!!
    private val GEMINI_KEY = "AIzaSyC9SSnJi7DpOS26p2sbQ5b2cuM5uQFnlIY"

    // 1. Camera Contract Launcher
    private val takePhoto = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val bitmap = result.data?.extras?.get("data") as? Bitmap
            bitmap?.let { decodeInscription(it) }
        }
    }

    // 2. NEW: Gallery Photos Picker Contract Launcher
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { selectedUri ->
            try {
                // Convert the chosen image URI safely into a Bitmap for Gemini
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(this.contentResolver, selectedUri)
                    ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.isMutableRequired = true // Ensure compatibility across memory allocations
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(this.contentResolver, selectedUri)
                }

                decodeInscription(bitmap)
            } catch (e: Exception) {
                Toast.makeText(this, "Failed to load image from gallery", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this))
        setContentView(R.layout.activity_main)

        // 1. Map Setup (Improved Fluidity)
        map = findViewById(R.id.mapview)
        map.setMultiTouchControls(true)
        val mapController = map.controller
        val karnatakaCenter = GeoPoint(14.5, 76.2)
        mapController.setZoom(8.0)
        mapController.setCenter(karnatakaCenter)

        // Add GPS Location Icon
        val locationOverlay = MyLocationNewOverlay(GpsMyLocationProvider(this), map)
        locationOverlay.enableMyLocation()
        map.overlays.add(locationOverlay)

        // 2. Add 5 Significant Inscription Markers
        addMarker(13.2045, 75.9011, "Halmidi Inscription", "First Kannada inscription.")
        addMarker(15.9189, 75.6797, "Badami Cave", "Chalukya era records.")
        addMarker(15.3350, 76.4600, "Hampi Temple", "Vijayanagara era records.")
        addMarker(16.0232, 75.8794, "Aihole Meguti", "Famous inscription by Ravikirti.")
        addMarker(14.5242, 75.1437, "Talagunda", "Kadamba dynasty pillar.")

        // 3. Scan AI Button (UPDATED: Now asks for Camera or Photos)
        findViewById<LinearLayout>(R.id.btn_camera_container).setOnClickListener {
            showImageSourceOptionsDialog()
        }

        // 4. Map Center Button
        findViewById<LinearLayout>(R.id.btn_map_container).setOnClickListener {
            mapController.animateTo(karnatakaCenter)
            mapController.zoomTo(8.0)
        }

        // 5. Protect Feature Dashboard Logic
        val protectPanel = findViewById<View>(R.id.panel_protect)
        findViewById<LinearLayout>(R.id.btn_report_container).setOnClickListener {
            protectPanel.visibility = View.VISIBLE
        }

        findViewById<Button>(R.id.btn_cancel_report).setOnClickListener {
            protectPanel.visibility = View.GONE
        }

        findViewById<Button>(R.id.btn_alert_report).setOnClickListener {
            val loc = findViewById<EditText>(R.id.edit_location).text.toString()
            val obs = findViewById<EditText>(R.id.edit_observation).text.toString()

            if (loc.isEmpty() || obs.isEmpty()) {
                Toast.makeText(this, "Please provide location and observation!", Toast.LENGTH_SHORT).show()
            } else {
                protectPanel.visibility = View.GONE
                showSuccessAlert()
            }
        }

        findViewById<Button>(R.id.btn_close_ai).setOnClickListener {
            findViewById<View>(R.id.scroll_ai).visibility = View.GONE
        }
    }

    // NEW: Function showing the interactive selector menu layout
    private fun showImageSourceOptionsDialog() {
        val options = arrayOf("Take Photo (Camera)", "Choose from Gallery (Photos)", "Cancel")
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Scan Inscription")
        builder.setItems(options) { dialog, item ->
            when {
                options[item] == "Take Photo (Camera)" -> {
                    val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    takePhoto.launch(intent)
                }
                options[item] == "Choose from Gallery (Photos)" -> {
                    // Launches native system photo library picker layout
                    pickPhoto.launch("image/*")
                }
                else -> dialog.dismiss()
            }
        }
        builder.show()
    }

    private fun showSuccessAlert() {
        AlertDialog.Builder(this)
            .setTitle("Report Received!")
            .setMessage("Thank you for being a protector of history. Our heritage team will investigate the site immediately.")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun addMarker(lat: Double, lon: Double, title: String, snippet: String) {
        val marker = Marker(map)
        marker.position = GeoPoint(lat, lon)
        marker.title = title
        marker.snippet = snippet
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        map.overlays.add(marker)
        map.invalidate() // Force redraw
    }

    private fun decodeInscription(bitmap: Bitmap) {
        val aiPanel = findViewById<View>(R.id.scroll_ai)
        val aiText = findViewById<TextView>(R.id.txt_ai_result)

        if (GEMINI_KEY == "PASTE_YOUR_KEY_HERE" || GEMINI_KEY.isEmpty()) {
            aiText.text = "ERROR: Missing API Key in MainActivity.kt!"
            aiPanel.visibility = View.VISIBLE
            return
        }

        aiText.text = "✨ Epigraphist is analyzing... please wait."
        aiPanel.visibility = View.VISIBLE

        // Using the updated model signature targeting stable endpoints
        val model = GenerativeModel(
            modelName = "gemini-2.5-flash",
            apiKey = GEMINI_KEY
        )

        lifecycleScope.launch {
            try {
                val input = content {
                    image(bitmap)
                    text("You are an epigraphist. Identify/Decode this Kannada inscription. Provide: Period, History, and Meaning.")
                }
                val response = model.generateContent(input)
                aiText.text = response.text ?: "Could not decode. Try a clearer photo!"
            } catch (e: Exception) {
                aiText.text = "AI Error: ${e.localizedMessage}\nCheck your Internet connection."
            }
        }
    }

    override fun onResume() { super.onResume(); map.onResume() }
    override fun onPause() { super.onPause(); map.onPause() }
}