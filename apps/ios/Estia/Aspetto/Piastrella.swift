// La piastrella della Casa, come `apps/web/src/ui/Piastrella.tsx`: un disegno
// di graniglia ricavato dalla chiave pubblica, così la stessa Casa ha lo
// stesso segno sul telefono, sul PC e nel pannello.
//
// Non è una verifica: le combinazioni sono qualche migliaio, e due Case
// possono averla uguale. Per questo è nascosta a VoiceOver e il nome della
// Casa sta sempre scritto accanto. I colori sono fissi e non seguono il tema.

import CryptoKit
import SwiftUI

struct Piastrella: View {
    /// La chiave pubblica della Casa (base64url), o la chiave di un'altra Casa.
    let chiave: String
    var lato: CGFloat = 40

    private static let chiari: [UInt32] = [0xF3EAD8, 0xE9D3A6, 0xD9E4DC, 0xE8D2C6]
    private static let scuri: [UInt32] = [0x1F3A30, 0x7A3B2A, 0x2F4F6E, 0x8A6418]

    struct Disegno: Equatable {
        let fondo: UInt32
        let grande: UInt32
        let piccolo: UInt32
        let motivoGrande: Int
        let motivoPiccolo: Int
    }

    /// I primi sei byte dello SHA-256 della chiave, come nel web.
    static func disegno(_ chiave: String) -> Disegno {
        let b = Array(SHA256.hash(data: Data(chiave.utf8)))
        let fondoChiaro = b[0] % 2 == 0
        let gruppoFondo = fondoChiaro ? chiari : scuri
        let gruppoMotivo = fondoChiaro ? scuri : chiari
        let grandeI = Int(b[2]) % 4
        let restanti = gruppoMotivo.enumerated().filter { $0.offset != grandeI }.map(\.element)
        return Disegno(
            fondo: gruppoFondo[Int(b[1]) % 4],
            grande: gruppoMotivo[grandeI],
            piccolo: restanti[Int(b[3]) % restanti.count],
            motivoGrande: Int(b[4]) % 6,
            motivoPiccolo: Int(b[5]) % 5
        )
    }

    var body: some View {
        let d = Self.disegno(chiave)
        Canvas { ctx, size in
            ctx.scaleBy(x: size.width / 100, y: size.height / 100)
            ctx.fill(Path(CGRect(x: 0, y: 0, width: 100, height: 100)), with: .color(Self.fondo(d)))
            Self.dipingi(ctx, d)
        }
        .frame(width: lato, height: lato)
        .clipShape(RoundedRectangle(cornerRadius: lato * 0.24, style: .continuous))
        .accessibilityHidden(true)
    }

    static func fondo(_ d: Disegno) -> Color { colore(d.fondo) }

    /// Il disegno di una piastrella nel quadrato 100 × 100 del contesto, senza
    /// il fondo: in un pavimento si stende una volta sola sotto a tutte.
    static func dipingi(_ ctx: GraphicsContext, _ d: Disegno) {
        let specchi: [CGAffineTransform] = [
            .identity,
            CGAffineTransform(a: -1, b: 0, c: 0, d: 1, tx: 100, ty: 0),
            CGAffineTransform(a: 1, b: 0, c: 0, d: -1, tx: 0, ty: 100),
            CGAffineTransform(a: -1, b: 0, c: 0, d: -1, tx: 100, ty: 100),
        ]
        for specchio in specchi {
            ctx.drawLayer { strato in
                strato.concatenate(specchio)
                strato.clip(to: Path(CGRect(x: 0, y: 0, width: 50, height: 50)))
                strato.fill(grande(d.motivoGrande), with: .color(colore(d.grande)))
                strato.fill(piccolo(d.motivoPiccolo), with: .color(colore(d.piccolo)))
            }
        }
    }

    private static func colore(_ esadecimale: UInt32) -> Color {
        Color(uiColor: UIColor(esadecimale: esadecimale))
    }

    private static func poligono(_ punti: [CGPoint]) -> Path {
        var p = Path()
        p.addLines(punti)
        p.closeSubpath()
        return p
    }

    private static func arco(_ raggio: CGFloat, da: Double, a: Double, passi: Int = 16) -> [CGPoint] {
        (0...passi).map { i in
            let t = (da + (a - da) * Double(i) / Double(passi)) * .pi / 180
            return CGPoint(x: 50 + raggio * cos(t), y: 50 + raggio * sin(t))
        }
    }

    private static func grande(_ motivo: Int) -> Path {
        switch motivo {
        case 1:
            return poligono([CGPoint(x: 50, y: 14), CGPoint(x: 86, y: 50), CGPoint(x: 50, y: 86), CGPoint(x: 14, y: 50)])
        case 2:
            var p = Path()
            p.move(to: .zero)
            p.addQuadCurve(to: CGPoint(x: 50, y: 50), control: CGPoint(x: 50, y: 0))
            p.addQuadCurve(to: .zero, control: CGPoint(x: 0, y: 50))
            p.closeSubpath()
            return p
        case 3:
            return poligono([
                CGPoint(x: 50, y: 18), CGPoint(x: 58, y: 42), CGPoint(x: 82, y: 50), CGPoint(x: 58, y: 58),
                CGPoint(x: 50, y: 82), CGPoint(x: 42, y: 58), CGPoint(x: 18, y: 50), CGPoint(x: 42, y: 42),
            ])
        case 4:
            return Path(CGRect(x: 16, y: 16, width: 34, height: 34))
        case 5:
            return poligono(arco(50, da: 180, a: 270) + arco(32, da: 270, a: 180))
        default:
            return Path(ellipseIn: CGRect(x: 20, y: 20, width: 60, height: 60))
        }
    }

    private static func piccolo(_ motivo: Int) -> Path {
        switch motivo {
        case 1:
            return poligono([CGPoint(x: 12, y: 4.93), CGPoint(x: 19.07, y: 12), CGPoint(x: 12, y: 19.07), CGPoint(x: 4.93, y: 12)])
        case 2:
            return poligono([.zero, CGPoint(x: 22, y: 0), CGPoint(x: 0, y: 22)])
        case 3:
            return Path(ellipseIn: CGRect(x: 42, y: 42, width: 16, height: 16))
        case 4:
            return Path(CGRect(x: 0, y: 46, width: 50, height: 4))
        default:
            return Path(ellipseIn: CGRect(x: 5, y: 5, width: 14, height: 14))
        }
    }
}
