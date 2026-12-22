import { PASSWORD_MIN_LENGTH, type StatoPasswordView } from "@estia/contracts";
import { useEffect, useState } from "react";

import { api } from "../api.js";
import { useAvvisi } from "../avvisi.js";
import { useT } from "../lingua.js";
import { useSignedIn } from "../state.js";
import { Alert, Button, TextField } from "../ui/index.js";

/**
 * Cambiare la propria password (ADR 0058). Quella attuale si chiede solo se
 * serve: da un dispositivo approvato di un membro no, perché è il caso di chi
 * l'ha dimenticata ma ha ancora il telefono dentro.
 */
export function CambiaPassword(): React.ReactElement {
  const { t } = useT();
  const { token } = useSignedIn();
  const { errore: mostraErrore, successo } = useAvvisi();
  const [stato, setStato] = useState<StatoPasswordView | undefined>();
  const [attuale, setAttuale] = useState("");
  const [nuova, setNuova] = useState("");
  const [ripeti, setRipeti] = useState("");
  const [lavoro, setLavoro] = useState(false);

  useEffect(() => {
    let vivo = true;
    api
      .statoPassword(token)
      .then((letto) => vivo && setStato(letto))
      .catch(() => undefined);
    return () => {
      vivo = false;
    };
  }, [token]);

  // Se lo stato non si legge si chiede quella attuale: è la strada che vale sempre.
  const serve = stato?.serveAttuale ?? true;
  const diverse = ripeti !== "" && ripeti !== nuova;

  const cambia = async (evento: React.FormEvent): Promise<void> => {
    evento.preventDefault();
    setLavoro(true);
    try {
      await api.cambiaPassword(token, serve ? { attuale, nuova } : { nuova });
      setAttuale("");
      setNuova("");
      setRipeti("");
      setStato({ provvisoria: false, serveAttuale: serve });
      successo(t("account.password.fatto"));
    } catch (err: unknown) {
      mostraErrore(err, t("account.password.errore"));
    } finally {
      setLavoro(false);
    }
  };

  return (
    <form className="card stack" onSubmit={(evento) => void cambia(evento)}>
      <h2 className="gruppo">{t("account.password.titolo")}</h2>
      {stato?.provvisoria === true && (
        <Alert tone="neutral">
          <p className="chiavi__testo">{t("account.password.provvisoria.testo")}</p>
        </Alert>
      )}
      <p className="muted chiavi__testo">
        {serve ? t("account.password.testo") : t("account.password.senza_attuale")}
      </p>
      {serve && (
        <TextField
          autoComplete="current-password"
          label={t("account.password.attuale")}
          onChange={(e) => setAttuale(e.target.value)}
          type="password"
          value={attuale}
        />
      )}
      <TextField
        autoComplete="new-password"
        hint={t("comune.password_minimo", { n: PASSWORD_MIN_LENGTH })}
        label={t("account.password.nuova")}
        onChange={(e) => setNuova(e.target.value)}
        type="password"
        value={nuova}
      />
      <TextField
        autoComplete="new-password"
        label={t("account.password.ripeti")}
        onChange={(e) => setRipeti(e.target.value)}
        type="password"
        value={ripeti}
      />
      {diverse && <Alert tone="error">{t("account.password.diverse")}</Alert>}
      <Button
        block
        disabled={
          lavoro ||
          nuova.length < PASSWORD_MIN_LENGTH ||
          ripeti !== nuova ||
          (serve && attuale === "")
        }
        type="submit"
      >
        {t("account.password.titolo")}
      </Button>
    </form>
  );
}
