//! Il codice di recupero ([ADR 0054](../../../docs/adr/0054-ho-gia-un-account.md)).
//!
//! Ventiquattro caratteri da un alfabeto di trentadue (120 bit), in sei gruppi
//! da quattro: `K7QM · 3XRT · W9PA · HC2N · 5LDV · 8YEB`. Dal codice nasce una
//! chiave Ed25519; la Casa conserva soltanto la metà pubblica, e chi rientra
//! senza nessun altro dispositivo firma con la privata. **Il codice non lascia
//! mai il telefono**: è lungo apposta, perché la metà pubblica sta sul NAS e un
//! codice corto, chi ospita la Casa, lo troverebbe provando.

use base64::Engine;
use ed25519_dalek::{Signer, SigningKey};
use hkdf::Hkdf;
use sha2::Sha256;
use zeroize::Zeroize;

use crate::ErroreNucleo;

/// Senza `I`, `O`, `0` e `1`, che a mano si confondono.
const ALFABETO: &[u8; 32] = b"ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const LUNGHEZZA: usize = 24;

/// Un codice appena nato, e la metà pubblica da dare alla Casa.
#[derive(uniffi::Record)]
pub struct CodiceDiRecupero {
    /// Già diviso in gruppi, come va mostrato e stampato.
    pub codice: String,
    /// Ed25519, in base64: è quello che va in `PUT /api/v1/dispositivi/recupero`.
    pub chiave_pubblica: String,
}

/// Un codice nuovo, dal caso del sistema.
#[uniffi::export]
pub fn nuovo_codice_di_recupero() -> Result<CodiceDiRecupero, ErroreNucleo> {
    let mut caso = [0u8; LUNGHEZZA];
    getrandom::getrandom(&mut caso).map_err(|e| ErroreNucleo::Formato(e.to_string()))?;
    // 256 è un multiplo di 32: il modulo non pende da nessuna parte.
    let nudo: String = caso
        .iter()
        .map(|b| ALFABETO[(*b as usize) % ALFABETO.len()] as char)
        .collect();
    caso.zeroize();
    let chiave_pubblica = chiave_pubblica(&nudo)?;
    Ok(CodiceDiRecupero {
        codice: a_gruppi(&nudo),
        chiave_pubblica,
    })
}

/// La metà pubblica di un codice scritto a mano: serve anche a dire subito
/// «questo codice non è scritto bene», prima di andare alla Casa.
#[uniffi::export]
pub fn chiave_del_codice(codice: String) -> Result<String, ErroreNucleo> {
    chiave_pubblica(&normalizza(&codice)?)
}

/// La metà pubblica e la firma di `messaggio`, per chi rientra.
pub(crate) fn firma(codice: &str, messaggio: &[u8]) -> Result<(String, String), ErroreNucleo> {
    let chiave = chiave_privata(&normalizza(codice)?);
    let b64 = base64::engine::general_purpose::STANDARD;
    Ok((
        b64.encode(chiave.verifying_key().to_bytes()),
        b64.encode(chiave.sign(messaggio).to_bytes()),
    ))
}

/// Maiuscole, senza spazi, trattini e puntini. Qualunque altra cosa è un errore,
/// non una lettera da indovinare.
fn normalizza(codice: &str) -> Result<String, ErroreNucleo> {
    let mut nudo = String::with_capacity(LUNGHEZZA);
    for c in codice.chars() {
        if c.is_whitespace() || matches!(c, '-' | '.' | '·' | '•') {
            continue;
        }
        let c = c.to_ascii_uppercase();
        if !c.is_ascii() || !ALFABETO.contains(&(c as u8)) {
            return Err(ErroreNucleo::Formato(
                "codice di recupero non valido".into(),
            ));
        }
        nudo.push(c);
    }
    if nudo.len() != LUNGHEZZA {
        return Err(ErroreNucleo::Formato(
            "codice di recupero non valido".into(),
        ));
    }
    Ok(nudo)
}

fn a_gruppi(nudo: &str) -> String {
    nudo.as_bytes()
        .chunks(4)
        .map(|g| std::str::from_utf8(g).unwrap_or_default())
        .collect::<Vec<_>>()
        .join(" · ")
}

fn chiave_privata(nudo: &str) -> SigningKey {
    // Il codice ha già 120 bit di caso: HKDF lo stende a 32 byte, e non serve
    // un hash lento.
    let mut seme = [0u8; 32];
    Hkdf::<Sha256>::new(Some(b"ESTIA-recupero-v1"), nudo.as_bytes())
        .expand(b"ed25519", &mut seme)
        .expect("32 byte sono sempre una lunghezza valida");
    let chiave = SigningKey::from_bytes(&seme);
    seme.zeroize();
    chiave
}

fn chiave_pubblica(nudo: &str) -> Result<String, ErroreNucleo> {
    Ok(base64::engine::general_purpose::STANDARD
        .encode(chiave_privata(nudo).verifying_key().to_bytes()))
}

#[cfg(test)]
mod tests {
    use super::*;
    use ed25519_dalek::{Signature, Verifier, VerifyingKey};

    #[test]
    fn un_codice_nuovo_ha_sei_gruppi_e_si_riscrive_come_si_vuole() {
        let nuovo = nuovo_codice_di_recupero().unwrap();
        assert_eq!(nuovo.codice.split(" · ").count(), 6);
        let a_mano = nuovo.codice.replace(" · ", "-").to_lowercase();
        assert_eq!(chiave_del_codice(a_mano).unwrap(), nuovo.chiave_pubblica);
    }

    #[test]
    fn un_codice_scritto_male_non_passa() {
        assert!(chiave_del_codice("K7QM 3XRT W9PA HC2N 5LDV 8YE".into()).is_err());
        assert!(chiave_del_codice("K7QM 3XRT W9PA HC2N 5LDV 8YE0".into()).is_err());
        assert!(chiave_del_codice("K7QM 3XRT W9PA HC2N 5LDV 8YEB".into()).is_ok());
    }

    #[test]
    fn la_firma_si_verifica_con_la_meta_pubblica() {
        let codice = "K7QM · 3XRT · W9PA · HC2N · 5LDV · 8YEB";
        let (pubblica, firma) = firma(codice, b"ciao").unwrap();
        let b64 = base64::engine::general_purpose::STANDARD;
        let chiave =
            VerifyingKey::from_bytes(&b64.decode(pubblica).unwrap().try_into().unwrap()).unwrap();
        let firma = Signature::from_slice(&b64.decode(firma).unwrap()).unwrap();
        assert!(chiave.verify(b"ciao", &firma).is_ok());
    }
}
