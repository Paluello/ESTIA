import type { ReactNode } from "react";
import { Outlet, useNavigate } from "react-router-dom";

import { t, useT } from "../../lingua.js";
import { nelSito } from "../../piattaforma/app.js";
import { Alert, IconButton, Live, type Tone } from "../../ui/index.js";
import { inCasa, TITOLI, type Chiave } from "./sezioni.js";

/**
 * La colonna di Impostazioni e di La Casa: una pagina per volta, su telefono e
 * su computer. Le voci sono poche e non serve tenere l'elenco accanto.
 */
export function Colonna(): React.ReactElement {
  return (
    <main className="split-layout colonna">
      <div className="split-layout__panel">
        <div className="split-layout__detail">
          <Outlet />
        </div>
      </div>
    </main>
  );
}

/**
 * La cornice di una pagina: titolo, ritorno, e la frase che dice a che serve.
 *
 * Il **titolo viene da `sezioni.ts`**, quindi non si può scrivere due volte; lo
 * **scopo** è obbligatorio, perché una pagina che non dice a che serve non deve
 * compilare. La freccia torna al posto da cui la pagina dipende: Impostazioni
 * oppure La Casa. I due elenchi stessi non hanno la freccia, e nel sito non ce
 * l'hanno nemmeno le pagine della Casa: lì l'elenco è il palazzo, e ci si torna
 * chiudendo il pannello.
 */
export function Sezione({
  chiave,
  scopo,
  children,
}: {
  chiave: Chiave;
  scopo: string;
  children: ReactNode;
}): React.ReactElement {
  useT();
  const navigate = useNavigate();
  const casa = inCasa(chiave);
  const senzaRitorno = chiave === "impostazioni" || chiave === "casa" || (casa && nelSito());

  return (
    <>
      <header className="screen-head split-layout__detail-head">
        {!senzaRitorno && (
          <IconButton
            className="split-layout__back"
            icon="arrow-left"
            label={casa ? t("casa.torna") : t("impostazioni.torna")}
            onClick={() => void navigate(casa ? "/casa" : "/impostazioni")}
          />
        )}
        <h1 className="screen-head__title">{TITOLI[chiave]}</h1>
      </header>

      <div className="stack split-layout__section">
        <p className="muted screen-head__scopo">{scopo}</p>
        {children}
      </div>
    </>
  );
}

/**
 * Un pezzo di pagina che carica e lavora per conto suo.
 *
 * Tiene in un posto solo l'ordine di attesa, lavoro ed esito. Non aggiunge un
 * contenitore: le schede restano figlie dirette della pagina, che è ciò su cui
 * contano i margini.
 */
export function Parte({
  caricamento = false,
  lavoro,
  avviso,
  children,
}: {
  /** Vero finché i dati non ci sono. */
  caricamento?: boolean;
  /** Un'operazione in corso. Passa da `Live`, sempre. */
  lavoro?: string | undefined;
  /** Com'è andata. */
  avviso?: { testo: string; tono: Tone } | undefined;
  children?: ReactNode;
}): React.ReactElement {
  useT();

  return (
    <>
      {/*
       * Montato sempre, anche vuoto: un `aria-live` che nasce insieme al
       * proprio contenuto spesso non viene annunciato affatto.
       */}
      <Live>{caricamento ? t("comune.carico") : (lavoro ?? "")}</Live>

      {/* Finché si lavora vince il lavoro: un esito vecchio accanto a
          un'operazione in corso è la cosa che confonde di più. */}
      {lavoro !== undefined && <Alert>{lavoro}</Alert>}
      {lavoro === undefined && avviso !== undefined && (
        <Alert tone={avviso.tono}>{avviso.testo}</Alert>
      )}

      {caricamento ? <p className="muted empty-inline">{t("comune.carico")}</p> : children}
    </>
  );
}
