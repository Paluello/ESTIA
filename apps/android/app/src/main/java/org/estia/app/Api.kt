// Le rotte sociali dell'API dei membri, una per gesto, come `apps/web/src/api.ts`:
// la bacheca nelle due lenti, cuori, commenti, profili, ricerca e follow.
// Tutte passano dal filo (`Casa.chiedi`), mai da un indirizzo HTTP.

package org.estia.app

import android.net.Uri
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private fun e(testo: String): String = Uri.encode(testo)

private fun query(vararg coppie: Pair<String, String?>): String =
    coppie.filter { it.second != null }.joinToString("&", prefix = "?") { (k, v) -> "$k=${e(v!!)}" }

/** Il prefisso di un post o di una persona di un'altra Casa. */
private fun remota(instanceKey: String, username: String) = "/api/v1/remote/${e(instanceKey)}/${e(username)}"

suspend fun Casa.bacheca(feed: String, cursor: String? = null, source: String? = null, instanceKey: String? = null): PaginaBacheca =
    chiedi(
        PaginaBacheca.serializer(),
        "GET",
        "/api/v1/posts" + query("feed" to feed, "cursor" to cursor, "source" to source, "instanceKey" to instanceKey),
    )

suspend fun Casa.fontiBacheca(feed: String): FontiBacheca =
    chiedi(FontiBacheca.serializer(), "GET", "/api/v1/posts/sources" + query("feed" to feed))

/** Il cuore di un post, di casa o di un'altra Casa (ADR 0025). */
suspend fun Casa.cuore(post: Post, si: Boolean): MiPiace {
    val metodo = if (si) "PUT" else "DELETE"
    val remoto = post.remoto
    return if (remoto == null) {
        chiedi(MiPiace.serializer(), metodo, "/api/v1/posts/${e(post.id)}/like")
    } else {
        chiedi(MiPiace.serializer(), metodo, "${remota(remoto.instanceKey, post.author.username)}/posts/${e(post.id)}/cuore")
    }
}

suspend fun Casa.commentiDi(post: Post): List<Commento> {
    val remoto = post.remoto
    val percorso = if (remoto == null) {
        "/api/v1/posts/${e(post.id)}/comments"
    } else {
        "${remota(remoto.instanceKey, post.author.username)}/posts/${e(post.id)}/comments"
    }
    return chiedi(Commenti.serializer(), "GET", percorso).comments
}

suspend fun Casa.commenta(post: Post, testo: String, risponde: String?): Commento {
    val remoto = post.remoto
    val percorso = if (remoto == null) {
        "/api/v1/posts/${e(post.id)}/comments"
    } else {
        "${remota(remoto.instanceKey, post.author.username)}/posts/${e(post.id)}/comments"
    }
    val corpo = buildJsonObject {
        put("body", testo)
        if (risponde != null) put("parentId", risponde)
    }
    return chiedi(Commento.serializer(), "POST", percorso, corpo)
}

suspend fun Casa.eliminaCommento(id: String) = fai("DELETE", "/api/v1/comments/${e(id)}")

/** Un'immagine già caricata, reclamata dal post che si scrive. */
data class MediaDelPost(val id: String, val descrizione: String)

suspend fun Casa.pubblica(testo: String, scope: String, media: List<MediaDelPost>): Post {
    val corpo = buildJsonObject {
        put("body", testo)
        put("scope", scope)
        if (media.isNotEmpty()) {
            putJsonArray("media") {
                for (m in media) {
                    add(
                        buildJsonObject {
                            put("id", m.id)
                            if (m.descrizione.isNotBlank()) put("altText", m.descrizione.trim())
                        },
                    )
                }
            }
        }
    }
    return chiedi(Post.serializer(), "POST", "/api/v1/posts", corpo)
}

suspend fun Casa.eliminaPost(id: String) = fai("DELETE", "/api/v1/posts/${e(id)}")

suspend fun Casa.persona(username: String, instanceKey: String?): PaginaPersona =
    if (instanceKey == null) {
        chiedi(PaginaPersona.serializer(), "GET", "/api/v1/profiles/${e(username)}")
    } else {
        chiedi(PaginaPersona.serializer(), "GET", remota(instanceKey, username))
    }

suspend fun Casa.postDi(username: String, instanceKey: String?, feed: String, cursor: String? = null): PaginaBacheca =
    if (instanceKey == null) {
        chiedi(PaginaBacheca.serializer(), "GET", "/api/v1/profiles/${e(username)}/posts" + query("feed" to feed, "cursor" to cursor))
    } else {
        chiedi(
            PaginaBacheca.serializer(),
            "GET",
            "${remota(instanceKey, username)}/posts" + if (cursor == null) "" else query("cursor" to cursor),
        )
    }

suspend fun Casa.cercaPersone(termine: String, ambito: String): RisultatiRicerca =
    chiedi(RisultatiRicerca.serializer(), "GET", "/api/v1/profiles" + query("q" to termine, "ambito" to ambito))

suspend fun Casa.istanzeCollegate(): List<IstanzaCollegata> =
    chiedi(IstanzeCollegate.serializer(), "GET", "/api/v1/instances").instances

