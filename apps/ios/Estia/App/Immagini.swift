// Le immagini dei post. I byte arrivano dal filo come ogni altra richiesta
// (`/api/v1/media/:id`, sotto la sessione: ADR 0012), mai da un URL che
// funzioni da solo; si rimpiccioliscono alla misura in cui si mostrano e si
// tengono in memoria finché si resta dentro. Non vanno sul disco.
//
// Per caricare si fa come il web (ADR 0011): il lato lungo a 1600 punti,
// l'orientamento applicato ai pixel, ricodificata in JPEG — così il luogo
// dello scatto e ogni altro metadato non sopravvivono.

import ImageIO
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// La memoria delle immagini già arrivate, per percorso e misura.
final class MemoriaImmagini: @unchecked Sendable {
    static let condivisa = MemoriaImmagini()

    private let cache: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.totalCostLimit = 120 * 1024 * 1024
        return cache
    }()

    func immagine(_ chiave: String) -> UIImage? {
        cache.object(forKey: chiave as NSString)
    }

    func tieni(_ immagine: UIImage, _ chiave: String) {
        let costo = Int(immagine.size.width * immagine.size.height * immagine.scale * immagine.scale * 4)
        cache.setObject(immagine, forKey: chiave as NSString, cost: costo)
    }

    func svuota() {
        cache.removeAllObjects()
    }
}

/// Quante immagini scendono insieme: il filo porta otto richieste per
/// connessione, e la bacheca e i cuori non devono fare la coda dietro le foto.
actor TurniImmagini {
    static let condivisi = TurniImmagini(posti: 4)

    private var liberi: Int
    private var inAttesa: [CheckedContinuation<Void, Never>] = []

    init(posti: Int) { liberi = posti }

    func prendi() async {
        if liberi > 0 {
            liberi -= 1
            return
        }
        await withCheckedContinuation { inAttesa.append($0) }
    }

    func lascia() {
        if inAttesa.isEmpty {
            liberi += 1
        } else {
            inAttesa.removeFirst().resume()
        }
    }
}

enum Immagini {
    /// L'immagine di `percorso`, rimpicciolita perché il lato lungo stia in
    /// `lato` pixel. Dalla memoria se c'è già.
    @MainActor
    static func carica(_ percorso: String, lato: CGFloat, casa: Casa) async throws -> UIImage {
        let chiave = "\(percorso)#\(Int(lato))"
        if let pronta = MemoriaImmagini.condivisa.immagine(chiave) { return pronta }
        await TurniImmagini.condivisi.prendi()
        let dati: Data
        do {
            dati = try await casa.scarica(percorso)
        } catch {
            await TurniImmagini.condivisi.lascia()
            throw error
        }
        await TurniImmagini.condivisi.lascia()
        let immagine = try await Task.detached(priority: .userInitiated) {
            guard let fatta = rimpicciolisci(dati, lato: lato) else { throw ErroreImmagine.nonSiApre }
            return fatta
        }.value
        MemoriaImmagini.condivisa.tieni(immagine, chiave)
        return immagine
    }

    /// Decodifica soltanto alla misura che serve: un'immagine da 1600 pixel
    /// in una riga da 400 non occupa la memoria di una da 1600.
    static func rimpicciolisci(_ dati: Data, lato: CGFloat) -> UIImage? {
        let opzioniSorgente = [kCGImageSourceShouldCache: false] as CFDictionary
        guard let sorgente = CGImageSourceCreateWithData(dati as CFData, opzioniSorgente) else { return nil }
        let opzioni = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: max(1, Int(lato)),
        ] as CFDictionary
        guard let cg = CGImageSourceCreateThumbnailAtIndex(sorgente, 0, opzioni) else { return nil }
        return UIImage(cgImage: cg)
    }

    /// Un'immagine scelta dalla libreria, pronta per salire: lato lungo a
    /// 1600, orientamento nei pixel, JPEG senza metadati.
    static func prepara(_ dati: Data) -> (dati: Data, anteprima: UIImage, larghezza: Int, altezza: Int)? {
        guard let immagine = rimpicciolisci(dati, lato: 1600),
              let jpeg = immagine.jpegData(compressionQuality: 0.82)
        else { return nil }
        let anteprima = rimpicciolisci(jpeg, lato: 600) ?? immagine
        return (jpeg, anteprima, Int(immagine.size.width), Int(immagine.size.height))
    }
}

