//! La rete del Dispositivo: un endpoint iroh con la chiave custodita nella
//! cassaforte, che parla **solo con la propria Casa** (ADR 0044 §1, §4).
//!
//! Due ALPN, due momenti:
//!
//! - `estia/ingresso/1`, una volta sola: la chiave nuova presenta il codice
//!   monouso del QR, e se la Casa lo accetta la chiave diventa del membro;
//! - `estia/dispositivo/1`, sempre dopo: ogni richiesta dell'API dei membri è
//!   uno stream della stessa connessione ([`crate::filo`]).

use std::{
    collections::BTreeMap,
    sync::atomic::{AtomicU32, AtomicU64, Ordering},
    time::{Duration, Instant},
};

use anyhow::{anyhow, bail, Context, Result};
use iroh::{
    endpoint::{presets, Connection, RecvStream},
    Endpoint, EndpointAddr, EndpointId, SecretKey, TransportAddr,
};
use iroh_tickets::endpoint::EndpointTicket;
use serde::{Deserialize, Serialize};
use tokio::sync::Mutex;

use crate::filo::{
    incornicia, scomponi, CollegamentoIngresso, IntestazioneRichiesta, IntestazioneRisposta,
    ALPN_DISPOSITIVO, ALPN_INGRESSO, TETTO_CORPO_RICHIESTA, TETTO_CORPO_RISPOSTA,
    TETTO_INTESTAZIONE,
};

/// Quanto si aspetta la Casa prima di dire che non risponde. Nessuna domanda
/// senza tetto di tempo (ADR 0041).
pub const ATTESA_COLLEGAMENTO: Duration = Duration::from_secs(30);
pub const ATTESA_RISPOSTA: Duration = Duration::from_secs(60);
/// Quanto si aspetta che la connessione già aperta accetti uno stream nuovo.
pub const ATTESA_STREAM: Duration = Duration::from_secs(15);
/// Dopo un collegamento fallito, per quanto le domande che aspettavano in
/// fila si sentono dire subito che la Casa non risponde, invece di provare
/// ciascuna per [`ATTESA_COLLEGAMENTO`]: con la Casa spenta l'app non resta
/// minuti a caricare.
pub const PAUSA_DOPO_GUASTO: Duration = Duration::from_secs(10);

/// Appena mandata una domanda, da una connessione viva torna subito almeno la
/// conferma di QUIC, anche se la Casa ci pensa a lungo. Se in questo tempo non
/// arriva **nessun** pacchetto, la connessione è morta: è il caso del telefono
/// passato dal Wi-Fi ai dati.
pub const SILENZIO_DOPO_LA_DOMANDA: Duration = Duration::from_secs(5);
/// Dopo la prima conferma iroh si fa sentire ogni cinque secondi: tre battiti
/// persi di fila e la connessione è morta.
pub const SILENZIO_NELL_ATTESA: Duration = Duration::from_secs(15);
/// Quanto si aspetta prima di rifare una lettura che la Casa ha rifiutato
/// perché le domande erano troppe.
const PAUSA_SE_PIENA: Duration = Duration::from_secs(2);

/// Com'è adesso il collegamento con la Casa, per la Diagnostica.
#[derive(uniffi::Record, Debug, Clone, PartialEq, Eq)]
pub struct StatoCollegamento {
    /// Senza passare da un relay.
    pub diretto: bool,
    /// Il relay da cui si passa, quando non è diretto.
    pub relay: Option<String>,
    /// Andata e ritorno sulla strada scelta, in millisecondi.
    pub ritardo_ms: u32,
    /// Quanto è costato l'ultimo collegamento, in millisecondi.
    pub collegamento_ms: u32,
    /// Quanto ha impiegato l'ultima risposta, attese lunghe escluse.
    pub risposta_ms: u32,
}

fn millisecondi(d: Duration) -> u32 {
    u32::try_from(d.as_millis()).unwrap_or(u32::MAX)
}

