//! L'app ESTIA: il Dispositivo di [ADR 0044].
//!
//! L'interfaccia è il client web (`apps/web`), compreso il codice MLS
//! (`ts-mls`), e gira nella WebView. Qui sta quello che la WebView non può
//! fare da sola:
//!
//! - **la cassaforte** ([`cassaforte`]): una chiave nella cassaforte del
//!   sistema, e i segreti del dispositivo sigillati con quella;
//! - **la rete** ([`estia_nucleo::rete`]): iroh, per chiave, solo verso la
//!   propria Casa;
//! - **il filo** ([`estia_nucleo::filo`]): come una richiesta dell'API viaggia
//!   su uno stream.
//!
//! Rete e filo sono quelli del nucleo delle app del telefono (`apps/nucleo`,
//! ADR 0051), così che le tre app parlino alla Casa nello stesso modo.
//!
//! [ADR 0044]: ../../../../docs/adr/0044-il-dispositivo-e-l-app.md

mod cassaforte;

use std::{collections::BTreeMap, sync::Mutex};

use base64::{engine::general_purpose::STANDARD as B64, Engine as _};
use cassaforte::{Cassaforte, Stato};
use estia_nucleo::filo::{CollegamentoIngresso, IntestazioneRichiesta};
use estia_nucleo::rete::{Casa, Rete};
use iroh::SecretKey;
use serde::Serialize;
use tauri::{Manager, State};
use tokio::sync::OnceCell;

struct StatoApp {
    cassaforte: Mutex<Result<Cassaforte, String>>,
    rete: OnceCell<Rete>,
    /// La Casa a cui si è bussato, finché non si tocca il numero. Solo in
    /// memoria: dura dieci minuti, e chi chiude l'app riparte dal QR.
    in_attesa: Mutex<Option<Casa>>,
}

type Esito<T> = Result<T, String>;

fn errore(e: impl std::fmt::Display) -> String {
    e.to_string()
}

fn con_cassaforte<T>(
    stato: &State<'_, StatoApp>,
    f: impl FnOnce(&Cassaforte) -> anyhow::Result<T>,
) -> Esito<T> {
    let guardia = stato.cassaforte.lock().map_err(errore)?;
    match guardia.as_ref() {
        Ok(c) => f(c).map_err(|e| format!("{e:#}")),
        Err(e) => Err(format!("cassaforte non disponibile: {e}")),
    }
}

/// I nomi che la cassaforte riserva al lato nativo. La WebView non li legge e
/// non li scrive: il cassetto MLS ha il suo prefisso.
const CHIAVE_DI_RETE: &str = "nativo/chiave-di-rete";
const CASA: &str = "nativo/casa";

fn riservato(nome: &str) -> Esito<()> {
    if nome.starts_with("nativo/") {
        return Err("nome riservato".into());
    }
    Ok(())
}

/// La chiave di rete (ADR 0044 §2): si crea una volta, si custodisce sigillata.
fn chiave_di_rete(stato: &State<'_, StatoApp>) -> Esito<SecretKey> {
    con_cassaforte(stato, |c| {
        if let Some(byte) = c.leggi(CHIAVE_DI_RETE)? {
            let byte: [u8; 32] = byte
                .try_into()
                .map_err(|_| anyhow::anyhow!("chiave di rete rotta"))?;
            return Ok(SecretKey::from_bytes(&byte));
        }
        let chiave = SecretKey::generate();
        c.scrivi(CHIAVE_DI_RETE, &chiave.to_bytes())?;
        Ok(chiave)
    })
}

async fn rete<'a>(stato: &'a State<'_, StatoApp>) -> Esito<&'a Rete> {
    stato
        .rete
        .get_or_try_init(|| async {
            let chiave = chiave_di_rete(stato)?;
            Rete::apri(chiave).await.map_err(|e| format!("{e:#}"))
        })
        .await
}

fn casa(stato: &State<'_, StatoApp>) -> Esito<Option<Casa>> {
    con_cassaforte(stato, |c| match c.leggi(CASA)? {
        Some(byte) => Ok(Some(serde_json::from_slice(&byte)?)),
        None => Ok(None),
    })
}

#[derive(Serialize)]
struct Ambiente {
    os: &'static str,
    arch: &'static str,
    versione: &'static str,
    cassaforte: Option<Stato>,
    errore_cassaforte: Option<String>,
    /// La chiave pubblica della Casa, se il dispositivo è già entrato.
    casa: Option<String>,
}

/// Che cosa l'interfaccia deve sapere all'avvio: se c'è una Casa, e se la
/// cassaforte si è aperta.
#[tauri::command]
fn ambiente(stato: State<'_, StatoApp>) -> Ambiente {
    let (cassaforte, errore_cassaforte) = match stato.cassaforte.lock() {
        Ok(g) => match g.as_ref() {
            Ok(c) => (Some(c.stato.clone()), None),
            Err(e) => (None, Some(e.clone())),
        },
        Err(e) => (None, Some(e.to_string())),
    };
    Ambiente {
        os: std::env::consts::OS,
        arch: std::env::consts::ARCH,
        versione: env!("CARGO_PKG_VERSION"),
        cassaforte,
        errore_cassaforte,
        casa: casa(&stato).ok().flatten().map(|c| c.chiave),
    }
}

#[tauri::command]
fn cassaforte_leggi(stato: State<'_, StatoApp>, nome: String) -> Esito<Option<String>> {
    riservato(&nome)?;
    con_cassaforte(&stato, |c| {
        Ok(c.leggi(&nome)?
            .map(|b| String::from_utf8_lossy(&b).into_owned()))
    })
}

