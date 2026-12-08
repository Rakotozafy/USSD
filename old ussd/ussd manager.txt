package mg.ussddirect.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

class UssdManager(context: Context) {

    private val appContext: Context = context.applicationContext

    companion object {
        private const val EXTRA_SLOT_KEY = "com.android.phone.extra.slot"
        private const val EXTRA_SIM_SLOT_KEY = "simSlot"
        private const val EXTRA_SUBSCRIPTION_ID_KEY = "android.telephony.extra.SUBSCRIPTION_ID"
        private const val EXTRA_LEGACY_SUBSCRIPTION_KEY = "subscription"

        // Autorise uniquement chiffres, *, # et + en début éventuel
        private val USSD_ALLOWED_REGEX = Regex("^[*#0-9]+$")
    }

    fun execute(
        code: String,
        simSlotIndex: Int? = null,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val normalizedCode = code.trim()

        if (!isValidUssdCode(normalizedCode)) {
            onError("Format de code USSD invalide.")
            return
        }

        val hasCallPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasCallPermission) {
            onError("Permission téléphonique (CALL_PHONE) non accordée.")
            return
        }

        try {
            val encodedCode = Uri.encode(normalizedCode)
            val ussdUri = Uri.parse("tel:$encodedCode")

            val intent = Intent(Intent.ACTION_CALL, ussdUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (simSlotIndex != null && simSlotIndex >= 0) {
                    putExtra(EXTRA_SLOT_KEY, simSlotIndex)
                    putExtra(EXTRA_SIM_SLOT_KEY, simSlotIndex)
                    resolveSubscriptionId(simSlotIndex)?.let { subId ->
                        putExtra(EXTRA_SUBSCRIPTION_ID_KEY, subId)
                        putExtra(EXTRA_LEGACY_SUBSCRIPTION_KEY, subId)
                    }
                }
            }

            if (intent.resolveActivity(appContext.packageManager) == null) {
                onError("Aucune application téléphonique disponible pour exécuter le code USSD.")
                return
            }

            appContext.startActivity(intent)

            val simLabel = simSlotIndex?.let { " (SIM ${it + 1})" } ?: ""
            onSuccess(
                "Interface USSD native ouverte$simLabel.\n" +
                    "Poursuis la session directement depuis l'écran d'appel."
            )
        } catch (_: SecurityException) {
            onError("Permission téléphonique refusée par le système.")
        } catch (_: ActivityNotFoundException) {
            onError("Impossible de lancer l'interface téléphonique.")
        } catch (_: Exception) {
            onError("Erreur inattendue lors de l'ouverture de la session USSD.")
        }
    }

    private fun isValidUssdCode(code: String): Boolean {
        if (code.isEmpty() || code.length > 64) return false
        if (!code.startsWith("*")) return false
        if (!USSD_ALLOWED_REGEX.matches(code)) return false
        return true
    }

    private fun resolveSubscriptionId(slotIndex: Int): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) return null

        val hasPhoneStatePermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPhoneStatePermission) return null

        return try {
            val subscriptionManager =
                appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val info = subscriptionManager?.getActiveSubscriptionInfoForSimSlotIndex(slotIndex)
            info?.subscriptionId
        } catch (_: SecurityException) {
            null
        }
    }
}