/// Finisce quando la connessione tace: vedi [`SILENZIO_DOPO_LA_DOMANDA`].
async fn silenzio(connessione: &Connection) {
    let mut ricevuti = connessione.stats().udp_rx.datagrams;
    let mut sentito = Instant::now();
    let mut soglia = SILENZIO_DOPO_LA_DOMANDA;
    loop {
        tokio::time::sleep(Duration::from_millis(250)).await;
        let adesso = connessione.stats().udp_rx.datagrams;
        if adesso != ricevuti {
            ricevuti = adesso;
            sentito = Instant::now();
            soglia = SILENZIO_NELL_ATTESA;
        } else if sentito.elapsed() >= soglia {
            return;
        }
    }
}

/// Com'è finita una domanda già partita.
enum Finita {
    Risposta(Risposta),
    /// Una lettura su una connessione morta: si può rifare.
    Muta,
}

/// La Casa di questo dispositivo, come la si ricorda fra un avvio e l'altro.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Casa {
    /// La chiave pubblica della Casa.
    pub chiave: String,
    /// Il ticket, quando la Casa è in rete locale senza scoperta.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub ticket: Option<String>,
}

impl Casa {
    pub fn indirizzo(&self) -> Result<EndpointAddr> {
        if let Some(ticket) = &self.ticket {
            let ticket: EndpointTicket = ticket.parse().context("ticket della Casa illeggibile")?;
            let indirizzo = ticket.endpoint_addr().clone();
            if indirizzo.id.to_string() != self.chiave {
                bail!("il ticket non è della Casa che il QR dichiara");
            }
            return Ok(indirizzo);
        }
        let id: EndpointId = self
            .chiave
            .parse()
            .context("chiave della Casa illeggibile")?;
        Ok(EndpointAddr::new(id))
    }
}

/// Una risposta della Casa, com'è arrivata dal filo.
#[derive(Debug, Clone, Serialize)]
pub struct Risposta {
    pub stato: u16,
    pub intestazioni: BTreeMap<String, String>,
    pub corpo: Vec<u8>,
}

/// Che cosa ha risposto la Casa a una domanda con invito valido.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum EsitoRichiesta {
    /// La richiesta aspetta l'amministratore: il suo id.
    Inviata(String),
    /// L'invito vale, la richiesta no: il codice, come dalla rotta HTTP.
    Rifiutata(String),
}

pub struct Rete {
    endpoint: Endpoint,
    /// La connessione aperta e la Casa a cui va: si riusa solo per quella.
    connessione: Mutex<Option<(Casa, Connection)>>,
    /// Cresce a ogni [`Rete::chiudi`]: le domande che erano in fila prima
    /// finiscono subito invece di bussare a una Casa dimenticata.
    generazione: AtomicU64,
    /// L'ultimo collegamento fallito, per [`PAUSA_DOPO_GUASTO`].
    fallito: std::sync::Mutex<Option<(Casa, Instant)>>,
    /// Per la Diagnostica: quanto sono durati l'ultimo collegamento e
    /// l'ultima risposta, in millisecondi.
    collegamento_ms: AtomicU32,
    risposta_ms: AtomicU32,
}

impl Rete {
    /// Apre l'endpoint con la chiave di rete del dispositivo. Nessun ALPN in
    /// ascolto: il dispositivo bussa, non riceve.
    pub async fn apri(chiave: SecretKey) -> Result<Self> {
        let endpoint = Endpoint::builder(presets::N0)
            .secret_key(chiave)
            .proxy_from_env()
            .bind()
            .await
            .context("l'endpoint non si apre")?;
        Ok(Self {
            endpoint,
            connessione: Mutex::new(None),
            generazione: AtomicU64::new(0),
            fallito: std::sync::Mutex::new(None),
            collegamento_ms: AtomicU32::new(0),
            risposta_ms: AtomicU32::new(0),
        })
    }

