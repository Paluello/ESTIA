/**
 * Dopo un sì o una revoca, le proprie foglie si rimettono d'accordo con il
 * registro in **ogni** conversazione che questo browser conosce, invece di
 * aspettare che ciascuna venga aperta: un dispositivo revocato non legge il
 * seguito nemmeno delle chat che nessuno guarda
 * ([ADR 0040](../../../../docs/adr/0040-un-membro-ha-piu-di-un-dispositivo.md)).
 *
 * È `allinea_ovunque` del nucleo, portato nel web: una conversazione alla
 * volta, ciascuna tutto o niente. Un gruppo congelato non si tocca. Una che
 * non riesce non ferma le altre: ci si riprova quando la si apre, perché
 * l'allineamento a ogni lettura resta.
 *
 * Si chiama dalle impostazioni, quando la schermata dei messaggi non è
 * montata: nessuno tiene in memoria uno stato che questo giro farebbe
 * invecchiare.
 */
import { api } from "../api.js";
import { base64InBytes, bytesInBase64 } from "./adattatori.js";
import { allineaMieiDispositivi } from "./conversazione.js";
import { leggiKeyPackage } from "./gruppo.js";
import { contestoChat } from "./motore.js";
import { riprendi } from "./sessione.js";

/** Quante conversazioni sono state toccate: per i test e per chi vuole dirlo. */
export async function allineaOvunque(
  token: string,
  io: { id: string; username: string },
): Promise<number> {
  const { casa, ctx } = await contestoChat(token, io.username);
  const { conversazioni } = await api.conversazioni(token);

  let allineate = 0;
  for (const conv of conversazioni) {
    if (conv.congelata === true) {
      continue;
    }
    try {
      // Solo quelle che questo browser conosce già: `riprendi` non crea né
      // rientra, e chi risulta tolto non decide niente.
      const sessione = await riprendi(ctx, conv.id);
      if (sessione === undefined || sessione.tolto === true) {
        continue;
      }
      await allineaMieiDispositivi(
        ctx,
        sessione,
        { id: io.id, membro: { casa, username: io.username } },
        async (chiavi) =>
          (
            await api.mieiKeyPackages(token, {
              chiaviDiFirma: chiavi.map((k) => bytesInBase64(k)),
            })
          ).keyPackages
            .map((preso) => leggiKeyPackage(base64InBytes(preso.keyPackage)))
            .filter((kp): kp is NonNullable<typeof kp> => kp !== undefined),
      );
      allineate += 1;
    } catch {
      // Al suo prossimo giro.
    }
  }

  return allineate;
}