#[tauri::command]
fn cassaforte_scrivi(stato: State<'_, StatoApp>, nome: String, valore: String) -> Esito<()> {
    riservato(&nome)?;
    con_cassaforte(&stato, |c| c.scrivi(&nome, valore.as_bytes()))
}

#[tauri::command]
fn cassaforte_svuota(stato: State<'_, StatoApp>, prefisso: String) -> Esito<()> {
    if prefisso.is_empty() {
        return Err("serve un prefisso".into());
    }
    riservato(&prefisso)?;
    con_cassaforte(&stato, |c| c.svuota(&prefisso))
}

/// La chiave di rete pubblica di questo dispositivo.
#[tauri::command]
async fn rete_chiave(stato: State<'_, StatoApp>) -> Esito<String> {
    Ok(rete(&stato).await?.chiave_pubblica())
}

/// L'ingresso con il collegamento del QR. Se la Casa accetta, la si ricorda;
/// se risponde «in attesa» si aspetta che un dispositivo già dentro tocchi il
/// numero (ADR 0054). Ritorna la risposta della Casa com'è.
#[tauri::command]
async fn ingresso(
    stato: State<'_, StatoApp>,
    collegamento: String,
    etichetta: String,
) -> Esito<serde_json::Value> {
    let collegamento = CollegamentoIngresso::leggi(&collegamento).map_err(errore)?;
    let rete = rete(&stato).await?;
    let (casa, risposta) = rete
        .entra(&collegamento, etichetta.trim())
        .await
        .map_err(|e| format!("{e:#}"))?;
    if risposta.get("esito").and_then(|e| e.as_str()) == Some("in_attesa") {
        *stato.in_attesa.lock().map_err(errore)? = Some(casa);
        return Ok(risposta);
    }
    let byte = serde_json::to_vec(&casa).map_err(errore)?;
    con_cassaforte(&stato, |c| c.scrivi(CASA, &byte))?;
    rete.chiudi().await;
    Ok(risposta)
}

/// Se qualcuno ha toccato il numero: l'utente, e la Casa si ricorda. `None`
/// finché la chiave non apre niente.
#[tauri::command]
async fn controlla_ingresso(stato: State<'_, StatoApp>) -> Esito<Option<serde_json::Value>> {
    let casa = stato
        .in_attesa
        .lock()
        .map_err(errore)?
        .clone()
        .ok_or("nessun ingresso in attesa")?;
    let intestazione =
        IntestazioneRichiesta::nuova("GET", "/api/v1/auth/me", BTreeMap::new()).map_err(errore)?;
    let rete = rete(&stato).await?;
    let risposta = match rete.chiedi_da_capo(&casa, intestazione).await {
        Ok(r) if r.stato == 200 => r,
        _ => return Ok(None),
    };
    rete.chiudi().await;
    let utente = serde_json::from_slice(&risposta.corpo).map_err(errore)?;
    let byte = serde_json::to_vec(&casa).map_err(errore)?;
    con_cassaforte(&stato, |c| c.scrivi(CASA, &byte))?;
    *stato.in_attesa.lock().map_err(errore)? = None;
    Ok(Some(utente))
}

/// Il dispositivo esce dalla Casa: dimentica la Casa, non la chiave. La revoca
/// vera la fa la Casa (ADR 0040).
#[tauri::command]
async fn dimentica_casa(stato: State<'_, StatoApp>) -> Esito<()> {
    if let Some(rete) = stato.rete.get() {
        rete.chiudi().await;
    }
    con_cassaforte(&stato, |c| c.cancella(CASA))
}

#[derive(Serialize)]
struct RispostaWeb {
    stato: u16,
    intestazioni: BTreeMap<String, String>,
    /// Il corpo in base64: un comando Tauri viaggia in JSON.
    corpo: String,
}

/// Una richiesta dell'API dei membri, sul filo verso la Casa. È quello che il
/// client web chiama al posto di `fetch` quando gira nell'app.
#[tauri::command]
async fn richiesta(
    stato: State<'_, StatoApp>,
    metodo: String,
    percorso: String,
    intestazioni: BTreeMap<String, String>,
    corpo: Option<String>,
) -> Esito<RispostaWeb> {
    let casa = casa(&stato)?.ok_or("il dispositivo non è ancora entrato in una Casa")?;
    let intestazione =
        IntestazioneRichiesta::nuova(&metodo, &percorso, intestazioni).map_err(errore)?;
    let corpo = match corpo {
        Some(b) => B64.decode(b).map_err(errore)?,
        None => Vec::new(),
    };
    let risposta = rete(&stato)
        .await?
        .chiedi(&casa, intestazione, corpo)
        .await
        .map_err(|e| format!("{e:#}"))?;
    Ok(RispostaWeb {
        stato: risposta.stato,
        intestazioni: risposta.intestazioni,
        corpo: B64.encode(risposta.corpo),
    })
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .setup(|app| {
            let cassaforte = app
                .path()
                .app_data_dir()
                .map_err(errore)
                .and_then(|dir| Cassaforte::apri(&dir).map_err(|e| format!("{e:#}")));
            app.manage(StatoApp {
                cassaforte: Mutex::new(cassaforte),
                rete: OnceCell::new(),
                in_attesa: Mutex::new(None),
            });
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            ambiente,
            cassaforte_leggi,
            cassaforte_scrivi,
            cassaforte_svuota,
            rete_chiave,
            ingresso,
            controlla_ingresso,
            dimentica_casa,
            richiesta
        ])
        .run(tauri::generate_context!())
        .expect("l'app non parte");
}