    pub fn chiave_pubblica(&self) -> String {
        self.endpoint.id().to_string()
    }

    async fn collega(&self, casa: &Casa, alpn: &[u8]) -> Result<Connection> {
        tokio::time::timeout(
            ATTESA_COLLEGAMENTO,
            self.endpoint.connect(casa.indirizzo()?, alpn),
        )
        .await
        .map_err(|_| anyhow!("la Casa non risponde"))?
        .context("collegamento alla Casa fallito")
    }

    /// L'ingresso: presenta il codice del QR. Ritorna l'utente come la Casa lo
    /// descrive, oppure un errore che non distingue i motivi, perché la Casa
    /// non li dice (chiude senza rispondere).
    pub async fn entra(
        &self,
        collegamento: &CollegamentoIngresso,
        etichetta: &str,
    ) -> Result<(Casa, serde_json::Value)> {
        let casa = Casa {
            chiave: collegamento.casa.clone(),
            ticket: collegamento.ticket.clone(),
        };
        let connessione = self.collega(&casa, ALPN_INGRESSO).await?;
        let (mut invio, mut ricezione) = connessione.open_bi().await.context("stream rifiutato")?;
        let domanda = serde_json::json!({
            "codice": collegamento.codice,
            "etichetta": etichetta,
            // Questa app sa mostrare il numero e aspettare (ADR 0054). Una
            // Casa di prima ignora il campo e fa entrare subito.
            "attesa": true,
        });
        invio.write_all(&serde_json::to_vec(&domanda)?).await?;
        invio.finish()?;
        let grezzo =
            tokio::time::timeout(ATTESA_RISPOSTA, ricezione.read_to_end(TETTO_INTESTAZIONE))
                .await
                .map_err(|_| anyhow!("la Casa non ha risposto"))?
                .map_err(|_| anyhow!("codice non accettato"))?;
        connessione.close(0u32.into(), b"");
        let risposta: serde_json::Value =
            serde_json::from_slice(&grezzo).map_err(|_| anyhow!("codice non accettato"))?;
        match risposta.get("esito").and_then(|e| e.as_str()) {
            Some("ammesso" | "in_attesa") => Ok((casa, risposta)),
            _ => bail!("codice non accettato"),
        }
    }

    /// La domanda con invito di chi non è ancora membro, sullo stesso ALPN
    /// dell'ingresso. Un invito che non vale chiude senza rispondere: è
    /// `invito non accettato`, come il codice sbagliato.
    pub async fn chiedi_con_invito(
        &self,
        collegamento: &CollegamentoIngresso,
        invito: serde_json::Value,
        etichetta: &str,
    ) -> Result<(Casa, EsitoRichiesta)> {
        let casa = Casa {
            chiave: collegamento.casa.clone(),
            ticket: collegamento.ticket.clone(),
        };
        let connessione = self.collega(&casa, ALPN_INGRESSO).await?;
        let (mut invio, mut ricezione) = connessione.open_bi().await.context("stream rifiutato")?;
        let domanda = serde_json::json!({ "invito": invito, "etichetta": etichetta });
        invio.write_all(&serde_json::to_vec(&domanda)?).await?;
        invio.finish()?;
        let grezzo =
            tokio::time::timeout(ATTESA_RISPOSTA, ricezione.read_to_end(TETTO_INTESTAZIONE))
                .await
                .map_err(|_| anyhow!("la Casa non ha risposto"))?
                .map_err(|_| anyhow!("invito non accettato"))?;
        connessione.close(0u32.into(), b"");
        let risposta: serde_json::Value =
            serde_json::from_slice(&grezzo).map_err(|_| anyhow!("invito non accettato"))?;
        let testo = |campo: &str| {
            risposta
                .get(campo)
                .and_then(|v| v.as_str())
                .map(str::to_string)
        };
        let esito = match (
            testo("esito").as_deref(),
            testo("richiestaId"),
            testo("codice"),
        ) {
            (Some("richiesta"), Some(id), _) => EsitoRichiesta::Inviata(id),
            (Some("rifiutata"), _, Some(codice)) => EsitoRichiesta::Rifiutata(codice),
            _ => bail!("invito non accettato"),
        };
        Ok((casa, esito))
    }

