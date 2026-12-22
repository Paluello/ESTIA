import { useState } from "react";

import { api } from "../../api.js";
import { useAvvisi } from "../../avvisi.js";
import { CambiaPassword } from "../../components/CambiaPassword.js";
import { t, useT } from "../../lingua.js";
import { useSignedIn } from "../../state.js";
import { Button, Sheet, TextField } from "../../ui/index.js";
import { Sezione } from "./Sezione.js";

/**
 * Il proprio account: la password (ADR 0058), e come lo si elimina (ADR 0056).
 *
 * Eliminare chiede due passi, perché non si torna indietro: la password qui, poi un foglio che
 * dice che cosa sparisce. Dopo, la Casa ha già chiuso la sessione: si esce
 * come dal menù, e con l'uscita vanno via chiavi e stato dei gruppi.
 */
export function Account(): React.ReactElement {
  useT();
  const { signOut, token, user } = useSignedIn();
  const { errore: mostraErrore } = useAvvisi();
  const [password, setPassword] = useState("");
  const [conferma, setConferma] = useState(false);
  const [lavoro, setLavoro] = useState(false);

  const elimina = async (): Promise<void> => {
    setLavoro(true);
    try {
      await api.eliminaMioAccount(token, { password });
      setConferma(false);
      signOut();
    } catch (err: unknown) {
      setConferma(false);
      mostraErrore(err, t("account.elimina.errore"));
    } finally {
      setLavoro(false);
    }
  };

  return (
    <Sezione chiave="account" scopo={t("account.scopo")}>
      <div className="card">
        <h2 className="gruppo">{t("account.chi_sei")}</h2>
        <p className="chiavi__testo">
          @{user.username}
          {user.displayName !== user.username && <> · {user.displayName}</>}
        </p>
      </div>

      <CambiaPassword />

      <div className="card stack">
        <h2 className="gruppo">{t("account.elimina.titolo")}</h2>
        <p className="muted chiavi__testo">{t("account.elimina.testo")}</p>
        <TextField
          autoComplete="current-password"
          label={t("account.elimina.password")}
          onChange={(e) => setPassword(e.target.value)}
          type="password"
          value={password}
        />
        <Button
          block
          disabled={password === "" || lavoro}
          onClick={() => setConferma(true)}
          variant="danger"
        >
          {t("account.elimina.pulsante")}
        </Button>
      </div>

      <Sheet
        onClose={() => setConferma(false)}
        open={conferma}
        title={t("account.elimina.conferma.titolo")}
        variant="centrato"
      >
        <div className="feed-pad stack" style={{ paddingBlock: "var(--s-4)" }}>
          <p className="chiavi__testo">{t("account.elimina.conferma.testo")}</p>
          <Button block disabled={lavoro} onClick={() => void elimina()} variant="danger">
            {lavoro ? t("account.elimina.in_corso") : t("account.elimina.conferma.si")}
          </Button>
          <Button block onClick={() => setConferma(false)} variant="secondary">
            {t("comune.annulla")}
          </Button>
        </div>
      </Sheet>
    </Sezione>
  );
}
