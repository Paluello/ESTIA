import { useAvvisi } from "../../avvisi.js";
import { RimettiLeChiavi } from "../../components/RimettiLeChiavi.js";
import { useT } from "../../lingua.js";
import { ricominciaDaCapo, ripristina } from "../../mls/motore.js";
import { useSignedIn } from "../../state.js";
import { Parte } from "./Sezione.js";
import { useChiavi } from "./useChiavi.js";

/**
 * Un browser senza chiavi, quando sulla Casa ce n'è una copia: il sito non lo
 * chiede all'ingresso (ADR 0057 §4), lo propone qui e sta in cima alla pagina.
 * Finché non si sceglie non nasce nessuna chiave, e la copia non si tocca.
 */
export function ChiaviDaRimettere({ onFatto }: { onFatto: () => void }): React.ReactElement | null {
  const { t } = useT();
  const { token, user } = useSignedIn();
  const { successo: mostraSuccesso } = useAvvisi();
  const { daRimettere, ricarica } = useChiavi(token);

  if (!daRimettere) {
    return null;
  }

  const poi = async (detto: string): Promise<void> => {
    mostraSuccesso(detto);
    await ricarica();
    onFatto();
  };

  return (
    <Parte>
      <div className="card">
        <h2 className="aggiungi__titolo">{t("ripristino.titolo")}</h2>
        <p className="muted chiavi__testo">{t("ripristino.testo")}</p>
        <RimettiLeChiavi
          onRimetti={async (frase) => {
            await ripristina(token, user.username, frase);
            await poi(t("chat_chiavi.rimessa"));
          }}
          onSalta={async () => {
            await ricominciaDaCapo(token, user.username);
            await poi(t("ripristino.nuove_fatte"));
          }}
          salta={t("ripristino.nuove")}
        />
        <p className="muted chiavi__testo">{t("ripristino.nuove_conseguenza")}</p>
      </div>
    </Parte>
  );
}