suspend fun Casa.relazioni(): Relazioni = chiedi(Relazioni.serializer(), "GET", "/api/v1/profile/follows")

/** `instanceKey` è «locale» per un vicino di casa. */
suspend fun Casa.segui(instanceKey: String, username: String) =
    fai(
        "POST",
        "/api/v1/profile/follows",
        buildJsonObject {
            put("instanceKey", instanceKey)
            put("username", username)
        },
    )

/** Tende la mano (ADR 0053). `instanceKey` è «locale» per un vicino di casa. */
suspend fun Casa.tendiLaMano(instanceKey: String, username: String): Stretta =
    chiedi(
        Stretta.serializer(),
        "POST",
        "/api/v1/strette",
        buildJsonObject {
            put("instanceKey", instanceKey)
            put("username", username)
        },
    )

/** Ritira la mano: scioglie la stretta, o ritira una mano ancora tesa. */
suspend fun Casa.sciogliLaStretta(instanceKey: String, username: String): Stretta =
    chiedi(
        Stretta.serializer(),
        "POST",
        "/api/v1/strette/sciogli",
        buildJsonObject {
            put("instanceKey", instanceKey)
            put("username", username)
        },
    )

suspend fun Casa.smettiDiSeguire(id: String) = fai("DELETE", "/api/v1/profile/follows/${e(id)}")

suspend fun Casa.accettaSeguace(id: String) = fai("POST", "/api/v1/profile/followers/${e(id)}/accetta")

suspend fun Casa.togliSeguace(id: String) = fai("DELETE", "/api/v1/profile/followers/${e(id)}")

suspend fun Casa.mioProfilo(): ProfiloMio = chiedi(ProfiloMio.serializer(), "GET", "/api/v1/profile")

/** La sveglia di questo telefono (ADR 0048). */
suspend fun Casa.statoSveglia(): StatoSveglia = chiedi(StatoSveglia.serializer(), "GET", "/api/v1/dispositivi/sveglia")

suspend fun Casa.registraSveglia(url: String) = fai(
    "PUT",
    "/api/v1/dispositivi/sveglia",
    buildJsonObject {
        put("tipo", "unifiedpush")
        put("destinazione", url)
    },
)

suspend fun Casa.togliSveglia() = fai("DELETE", "/api/v1/dispositivi/sveglia")

/** La foto del profilo (ADR 0055): un'immagine appena caricata con `caricaImmagine`. */
suspend fun Casa.mettiFoto(mediaId: String): String =
    chiedi(AvatarMesso.serializer(), "PUT", "/api/v1/profile/avatar", buildJsonObject { put("mediaId", mediaId) })
        .avatarId

suspend fun Casa.togliFoto() = fai("DELETE", "/api/v1/profile/avatar")

suspend fun Casa.salvaProfilo(nome: String, bio: String, presence: String, openFollows: Boolean): ProfiloMio =
    chiedi(
        ProfiloMio.serializer(),
        "PUT",
        "/api/v1/profile",
        buildJsonObject {
            put("displayName", nome)
            put("bio", bio)
            put("presence", presence)
            put("openFollows", openFollows)
        },
    )

/** Chi abita la Casa, con il ruolo: per dire a chi chiedere ciò che solo chi amministra può fare. */
suspend fun Casa.personeDiCasa(): List<PersonaDiCasa> =
    chiedi(PersoneDiCasa.serializer(), "GET", "/api/v1/casa/persone").persone

/** Un post di questa Casa di cui si sa solo l'id, da una notifica. */
suspend fun Casa.postDaId(id: String): Post = chiedi(Post.serializer(), "GET", "/api/v1/posts/${e(id)}")

suspend fun Casa.notifiche(ambito: String, filtro: String, cursor: String? = null): PaginaNotifiche =
    chiedi(
        PaginaNotifiche.serializer(),
        "GET",
        "/api/v1/notifiche" + query("lente" to ambito, "filtro" to filtro, "cursor" to cursor),
    )

suspend fun Casa.notificheNuove(): NotificheNuove = chiedi(NotificheNuove.serializer(), "GET", "/api/v1/notifiche/nuove")

suspend fun Casa.segnaViste(ambito: String) =
    fai("POST", "/api/v1/notifiche/viste", buildJsonObject { put("lente", ambito) })

/** Un invito per una persona, valido una settimana. Solo per chi amministra. */
suspend fun Casa.creaInvito(): InvitoCreato =
    chiedi(
        InvitoCreato.serializer(),
        "POST",
        "/api/v1/admin/invites",
        buildJsonObject {
            put("maxUses", 1)
            put("expiresInHours", 168)
        },
    )

suspend fun Casa.richiesteIngresso(): List<RichiestaIngresso> =
    chiedi(RichiesteIngresso.serializer(), "GET", "/api/v1/admin/join-requests?status=pending").requests

suspend fun Casa.decidiIngresso(id: String, si: Boolean) =
    fai("POST", "/api/v1/admin/join-requests/${e(id)}/${if (si) "approve" else "reject"}")
