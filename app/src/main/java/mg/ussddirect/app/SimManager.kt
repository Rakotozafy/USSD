package mg.ussddirect.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

data class SimInfo(
    val slotIndex: Int,
    val subscriptionId: Int,
    val carrierName: String,
    val displayName: String
) {
    val simLabel: String
        get() = "SIM ${slotIndex + 1}"
}

data class SimDetectionResult(
    val sims: List<SimInfo>,
    val errorMessage: String? = null
)

class SimManager(context: Context) {

    private val appContext = context.applicationContext

    fun detectActiveSims(): SimDetectionResult {

        // Android 5.1 minimum pour SubscriptionManager
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) {
            return SimDetectionResult(
                sims = emptyList(),
                errorMessage = "La détection SIM nécessite Android 5.1 ou supérieur."
            )
        }

        // Vérification de la permission
        val hasPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            return SimDetectionResult(
                sims = emptyList(),
                errorMessage = "Permission READ_PHONE_STATE non accordée."
            )
        }

        return try {
            val subscriptionManager = appContext.getSystemService(
                Context.TELEPHONY_SUBSCRIPTION_SERVICE
            ) as? SubscriptionManager

            if (subscriptionManager == null) {
                return SimDetectionResult(
                    sims = emptyList(),
                    errorMessage = "SubscriptionManager indisponible."
                )
            }

            val activeSubscriptions =
                subscriptionManager.activeSubscriptionInfoList.orEmpty()

            val sims = activeSubscriptions
                .map { subscriptionInfo ->
                    SimInfo(
                        slotIndex = subscriptionInfo.simSlotIndex,
                        subscriptionId = subscriptionInfo.subscriptionId,
                        carrierName = subscriptionInfo.carrierName?.toString()
                            ?.takeIf { it.isNotBlank() }
                            ?: "Opérateur inconnu",
                        displayName = subscriptionInfo.displayName?.toString()
                            ?.takeIf { it.isNotBlank() }
                            ?: "SIM ${subscriptionInfo.simSlotIndex + 1}"
                    )
                }
                .sortedBy { it.slotIndex }

            SimDetectionResult(
                sims = sims,
                errorMessage = if (sims.isEmpty()) {
                    "Aucune carte SIM active détectée."
                } else {
                    null
                }
            )

        } catch (e: SecurityException) {
            SimDetectionResult(
                sims = emptyList(),
                errorMessage = "Accès aux informations SIM refusé."
            )

        } catch (e: Exception) {
            SimDetectionResult(
                sims = emptyList(),
                errorMessage = e.message ?: "Erreur lors de la détection des SIM."
            )
        }
    }
}