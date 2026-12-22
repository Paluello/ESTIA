//! Il collegamento con la Casa, per Swift e Kotlin.
//!
//! È quello che `apps/app/src-tauri/src/lib.rs` fa per la WebView, senza la
//! WebView: la chiave di rete nasce qui e si custodisce nel [`Deposito`], la
//! Casa si ricorda dopo l'ingresso, e ogni richiesta dell'API dei membri va sul
//! filo `estia/dispositivo/1` ([`crate::filo`]).

use std::collections::{BTreeMap, HashMap};
use std::sync::{Arc, Mutex};

use iroh::SecretKey;

use crate::deposito::Deposito;
use crate::filo::{CollegamentoIngresso, IntestazioneRichiesta};
use crate::rete::{Casa, EsitoRichiesta, Rete, StatoCollegamento};
use crate::ErroreNucleo;

const NOME_CHIAVE: &str = "nucleo/chiave-di-rete";
const NOME_CASA: &str = "nucleo/casa";
/// La Casa a cui si è chiesto di entrare con un invito, finché non decide.
const NOME_IN_ATTESA: &str = "nucleo/casa-in-attesa";

fn rete<E: std::fmt::Display>(e: E) -> ErroreNucleo {
    ErroreNucleo::Rete(e.to_string())
}

/// Una risposta della Casa.
#[derive(uniffi::Record)]
pub struct RispostaCasa {
    pub stato: u16,
    pub intestazioni: HashMap<String, String>,
    pub corpo: Vec<u8>,
}

/// L'esito di un ingresso riuscito.
#[derive(uniffi::Record)]
pub struct Ingresso {
    /// La chiave pubblica della Casa.
    pub casa: String,
    /// L'utente, come la Casa lo descrive, in JSON.
    pub utente: String,
}

/// Com'è andato il QR «Aggiungi un dispositivo»: uno dei due c'è sempre.
#[derive(uniffi::Record)]
pub struct EsitoIngresso {
    /// Dentro: è il primo dispositivo dell'account, o la Casa è di prima.
    pub ingresso: Option<Ingresso>,
    /// Fuori, finché un dispositivo già approvato non tocca il numero
    /// (ADR 0054): lo dice [`Collegamento::controlla_richiesta`].
    pub attesa: Option<EsitoAccesso>,
}

/// Chi chiede di entrare con un invito: è la richiesta del modulo web.
#[derive(uniffi::Record)]
pub struct DomandaDiEntrare {
    pub username: String,
    pub password: String,
    pub nome: Option<String>,
    /// Una riga per l'amministratore: «sono del secondo piano».
    pub messaggio: Option<String>,
}

/// Com'è andata «Ho già un account» (ADR 0054).
#[derive(uniffi::Record)]
pub struct EsitoAccesso {
    /// La chiave è già dentro: primo dispositivo, o codice di recupero.
    /// Altrimenti si aspetta con [`Collegamento::controlla_richiesta`].
    pub ammesso: bool,
    /// Il numero da mostrare: un dispositivo già dentro lo deve scegliere.
    pub numero: Option<u8>,
    /// I nomi dei dispositivi che possono confermare. Vuoto: non ce n'è.
    pub dispositivi: Vec<String>,
    /// Se l'account ha un codice di recupero.
    pub recupero: bool,
}

#[derive(uniffi::Object)]
pub struct Collegamento {
    rete: Rete,
    deposito: Arc<dyn Deposito>,
    casa: Mutex<Option<Casa>>,
    in_attesa: Mutex<Option<Casa>>,
}

/// L'attesa del numero, come la Casa la racconta.
fn in_attesa_da(risposta: &serde_json::Value) -> EsitoAccesso {
    EsitoAccesso {
        ammesso: false,
        numero: risposta
            .get("numero")
            .and_then(|v| v.as_u64())
            .and_then(|n| u8::try_from(n).ok()),
        dispositivi: risposta
            .get("dispositivi")
            .and_then(|v| v.as_array())
            .map(|a| {
                a.iter()
                    .filter_map(|d| d.as_str().map(str::to_string))
                    .collect()
            })
            .unwrap_or_default(),
        recupero: risposta
            .get("recupero")
            .and_then(|v| v.as_bool())
            .unwrap_or(false),
    }
}

fn leggi_casa(deposito: &Arc<dyn Deposito>, nome: &str) -> Result<Option<Casa>, ErroreNucleo> {
    match deposito.leggi(nome.into())? {
        Some(byte) if !byte.is_empty() => {
            Ok(Some(serde_json::from_slice(&byte).map_err(|_| {
                ErroreNucleo::Deposito("Casa ricordata illeggibile".into())
            })?))
        }
        _ => Ok(None),
    }
}

