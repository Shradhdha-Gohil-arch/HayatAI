package com.example

import android.Manifest
import android.app.Application
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.data.IncidentSummary
import com.example.data.Message
import com.example.ui.MainViewModel
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private var locationManager: LocationManager? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var viewModelInstance: MainViewModel? = null

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val lat = String.format(java.util.Locale.US, "%.4f", location.latitude)
            val lon = String.format(java.util.Locale.US, "%.4f", location.longitude)
            viewModelInstance?.updateAddress("GPS Lat: $lat, Lon: $lon (Offline)")
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    // Called when wake-word is confirmed — brings app to front and triggers greeting
    private fun bringToFront() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            startLocationUpdates()
        }
        if (permissions[Manifest.permission.RECORD_AUDIO] == true) {
            // Wake-word is disabled. Let audio capture function normally via voice button.
        }
    }

    private fun startLocationUpdates() {
        try {
            locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
            val providers = locationManager?.getProviders(true) ?: emptyList()
            if (providers.contains(LocationManager.GPS_PROVIDER)) {
                locationManager?.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    5000L,
                    5f,
                    locationListener
                )
            } else if (providers.contains(LocationManager.NETWORK_PROVIDER)) {
                locationManager?.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    5000L,
                    5f,
                    locationListener
                )
            }
            val lastKnown = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (lastKnown != null) {
                val lat = String.format(java.util.Locale.US, "%.4f", lastKnown.latitude)
                val lon = String.format(java.util.Locale.US, "%.4f", lastKnown.longitude)
                viewModelInstance?.updateAddress("GPS Lat: $lat, Lon: $lon (Offline)")
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    // ------------------------------------------------------------------
    // Wake-word: continuous SpeechRecognizer loop for "Hey Hayat"
    // ------------------------------------------------------------------
    private var isWakeWordListening = false
    private var wakeWordRecognizer: SpeechRecognizer? = null

    private fun startWakeWordListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        isWakeWordListening = true
        wakeWordRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        listenForWakeWord()
    }

    private fun listenForWakeWord() {
        if (!isWakeWordListening) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        wakeWordRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                // Restart on any error with a short delay (handles "no match", etc.)
                android.os.Handler(mainLooper).postDelayed({ listenForWakeWord() }, 1000)
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (matches != null) {
                    val detected = matches.any { it.contains("hey hayat", ignoreCase = true) }
                    if (detected) {
                        bringToFront()
                        viewModelInstance?.onWakeWordDetected()
                    }
                }
                // Always restart to keep listening
                android.os.Handler(mainLooper).postDelayed({ listenForWakeWord() }, 300)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!partial.isNullOrEmpty() && partial[0].contains("hey hayat", ignoreCase = true)) {
                    bringToFront()
                    viewModelInstance?.onWakeWordDetected()
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        try {
            wakeWordRecognizer?.startListening(intent)
        } catch (e: Exception) {
            android.os.Handler(mainLooper).postDelayed({ listenForWakeWord() }, 1500)
        }
    }

    private fun stopWakeWordListening() {
        isWakeWordListening = false
        wakeWordRecognizer?.stopListening()
        wakeWordRecognizer?.destroy()
        wakeWordRecognizer = null
    }

    override fun onDestroy() {
        super.onDestroy()
        stopWakeWordListening()
        speechRecognizer?.destroy()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize SpeechRecognizer
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        }

        // Initialize TextToSpeech
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                textToSpeech?.language = java.util.Locale.US
            }
        }

        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val app = context.applicationContext as Application
            val viewModel: MainViewModel = viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(app) as T
                }
            })
            viewModelInstance = viewModel

            // Request all required permissions at once on first launch
            LaunchedEffect(Unit) {
                val permissionsNeeded = mutableListOf<String>()

                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
                    checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    permissionsNeeded += Manifest.permission.ACCESS_FINE_LOCATION
                    permissionsNeeded += Manifest.permission.ACCESS_COARSE_LOCATION
                } else {
                    startLocationUpdates()
                }

                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    permissionsNeeded += Manifest.permission.RECORD_AUDIO
                } else {
                    // Wake-word is disabled. Let audio capture function normally via voice button.
                }

                if (checkSelfPermission(Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    permissionsNeeded += Manifest.permission.CALL_PHONE
                }

                if (permissionsNeeded.isNotEmpty()) {
                    requestPermissionLauncher.launch(permissionsNeeded.toTypedArray())
                }
            }

            // Observe emergency call trigger — fire ACTION_CALL intent
            LaunchedEffect(viewModel.triggerPhoneCall) {
                viewModel.triggerPhoneCall.collect { number ->
                    try {
                        val callIntent = Intent(Intent.ACTION_CALL).apply {
                            data = Uri.parse("tel:$number")
                        }
                        startActivity(callIntent)
                    } catch (e: Exception) {
                        e.printStackTrace()
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            "Unable to place call. Check CALL_PHONE permission.",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            // Observe TTS events
            LaunchedEffect(viewModel.ttsSpeakFlow) {
                viewModel.ttsSpeakFlow.collect { text ->
                    textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
                }
            }

            val themeSetting by viewModel.themeSetting.collectAsState()

            MyApplicationTheme(themeSetting = themeSetting) {
                val isSplashFinished by viewModel.isSplashFinished.collectAsState()
                
                Crossfade(targetState = isSplashFinished, label = "SplashTransition") { finished ->
                    if (!finished) {
                        SplashScreen()
                    } else {
                        MainScreen(viewModel = viewModel, speechRecognizer = speechRecognizer)
                    }
                }
            }
        }
    }
}

