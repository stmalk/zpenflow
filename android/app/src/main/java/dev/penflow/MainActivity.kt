package dev.penflow

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Rect
import android.os.Bundle
import android.os.Build
import android.os.PowerManager
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout

/**
 * Top-level entry. Wires the Surface, the network client, and the pen
 * capture together. Phase 1 is intentionally minimal — connect on launch,
 * forward pen events, render incoming video.
 */
class MainActivity : Activity() {

    private lateinit var surfaceView: SurfaceView
    private lateinit var statusView: TextView
    private lateinit var client: PenflowClient
    private lateinit var penCapture: PenInputCapture
    private lateinit var touchCapture: TouchInputCapture

    @Volatile
    private var currentSurface: android.view.Surface? = null

    /** Rect (root-view pixels) the SurfaceView covers; smaller than the
     *  root when source aspect ≠ panel. Recomputed on each Connected. */
    @Volatile
    private var activeRect: Rect = Rect()

    /** Mirrors the PC's CLIENT_CONFIG SCREEN_OFF bit. Sticky per
     *  session; re-evaluated on reconnect. */
    @Volatile
    private var screenOff: Boolean = false
    private var choosingConnection = false
    private var reconnectOnSurface = false
    private var hudEnabled = true
    private var sessionConnected = false
    private var manuallyDisconnected = false
    private val systemBackCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        android.window.OnBackInvokedCallback { if (!choosingConnection) showConnectionOptions() }
    } else null

    private fun updateOverlayVisibility() {
        val showControls = !sessionConnected || hudEnabled
        statusView.visibility = if (showControls) View.VISIBLE else View.GONE
        findViewById<View>(R.id.connection_options).visibility = if (showControls) View.VISIBLE else View.GONE
        findViewById<HudView>(R.id.hud).visibility =
            if (sessionConnected && hudEnabled && !screenOff) View.VISIBLE else View.GONE
        findViewById<View>(R.id.disconnected_cover).visibility =
            if (manuallyDisconnected) View.VISIBLE else View.GONE
    }

    private fun disconnectFromPc() {
        manuallyDisconnected = true
        getPreferences(MODE_PRIVATE).edit().putBoolean("manually_disconnected", true).apply()
        reconnectOnSurface = false
        client.disconnect()
        screenOff = false
        applyScreenBrightness(false)
        surfaceView.visibility = View.VISIBLE
    }
    private val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        PowerManager.OnThermalStatusChangedListener { status ->
            if (status >= PowerManager.THERMAL_STATUS_SEVERE && ::client.isInitialized) {
                client.disconnect()
                reconnectOnSurface = false
                statusView.visibility = View.VISIBLE
                statusView.text = "Paused: Android reports high temperature. Let the tablet cool, then reconnect."
                applyScreenBrightness(false)
            }
        }
    } else null

    private fun startConnection(connection: PenflowClient.Connection = selectedConnection()) {
        val power = getSystemService(PowerManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
            statusView.visibility = View.VISIBLE
            statusView.text = "Tablet temperature is high. Let it cool before reconnecting."
            return
        }
        manuallyDisconnected = false
        getPreferences(MODE_PRIVATE).edit().putBoolean("manually_disconnected", false).apply()
        client.connect(detectDeviceCaps(), connection)
    }

    private fun selectedConnection(): PenflowClient.Connection {
        val prefs = getPreferences(MODE_PRIVATE)
        return PenflowClient.Connection(
            host = prefs.getString("wifi_host", "") ?: "",
            port = prefs.getInt("wifi_port", 47891),
            password = prefs.getString("wifi_password", "") ?: "",
        )
    }

    private fun showConnectionOptions() {
        choosingConnection = true
        val current = selectedConnection()
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
        val host = EditText(this).apply { hint = "PC local IPv4 address (e.g. 192.168.1.10)"; setSingleLine(true); setText(current.host) }
        val port = EditText(this).apply { hint = "Port"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(current.port.toString()) }
        val password = EditText(this).apply { hint = "Same pairing password as desktop"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setText(current.password) }
        val disconnect = Button(this).apply {
            text = "Disconnect from PC"
            isEnabled = !manuallyDisconnected
        }
        layout.addView(disconnect); layout.addView(host); layout.addView(port); layout.addView(password)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Connection — USB or Wi-Fi")
            .setMessage("Wi-Fi: enter the PC address and pairing password. Use your trusted router; traffic is unencrypted. To hide drawing overlays, turn off Show tablet HUD overlay on the PC and apply/reconnect. Android Back opens this menu even when controls are hidden.")
            .setView(layout)
            .setPositiveButton("Connect Wi-Fi", null)
            .setNeutralButton("Connect USB") { _, _ ->
                getPreferences(MODE_PRIVATE).edit().putString("wifi_host", "").apply()
                startConnection(PenflowClient.Connection())
            }
            .setNegativeButton("Cancel", null)
            .create()
        disconnect.setOnClickListener {
            disconnectFromPc()
            dialog.dismiss()
        }
        dialog.setOnDismissListener { choosingConnection = false }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val number = port.text.toString().toIntOrNull()
                if (host.text.isBlank()) { host.error = "Enter the PC address"; return@setOnClickListener }
                if (number == null || number !in 1..65535) { port.error = "Use a port from 1 to 65535"; return@setOnClickListener }
                if (password.text.toString().toByteArray(Charsets.UTF_8).size !in 12..128) { password.error = "Use 12–128 UTF-8 bytes"; return@setOnClickListener }
                val selected = PenflowClient.Connection(host.text.toString().trim(), number, password.text.toString())
                getPreferences(MODE_PRIVATE).edit().putString("wifi_host", selected.host)
                    .putInt("wifi_port", selected.port).putString("wifi_password", selected.password).apply()
                startConnection(selected)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_main)
        surfaceView = findViewById(R.id.video_surface)
        statusView = findViewById(R.id.status)
        manuallyDisconnected = getPreferences(MODE_PRIVATE).getBoolean("manually_disconnected", false)
        updateOverlayVisibility()
        findViewById<Button>(R.id.connection_options).setOnClickListener { showConnectionOptions() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            systemBackCallback?.let {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, it,
                )
            }
        }

        // Hide system UI for fullscreen pen-display experience.
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        )

        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                currentSurface = holder.surface
                if (reconnectOnSurface && !manuallyDisconnected && ::client.isInitialized) {
                    reconnectOnSurface = false
                    startConnection()
                }
                Log.i(TAG, "surface ready ${surfaceView.width}x${surfaceView.height}")
            }

            override fun surfaceChanged(holder: SurfaceHolder, fmt: Int, w: Int, h: Int) {
                currentSurface = holder.surface
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                currentSurface = null
                if (::client.isInitialized && !screenOff && !manuallyDisconnected) {
                    reconnectOnSurface = true
                    client.disconnect()
                }
            }
        })

        // Capture pen events anywhere on the root view.
        val root = findViewById<View>(android.R.id.content)
        root.isFocusable = true
        root.isFocusableInTouchMode = true

        penCapture = PenInputCapture(
            activeRect = { activeRect },
            onEvent = { sample ->
                client.sendPenEvent(sample)
            }
        )

        touchCapture = TouchInputCapture(
            activeRect = { activeRect },
            onSnapshot = { snap ->
                client.sendTouchSnapshot(snap)
            }
        )

        // Both touch and hover events go through dispatchGenericMotionEvent /
        // dispatchTouchEvent. Subclassing the root view would be cleaner;
        // for now we override the activity-level hooks below.

        val hud = findViewById<HudView>(R.id.hud)

        client = PenflowClient(
            abstractName = "penflow",
            onState = { st -> runOnUiThread { renderState(st) } },
            surfaceProvider = { currentSurface },
            hud = hud,
            onClientConfig = { cfg ->
                runOnUiThread {
                    if (manuallyDisconnected) return@runOnUiThread
                    hudEnabled = cfg.hudEnabled

                    // Screen-off: hide the video surface and dim the panel
                    // (no video will arrive). Pen + touch input still flow.
                    screenOff = cfg.screenOff
                    surfaceView.visibility =
                        if (cfg.screenOff) android.view.View.GONE
                        else android.view.View.VISIBLE
                    applyScreenBrightness(cfg.screenOff)
                    updateOverlayVisibility()
                }
            },
        )
    }

    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { getSystemService(PowerManager::class.java).addThermalStatusListener(mainExecutor, it) }
        }
        if (manuallyDisconnected) renderState(PenflowClient.State.Disconnected)
        else startConnection()
    }

    override fun onStop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { getSystemService(PowerManager::class.java).removeThermalStatusListener(it) }
        }
        client.disconnect()
        super.onStop()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            systemBackCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
        client.close()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (!choosingConnection) showConnectionOptions()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (manuallyDisconnected) return super.dispatchTouchEvent(ev)
        val connectionButtonRect = Rect()
        findViewById<View>(R.id.connection_options).getGlobalVisibleRect(connectionButtonRect)
        if (choosingConnection || connectionButtonRect.contains(ev.rawX.toInt(), ev.rawY.toInt())) return super.dispatchTouchEvent(ev)
        // Pen events first (they use a different toolType so don't conflict with
        // touch). If the pen capture rejects the event (toolType=FINGER), fall
        // through to touch capture.
        if (penCapture.consume(ev)) return true
        if (touchCapture.consume(ev)) return true
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (manuallyDisconnected || choosingConnection) return super.dispatchGenericMotionEvent(ev)
        // Hover events from the pen go through here while not contacting.
        if (penCapture.consume(ev)) return true
        return super.dispatchGenericMotionEvent(ev)
    }

    private fun renderState(st: PenflowClient.State) {
        // Ignore a state update already queued by the old connection after
        // the user deliberately stopped it on the UI thread.
        if (manuallyDisconnected && st !is PenflowClient.State.Disconnected) return
        sessionConnected = st is PenflowClient.State.Connected
        statusView.text = when (st) {
            PenflowClient.State.Disconnected -> if (manuallyDisconnected)
                "Disconnected — choose USB / Wi-Fi to reconnect" else "disconnected"
            PenflowClient.State.Connecting -> "connecting…"
            is PenflowClient.State.Connected -> if (screenOff)
                "pen tablet — display off (${st.width}x${st.height} target)"
            else
                "connected ${st.width}x${st.height}@${st.fps}"
            is PenflowClient.State.Error -> "error: ${st.message}"
        }
        updateOverlayVisibility()
        if (st is PenflowClient.State.Connected) {
            // Run the contain layout in both modes so activeRect preserves
            // the target monitor's aspect ratio — otherwise pen strokes
            // would be stretched in screen_off when panel and monitor
            // aspects differ. SurfaceView resize is a no-op when GONE.
            // TODO: expose a "Mapping" setting in the GUI (aspect-fit /
            // stretch / custom rect) so power users can pick.
            applyContainLayout(st.width, st.height)
        }
    }

    /** Per-window brightness override; no WRITE_SETTINGS needed. */
    private fun applyScreenBrightness(dim: Boolean) {
        val lp = window.attributes
        val target = if (dim) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
        } else {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        if (lp.screenBrightness != target) {
            lp.screenBrightness = target
            window.attributes = lp
            Log.i(TAG, "screen_off=$dim — brightness override = $target")
        }
    }

    /** Contain-fit the SurfaceView to source dimensions. Posted to root
     *  so layout has finished — `Connected` can fire before `onLayout`. */
    private fun applyContainLayout(sourceWidth: Int, sourceHeight: Int) {
        if (sourceWidth <= 0 || sourceHeight <= 0) return
        val root = findViewById<View>(android.R.id.content)
        root.post {
            val pw = root.width
            val ph = root.height
            if (pw <= 0 || ph <= 0) return@post

            // contain: smaller scale fits both axes; other axis = bars.
            val scale = minOf(pw.toFloat() / sourceWidth, ph.toFloat() / sourceHeight)
            val rectW = (sourceWidth * scale).toInt().coerceAtLeast(1)
            val rectH = (sourceHeight * scale).toInt().coerceAtLeast(1)
            val left = (pw - rectW) / 2
            val top = (ph - rectH) / 2

            activeRect = Rect(left, top, left + rectW, top + rectH)

            val lp = surfaceView.layoutParams as? FrameLayout.LayoutParams
                ?: FrameLayout.LayoutParams(rectW, rectH)
            lp.width = rectW
            lp.height = rectH
            lp.gravity = Gravity.CENTER
            surfaceView.layoutParams = lp

            Log.i(TAG, "contain layout: panel=${pw}x${ph} source=${sourceWidth}x${sourceHeight} active=$activeRect")
        }
    }

    /**
     * Reports our static device capabilities to the PC. These are read
     * from the actual InputDevice when possible, with safe defaults for
     * the Wacom Pro Pen 3 if no device is enumerated yet.
     */
    private fun detectDeviceCaps(): PenflowClient.DeviceCaps {
        val display = windowManager.defaultDisplay
        val size = android.graphics.Point()
        @Suppress("DEPRECATION")
        display.getRealSize(size)

        // Defaults match Wacom Pro Pen 3 specs. Android InputDevice
        // normalizes pressure to 0..1, so reading getMotionRange().max
        // for AXIS_PRESSURE always yields 1.0 — useless. We hardcode the
        // raw resolution because PEN_EVENT carries normalized floats over
        // the wire anyway, and this field is informational for the PC.
        val pressureMax = 8191
        var tiltMin = -90
        var tiltMax = 90
        val buttons = 3

        // Read real tilt range from any present stylus InputDevice.
        for (id in android.view.InputDevice.getDeviceIds()) {
            val dev = android.view.InputDevice.getDevice(id) ?: continue
            if (dev.sources and android.view.InputDevice.SOURCE_STYLUS == 0) continue
            dev.getMotionRange(MotionEvent.AXIS_TILT)?.let {
                // AXIS_TILT in Android is reported in radians.
                tiltMin = Math.toDegrees(it.min.toDouble()).toInt()
                tiltMax = Math.toDegrees(it.max.toDouble()).toInt()
            }
            break
        }

        return PenflowClient.DeviceCaps(
            displayWidth = size.x,
            displayHeight = size.y,
            penMaxPressure = pressureMax,
            penTiltMinDeg = tiltMin,
            penTiltMaxDeg = tiltMax,
            penButtonsCount = buttons,
            codecCaps = MediaCodecCaps.queryHardwareDecodeBitmask(),
        )
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}
