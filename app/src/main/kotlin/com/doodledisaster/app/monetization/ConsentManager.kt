package com.doodledisaster.app.monetization

import android.app.Activity
import android.content.Context
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Consentimiento de anuncios con la Plataforma de mensajes de usuario (UMP) de Google. Los mensajes se crean
 * en AdMob (Privacidad y mensajes). Hasta que el consentimiento lo permite NO se inicializa el SDK de anuncios.
 */
class ConsentManager(context: Context) {
    private val info: ConsentInformation = UserMessagingPlatform.getConsentInformation(context)

    val canRequestAds: Boolean get() = info.canRequestAds()
    val privacyOptionsRequired: Boolean
        get() = info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    /** Pide el estado de consentimiento y muestra el formulario si hace falta. [onReady] siempre se llama (también si falla). */
    fun gather(activity: Activity, onReady: () -> Unit) {
        val params = ConsentRequestParameters.Builder().build()
        info.requestConsentInfoUpdate(
            activity, params,
            { UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { onReady() } },
            { onReady() },
        )
    }

    fun showPrivacyOptions(activity: Activity, onDone: () -> Unit) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { onDone() }
    }
}