#[uniffi::export(async_runtime = "tokio")]
impl Collegamento {
    /// Apre l'endpoint con la chiave di rete del dispositivo, creandola la
    /// prima volta. Il dispositivo bussa e non ascolta.
    #[uniffi::constructor]
    pub async fn apri(deposito: Arc<dyn Deposito>) -> Result<Arc<Self>, ErroreNucleo> {
        let chiave = match deposito.leggi(NOME_CHIAVE.into())? {
            Some(byte) => {
                let byte: [u8; 32] = byte
                    .try_into()
                    .map_err(|_| ErroreNucleo::Deposito("chiave di rete rotta".into()))?;
                SecretKey::from_bytes(&byte)
            }
            None => {
                let chiave = SecretKey::generate();
                deposito.scrivi(NOME_CHIAVE.into(), chiave.to_bytes().to_vec())?;
                chiave
            }
        };
        let casa = leggi_casa(&deposito, NOME_CASA)?;
        let in_attesa = leggi_casa(&deposito, NOME_IN_ATTESA)?;
        let rete = Rete::apri(chiave)
            .await
            .map_err(|e| rete(format!("{e:#}")))?;
        Ok(Arc::new(Collegamento {
            rete,
            deposito,
            casa: Mutex::new(casa),
            in_attesa: Mutex::new(in_attesa),
        }))
    }

    /// La chiave pubblica del dispositivo: è quella che la Casa ammette.
    pub fn chiave_pubblica(&self) -> String {
        self.rete.chiave_pubblica()
    }

    /// La chiave della Casa, se il dispositivo ci è già entrato.
    pub fn casa(&self) -> Option<String> {
        self.casa.lock().unwrap().as_ref().map(|c| c.chiave.clone())
    }

    /// L'ingresso con il collegamento del QR (`estia://ingresso?...`). Se
    /// l'account ha già un dispositivo si aspetta che tocchi il numero, come
    /// dopo nome e password. Se la Casa accetta, la si ricorda. Un rifiuto non dice il motivo, perché la
    /// Casa non lo dice.
    pub async fn entra(
        &self,
        collegamento: String,
        etichetta: String,
    ) -> Result<EsitoIngresso, ErroreNucleo> {
        let collegamento = CollegamentoIngresso::leggi(&collegamento)
            .map_err(|e| ErroreNucleo::Formato(e.to_string()))?;
        let (casa, risposta) = self
            .rete
            .entra(&collegamento, etichetta.trim())
            .await
            .map_err(|e| {
                // `Rete::entra` chiama così ogni rifiuto della Casa, e
                // altrimenti è la rete che non arriva.
                let testo = format!("{e:#}");
                if testo.contains("codice non accettato") {
                    ErroreNucleo::CodiceNonAccettato
                } else {
                    rete(testo)
                }
            })?;
        if risposta.get("esito").and_then(|e| e.as_str()) == Some("in_attesa") {
            let attesa = in_attesa_da(&risposta);
            self.aspetta(casa)?;
            return Ok(EsitoIngresso {
                ingresso: None,
                attesa: Some(attesa),
            });
        }
        let byte = serde_json::to_vec(&casa).map_err(rete)?;
        self.deposito.scrivi(NOME_CASA.into(), byte)?;
        self.rete.chiudi().await;
        let chiave = casa.chiave.clone();
        *self.casa.lock().unwrap() = Some(casa);
        let utente = risposta.get("utente").cloned().unwrap_or_default();
        Ok(EsitoIngresso {
            ingresso: Some(Ingresso {
                casa: chiave,
                utente: utente.to_string(),
            }),
            attesa: None,
        })
    }