@Composable
fun SplashScreen() {
    val infiniteTransition = rememberInfiniteTransition(label = "SplashLogoPulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Pulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0055D4), Color(0xFF002C7A))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Stylized adaptive app icon / logo (Image 9 concept)
            Box(
                modifier = Modifier
                    .size(140.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(Color.White)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = "https://lh3.googleusercontent.com/aida/AP1WRLvjHeWDFT3a533VnH0q_zZYKwLtXKd2z30Z9an_AxTc0AYazYneNXd969RdtAhPuh9fTKIktVGHFUgFcVRWvX3YSeF0IQ75Ypm52pIAedDxzIYGLHgkHa14AjFCxMqJf0ET2Jz7q9KSC5RsgaAIZhE8z8nEXBbrh2hj0eDUl0sV5KKvlp6sZWyrLxuLyfv4Nmu-wl6VH8bfJ0PPLbd52yK__mB2bXEWzVqBgmJ8ycmpkcHNs9Nx6S7af-RG",
                    contentDescription = "HayatAI Logo",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "HayatAI",
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp
            )

            Text(
                text = "EMERGENCY DISPATCH AI",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 2.sp,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(48.dp))

            // Loading bar
            Box(
                modifier = Modifier
                    .width(80.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
            ) {
                val transition = rememberInfiniteTransition(label = "Loading")
                val offsetX by transition.animateFloat(
                    initialValue = -50f,
                    targetValue = 50f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1500, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "Offset"
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(30.dp)
                        .offset(x = offsetX.dp)
                        .background(Color.White)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel, speechRecognizer: SpeechRecognizer?) {
    val activeTab by viewModel.activeTab.collectAsState()
    val bottomSheetOpen by viewModel.bottomSheetOpen.collectAsState()
    val isEmergencyCalling by viewModel.isEmergencyCalling.collectAsState()
    val isGeneratingSummary by viewModel.isGeneratingSummary.collectAsState()

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            // Logo (Image 9 concept)
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = "https://lh3.googleusercontent.com/aida/AP1WRLvjHeWDFT3a533VnH0q_zZYKwLtXKd2z30Z9an_AxTc0AYazYneNXd969RdtAhPuh9fTKIktVGHFUgFcVRWvX3YSeF0IQ75Ypm52pIAedDxzIYGLHgkHa14AjFCxMqJf0ET2Jz7q9KSC5RsgaAIZhE8z8nEXBbrh2hj0eDUl0sV5KKvlp6sZWyrLxuLyfv4Nmu-wl6VH8bfJ0PPLbd52yK__mB2bXEWzVqBgmJ8ycmpkcHNs9Nx6S7af-RG",
                                    contentDescription = "HayatAI Logo",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "HayatAI",
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { viewModel.generateSummary() },
                            modifier = Modifier.testTag("summary_header_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = "Generate Incident Summary",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.setBottomSheetOpen(true) },
                            modifier = Modifier.testTag("settings_header_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 8.dp
                ) {
                    val tabs = listOf(
                        Triple("Chat", Icons.Default.Chat, "Chat"),
                        Triple("Map", Icons.Default.Map, "Map"),
                        Triple("Logs", Icons.Default.History, "Logs"),
                        Triple("Settings", Icons.Default.Settings, "Config")
                    )
                    tabs.forEach { (tabName, icon, label) ->
                        NavigationBarItem(
                            selected = activeTab == tabName,
                            onClick = { viewModel.selectTab(tabName) },
                            icon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label
                                )
                            },
                            label = { Text(text = label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(220, easing = LinearEasing)) togetherWith
                                fadeOut(animationSpec = tween(220, easing = LinearEasing))
                    },
                    label = "TabContent"
                ) { tab ->
                    when (tab) {
                        "Chat" -> ChatScreen(viewModel = viewModel, speechRecognizer = speechRecognizer)
                        "Map" -> MapScreen(viewModel = viewModel)
                        "Logs" -> LogsScreen(viewModel = viewModel)
                    }
                }

                // Shimmer Overlay for "Generating Summary..."
                if (isGeneratingSummary) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.padding(32.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "Generating Summary...",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Analyzing dispatch logs for clinical safety report",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Settings Bottom Sheet
        if (bottomSheetOpen) {
            ModalBottomSheet(
                onDismissRequest = { viewModel.setBottomSheetOpen(false) },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                SettingsBottomSheetContent(viewModel = viewModel)
            }
        }

        // Emergency Calling SOS Screen
        if (isEmergencyCalling) {
            EmergencyCallingOverlay(viewModel = viewModel)
        }
    }
}

@Composable
fun ChatScreen(viewModel: MainViewModel, speechRecognizer: SpeechRecognizer?) {
    val messages by viewModel.messages.collectAsState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Automatically scroll to bottom when a new message is added
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    val context = LocalContext.current
    val voiceEnabled by viewModel.voiceInteractionEnabled.collectAsState()
    val isListening by viewModel.isListening.collectAsState()
    val inputText by viewModel.inputText.collectAsState()

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { isGranted ->
            if (isGranted) {
                try {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault())
                    }
                    viewModel.setListening(true)
                    speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            viewModel.setListening(true)
                        }
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {
                            viewModel.setListening(false)
                        }
                        override fun onError(error: Int) {
                            viewModel.setListening(false)
                        }
                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            if (!matches.isNullOrEmpty()) {
                                viewModel.updateInputText(matches[0])
                            }
                            viewModel.setListening(false)
                        }
                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                    speechRecognizer?.startListening(intent)
                } catch (e: Exception) {
                    e.printStackTrace()
                    viewModel.setListening(false)
                }
            } else {
                Toast.makeText(context, "Microphone permission is required for voice input", Toast.LENGTH_SHORT).show()
            }
        }
    )

    Column(modifier = Modifier.fillMaxSize()) {
        // Emergency Action Header Block (Image 7 concept)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Interactive Slider
                EmergencySlider(onSwipeCompleted = { viewModel.startEmergencyCall() })
            }
        }

        // Conversation List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(messages) { message ->
                MessageBubble(message = message, onQuickActionClick = { tag ->
                    viewModel.sendMessage(tag)
                })
            }
        }

        // Typing/Input Row
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Mic / Action Button
                if (voiceEnabled) {
                    IconButton(
                        onClick = {
                            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                if (isListening) {
                                    speechRecognizer?.stopListening()
                                    viewModel.setListening(false)
                                } else {
                                    try {
                                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault())
                                        }
                                        viewModel.setListening(true)
                                        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                                            override fun onReadyForSpeech(params: Bundle?) {
                                                viewModel.setListening(true)
                                            }
                                            override fun onBeginningOfSpeech() {}
                                            override fun onRmsChanged(rmsdB: Float) {}
                                            override fun onBufferReceived(buffer: ByteArray?) {}
                                            override fun onEndOfSpeech() {
                                                viewModel.setListening(false)
                                            }
                                            override fun onError(error: Int) {
                                                viewModel.setListening(false)
                                            }
                                            override fun onResults(results: Bundle?) {
                                                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                                if (!matches.isNullOrEmpty()) {
                                                    viewModel.updateInputText(matches[0])
                                                }
                                                viewModel.setListening(false)
                                            }
                                            override fun onPartialResults(partialResults: Bundle?) {}
                                            override fun onEvent(eventType: Int, params: Bundle?) {}
                                        })
                                        speechRecognizer?.startListening(intent)
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                        viewModel.setListening(false)
                                    }
                                }
                            } else {
                                recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (isListening) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = "Microphone input",
                            tint = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                // Main filled text input
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { viewModel.updateInputText(it) },
                    placeholder = { Text("Describe the emergency...", fontSize = 14.sp) },
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (inputText.isNotBlank()) {
                            viewModel.sendMessage(inputText)
                            viewModel.updateInputText("")
                        }
                    }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_input_field"),
                    maxLines = 3
                )

                // Send Button
                IconButton(
                    onClick = {
                        if (inputText.isNotBlank()) {
                            viewModel.sendMessage(inputText)
                            viewModel.updateInputText("")
                        }
                    },
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("send_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Send,
                        contentDescription = "Send message"
                    )
                }
            }
        }
    }
}

