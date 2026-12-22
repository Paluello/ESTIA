//! Le miniature delle foto della Casa, in Rust dentro Node ([ADR 0057](../../../docs/adr/0057-le-foto-in-rust.md)).
//!
//! Fa la stessa cosa di `makeThumbnail` in `apps/core-api/src/media/image.ts`
//! con i codec WebAssembly: decodifica JPEG, PNG o WebP, riduce con Lanczos3
//! al lato lungo chiesto senza mai ingrandire, codifica in WebP a qualità 75.
//! La differenza è dove gira: su un filo del pool di libuv, non sul filo
//! principale, quindi mentre una foto si lavora la Casa continua a rispondere.
//!
//! Il controllo d'ingresso (tipo letto dai byte, dimensioni dichiarate, tetto
//! di pixel) resta in TypeScript e avviene **prima**. Qui il tetto si applica
//! una seconda volta, sulle dimensioni che il decodificatore trova davvero:
//! una bomba che sfuggisse al primo controllo si ferma prima di allocare.

use std::io::Cursor;

use fast_image_resize::images::Image;
use fast_image_resize::{FilterType, MulDiv, PixelType, ResizeAlg, ResizeOptions, Resizer};
use napi::bindgen_prelude::*;
use napi_derive::napi;
use zune_core::bytestream::ZCursor;
use zune_core::colorspace::ColorSpace;
use zune_core::options::DecoderOptions;

/// Qualità della miniatura: la stessa di `codecs.ts` (ADR 0011).
const QUALITA: f32 = 75.0;

struct Rgba {
    data: Vec<u8>,
    larghezza: u32,
    altezza: u32,
}

fn errore(codice: &str) -> Error {
    Error::new(Status::InvalidArg, codice.to_owned())
}

fn dentro_il_tetto(larghezza: u32, altezza: u32, max_pixel: u32) -> Result<()> {
    if larghezza == 0 || altezza == 0 {
        return Err(errore("vuota"));
    }
    if u64::from(larghezza) * u64::from(altezza) > u64::from(max_pixel) {
        return Err(errore("troppo-grande"));
    }
    Ok(())
}

fn decodifica_jpeg(bytes: &[u8], max_pixel: u32) -> Result<Rgba> {
    // Il lato massimo che il decodificatore accetta, prima ancora di leggere i
    // pixel: nessun lato può superare il tetto intero.
    let lato = max_pixel.min(65_535) as usize;
    let opzioni = DecoderOptions::default()
        .jpeg_set_out_colorspace(ColorSpace::RGBA)
        .set_max_width(lato)
        .set_max_height(lato);
    let mut decoder = zune_jpeg::JpegDecoder::new_with_options(ZCursor::new(bytes), opzioni);
    decoder.decode_headers().map_err(|_| errore("illeggibile"))?;
    let info = decoder.info().ok_or_else(|| errore("illeggibile"))?;
    let (larghezza, altezza) = (u32::from(info.width), u32::from(info.height));
    dentro_il_tetto(larghezza, altezza, max_pixel)?;
    let data = decoder.decode().map_err(|_| errore("illeggibile"))?;
    if data.len() != larghezza as usize * altezza as usize * 4 {
        return Err(errore("illeggibile"));
    }
    Ok(Rgba { data, larghezza, altezza })
}

fn decodifica_png(bytes: &[u8], max_pixel: u32) -> Result<Rgba> {
    let mut limiti = png::Limits::default();
    // Il buffer più grande che serve: RGBA a 16 bit per canale.
    limiti.bytes = max_pixel as usize * 8;
    let mut decoder = png::Decoder::new_with_limits(Cursor::new(bytes), limiti);
    decoder.set_transformations(png::Transformations::EXPAND | png::Transformations::STRIP_16);
    let mut reader = decoder.read_info().map_err(|_| errore("illeggibile"))?;
    let (larghezza, altezza) = (reader.info().width, reader.info().height);
    dentro_il_tetto(larghezza, altezza, max_pixel)?;
    let mut buffer = vec![0; reader.output_buffer_size().ok_or_else(|| errore("illeggibile"))?];
    let frame = reader.next_frame(&mut buffer).map_err(|_| errore("illeggibile"))?;
    let pixel = larghezza as usize * altezza as usize;
    let sorgente = &buffer[..frame.buffer_size()];
    let data = match frame.color_type {
        png::ColorType::Rgba => sorgente[..pixel * 4].to_vec(),
        png::ColorType::Rgb => sorgente[..pixel * 3]
            .chunks_exact(3)
            .flat_map(|p| [p[0], p[1], p[2], 255])
            .collect(),
        png::ColorType::GrayscaleAlpha => sorgente[..pixel * 2]
            .chunks_exact(2)
            .flat_map(|p| [p[0], p[0], p[0], p[1]])
            .collect(),
        png::ColorType::Grayscale => sorgente[..pixel].iter().flat_map(|&g| [g, g, g, 255]).collect(),
        png::ColorType::Indexed => return Err(errore("illeggibile")),
    };
    Ok(Rgba { data, larghezza, altezza })
}

fn decodifica_webp(bytes: &[u8], max_pixel: u32) -> Result<Rgba> {
    let mut decoder =
        image_webp::WebPDecoder::new(Cursor::new(bytes)).map_err(|_| errore("illeggibile"))?;
    let (larghezza, altezza) = decoder.dimensions();
    dentro_il_tetto(larghezza, altezza, max_pixel)?;
    let mut buffer = vec![0; decoder.output_buffer_size().ok_or_else(|| errore("illeggibile"))?];
    decoder.read_image(&mut buffer).map_err(|_| errore("illeggibile"))?;
    let data = if decoder.has_alpha() {
        buffer
    } else {
        buffer.chunks_exact(3).flat_map(|p| [p[0], p[1], p[2], 255]).collect()
    };
    Ok(Rgba { data, larghezza, altezza })
}

