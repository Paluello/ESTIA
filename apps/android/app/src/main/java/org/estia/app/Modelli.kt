// Le forme dell'API dei membri che l'app legge, prese da
// `packages/contracts/src/index.ts` con i loro nomi di campo. Si tiene solo
// ciò che le schermate usano: il resto lo scarta `ignoreUnknownKeys`.

package org.estia.app

import kotlinx.serialization.Serializable

@Serializable
data class Utente(
    val id: String,
    val username: String,
    val displayName: String,
    val role: String? = null,
    /** La foto del profilo (ADR 0055), se c'è. */
    val avatarId: String? = null,
)

@Serializable
data class Autore(val id: String, val username: String, val displayName: String, val avatarId: String? = null)

/** Un'immagine come la mostra il feed, con le misure per riservarle lo spazio. */
@Serializable
data class ImmaginePost(
    val id: String,
    val width: Int,
    val height: Int,
    val thumbWidth: Int = 0,
    val thumbHeight: Int = 0,
    val altText: String = "",
)

/** Un post che arriva da un'altra Casa (ADR 0023). */
@Serializable
data class OrigineRemota(
    val instanceKey: String,
    val istanza: String = "",
    val immagini: Int = 0,
    val cuoriDisponibili: Boolean = false,
)

@Serializable
data class Post(
    val id: String,
    val author: Autore,
    val body: String,
    val scope: String = "local",
    val createdAt: String,
    val editedAt: String? = null,
    val hidden: Boolean = false,
    val likeCount: Int = 0,
    val liked: Boolean = false,
    val commentCount: Int = 0,
    val canDelete: Boolean = false,
    val canModerate: Boolean = false,
    val images: List<ImmaginePost> = emptyList(),
    val remoto: OrigineRemota? = null,
)

@Serializable
data class CasaMancante(val instanceKey: String, val istanza: String = "")

@Serializable
data class PaginaBacheca(
    val posts: List<Post>,
    val nextCursor: String? = null,
    val mancanti: List<CasaMancante> = emptyList(),
)

@Serializable
data class FonteRemota(val instanceKey: String, val istanza: String = "", val count: Int = 0)

@Serializable
data class FonteLocale(val name: String = "", val count: Int = 0)

@Serializable
data class FontiBacheca(val local: FonteLocale = FonteLocale(), val remotes: List<FonteRemota> = emptyList())

@Serializable
data class MiPiace(val likeCount: Int, val liked: Boolean)

@Serializable
data class Commento(
    val id: String,
    val postId: String = "",
    val parentId: String? = null,
    val author: Autore,
    val body: String,
    val createdAt: String,
    val editedAt: String? = null,
    val hidden: Boolean = false,
    val deleted: Boolean = false,
    val likeCount: Int = 0,
    val liked: Boolean = false,
    val canDelete: Boolean = false,
)

@Serializable
data class Commenti(val comments: List<Commento>)

/** La risposta a un caricamento: i byte stanno dietro una rotta autenticata (ADR 0012). */
@Serializable
data class MediaCaricato(val id: String, val width: Int, val height: Int)

/** Se la Casa sveglia i telefoni, e se questo ha la sua sveglia (ADR 0048). */
@Serializable
data class StatoSveglia(val attiva: Boolean = false, val inoltro: Boolean = false, val mia: SvegliaMia? = null)

@Serializable
data class SvegliaMia(val tipo: String)

/** La risposta a `PUT /api/v1/profile/avatar` (ADR 0055). */
@Serializable
data class AvatarMesso(val avatarId: String)

/** Il proprio profilo, con le scelte: fin dove arriva e chi può seguire. */
@Serializable
data class ProfiloMio(
    val username: String,
    val displayName: String,
    val bio: String = "",
    val presence: String = "non_presente",
    val openFollows: Boolean = false,
    val avatarId: String? = null,
)

@Serializable
data class CasaDiPersona(val instanceKey: String, val istanza: String = "")

/** Una persona, come la vede chi apre il suo profilo (`PersonView`). */
@Serializable
data class PaginaPersona(
    val username: String,
    val displayName: String,
    val bio: String = "",
    val createdAt: String = "",
    val followerCount: Int = 0,
    val followingCount: Int = 0,
    val relazione: String = "nessuna",
    val presence: String? = null,
    val openFollows: Boolean? = null,
    val pubblico: Boolean? = null,
    val remoto: CasaDiPersona? = null,
    val leggibile: Boolean? = null,
    /** La stretta di mano con chi guarda (ADR 0053). Assente sul proprio profilo. */
    val stretta: Stretta? = null,
    val avatarId: String? = null,
)

/**
 * La stretta di mano (`StrettaView`): `nessuna`, `possibile` (vi seguite, o
 * abitate la stessa Casa), `tesa` (l'ho tesa io), `ricevuta` (l'ha tesa lui),
 * `stretta`. `base` vuol dire stessa Casa: la mano è già stretta.
 */