    /// «Ho già un account» (ADR 0054): nome e password su `estia/ingresso/1`.
    /// La risposta è quella della Casa, in JSON: `in_attesa`, `ammesso` o
    /// `rifiutata`. Il silenzio è il tetto dei tentativi.
    pub async fn accedi(
        &self,
        casa: &Casa,
        accedi: serde_json::Value,
        etichetta: &str,
    ) -> Result<serde_json::Value> {
        let connessione = self.collega(casa, ALPN_INGRESSO).await?;
        let (mut invio, mut ricezione) = connessione.open_bi().await.context("stream rifiutato")?;
        let domanda = serde_json::json!({ "accedi": accedi, "etichetta": etichetta });
        invio.write_all(&serde_json::to_vec(&domanda)?).await?;
        invio.finish()?;
        let grezzo =
            tokio::time::timeout(ATTESA_RISPOSTA, ricezione.read_to_end(TETTO_INTESTAZIONE))
                .await
                .map_err(|_| anyhow!("la Casa non ha risposto"))?
                .map_err(|_| anyhow!("accesso non accettato"))?;
        connessione.close(0u32.into(), b"");
        serde_json::from_slice(&grezzo).map_err(|_| anyhow!("accesso non accettato"))
    }

    /// Il telefono è passato da una rete a un'altra, o l'app è tornata in
    /// primo piano. iroh su Android non se ne accorge da solo e va avvisato;
    /// e un collegamento fallito sulla rete di prima non dice niente di quella
    /// di adesso.
    pub async fn rete_cambiata(&self) {
        *self.fallito.lock().unwrap() = None;
        self.endpoint.network_change().await;
    }

    /// Com'è il collegamento adesso. `None` se non ce n'è uno aperto.
    pub fn stato(&self) -> Option<StatoCollegamento> {
        // Se qualcuno si sta collegando non lo si aspetta: per ora non c'è.
        let guardia = self.connessione.try_lock().ok()?;
        let (_, connessione) = guardia.as_ref()?;
        if connessione.close_reason().is_some() {
            return None;
        }
        let strade = connessione.paths();
        let scelta = strade.iter().find(|s| s.is_selected())?;
        Some(StatoCollegamento {
            diretto: !scelta.is_relay(),
            relay: match scelta.remote_addr() {
                TransportAddr::Relay(url) => Some(url.to_string()),
                _ => None,
            },
            ritardo_ms: millisecondi(scelta.rtt()),
            collegamento_ms: self.collegamento_ms.load(Ordering::Relaxed),
            risposta_ms: self.risposta_ms.load(Ordering::Relaxed),
        })
    }

    /// Una richiesta dell'API dei membri. Riusa la connessione; se è caduta ne
    /// apre una nuova e riprova **una volta**, e solo se la richiesta non era
    /// partita (altrimenti un POST si farebbe due volte). Una lettura invece
    /// si può sempre rifare: se la connessione muore mentre aspetta, o la Casa
    /// dice «troppe richieste», si riprova una volta.
    pub async fn chiedi(
        &self,
        casa: &Casa,
        intestazione: IntestazioneRichiesta,
        corpo: Vec<u8>,
    ) -> Result<Risposta> {
        if corpo.len() > TETTO_CORPO_RICHIESTA {
            bail!("corpo oltre il tetto di {TETTO_CORPO_RICHIESTA} byte");
        }
        let cornice = incornicia(&intestazione)?;
        let lettura = intestazione.metodo == "GET";
        // L'attesa lunga delle novità dura quanto deve: non è un tempo di
        // risposta da mostrare.
        let attesa_lunga = intestazione
            .percorso
            .starts_with("/api/v1/conversazioni/novita");

        for tentativo in 0..2 {
            let ultima = tentativo == 1;
            let (connessione, ricezione, partita) = self.manda(casa, &cornice, &corpo).await?;
            match Self::aspetta(&connessione, ricezione, lettura && !ultima).await? {
                Finita::Risposta(r) if r.stato == 429 && lettura && !ultima => {
                    tokio::time::sleep(PAUSA_SE_PIENA).await;
                }
                Finita::Risposta(r) => {
                    if !attesa_lunga {
                        self.risposta_ms
                            .store(millisecondi(partita.elapsed()), Ordering::Relaxed);
                    }
                    return Ok(r);
                }
                Finita::Muta => self.lascia(&connessione).await,
            }
        }
        bail!("la Casa non risponde")
    }

