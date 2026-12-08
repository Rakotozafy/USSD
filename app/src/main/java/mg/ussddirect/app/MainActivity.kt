package mg.ussddirect.app
//Diag
import android.util.Log
import android.webkit.WebChromeClient
import android.webkit.ConsoleMessage
//fin
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.io.ByteArrayInputStream
import android.view.View
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.activity.compose.setContent
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

private val Background = Color(0xFF0B1120)
private val CardColor = Color(0xFF151F31)
private val Accent = Color(0xFF3B82F6)
private val Muted = Color(0xFF94A3B8)
private val CodeAccent = Color(0xFF60A5FA)
private val BorderMuted = Color(0xFF334155)

private const val MAX_PHONE_LENGTH = 10
private const val MAX_ID_LENGTH = 12
private const val MAX_AMOUNT = 100_000_000L

@Immutable
private data class UssdFormState(
    val phoneNumber: String = "",
    val selectedSimSlotIndex: Int? = null,
    val amount: String = "5000",
    val idUtilisateur: String = "",
    val isExecuting: Boolean = false,
    val showConfirmDialog: Boolean = false,
    val requestStatus: String = "Prêt",
    val networkResponse: String = "En attente d'une requête"
) {
    val simSlotIndex: Int?
        get() = selectedSimSlotIndex

    val isFormValid: Boolean
        get() {
            val parsedAmount = amount.toLongOrNull()

            return phoneNumber.length in 9..MAX_PHONE_LENGTH &&
                parsedAmount != null &&
                parsedAmount in 1L..MAX_AMOUNT &&
                idUtilisateur.isNotBlank() &&
                selectedSimSlotIndex != null
        }
}

private fun buildUssdCode(
    phone: String,
    amount: String,
    userId: String
): String {
    val safePhone = phone.filter { it.isDigit() }.take(MAX_PHONE_LENGTH)
    val safeAmount = amount.filter { it.isDigit() }
    val safeUserId = userId.filter { it.isDigit() }.take(MAX_ID_LENGTH)

    if (safePhone.isBlank() || safeAmount.isBlank() || safeUserId.isBlank()) {
        return "*111*1*2*NUMERO*MONTANT*1*ID_UTILISATEUR#"
    }

    return "*111*1*2*$safePhone*$safeAmount*1*$safeUserId#"
}