/// Il lato lungo dentro `lato_massimo`, senza mai ingrandire: come `thumbnailSize`.
fn misura_miniatura(larghezza: u32, altezza: u32, lato_massimo: u32) -> (u32, u32) {
    let lungo = larghezza.max(altezza);
    if lungo <= lato_massimo {
        return (larghezza, altezza);
    }
    let rapporto = f64::from(lato_massimo) / f64::from(lungo);
    (
        ((f64::from(larghezza) * rapporto).round() as u32).max(1),
        ((f64::from(altezza) * rapporto).round() as u32).max(1),
    )
}

fn riduci(immagine: Rgba, larghezza: u32, altezza: u32, opaca: bool) -> Result<Rgba> {
    if larghezza == immagine.larghezza && altezza == immagine.altezza {
        return Ok(immagine);
    }
    let mut sorgente =
        Image::from_vec_u8(immagine.larghezza, immagine.altezza, immagine.data, PixelType::U8x4)
            .map_err(|_| errore("illeggibile"))?;
    let mut destinazione = Image::new(larghezza, altezza, PixelType::U8x4);
    let opzioni = ResizeOptions::new()
        .resize_alg(ResizeAlg::Convolution(FilterType::Lanczos3))
        // La premoltiplicazione la facciamo noi, e solo dove c'è trasparenza
        // da non far sbavare: un JPEG è sempre opaco (come in `codecs.ts`).
        .use_alpha(false);
    let divisore = MulDiv::default();
    if !opaca {
        divisore.multiply_alpha_inplace(&mut sorgente).map_err(|_| errore("illeggibile"))?;
    }
    Resizer::new()
        .resize(&sorgente, &mut destinazione, &opzioni)
        .map_err(|_| errore("illeggibile"))?;
    if !opaca {
        divisore.divide_alpha_inplace(&mut destinazione).map_err(|_| errore("illeggibile"))?;
    }
    Ok(Rgba { data: destinazione.into_vec(), larghezza, altezza })
}

fn codifica_webp(immagine: &Rgba) -> Result<Vec<u8>> {
    let mut uscita: *mut u8 = std::ptr::null_mut();
    // SAFETY: `data` è un buffer RGBA di larghezza × altezza × 4 byte, che
    // libwebp legge e non trattiene; `uscita` la alloca libwebp, la copiamo e
    // la restituiamo a `WebPFree` subito dopo.
    let lunghezza = unsafe {
        libwebp_sys::WebPEncodeRGBA(
            immagine.data.as_ptr(),
            immagine.larghezza as i32,
            immagine.altezza as i32,
            immagine.larghezza as i32 * 4,
            QUALITA,
            &mut uscita,
        )
    };
    if lunghezza == 0 || uscita.is_null() {
        return Err(Error::new(Status::GenericFailure, "codifica".to_owned()));
    }
    // SAFETY: libwebp ha scritto `lunghezza` byte a partire da `uscita`.
    let bytes = unsafe { std::slice::from_raw_parts(uscita, lunghezza) }.to_vec();
    // SAFETY: `uscita` viene da WebPEncodeRGBA e non è ancora stata liberata.
    unsafe { libwebp_sys::WebPFree(uscita.cast()) };
    Ok(bytes)
}

fn lavora(bytes: &[u8], formato: &str, lato_massimo: u32, max_pixel: u32) -> Result<Miniatura> {
    let decodificata = match formato {
        "jpeg" => decodifica_jpeg(bytes, max_pixel)?,
        "png" => decodifica_png(bytes, max_pixel)?,
        "webp" => decodifica_webp(bytes, max_pixel)?,
        _ => return Err(errore("formato")),
    };
    let (larghezza, altezza) =
        misura_miniatura(decodificata.larghezza, decodificata.altezza, lato_massimo);
    let ridotta = riduci(decodificata, larghezza, altezza, formato == "jpeg")?;
    let webp = codifica_webp(&ridotta)?;
    Ok(Miniatura { bytes: webp.into(), width: ridotta.larghezza, height: ridotta.altezza })
}

#[napi(object)]
pub struct Miniatura {
    pub bytes: Buffer,
    pub width: u32,
    pub height: u32,
}

pub struct Lavoro {
    bytes: Vec<u8>,
    formato: String,
    lato_massimo: u32,
    max_pixel: u32,
}

impl Task for Lavoro {
    type Output = Miniatura;
    type JsValue = Miniatura;

    fn compute(&mut self) -> Result<Self::Output> {
        lavora(&self.bytes, &self.formato, self.lato_massimo, self.max_pixel)
    }

    fn resolve(&mut self, _env: Env, output: Self::Output) -> Result<Self::JsValue> {
        Ok(output)
    }
}

/// Fa la miniatura su un filo del pool di libuv. I byte si copiano prima di
/// partire, così il buffer di JavaScript resta libero.
#[napi]
pub fn miniatura(bytes: &[u8], formato: String, lato_massimo: u32, max_pixel: u32) -> AsyncTask<Lavoro> {
    AsyncTask::new(Lavoro { bytes: bytes.to_vec(), formato, lato_massimo, max_pixel })
}