@Serializable
data class Stretta(
    val stato: String = "nessuna",
    val base: Boolean = false,
    val il: String? = null,
    val diPersona: Boolean = false,
)

@Serializable
data class TrovatoRemoto(val username: String, val displayName: String, val instanceKey: String, val tramite: String = "")

@Serializable
data class RisultatiRicerca(
    val locali: List<ProfiloMio> = emptyList(),
    val remoti: List<TrovatoRemoto> = emptyList(),
    /**
     * Solo in Rete: quante Case collegate sono state chieste e quali non hanno
     * risposto, per dire perché non si trova nessuno. Le Case più vecchie non
     * lo mandano.
     */
    val rete: EsitoRete? = null,
)

@Serializable
data class EsitoRete(val collegate: Int = 0, val senzaRisposta: List<String> = emptyList())

@Serializable
data class Seguace(val id: String, val username: String, val instanceKey: String, val state: String, val createdAt: String = "")

@Serializable
data class Seguito(
    val id: String,
    val username: String,
    val instanceKey: String,
    val state: String,
    val createdAt: String = "",
    val leggibile: Boolean = true,
)

@Serializable
data class Relazioni(val followers: List<Seguace> = emptyList(), val following: List<Seguito> = emptyList())

@Serializable
data class IstanzaCollegata(
    val declaredName: String = "",
    /** La chiave della Casa, come la portano le sue persone. Manca nelle Case di prima del 2/12/2026. */
    val instanceKey: String? = null,
)

@Serializable
data class IstanzeCollegate(val instances: List<IstanzaCollegata> = emptyList())

@Serializable
data class IstanzaPubblica(
    val name: String? = null,
    val description: String? = null,
    /** La chiave pubblica della Casa: da qui viene la piastrella. */
    val publicKey: String? = null,
    val memberCount: Int = 0,
)

/** Chi abita la Casa, con il ruolo (`GET /api/v1/casa/persone`). */
@Serializable
data class PersonaDiCasa(
    val username: String,
    val displayName: String,
    val role: String,
    val avatarId: String? = null,
) {
    val amministra: Boolean get() = role == "instance_admin"
    val modera: Boolean get() = role == "instance_moderator"
}

@Serializable
data class PersoneDiCasa(val persone: List<PersonaDiCasa> = emptyList())

/** Un invito appena creato: il link da mandare e, a rete accesa, il QR per l'app. */
@Serializable
data class InvitoCreato(val code: String, val joinUrl: String, val qr: String? = null)

@Serializable
data class AttoreNotifica(val username: String, val displayName: String, val istanza: CasaMancante? = null)

@Serializable
data class OggettoNotifica(
    val postId: String,
    val commentId: String? = null,
    val anteprima: String = "",
    val risposta: String? = null,
)

/** Una voce dell'attività (`NotificaView`). */
@Serializable
data class Notifica(
    val id: String,
    val tipo: String,
    val quando: String,
    val attori: List<AttoreNotifica> = emptyList(),
    val altri: Int = 0,
    val oggetto: OggettoNotifica? = null,
    val followerId: String? = null,
    val nuova: Boolean = false,
)

@Serializable
data class PaginaNotifiche(
    val notifiche: List<Notifica> = emptyList(),
    val nuove: Int = 0,
    val altrove: Int = 0,
    val nextCursor: String? = null,
)

@Serializable
data class NotificheNuove(val nuove: Int = 0, val istanza: Int = 0, val rete: Int = 0)

/** Chi ha aperto un invito e chiede di entrare: entra solo con il sì di chi amministra. */
@Serializable
data class RichiestaIngresso(
    val id: String,
    val username: String,
    val displayName: String,
    val message: String = "",
    val createdAt: String = "",
)

@Serializable
data class RichiesteIngresso(val requests: List<RichiestaIngresso> = emptyList())

/** Un accesso con la password che aspetta il sì (ADR 0054). */
@Serializable
data class AccessoInAttesa(
    val id: String,
    val etichetta: String,
    val creatoIl: String,
    val scadeIl: String,
    val scelte: List<Int>,
)

@Serializable
data class ElencoAccessi(val accessi: List<AccessoInAttesa>)

/** Il numero di un dispositivo già dentro che aspetta il sì. */
@Serializable
data class AttesaDelNumero(
    val numero: Int,
    val scadeIl: String,
    val dispositivi: List<String>,
    val recupero: Boolean,
)

/** Se la password è provvisoria, e se per cambiarla serve quella attuale (ADR 0058). */
@Serializable
data class StatoPassword(val provvisoria: Boolean, val serveAttuale: Boolean)

/** Se l'account ha un codice di recupero. */
@Serializable
data class StatoRecupero(val impostata: Boolean, val creataIl: String? = null)

/** Il QR della Casa senza codice (ADR 0054). */
@Serializable
data class QrDellaCasa(val casa: String, val ticket: String? = null, val qr: String)