extension Immagini {
    /// La foto del profilo (ADR 0055): il quadrato centrale, a 512 punti,
    /// JPEG senza metadati come ogni altra immagine.
    static func preparaQuadrata(_ dati: Data) -> Data? {
        guard let intera = rimpicciolisci(dati, lato: 1600), let cg = intera.cgImage else { return nil }
        let lato = min(cg.width, cg.height)
        let ritaglio = CGRect(x: (cg.width - lato) / 2, y: (cg.height - lato) / 2, width: lato, height: lato)
        guard let quadrato = cg.cropping(to: ritaglio) else { return nil }
        let uscita = CGFloat(min(512, lato))
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 1
        let disegnata = UIGraphicsImageRenderer(size: CGSize(width: uscita, height: uscita), format: formato).image { _ in
            UIImage(cgImage: quadrato).draw(in: CGRect(x: 0, y: 0, width: uscita, height: uscita))
        }
        return disegnata.jpegData(compressionQuality: 0.85)
    }
}

/// La foto del profilo dentro il cerchio: se non arriva, restano le iniziali
/// che stanno sotto.
struct FotoAvatar: View {
    @EnvironmentObject private var casa: Casa
    let id: String
    let lato: CGFloat

    @State private var immagine: UIImage?
    @Environment(\.displayScale) private var scala

    var body: some View {
        Group {
            if let immagine {
                Image(uiImage: immagine)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
                    .frame(width: lato, height: lato)
                    .clipShape(Circle())
                    .transition(.opacity)
            } else {
                Color.clear
            }
        }
        .task(id: id) {
            immagine = try? await Immagini.carica(
                "/api/v1/media/\(Percorso.pezzo(id))/thumb", lato: lato * scala, casa: casa
            )
        }
    }
}

enum ErroreImmagine: Error {
    case nonSiApre
}

/// Un'immagine della Casa: lo spazio è riservato subito con le sue
/// proporzioni, poi arriva l'immagine; se non arriva lo si dice.
struct ImmagineDellaCasa: View {
    @EnvironmentObject private var casa: Casa
    let percorso: String
    /// Il lato lungo, in punti, a cui si mostrerà.
    var lato: CGFloat = 600
    var riempi = true
    /// Mentre arriva non si vede niente: sotto c'è già qualcos'altro (la
    /// miniatura, sotto l'originale).
    var discreta = false

    @State private var immagine: UIImage?
    @State private var guasta = false
    @Environment(\.displayScale) private var scala

    var body: some View {
        ZStack {
            if let immagine {
                Image(uiImage: immagine)
                    .resizable()
                    .aspectRatio(contentMode: riempi ? .fill : .fit)
                    .transition(.opacity)
            } else if discreta {
                Color.clear
            } else if guasta {
                Tema.superficie2
                    .overlay {
                        VStack(spacing: 6) {
                            Image(systemName: "photo")
                                .font(.title2)
                            Text(Frasi.t("media.non_disponibile"))
                                .font(Tema.corpo(.footnote))
                        }
                        .foregroundStyle(Tema.testoTenue)
                        .padding(8)
                    }
                    .onTapGesture { Task { await carica() } }
            } else {
                Tema.superficie2
                    .overlay { ProgressView() }
            }
        }
        .animation(.easeOut(duration: 0.2), value: immagine != nil)
        .task(id: percorso) { await carica() }
    }

    private func carica() async {
        if let pronta = MemoriaImmagini.condivisa.immagine("\(percorso)#\(Int(lato * scala))") {
            immagine = pronta
            return
        }
        guasta = false
        do {
            immagine = try await Immagini.carica(percorso, lato: lato * scala, casa: casa)
        } catch is CancellationError {
            return
        } catch {
            if !Task.isCancelled { guasta = true }
        }
    }
}
