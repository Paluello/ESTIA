// La sveglia del telefono (ADR 0048): con UnifiedPush la Casa manda un
// «svegliati» vuoto al distributore che la persona ha scelto (ntfy, per
// esempio), senza Google in mezzo. Il telefono mostra «c'è un messaggio
// nuovo» e basta: il testo lo legge l'app, aperta, con le rotte di sempre.
//
// L'indirizzo che il distributore dà arriva quando l'app può essere chiusa:
// si tiene qui, e la Casa lo riceve alla prima occasione (`inviaSeServe`).

package org.estia.app.sveglia

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.estia.app.Frasi
import org.estia.app.MainActivity
import org.estia.app.R

object Sveglia {
    private const val PREFERENZE = "estia.sveglia"
    private const val INDIRIZZO = "indirizzo"
    private const val INVIATO = "inviato"
    private const val VOLUTA = "voluta"
    private const val CANALE = "messaggi"
    private const val NOTIFICA = 1

    private fun prefs(context: Context) = context.getSharedPreferences(PREFERENZE, Context.MODE_PRIVATE)

    /** Se la persona ha acceso le notifiche su questo telefono. */
    fun voluta(context: Context): Boolean = prefs(context).getBoolean(VOLUTA, false)

    fun segnaVoluta(context: Context, voluta: Boolean) {
        prefs(context).edit().putBoolean(VOLUTA, voluta).apply()
    }

    /** L'indirizzo nuovo del distributore: la Casa non lo sa ancora. */
    fun nuovoIndirizzo(context: Context, url: String) {
        prefs(context).edit().putString(INDIRIZZO, url).putBoolean(INVIATO, false).apply()
    }

    fun dimentica(context: Context) {
        prefs(context).edit().remove(INDIRIZZO).remove(INVIATO).apply()
    }

    /** L'indirizzo da mandare alla Casa, se c'è e non l'ha ancora. */
    fun daInviare(context: Context): String? {
        val p = prefs(context)
        if (!p.getBoolean(VOLUTA, false) || p.getBoolean(INVIATO, false)) return null
        return p.getString(INDIRIZZO, null)
    }

    fun inviato(context: Context, url: String) {
        val p = prefs(context)
        if (p.getString(INDIRIZZO, null) == url) p.edit().putBoolean(INVIATO, true).apply()
    }

    fun puoMostrare(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** «C'è un messaggio nuovo», senza dire di chi né che cosa: è tutto ciò che la sveglia sa. */
    fun mostra(context: Context) {
        if (!puoMostrare(context)) return
        val gestore = context.getSystemService(NotificationManager::class.java)
        if (gestore.getNotificationChannel(CANALE) == null) {
            gestore.createNotificationChannel(
                NotificationChannel(CANALE, Frasi.t("app_sveglia.canale"), NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val apri = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notifica = NotificationCompat.Builder(context, CANALE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ESTIA")
            .setContentText(Frasi.t("app_sveglia.nuovo"))
            .setContentIntent(apri)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICA, notifica)
        } catch (_: SecurityException) {
            // Il permesso è stato tolto nel frattempo.
        }
    }
}