private fun validateInputs(state: UssdFormState): String? {
    if (state.phoneNumber.length !in 9..MAX_PHONE_LENGTH) {
        return "Numéro invalide (9 à 10 chiffres attendus)."
    }

    val parsedAmount = state.amount.toLongOrNull()

    if (parsedAmount == null || parsedAmount !in 1L..MAX_AMOUNT) {
        return "Montant invalide (entre 1 et $MAX_AMOUNT Ar)."
    }

    if (state.idUtilisateur.isBlank()) {
        return "Veuillez saisir un ID utilisateur valide."
    }

    if (state.selectedSimSlotIndex == null) {
        return "Veuillez sélectionner une carte SIM active."
    }

    return null
}

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private lateinit var composeView: ComposeView
    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var webViewAssetLoader: WebViewAssetLoader
    private val nativeScreenVisible = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webViewAssetLoader = WebViewAssetLoader.Builder()
            .addPathHandler(
                "/assets/",
                WebViewAssetLoader.AssetsPathHandler(this)
            )
            .build()

        
        // ================================================
        // 1. INITIALISATION DE LA WEBVIEW
        // ================================================

        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false

                mixedContentMode =
                    android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            }

            webViewClient = object : WebViewClientCompat() {

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {

                    val url = request.url

                    // 1. Charger normalement les fichiers React
                    val assetResponse =
                        webViewAssetLoader.shouldInterceptRequest(url)

                    if (assetResponse != null) {
                        return assetResponse
                    }

                    // 2. Fallback BrowserRouter pour Android
                    // Exemple : /accueil, /salles, /salle/123
                    if (
                        request.isForMainFrame &&
                        url.scheme == "https" &&
                        url.host == "appassets.androidplatform.net" &&
                        !url.path.orEmpty().startsWith("/assets/")
                    ) {
                        try {
                            val html = assets.open("web/index.html")
                                .bufferedReader()
                                .use { it.readText() }

                            // Les ressources React doivent toujours
                            // être chargées depuis /assets/web/
                            val baseTag =
                            """<base href="https://appassets.androidplatform.net/assets/web/">"""
                        
                        val htmlWithBase = html.replaceFirst(
                            "<head>",
                            "<head>$baseTag",
                            ignoreCase = true
                        )

                            return WebResourceResponse(
                                "text/html",
                                "UTF-8",
                                ByteArrayInputStream(
                                    htmlWithBase.toByteArray(Charsets.UTF_8)
                                )
                            )

                        } catch (e: Exception) {
                            Log.e(
                                "WEBVIEW",
                                "Erreur chargement index.html",
                                e
                            )
                        }
                    }

                    return null
                }

                override fun onPageFinished(
                    view: WebView,
                    url: String?
                ) {
                    super.onPageFinished(view, url)

                    // Arrêter l'indicateur Pull-to-Refresh
                    swipeRefreshLayout.isRefreshing = false
                }
 
            }

            // Diagnostic JavaScript
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(
                    consoleMessage: ConsoleMessage
                ): Boolean {
                    Log.e(
                        "WEBVIEW_JS",
                        "${consoleMessage.message()} | Ligne: ${consoleMessage.lineNumber()}"
                    )
                    return true
                }
            }

            addJavascriptInterface(
                AndroidBridge(this@MainActivity),
                "Android"
            )
        }

        // ================================================
        // 2. INITIALISATION DU PULL-TO-REFRESH
        // ================================================

        swipeRefreshLayout = SwipeRefreshLayout(this).apply {

            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            // Couleurs de l'indicateur de chargement
            setColorSchemeResources(
                android.R.color.holo_blue_bright,
                android.R.color.holo_green_light,
                android.R.color.holo_orange_light,
                android.R.color.holo_red_light
            )

            // Ajouter la WebView à l'intérieur du SwipeRefreshLayout
            addView(webView)

            // Déclencher le rechargement après le geste
            setOnRefreshListener {
                webView.reload()
            }
        }

        // ================================================
        // 3. INITIALISATION DE L'INTERFACE KOTLIN
        // ================================================

        composeView = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            visibility = View.GONE

            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
            )

            setContent {
                USSDDirectApp(
                    onBack = { showReact() },
                    isNativeScreenVisible = nativeScreenVisible.value
                )
            }
        }

        // ================================================
        // 4. CONTENEUR PRINCIPAL
        // ================================================

        val root = FrameLayout(this).apply {
            addView(swipeRefreshLayout)
            addView(composeView)
        }

        setContentView(root)

        // Charger React
        webView.loadUrl(
            "https://appassets.androidplatform.net/assets/web/index.html"
        )


        
    }

    fun ouvrirInterfaceNative() {
        runOnUiThread {
            nativeScreenVisible.value = true
            swipeRefreshLayout.visibility = View.GONE
            composeView.visibility = View.VISIBLE
        }
    }
    
    private fun showReact() {
        nativeScreenVisible.value = false
        swipeRefreshLayout.visibility = View.VISIBLE
        composeView.visibility = View.GONE
    }

    private inner class AndroidBridge(
        private val activity: MainActivity
    ) {
        @JavascriptInterface
        fun ouvrirApplicationNative() {
            activity.ouvrirInterfaceNative()
        }
    }

    @Deprecated("Deprecated in Android API; handled by Compose BackHandler")
    override fun onBackPressed() {
        if (::composeView.isInitialized &&
            composeView.visibility == View.VISIBLE
        ) {
            showReact()
        } else if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("Android")
            webView.destroy()
        }
        super.onDestroy()
    }
}

