import type { AccountView, NomeFermoView } from "@estia/contracts";
import { useCallback, useEffect, useState } from "react";

import { api } from "../../api.js";
import { useAvvisi } from "../../avvisi.js";
import { t, useT } from "../../lingua.js";
import { useSignedIn } from "../../state.js";
import { Badge, Button, Sheet, TextField } from "../../ui/index.js";
import { quandoMedio as quando } from "../../tempo.js";
import { Parte } from "../impostazioni/Sezione.js";
import { useDaFare } from "./da-fare.js";

const RUOLI = {
  instance_admin: "persone.ruolo.admin",
  instance_moderator: "persone.ruolo.moderatore",
  member: "persone.ruolo.membro",
} as const;

/**
 * Gli account della Casa, e come se ne elimina uno (ADR 0056): lo stesso di
 * `estia account` dal terminale. Si riscrive il nome per confermare, perché
 * non si torna indietro.
 */
export function Abitanti(): React.ReactElement {
  useT();
  const { refreshInstance, token, user } = useSignedIn();
  const { errore: mostraErrore, successo } = useAvvisi();
  const { aggiorna } = useDaFare();
  const [accounts, setAccounts] = useState<AccountView[]>([]);
  const [fermi, setFermi] = useState<NomeFermoView[]>([]);
  const [chi, setChi] = useState<AccountView | undefined>();
  const [nome, setNome] = useState("");
  const [lavoro, setLavoro] = useState(false);
  const [aChi, setAChi] = useState<AccountView | undefined>();
  const [password, setPassword] = useState<string | undefined>();

  const carica = useCallback(async () => {
    try {
      const elenco = await api.accounts(token);
      setAccounts(elenco.accounts);
      setFermi(elenco.nomiFermi);
    } catch (err: unknown) {
      mostraErrore(err, t("persone.errore_elenco"));
    }
  }, [mostraErrore, token]);

  useEffect(() => {
    void carica();
  }, [carica]);

  const apri = (account: AccountView): void => {
    setNome("");
    setChi(account);
  };

  const elimina = async (): Promise<void> => {
    if (chi === undefined) {
      return;
    }
    setLavoro(true);
    try {
      const esito = await api.eliminaAccount(token, chi.id, nome);
      setChi(undefined);
      successo(
        esito.gruppiNonRaggiunti > 0
          ? t("persone.eliminato_con_gruppi", {
              n: esito.gruppiNonRaggiunti,
              nome: esito.username,
            })
          : t("persone.eliminato", { nome: esito.username }),
      );
      await carica();
      await Promise.all([refreshInstance(), aggiorna()]);
    } catch (err: unknown) {
      mostraErrore(err, t("persone.errore_elimina"));
    } finally {
      setLavoro(false);
    }
  };

  const chiudiPassword = (): void => {
    setAChi(undefined);
    setPassword(undefined);
  };

  const daiPassword = async (): Promise<void> => {
    if (aChi === undefined) {
      return;
    }
    setLavoro(true);
    try {
      setPassword((await api.passwordProvvisoria(token, aChi.id)).password);
    } catch (err: unknown) {
      mostraErrore(err, t("persone.password.errore"));
    } finally {
      setLavoro(false);
    }
  };

  const libera = async (username: string): Promise<void> => {
    try {
      await api.liberaNome(token, username);
      successo(t("persone.liberato", { nome: username }));
      await carica();
    } catch (err: unknown) {
      mostraErrore(err, t("persone.errore_libera"));
    }
  };

  return (
    <Parte>
      <div className="card card--flush">
        <h2 className="gruppo">{t("persone.nella_casa")}</h2>
        {accounts.map((account) => (
          <div className="row" key={account.id}>
            <span className="row__body">
              <span className="row__title">
                @{account.username}
                {account.displayName !== account.username && <> · {account.displayName}</>}{" "}
                {account.id === user.id && <Badge tone="on">{t("persone.tu")}</Badge>}
              </span>
              <span className="row__note">
                {t(RUOLI[account.role])} ·{" "}
                {account.lastSeenAt === undefined
                  ? t("persone.mai_entrato")
                  : t("persone.visto", { quando: quando(account.lastSeenAt) })}
              </span>
            </span>
            {account.id !== user.id && (
              <span className="row__end cluster">
                {account.role !== "instance_admin" && (
                  <Button onClick={() => setAChi(account)} variant="secondary">
                    {t("persone.password")}
                  </Button>
                )}
                <Button onClick={() => apri(account)} variant="danger">
                  {t("persone.elimina")}
                </Button>
              </span>
            )}
          </div>
        ))}
        <p className="muted chiavi__testo" style={{ padding: "var(--s-3) var(--s-4)" }}>
          {t("persone.da_terminale")}
        </p>
      </div>

      {fermi.length > 0 && (
        <div className="card card--flush">
          <h2 className="gruppo">{t("persone.nomi_fermi")}</h2>
          {fermi.map((fermo) => (
            <div className="row" key={`${fermo.username}-${fermo.eliminatoIl}`}>
              <span className="row__body">
                <span className="row__title">{fermo.username}</span>
                <span className="row__note">
                  {t("persone.nome_fermo", { quando: quando(fermo.liberoDal) })}
                </span>
              </span>
              <span className="row__end">
                <Button onClick={() => void libera(fermo.username)} variant="secondary">
                  {t("persone.libera")}
                </Button>
              </span>
            </div>
          ))}
          <p className="muted chiavi__testo" style={{ padding: "var(--s-3) var(--s-4)" }}>
            {t("persone.nomi_fermi.spiegazione")}
          </p>
        </div>
      )}

      <Sheet
        onClose={chiudiPassword}
        open={aChi !== undefined}
        title={t("persone.password.titolo", { nome: aChi?.username ?? "" })}
        variant="centrato"
      >
        <div className="feed-pad stack" style={{ paddingBlock: "var(--s-4)" }}>
          {password === undefined ? (
            <>
              <p className="chiavi__testo">{t("persone.password.testo")}</p>
              <Button block disabled={lavoro} onClick={() => void daiPassword()}>
                {t("persone.password.crea")}
              </Button>
            </>
          ) : (
            <>
              <p className="richiesta__codice">{password}</p>
              <p className="chiavi__testo">{t("persone.password.mostrata")}</p>
              <Button block onClick={chiudiPassword} variant="secondary">
                {t("comune.chiudi")}
              </Button>
            </>
          )}
        </div>
      </Sheet>

      <Sheet
        onClose={() => setChi(undefined)}
        open={chi !== undefined}
        title={t("persone.conferma.titolo", { nome: chi?.username ?? "" })}
        variant="centrato"
      >
        <div className="feed-pad stack" style={{ paddingBlock: "var(--s-4)" }}>
          <p className="chiavi__testo">{t("persone.conferma.testo")}</p>
          <TextField
            autoCapitalize="none"
            autoComplete="off"
            label={t("persone.conferma.scrivi", { nome: chi?.username ?? "" })}
            onChange={(e) => setNome(e.target.value)}
            value={nome}
          />
          <Button
            block
            disabled={lavoro || nome.trim().toLowerCase() !== chi?.username}
            onClick={() => void elimina()}
            variant="danger"
          >
            {t("persone.conferma.si")}
          </Button>
        </div>
      </Sheet>
    </Parte>
  );
}