    /// Smette di usare una connessione morta per le domande nuove, **senza
    /// chiuderla**: un messaggio che ci sta sopra può ancora farcela se la rete
    /// torna, e si chiude da sola quando nessuno la tiene più.
    async fn lascia(&self, morta: &Connection) {
        let mut guardia = self.connessione.lock().await;
        if guardia
            .as_ref()
            .is_some_and(|(_, c)| c.stable_id() == morta.stable_id())
        {
            *guardia = None;
        }
    }

    /// Apre lo stream e manda la richiesta, su una connessione buona.
    async fn manda(
        &self,
        casa: &Casa,
        cornice: &[u8],
        corpo: &[u8],
    ) -> Result<(Connection, RecvStream, Instant)> {
        let generazione = self.generazione.load(Ordering::SeqCst);
        let mut guardia = self.connessione.lock().await;
        if self.generazione.load(Ordering::SeqCst) != generazione {
            bail!("la Casa è stata dimenticata");
        }
        for tentativo in 0..2 {
            let connessione = match guardia.as_ref() {
                Some((di, c)) if di == casa && c.close_reason().is_none() => c.clone(),
                _ => {
                    if let Some(c) = guardia.take() {
                        c.1.close(0u32.into(), b"");
                    }
                    let appena = matches!(
                        self.fallito.lock().unwrap().as_ref(),
                        Some((di, quando)) if di == casa && quando.elapsed() < PAUSA_DOPO_GUASTO
                    );
                    if appena {
                        bail!("la Casa non risponde");
                    }
                    let inizio = Instant::now();
                    let c = match self.collega(casa, ALPN_DISPOSITIVO).await {
                        Ok(c) => {
                            self.collegamento_ms
                                .store(millisecondi(inizio.elapsed()), Ordering::Relaxed);
                            c
                        }
                        Err(e) => {
                            *self.fallito.lock().unwrap() = Some((casa.clone(), Instant::now()));
                            return Err(e);
                        }
                    };
                    *self.fallito.lock().unwrap() = None;
                    *guardia = Some((casa.clone(), c.clone()));
                    c
                }
            };
            // Senza tetto, uno stream che non si apre mai (la connessione
            // morta in silenzio cambiando rete, o i posti finiti) terrebbe la
            // serratura per sempre, e ogni altra domanda dietro di lui: l'app
            // resterebbe a caricare all'infinito.
            let aperto = tokio::time::timeout(ATTESA_STREAM, connessione.open_bi()).await;
            let (mut invio, ricezione) = match aperto {
                Ok(Ok(stream)) => stream,
                Ok(Err(_)) | Err(_) if tentativo == 0 => {
                    connessione.close(0u32.into(), b"");
                    *guardia = None;
                    continue;
                }
                Ok(Err(e)) => return Err(anyhow!("stream rifiutato: {e}")),
                Err(_) => {
                    connessione.close(0u32.into(), b"");
                    *guardia = None;
                    bail!("la Casa non apre la richiesta");
                }
            };
            // Da qui la richiesta è partita: niente più tentativi.
            drop(guardia);
            let partita = Instant::now();
            tokio::time::timeout(ATTESA_RISPOSTA, async {
                invio.write_all(cornice).await?;
                invio.write_all(corpo).await?;
                invio.finish()?;
                anyhow::Ok(())
            })
            .await
            .map_err(|_| anyhow!("la Casa non riceve la richiesta"))??;
            return Ok((connessione, ricezione, partita));
        }
        bail!("la Casa non accetta la connessione")
    }

