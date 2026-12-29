package tanvir.packages.MyFirstApp

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.ArrayDeque
import java.util.Locale

class MyAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    // TTS
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    // STT
    private var stt: SpeechRecognizer? = null
    private var isListening = false

    // Network (for optional YouTube API usage)
    private val httpClient = OkHttpClient()

    // Volume triple press
    private val volUpPressTimes = ArrayDeque<Long>(3)
    private val triplePressWindowMs = 900L

    // Debounce speaking (prevents nonstop repeats)
    private var lastSpokenText: String? = null
    private var lastSpokenTextTime = 0L

    // App name speaking debounce
    private var lastSpokenPackage: String? = null
    private var lastSpokenPkgTime = 0L

    // If you want to reduce noise, keep this TRUE so we only “tap-to-speak” on launcher/recents
    private val onlyReadTouchesOnLauncher = true

    // Common launcher packages (add more if needed)
    private val launcherPackages = setOf(
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.oneplus.launcher",
        "net.oneplus.launcher"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                ttsReady = true
                speak("Service active. Triple press volume up to give a command.")
            }
        }

        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            stt = SpeechRecognizer.createSpeechRecognizer(this)
            stt?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    isListening = false
                    speak("I couldn't understand. Please try again.")
                    Log.e("STT", "Error code: $error")
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val command = matches?.firstOrNull()?.lowercase()?.trim()
                    if (command.isNullOrBlank()) {
                        speak("I didn't catch that.")
                        return
                    }
                    Log.d("STT", "Recognized: $command")
                    handleCommand(command)
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        } else {
            Log.e("STT", "Speech recognition not available")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        try {
            val pkg = event.packageName?.toString()

            // 1) Speak app name when app/window changes (context)
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                if (pkg != null) speakAppNameDebounced(pkg)
            }

            // 2) OLD FEATURE (restored): speak what user tapped/focused
            val isTouchEvent =
                event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                        event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
                        event.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED

            if (isTouchEvent) {
                if (!onlyReadTouchesOnLauncher || (pkg != null && isLauncherLike(pkg))) {
                    val spoken = extractSpeakableText(event)
                    speakTouchedItemDebounced(spoken)
                }
            }
        } catch (t: Throwable) {
            // catch Throwable so service doesn’t crash and become “Not working”
            Log.e("ACCESS", "Error in onAccessibilityEvent", t)
        }
    }

    private fun isLauncherLike(pkg: String): Boolean {
        if (pkg in launcherPackages) return true
        // Some devices report recents/system UI events here:
        if (pkg == "com.android.systemui") return true
        return false
    }

    private fun extractSpeakableText(event: AccessibilityEvent): String? {
        // Many times launcher icons appear here
        val txt = event.text?.joinToString(" ")?.trim()
        if (!txt.isNullOrBlank()) return txt

        // If no text, try contentDescription from the source node
        val src = event.source
        val cd = src?.contentDescription?.toString()?.trim()
        if (!cd.isNullOrBlank()) return cd

        return null
    }

    private fun speakTouchedItemDebounced(text: String?) {
        if (text.isNullOrBlank()) return

        val now = System.currentTimeMillis()
        val same = (text == lastSpokenText)

        // throttle: don’t repeat the same thing too frequently
        if (same && (now - lastSpokenTextTime) < 900) return

        lastSpokenText = text
        lastSpokenTextTime = now
        speak(text)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP && event.action == KeyEvent.ACTION_DOWN) {
            val now = System.currentTimeMillis()
            volUpPressTimes.addLast(now)
            while (volUpPressTimes.size > 3) volUpPressTimes.removeFirst()

            if (volUpPressTimes.size == 3) {
                val first = volUpPressTimes.first()
                val third = volUpPressTimes.last()
                if (third - first <= triplePressWindowMs) {
                    volUpPressTimes.clear()
                    startListeningOnce()
                    return true
                }
            }
        }
        return super.onKeyEvent(event)
    }

    private fun startListeningOnce() {
        if (isListening) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            speak("Microphone permission is not granted. Open the app and grant permission.")
            return
        }

        if (stt == null) {
            speak("Speech recognition is not available.")
            return
        }

        speak("Listening.")
        isListening = true

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        mainHandler.post {
            try {
                stt?.cancel()
                stt?.startListening(intent)
            } catch (t: Throwable) {
                isListening = false
                Log.e("STT", "startListening failed", t)
                speak("Could not start listening.")
            }
        }
    }

    // -----------------------------
    // Commands
    // -----------------------------
    private fun handleCommand(command: String) {
        when {
            command.startsWith("open") && command.contains("and search") -> {
                val parts = command.split("and search", limit = 2)
                val appName = parts[0].removePrefix("open").trim()
                val query = parts.getOrNull(1)?.trim().orEmpty()
                openAppAndSearch(appName, query)
            }

            command.startsWith("open ") -> {
                val appName = command.removePrefix("open ").trim()
                openAppByName(appName)
            }

            command.startsWith("search ") -> {
                val query = command.removePrefix("search ").trim()
                searchInCurrentAppOrWeb(query)
            }

            command.startsWith("call ") -> {
                val name = command.removePrefix("call ").trim()
                callContactOpenDialer(name)
            }

            else -> speak("Command not supported.")
        }
    }

    private fun searchInCurrentAppOrWeb(query: String) {
        val currentPkg = rootInActiveWindow?.packageName?.toString()

        when (currentPkg) {
            "com.google.android.youtube" -> searchYouTubeInApp(query)
            "com.whatsapp" -> {
                val ok = searchWhatsAppChats(query)
                if (!ok) speak("I could not open WhatsApp search.")
            }
            else -> {
                val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                    putExtra(android.app.SearchManager.QUERY, query)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                speak("Searching the web for $query")
            }
        }
    }

    private fun searchYouTubeInApp(query: String) {
        val intent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
        speak("Searching YouTube for $query")
    }

    // -----------------------------
    // WhatsApp search automation (same as before)
    // -----------------------------
    private fun searchWhatsAppChats(query: String): Boolean {
        return try {
            val root = rootInActiveWindow ?: return false
            if (root.packageName?.toString() != "com.whatsapp") return false

            val searchButton = findFirstNode(
                root,
                viewIds = listOf("com.whatsapp:id/menuitem_search", "com.whatsapp:id/search"),
                contentDescContains = listOf("search")
            ) ?: return false

            searchButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)

            mainHandler.postDelayed({
                try {
                    val r2 = rootInActiveWindow ?: return@postDelayed
                    val edit = findFirstNode(
                        r2,
                        viewIds = listOf("com.whatsapp:id/search_src_text", "com.whatsapp:id/search_input"),
                        classNames = listOf("android.widget.EditText")
                    ) ?: run {
                        speak("Search field not found.")
                        return@postDelayed
                    }

                    val args = Bundle().apply {
                        putCharSequence(
                            AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                            query
                        )
                    }
                    edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    speak("Searching WhatsApp for $query")
                } catch (t: Throwable) {
                    Log.e("WA_SEARCH", "Failed to set text", t)
                    speak("WhatsApp search failed.")
                }
            }, 350)

            true
        } catch (t: Throwable) {
            Log.e("WA_SEARCH", "searchWhatsAppChats error", t)
            false
        }
    }

    private fun findFirstNode(
        root: AccessibilityNodeInfo,
        viewIds: List<String> = emptyList(),
        contentDescContains: List<String> = emptyList(),
        classNames: List<String> = emptyList(),
        maxNodes: Int = 2500
    ): AccessibilityNodeInfo? {
        val q: ArrayDeque<AccessibilityNodeInfo> = ArrayDeque()
        q.add(root)

        var visited = 0
        val descTargets = contentDescContains.map { it.lowercase() }
        val classTargets = classNames.toSet()

        while (q.isNotEmpty() && visited < maxNodes) {
            val node = q.removeFirst()
            visited++

            try {
                val vid = node.viewIdResourceName
                if (!vid.isNullOrBlank() && viewIds.any { it == vid }) return node

                val cd = node.contentDescription?.toString()?.lowercase()
                if (!cd.isNullOrBlank() && descTargets.any { cd.contains(it) }) return node

                val cls = node.className?.toString()
                if (cls != null && classTargets.contains(cls)) return node

                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { q.add(it) }
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    // -----------------------------
    // Open app by name
    // -----------------------------
    private fun findAppPackage(appName: String): String? {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val apps = pm.queryIntentActivities(intent, 0)

        val target = appName.lowercase()
        for (app in apps) {
            val label = app.loadLabel(pm).toString().lowercase()
            if (label.contains(target)) return app.activityInfo.packageName
        }
        return null
    }

    private fun openAppByName(appName: String) {
        val pkg = findAppPackage(appName)
        if (pkg == null) {
            speak("I could not find $appName.")
            return
        }
        val launch = packageManager.getLaunchIntentForPackage(pkg) ?: run {
            speak("I cannot open $appName.")
            return
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launch)
    }

    private fun openAppAndSearch(appName: String, query: String) {
        val pkg = findAppPackage(appName)
        if (pkg == null) {
            speak("I could not find $appName.")
            return
        }

        when (pkg) {
            "com.google.android.youtube" -> searchYouTubeInApp(query)
            "com.whatsapp" -> {
                openAppByName("whatsapp")
                mainHandler.postDelayed({
                    val ok = searchWhatsAppChats(query)
                    if (!ok) speak("I could not search in WhatsApp.")
                }, 800)
            }
            else -> openAppByName(appName)
        }
    }

    // -----------------------------
    // Contacts -> dialer
    // -----------------------------
    private fun callContactOpenDialer(name: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            speak("Contacts permission is not granted. Open the app and grant permission.")
            return
        }

        val number = getNumberFromName(name)
        if (number.isNullOrBlank()) {
            speak("I could not find $name in contacts.")
            return
        }

        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = android.net.Uri.parse("tel:$number")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
        speak("Opening dialer for $name")
    }

    private fun getNumberFromName(name: String): String? {
        return try {
            val cursor = contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$name%"),
                null
            )
            cursor?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (t: Throwable) {
            Log.e("CONTACTS", "Lookup failed", t)
            null
        }
    }

    // -----------------------------
    // Speak app name on app switch
    // -----------------------------
    private fun speakAppNameDebounced(packageName: String) {
        val now = System.currentTimeMillis()
        if (packageName == lastSpokenPackage && (now - lastSpokenPkgTime) < 1000) return

        val appLabel = try {
            val ai = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: Throwable) {
            packageName
        }

        lastSpokenPackage = packageName
        lastSpokenPkgTime = now
        speak(appLabel)
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ACC_TTS")
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        try {
            stt?.cancel()
            stt?.destroy()
        } catch (_: Throwable) {}
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Throwable) {}
        stt = null
        tts = null
    }
}