    /// Chi non è ancora membro chiede di entrare con il QR d'invito
    /// (`estia://invito?...`). Ritorna l'id della richiesta, che decide
    /// l'amministratore; finché non decide, [`Self::controlla_richiesta`] dice
    /// se questa chiave è già dentro. Se l'amministratore approva, è **questa
    /// chiave** a entrare: niente secondo QR.
    pub async fn chiedi_di_entrare(
        &self,
        collegamento: String,
        domanda: DomandaDiEntrare,
        etichetta: String,
    ) -> Result<String, ErroreNucleo> {
        let collegamento = CollegamentoIngresso::leggi_invito(&collegamento)
            .map_err(|e| ErroreNucleo::Formato(e.to_string()))?;
        let mut invito = serde_json::json!({
            "codice": collegamento.codice,
            "username": domanda.username.trim().to_lowercase(),
            "password": domanda.password,
        });
        if let Some(nome) = domanda.nome.filter(|n| !n.trim().is_empty()) {
            invito["displayName"] = nome.trim().into();
        }
        if let Some(messaggio) = domanda.messaggio.filter(|m| !m.trim().is_empty()) {
            invito["message"] = messaggio.trim().into();
        }
        let (casa, esito) = self
            .rete
            .chiedi_con_invito(&collegamento, invito, etichetta.trim())
            .await
            .map_err(|e| {
                let testo = format!("{e:#}");
                if testo.contains("invito non accettato") {
                    ErroreNucleo::InvitoNonAccettato
                } else {
                    rete(testo)
                }
            })?;
        match esito {
            EsitoRichiesta::Inviata(id) => {
                self.aspetta(casa)?;
                Ok(id)
            }
            EsitoRichiesta::Rifiutata(codice) => Err(ErroreNucleo::Casa { stato: 409, codice }),
        }
    }

    /// «Ho già un account» (ADR 0054): la Casa da un QR o un collegamento
    /// (`estia://casa`, ma anche un invito), poi nome e password. La password
    /// non fa entrare da sola: se l'account ha già un dispositivo, quello deve
    /// scegliere [`EsitoAccesso::numero`]; intanto [`Self::controlla_richiesta`]
    /// dice quando la chiave è dentro, come per un invito.
    pub async fn accedi(
        &self,
        collegamento: String,
        username: String,
        password: String,
        etichetta: String,
    ) -> Result<EsitoAccesso, ErroreNucleo> {
        let corpo = serde_json::json!({
            "username": username.trim().to_lowercase(),
            "password": password,
        });
        self.accedi_con(&collegamento, corpo, &etichetta).await
    }

    /// Lo stesso, con il codice di recupero di chi non ha più nessun
    /// dispositivo. Il codice resta qui: alla Casa va la sua firma sulla
    /// chiave di rete di questo dispositivo.
    pub async fn recupera(
        &self,
        collegamento: String,
        username: String,
        password: String,
        codice: String,
        etichetta: String,
    ) -> Result<EsitoAccesso, ErroreNucleo> {
        let username = username.trim().to_lowercase();
        let messaggio = format!(
            "ESTIA-recupero-v1\n{}\n{}",
            self.chiave_pubblica(),
            username
        );
        let (chiave, firma) = crate::recupero::firma(&codice, messaggio.as_bytes())?;
        let corpo = serde_json::json!({
            "username": username,
            "password": password,
            "recupero": { "chiave": chiave, "firma": firma },
        });
        self.accedi_con(&collegamento, corpo, &etichetta).await
    }

    /// La Casa a cui si è chiesto di entrare e che non ha ancora deciso.
    pub fn in_attesa(&self) -> Option<String> {
        self.in_attesa
            .lock()
            .unwrap()
            .as_ref()
            .map(|c| c.chiave.clone())
    }

    /// Se l'amministratore ha detto di sì: la chiave apre l'API dei membri, e
    /// da qui la Casa è quella di sempre. `None` finché non apre niente — la
    /// Casa non dice se ha rifiutato o se non ha ancora deciso.
    pub async fn controlla_richiesta(&self) -> Result<Option<Ingresso>, ErroreNucleo> {
        let casa = self
            .in_attesa
            .lock()
            .unwrap()
            .clone()
            .ok_or(ErroreNucleo::NessunaCasa)?;
        let intestazione = IntestazioneRichiesta::nuova("GET", "/api/v1/auth/me", BTreeMap::new())
            .map_err(|e| ErroreNucleo::Formato(e.to_string()))?;
        let risposta = match self.rete.chiedi_da_capo(&casa, intestazione).await {
            Ok(r) if r.stato == 200 => r,
            _ => return Ok(None),
        };
        // Le domande dopo il sì aprono la loro connessione, da membro.
        self.rete.chiudi().await;
        let byte = serde_json::to_vec(&casa).map_err(rete)?;
        self.deposito.scrivi(NOME_CASA.into(), byte)?;
        self.deposito.scrivi(NOME_IN_ATTESA.into(), Vec::new())?;
        let chiave = casa.chiave.clone();
        *self.casa.lock().unwrap() = Some(casa);
        *self.in_attesa.lock().unwrap() = None;
        Ok(Some(Ingresso {
            casa: chiave,
            utente: String::from_utf8_lossy(&risposta.corpo).into_owned(),
        }))
    }

