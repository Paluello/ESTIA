// Le forme dell'API dei membri che l'app legge, prese da
// `packages/contracts/src/index.ts` con i loro nomi di campo. Si tiene solo
// ciò che le schermate usano: il resto lo scarta `ignoreUnknownKeys`.

package org.estia.app

import kotlinx.serialization.Serializable

@Serializable
data class Utente(val id: String, val username: String, val displayName: String)

@Serializable
data class Autore(val id: String, val username: String, val displayName: String)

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

/** Il proprio profilo, con le scelte: fin dove arriva e chi può seguire. */
@Serializable
data class ProfiloMio(
    val username: String,
    val displayName: String,
    val bio: String = "",
    val presence: String = "non_presente",
    val openFollows: Boolean = false,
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
)

@Serializable
data class TrovatoRemoto(val username: String, val displayName: String, val instanceKey: String, val tramite: String = "")

@Serializable
data class RisultatiRicerca(val locali: List<ProfiloMio> = emptyList(), val remoti: List<TrovatoRemoto> = emptyList())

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
data class IstanzaCollegata(val declaredName: String = "")

@Serializable
data class IstanzeCollegate(val instances: List<IstanzaCollegata> = emptyList())

@Serializable
data class IstanzaPubblica(val name: String? = null, val memberCount: Int = 0)