    /// Aspetta la risposta. Con `si_rifa` una connessione morta non fa
    /// aspettare fino in fondo: si torna indietro e si riprova.
    async fn aspetta(
        connessione: &Connection,
        mut ricezione: RecvStream,
        si_rifa: bool,
    ) -> Result<Finita> {
        let leggi = tokio::time::timeout(
            ATTESA_RISPOSTA,
            ricezione.read_to_end(4 + TETTO_INTESTAZIONE + TETTO_CORPO_RISPOSTA),
        );
        let grezzo = tokio::select! {
            letto = leggi => letto.map_err(|_| anyhow!("la Casa non ha risposto entro il tempo"))?,
            () = silenzio(connessione), if si_rifa => return Ok(Finita::Muta),
        };
        let grezzo = match grezzo {
            Ok(grezzo) => grezzo,
            // Caduta mentre si aspettava: la Casa si è riavviata, o la rete è
            // cambiata.
            Err(_) if si_rifa && connessione.close_reason().is_some() => return Ok(Finita::Muta),
            Err(e) => return Err(e).context("risposta interrotta"),
        };
        let (testa, corpo): (IntestazioneRisposta, _) = scomponi(&grezzo)?;
        Ok(Finita::Risposta(Risposta {
            stato: testa.stato,
            intestazioni: testa.intestazioni,
            corpo: corpo.to_vec(),
        }))
    }

    /// Una domanda su una connessione nuova, chiusa subito dopo: per chi
    /// aspetta il sì dell'amministratore. La Casa chiude le connessioni delle
    /// chiavi che non conosce ancora, e una connessione nata prima del sì non
    /// deve poter far sembrare che il sì non sia arrivato.
    pub async fn chiedi_da_capo(
        &self,
        casa: &Casa,
        intestazione: IntestazioneRichiesta,
    ) -> Result<Risposta> {
        let cornice = incornicia(&intestazione)?;
        let connessione = self.collega(casa, ALPN_DISPOSITIVO).await?;
        let esito = async {
            let (mut invio, mut ricezione) =
                connessione.open_bi().await.context("stream rifiutato")?;
            invio.write_all(&cornice).await?;
            invio.finish()?;
            let grezzo = tokio::time::timeout(
                ATTESA_RISPOSTA,
                ricezione.read_to_end(4 + TETTO_INTESTAZIONE + TETTO_CORPO_RISPOSTA),
            )
            .await
            .map_err(|_| anyhow!("la Casa non ha risposto entro il tempo"))?
            .context("risposta interrotta")?;
            let (testa, corpo): (IntestazioneRisposta, _) = scomponi(&grezzo)?;
            Ok(Risposta {
                stato: testa.stato,
                intestazioni: testa.intestazioni,
                corpo: corpo.to_vec(),
            })
        }
        .await;
        connessione.close(0u32.into(), b"");
        esito
    }

    /// Dimentica la connessione, per esempio quando la Casa cambia.
    /// Non aspetta: se una domanda sta ancora bussando a una Casa che non
    /// risponde, uscire non deve restare in fila dietro di lei.
    pub async fn chiudi(&self) {
        self.generazione.fetch_add(1, Ordering::SeqCst);
        *self.fallito.lock().unwrap() = None;
        if let Ok(mut guardia) = self.connessione.try_lock() {
            if let Some((_, c)) = guardia.take() {
                c.close(0u32.into(), b"");
            }
        }
    }
}