@Composable
fun MessageBubble(message: Message, onQuickActionClick: (String) -> Unit) {
    val isUser = message.sender == "user"
    val alignment = if (isUser) Alignment.End else Alignment.Start
    val bubbleShape = if (isUser) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp)
    } else {
        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 16.dp)
    }
    val background = if (isUser) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val textColor = if (isUser) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clip(bubbleShape)
                .background(background)
                .let { modifier ->
                    if (message.isEmergency && !isUser) {
                        modifier.border(2.dp, MaterialTheme.colorScheme.error, bubbleShape)
                    } else {
                        modifier
                    }
                }
                .padding(14.dp)
        ) {
            Text(
                text = message.text,
                color = textColor,
                fontSize = 15.sp,
                lineHeight = 21.sp
            )

            // Include visual context card if a location pin is attached
            if (message.locationPin != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = "https://lh3.googleusercontent.com/aida-public/AB6AXuAkusVmmrsQmMSzxAwm2_P6VaF-Tur8Depa3CPZsJI9v1nd3CsyCIt7Y4LYoiwBYfC0ab0Oby8_tO9IO6_ARZ8X-4rNfE6G5KL2E2SvbOLp0YgTUz3MV7sbyWGtE60d5X6ti8FKHzlhBDKEYM4twkGuageKivT3PlSdoryw56Sf4-AvITQxmdAjCKbneCDeYP-5xk8eyf3J7t8C7FrRs56S9JrkEc9cQCXgPo9NmP7CSX36M6o69z7suq0aWInvUPAZ7yQs73oyDxck",
                            contentDescription = "Geolocated Sheikh Zayed Road Camera Feed",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))
                                    )
                                )
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = "Active GPS geolocation",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = message.locationPin,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Quick Chips Actions (Only for assistant greeting message)
            if (message.text.contains("How can I help you today?") && !isUser) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf("Report Accident", "Medical Help").forEach { chipName ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { onQuickActionClick(chipName) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = chipName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
        
        // Timestamp
        Text(
            text = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault()).format(java.util.Date(message.timestamp)),
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp)
        )
    }
}

