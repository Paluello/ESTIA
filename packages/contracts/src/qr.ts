import qrcode from "qrcode-generator";

/**
 * La matrice di un QR Code: il pannello la disegna come SVG
 * (apps/web/src/ui/QrCode.tsx), il terminale con i mezzi blocchi
 * (apps/core-api/src/admin/cli.ts).
 *
 * Prima qui c'era un codificatore scritto a mano, che produceva matrici che
 * nessun lettore riusciva a decodificare (provato con OpenCV e ZXing, il
 * 2026-11-30). Un QR è il punto in cui un invito passa da uno schermo a un
 * telefono: è meglio una libreria piccola, senza dipendenze e usata da anni
 * che un codificatore nostro. Correzione degli errori M, versione minima che
 * contiene il testo; i testi di ESTIA sono ASCII.
 */
export function createQrMatrix(text: string): boolean[][] {
  const qr = qrcode(0, "M");

  qr.addData(text, "Byte");
  qr.make();

  const lato = qr.getModuleCount();

  return Array.from({ length: lato }, (_, riga) =>
    Array.from({ length: lato }, (_, colonna) => qr.isDark(riga, colonna)),
  );
}