    /// Ritira la domanda da questo dispositivo: non la cancella dalla Casa,
    /// smette soltanto di aspettarla.
    pub fn dimentica_richiesta(&self) -> Result<(), ErroreNucleo> {
        self.deposito.scrivi(NOME_IN_ATTESA.into(), Vec::new())?;
        *self.in_attesa.lock().unwrap() = None;
        Ok(())
    }

    /// Esce dalla Casa: la dimentica, non dimentica la chiave. La revoca vera
    /// la fa la Casa (ADR 0040).
    pub async fn dimentica_casa(&self) -> Result<(), ErroreNucleo> {
        // Prima si dimentica, poi si chiude: con la Casa spenta la chiusura
        // non deve poter tenere ferma l'uscita.
        self.deposito.scrivi(NOME_CASA.into(), Vec::new())?;
        *self.casa.lock().unwrap() = None;
        self.rete.chiudi().await;
        Ok(())
    }

    /// Da chiamare quando il telefono cambia rete e quando l'app torna in
    /// primo piano: il collegamento si rimette in piedi subito, invece di
    /// scoprire alla prima domanda che quello di prima è morto.
    pub async fn rete_cambiata(&self) {
        self.rete.rete_cambiata().await;
    }

    /// Com'è adesso il collegamento con la Casa: diretto o da un relay, e
    /// quanto ci mette. `None` se non ce n'è uno aperto.
    pub fn stato_collegamento(&self) -> Option<StatoCollegamento> {
        self.rete.stato()
    }

    /// Una richiesta dell'API dei membri. Niente cookie né `Authorization`:
    /// l'identità è la chiave del dispositivo.
    pub async fn chiedi(
        &self,
        metodo: String,
        percorso: String,
        intestazioni: HashMap<String, String>,
        corpo: Vec<u8>,
    ) -> Result<RispostaCasa, ErroreNucleo> {
        let casa = self
            .casa
            .lock()
            .unwrap()
            .clone()
            .ok_or(ErroreNucleo::NessunaCasa)?;
        let intestazioni: BTreeMap<String, String> = intestazioni.into_iter().collect();
        let intestazione = IntestazioneRichiesta::nuova(&metodo, &percorso, intestazioni)
            .map_err(|e| ErroreNucleo::Formato(e.to_string()))?;
        let risposta = self
            .rete
            .chiedi(&casa, intestazione, corpo)
            .await
            .map_err(|e| rete(format!("{e:#}")))?;
        Ok(RispostaCasa {
            stato: risposta.stato,
            intestazioni: risposta.intestazioni.into_iter().collect(),
            corpo: risposta.corpo,
        })
    }
}

impl Collegamento {
    async fn accedi_con(
        &self,
        collegamento: &str,
        corpo: serde_json::Value,
        etichetta: &str,
    ) -> Result<EsitoAccesso, ErroreNucleo> {
        let (chiave, ticket) = CollegamentoIngresso::leggi_casa(collegamento)
            .map_err(|e| ErroreNucleo::Formato(e.to_string()))?;
        let casa = Casa { chiave, ticket };
        let risposta = self
            .rete
            .accedi(&casa, corpo, etichetta.trim())
            .await
            .map_err(|e| rete(format!("{e:#}")))?;
        let testo = |campo: &str| risposta.get(campo).and_then(|v| v.as_str());
        let esito = match testo("esito") {
            Some("ammesso") => EsitoAccesso {
                ammesso: true,
                numero: None,
                dispositivi: Vec::new(),
                recupero: false,
            },
            Some("in_attesa") => in_attesa_da(&risposta),
            Some("rifiutata") => {
                return Err(ErroreNucleo::Casa {
                    stato: 401,
                    codice: testo("codice").unwrap_or("invalid_credentials").to_string(),
                })
            }
            _ => return Err(rete("risposta della Casa illeggibile")),
        };
        self.aspetta(casa)?;
        Ok(esito)
    }

    /// Ricorda la Casa a cui si è bussato, finché non apre.
    fn aspetta(&self, casa: Casa) -> Result<(), ErroreNucleo> {
        let byte = serde_json::to_vec(&casa).map_err(rete)?;
        self.deposito.scrivi(NOME_IN_ATTESA.into(), byte)?;
        *self.in_attesa.lock().unwrap() = Some(casa);
        Ok(())
    }
}