@Composable
fun EmergencySlider(onSwipeCompleted: () -> Unit) {
    val density = LocalDensity.current
    val trackWidth = 280.dp
    val thumbSize = 56.dp
    
    val maxDragPx = with(density) { (trackWidth - thumbSize).toPx() }
    var dragX by remember { mutableStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // Slider background helper text
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Slide to Call Emergency",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                letterSpacing = 1.sp
            )
        }

        // Draggable Ambulance Icon Thumb
        Box(
            modifier = Modifier
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        dragX = (dragX + delta).coerceIn(0f, maxDragPx)
                    },
                    onDragStopped = {
                        if (dragX >= maxDragPx * 0.9f) {
                            onSwipeCompleted()
                        }
                        dragX = 0f // Bounce back beautifully
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "SOS Ambulance",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun MapScreen(viewModel: MainViewModel) {
    var isUavScanning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Box(modifier = Modifier.fillMaxSize()) {
        // Satellite Map Representation (Image 7 Map visual link)
        AsyncImage(
            model = "https://lh3.googleusercontent.com/aida-public/AB6AXuD9YMhuvbkzemmJx8U7csotL6qOCAeTWZiz0KscPiLKCgUAo6CWH4BUNeMBS2D6M6Ex2aCV3h-Hp8mNmXSzdtdr000WNUUUkqoQKr4p6HA1wJYaWNxwtqdknF2a5fGRx_Lfx6d-y7p2sPPpnB3mfH7KIBZWo1IP2PW7I7OBKl2Sz5R0DuMoQ0oFEK8WBQ6wK8gtlT9HKbQsZBoveze2LTGMiHB6kymu_eOYJQyXKzg-t1n-F8Ga0RefdLkaeSRpq3THdPcQpJ2gV5Na",
            contentDescription = "Simulated Dubai Live Map View",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Pulsing Drone flight paths overlay
        if (isUavScanning) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Blue.copy(alpha = 0.15f))
            ) {
                val transition = rememberInfiniteTransition(label = "UavPulse")
                val scanLineY by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(2500, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "YPosition"
                )

                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawLine(
                        color = Color(0xFF0055D4),
                        start = androidx.compose.ui.geometry.Offset(0f, size.height * scanLineY),
                        end = androidx.compose.ui.geometry.Offset(size.width, size.height * scanLineY),
                        strokeWidth = 8f
                    )
                }
                
                Text(
                    text = "LIDAR SCANNING ACTIVE",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Map Status Overlay Card (Bento Style from Image 7 / HTML 2)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Dubai Mall, SZR",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Coordinates: 25.1972° N, 55.2744° E",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Live Pulse Dot
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color.Green)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "LIVE FEED",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFFE2F0D9))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(text = "Police Notified", color = Color(0xFF385723), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFFFCE4D6))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(text = "GPS Tracking Active", color = Color(0xFFC65911), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Quick UAV Drone launcher action
            Button(
                onClick = { isUavScanning = !isUavScanning },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isUavScanning) Icons.Default.Close else Icons.Default.GpsFixed,
                        contentDescription = "Launch Drone Patrol Scan"
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isUavScanning) "Recall Patrol Drone" else "Dispatch AI UAV Drone Scan",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun LogsScreen(viewModel: MainViewModel) {
    val summaries by viewModel.summaries.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Incident Summaries",
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (summaries.isNotEmpty()) {
                IconButton(onClick = { viewModel.clearAllData() }) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = "Clear All Logs",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (summaries.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = "No reports generated",
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No Incident Logs Found",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Generate a report by tapping 'Summary' in the top bar during a dispatch chat.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(summaries) { summary ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = summary.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                IconButton(onClick = { viewModel.deleteSummary(summary.id) }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Delete log",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Text(
                                text = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(summary.timestamp)),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )

                            // Preformatted report contents
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainerLowest,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = summary.summaryText,
                                    fontSize = 12.sp,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsBottomSheetContent(viewModel: MainViewModel) {
    val themeSetting by viewModel.themeSetting.collectAsState()
    val voiceEnabled by viewModel.voiceInteractionEnabled.collectAsState()
    val wakeWord by viewModel.wakeWord.collectAsState()
    val speechEnabled by viewModel.speechOutputEnabled.collectAsState()
    val localAiStatus by viewModel.localAiStatus.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text(
            text = "Settings",
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = MaterialTheme.colorScheme.onSurface
        )

        // EMERGENCY SECTION
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "EMERGENCY",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.sp
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Emergency phone number", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Dubai / UAE Unified", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val emergencyNumber by viewModel.emergencyPhoneNumber.collectAsState()
                        OutlinedTextField(
                            value = emergencyNumber,
                            onValueChange = { viewModel.updateEmergencyPhoneNumber(it) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.tertiary,
                                textAlign = TextAlign.End
                            ),
                            modifier = Modifier.width(120.dp)
                        )
                    }
                    Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Address (Offline GPS)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            val address by viewModel.currentAddress.collectAsState()
                            Text(address, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(
                            imageVector = Icons.Default.GpsFixed,
                            contentDescription = "GPS Status",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // VOICE INTERACTION SECTION
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "VOICE INTERACTION",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.sp
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Enable interaction", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Switch(
                            checked = voiceEnabled,
                            onCheckedChange = { viewModel.toggleVoiceInteraction() }
                        )
                    }
                    Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Wake word", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(text = "\"$wakeWord\"", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                    Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Speech output", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Switch(
                            checked = speechEnabled,
                            onCheckedChange = { viewModel.toggleSpeechOutput() }
                        )
                    }
                }
            }
        }

        // AI ENGINE SECTION
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "AI ENGINE",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.sp
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Model", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Gemma 4 (Local LiteRT-LM)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("LOCAL", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Status", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        val statusColor = when {
                            localAiStatus.contains("Active", ignoreCase = true) -> Color(0xFF4CAF50) // Green
                            localAiStatus.contains("Error", ignoreCase = true) -> Color(0xFFF44336) // Red
                            else -> Color(0xFFFF9800) // Orange
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Text(localAiStatus, color = statusColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            IconButton(
                                onClick = { viewModel.reloadLocalAi() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Reload Gemma 4 Model",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // APPEARANCE SECTION
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "APPEARANCE",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.sp
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Gloomy Solar", "System", "Light").forEach { themeName ->
                        val isSelected = themeSetting == themeName
                        val label = when (themeName) {
                            "Gloomy Solar" -> "🌒 Gloomy"
                            "System" -> "⚙ System"
                            else -> "☀ Light"
                        }
                        Button(
                            onClick = { viewModel.updateTheme(themeName) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
                        ) {
                            Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Clip)
                        }
                    }
                }
            }
        }

        // Reset Data Action
        Button(
            onClick = { viewModel.clearAllData() },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
        ) {
            Text("Delete All Conversations & Reports", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun EmergencyCallingOverlay(viewModel: MainViewModel) {
    val countdown by viewModel.emergencyCallCountdown.collectAsState()
    val infiniteTransition = rememberInfiniteTransition(label = "SosPulsing")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFBA1A20)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(160.dp),
                contentAlignment = Alignment.Center
            ) {
                // Pulsing outer beacon circle
                Box(
                    modifier = Modifier
                        .size(120.dp * pulseScale)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f))
                )

                // SOS Symbol Inner Icon
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "SOS Beacon",
                        tint = Color(0xFFBA1A20),
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            val emergencyNumber by viewModel.emergencyPhoneNumber.collectAsState()
            Text(
                text = "Calling UAE Dispatch $emergencyNumber",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Connecting in $countdown seconds...",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 8.dp)
            )

            Spacer(modifier = Modifier.height(48.dp))

            Button(
                onClick = { viewModel.cancelEmergencyCall() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFFBA1A20)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Text(
                    text = "CANCEL EMERGENCY CALL",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
        }
    }
}

// BorderStroke helper to avoid standard Compose compilation mismatch
fun borderStroke(width: androidx.compose.ui.unit.Dp, color: Color): androidx.compose.foundation.BorderStroke {
    return androidx.compose.foundation.BorderStroke(width, color)
}
