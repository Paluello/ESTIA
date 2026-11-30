// Quello che il distributore UnifiedPush dice al telefono (ADR 0048).

package org.estia.app.sveglia

import org.estia.app.Frasi
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

class ServizioSveglia : PushService() {
    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        Sveglia.nuovoIndirizzo(this, endpoint.url)
    }

    override fun onMessage(message: PushMessage, instance: String) {
        // Il contenuto è vuoto per costruzione: qualunque messaggio vuol dire «svegliati».
        Frasi.carica(this)
        Sveglia.mostra(this)
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        Sveglia.dimentica(this)
    }

    override fun onUnregistered(instance: String) {
        Sveglia.dimentica(this)
    }
}
