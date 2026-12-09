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
    sync::atomic::{AtomicU64, Ordering},
    time::{Duration, Instant},
};

use anyhow::{anyhow, bail, Context, Result};
use iroh::{
    endpoint::{presets, Connection},
    Endpoint, EndpointAddr, EndpointId, SecretKey,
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
        let domanda = serde_json::json!({ "codice": collegamento.codice, "etichetta": etichetta });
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
        if risposta.get("esito").and_then(|e| e.as_str()) != Some("ammesso") {
            bail!("codice non accettato");
        }
        let utente = risposta
            .get("utente")
            .cloned()
            .unwrap_or(serde_json::Value::Null);
        Ok((casa, utente))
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

    /// Una richiesta dell'API dei membri. Riusa la connessione; se è caduta ne
    /// apre una nuova e riprova **una volta**, e solo se la richiesta non era
    /// partita (altrimenti un POST si farebbe due volte).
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
                    let c = match self.collega(casa, ALPN_DISPOSITIVO).await {
                        Ok(c) => c,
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
            let (mut invio, mut ricezione) = match aperto {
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
            tokio::time::timeout(ATTESA_RISPOSTA, async {
                invio.write_all(&cornice).await?;
                invio.write_all(&corpo).await?;
                invio.finish()?;
                anyhow::Ok(())
            })
            .await
            .map_err(|_| anyhow!("la Casa non riceve la richiesta"))??;
            let grezzo = tokio::time::timeout(
                ATTESA_RISPOSTA,
                ricezione.read_to_end(4 + TETTO_INTESTAZIONE + TETTO_CORPO_RISPOSTA),
            )
            .await
            .map_err(|_| anyhow!("la Casa non ha risposto entro il tempo"))?
            .context("risposta interrotta")?;
            let (testa, corpo): (IntestazioneRisposta, _) = scomponi(&grezzo)?;
            return Ok(Risposta {
                stato: testa.stato,
                intestazioni: testa.intestazioni,
                corpo: corpo.to_vec(),
            });
        }
        bail!("la Casa non accetta la connessione")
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