@Composable
fun USSDDirectApp(
    onBack: () -> Unit,
    isNativeScreenVisible: Boolean
) {
    BackHandler(enabled = isNativeScreenVisible) {
        onBack()
    }
    val context: Context = LocalContext.current

    val ussdManager = remember(context) {
        UssdManager(context.applicationContext)
    }

    val simManager = remember(context) {
        SimManager(context.applicationContext)
    }

    var state by remember {
        mutableStateOf(UssdFormState())
    }

    var detectedSims by remember {
        mutableStateOf<List<SimInfo>>(emptyList())
    }

    var simDetectionMessage by remember {
        mutableStateOf("Détection des cartes SIM...")
    }

    var simMenuExpanded by remember {
        mutableStateOf(false)
    }

    val selectedSim = detectedSims.find {
        it.slotIndex == state.selectedSimSlotIndex
    }

    val selectedSimLabel = selectedSim?.let {
        "${it.simLabel} • ${it.carrierName}"
    } ?: "Aucune SIM sélectionnée"

    val ussdCode = remember(
        state.phoneNumber,
        state.amount,
        state.idUtilisateur
    ) {
        buildUssdCode(
            state.phoneNumber,
            state.amount,
            state.idUtilisateur
        )
    }

    // Détection des SIM via SimManager
    val detectSims: () -> Unit = {
        val result = simManager.detectActiveSims()

        detectedSims = result.sims
        simDetectionMessage = result.errorMessage
            ?: "${result.sims.size} carte(s) SIM détectée(s)."

        val currentSlot = state.selectedSimSlotIndex

        val selectedSlotStillAvailable = result.sims.any {
            it.slotIndex == currentSlot
        }

        if (result.sims.isNotEmpty()) {
            val newSelectedSlot = if (selectedSlotStillAvailable) {
                currentSlot
            } else {
                result.sims.first().slotIndex
            }

            state = state.copy(
                selectedSimSlotIndex = newSelectedSlot
            )
        } else {
            state = state.copy(
                selectedSimSlotIndex = null
            )
        }
    }

    // Permission READ_PHONE_STATE
    val simPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            detectSims()
        } else {
            detectedSims = emptyList()
            simDetectionMessage = "Permission de détection des SIM refusée."
            state = state.copy(selectedSimSlotIndex = null)
        }
    }

    // Détection automatique au démarrage
    LaunchedEffect(Unit) {
        val hasSimPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        if (hasSimPermission) {
            detectSims()
        } else {
            simPermissionLauncher.launch(
                Manifest.permission.READ_PHONE_STATE
            )
        }
    }

    // Exécution USSD
    val executeUssd: () -> Unit = {
        val validationError = validateInputs(state)

        if (validationError != null) {
            state = state.copy(
                isExecuting = false,
                showConfirmDialog = false,
                requestStatus = "Validation échouée",
                networkResponse = validationError
            )
        } else {
            state = state.copy(
                showConfirmDialog = false,
                isExecuting = true,
                requestStatus = "Envoi en cours...",
                networkResponse = "Ouverture de la session USSD..."
            )

            runCatching {
                ussdManager.execute(
                    code = ussdCode,
                    simSlotIndex = state.simSlotIndex,
                    onSuccess = { response ->
                        state = state.copy(
                            networkResponse = response,
                            requestStatus = "Interface USSD ouverte",
                            isExecuting = false
                        )
                    },
                    onError = { error ->
                        state = state.copy(
                            networkResponse = error,
                            requestStatus = "Échec",
                            isExecuting = false
                        )
                    }
                )
            }.onFailure { throwable ->
                state = state.copy(
                    networkResponse = throwable.message
                        ?: "Erreur inattendue lors de l'exécution.",
                    requestStatus = "Erreur système",
                    isExecuting = false
                )
            }
        }
    }

    // Permission CALL_PHONE
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            executeUssd()
        } else {
            state = state.copy(
                networkResponse = "Permission téléphonique refusée.",
                requestStatus = "Permission requise",
                isExecuting = false
            )
        }
    }

    val onConfirmAndExecute: () -> Unit = {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            executeUssd()
        } else {
            state = state.copy(showConfirmDialog = false)
            permissionLauncher.launch(
                Manifest.permission.CALL_PHONE
            )
        }
    }

    val onOpenConfirmation: () -> Unit = {
        val validationError = validateInputs(state)

        if (validationError != null) {
            state = state.copy(
                requestStatus = "Validation échouée",
                networkResponse = validationError
            )
        } else {
            state = state.copy(showConfirmDialog = true)
        }
    }

    // Actualiser / demander permission SIM
    val onRefreshSims: () -> Unit = {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            detectSims()
        } else {
            simPermissionLauncher.launch(
                Manifest.permission.READ_PHONE_STATE
            )
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Background,
            surface = CardColor
        )
    ) {
        if (state.showConfirmDialog) {
            ConfirmUssdDialog(
                state = state,
                ussdCode = ussdCode,
                simLabel = selectedSimLabel,
                onDismiss = {
                    state = state.copy(showConfirmDialog = false)
                },
                onConfirm = onConfirmAndExecute
            )
        }

        Scaffold(
            containerColor = Background
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("← Retour à l'accueil React")
                }

                HeaderSection()

                // Numéro destinataire
                AppCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionLabel("NUMÉRO DESTINATAIRE")

                        OutlinedTextField(
                            value = state.phoneNumber,
                            onValueChange = { value ->
                                state = state.copy(
                                    phoneNumber = value
                                        .filter { it.isDigit() }
                                        .take(MAX_PHONE_LENGTH)
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = {
                                Text("034 XX XXX XX", color = Muted)
                            },
                            singleLine = true,
                            enabled = !state.isExecuting,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone
                            ),
                            colors = appTextFieldColors(),
                            shape = RoundedCornerShape(14.dp)
                        )

                        Text(
                            "Entrez le numéro destinataire.",
                            color = Muted,
                            fontSize = 12.sp
                        )
                    }
                }

                // Paramètres transaction
                AppCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionLabel("PARAMÈTRES DE TRANSACTION")

                        OutlinedTextField(
                            value = state.amount,
                            onValueChange = { value ->
                                val digitsOnly = value.filter {
                                    it.isDigit()
                                }

                                if (digitsOnly.length <= 9) {
                                    state = state.copy(
                                        amount = digitsOnly
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Montant (Ar)") },
                            placeholder = {
                                Text("5000", color = Muted)
                            },
                            singleLine = true,
                            enabled = !state.isExecuting,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number
                            ),
                            colors = appTextFieldColors(),
                            shape = RoundedCornerShape(14.dp)
                        )

                        OutlinedTextField(
                            value = state.idUtilisateur,
                            onValueChange = { value ->
                                state = state.copy(
                                    idUtilisateur = value
                                        .filter { it.isDigit() }
                                        .take(MAX_ID_LENGTH)
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("ID Utilisateur") },
                            placeholder = {
                                Text(
                                    "Entrez l'identifiant numérique",
                                    color = Muted
                                )
                            },
                            singleLine = true,
                            enabled = !state.isExecuting,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number
                            ),
                            colors = appTextFieldColors(),
                            shape = RoundedCornerShape(14.dp)
                        )
                    }
                }

                // SIM détectées
                AppCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionLabel("CARTES SIM DÉTECTÉES")

                        Box {
                            OutlinedButton(
                                onClick = {
                                    if (!state.isExecuting &&
                                        detectedSims.isNotEmpty()
                                    ) {
                                        simMenuExpanded = true
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.isExecuting &&
                                    detectedSims.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            selectedSimLabel,
                                            color = Color.White
                                        )

                                        selectedSim?.let {
                                            Text(
                                                "Subscription ID : ${it.subscriptionId}",
                                                color = Muted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }

                                    Text("⌄", color = Muted)
                                }
                            }

                            DropdownMenu(
                                expanded = simMenuExpanded,
                                onDismissRequest = {
                                    simMenuExpanded = false
                                }
                            ) {
                                detectedSims.forEach { sim ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    "${sim.simLabel} • ${sim.carrierName}"
                                                )
                                                Text(
                                                    sim.displayName,
                                                    fontSize = 12.sp,
                                                    color = Muted
                                                )
                                            }
                                        },
                                        onClick = {
                                            state = state.copy(
                                                selectedSimSlotIndex =
                                                    sim.slotIndex
                                            )
                                            simMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Text(
                            simDetectionMessage,
                            color = Muted,
                            fontSize = 12.sp
                        )

                        OutlinedButton(
                            onClick = onRefreshSims,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isExecuting,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("⟳  Détecter / actualiser les SIM")
                        }
                    }
                }

                // Code USSD généré
                AppCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionLabel("CODE USSD GÉNÉRÉ")

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Color(0xFF0D1728),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(14.dp)
                        ) {
                            Text(
                                text = ussdCode,
                                color = CodeAccent,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Confirmation et exécution
                Button(
                    onClick = onOpenConfirmation,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    enabled = state.isFormValid && !state.isExecuting,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Accent,
                        disabledContainerColor = Color(0xFF263449)
                    )
                ) {
                    if (state.isExecuting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )

                            Text(
                                "ENVOI EN COURS...",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Text(
                            "⚡  VÉRIFIER ET EXÉCUTER",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Réponse
                AppCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionLabel("RÉPONSE DU RÉSEAU")

                        Text(
                            text = state.requestStatus,
                            color = Color.White,
                            fontWeight = FontWeight.Medium
                        )

                        Text(
                            text = state.networkResponse,
                            color = Muted,
                            fontSize = 13.sp
                        )
                    }
                }

                Text(
                    "USSDDirect • Version 1.0.0",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    color = Color(0xFF64748B),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun ConfirmUssdDialog(
    state: UssdFormState,
    ussdCode: String,
    simLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardColor,
        titleContentColor = Color.White,
        textContentColor = Color.White,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                "Confirmation de la requête USSD",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Vérifie les informations avant d'ouvrir la session USSD :",
                    color = Muted,
                    fontSize = 13.sp
                )

                SummaryRow("Carte SIM", simLabel)
                SummaryRow("Destinataire", state.phoneNumber)
                SummaryRow("Montant", "${state.amount} Ar")
                SummaryRow("ID Utilisateur", state.idUtilisateur)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .background(
                            Color(0xFF0D1728),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp)
                ) {
                    Text(
                        text = ussdCode,
                        color = CodeAccent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler", color = Muted)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Accent
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    "Confirmer et envoyer",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
private fun SummaryRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            color = Muted,
            fontSize = 13.sp
        )

        Text(
            value,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun HeaderSection() {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        Accent,
                        RoundedCornerShape(16.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("⚡", fontSize = 25.sp)
            }

            Column {
                Text(
                    "USSDDirect",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Text(
                    "USSD intelligent et direct",
                    color = Muted,
                    fontSize = 13.sp
                )
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "Exécution USSD",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Text(
                "Configurez et lancez votre requête.",
                color = Muted,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun appTextFieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Accent,
        unfocusedBorderColor = BorderMuted,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        cursorColor = Accent
    )

@Composable
private fun AppCard(
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = CardColor
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = Muted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp
    )
}