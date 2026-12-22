import type { ReplicaView, SegnalazioneView } from "@estia/contracts";
import { useCallback, useEffect, useState } from "react";

import { api } from "../../api.js";
import { spiega } from "../../errori.js";
import { t, useT } from "../../lingua.js";
import { useSignedIn } from "../../state.js";
import { meseEAnno } from "../../tempo.js";
import { Button, TextAreaField, type Tone } from "../../ui/index.js";
import { Parte } from "./Sezione.js";

/** Quanto è lunga la replica, come lo dice il servizio. */
const MAX_REPLICA = 1000;

function nomeIstanza(segnalazione: SegnalazioneView): string {
  return segnalazione.nomeIstanza ?? `${segnalazione.istanza.slice(0, 10)}…`;
}

function categoria(segnalazione: SegnalazioneView): string {
  return segnalazione.categoria === "non_autentica"
    ? t("avviso.non_autentica.scelta")
    : t("avviso.non_gradita.scelta");
}

/** Fare un gesto, rileggere, e dire com'è andata. */
function useGesti(carica: () => Promise<void>): {
  agisci: (durante: string, azione: () => Promise<unknown>, detto: string) => Promise<void>;
  avviso: { testo: string; tono: Tone } | undefined;
  lavoro: string | undefined;
} {
  const [lavoro, setLavoro] = useState<string | undefined>();
  const [avviso, setAvviso] = useState<{ testo: string; tono: Tone } | undefined>();

  const agisci = async (
    durante: string,
    azione: () => Promise<unknown>,
    detto: string,
  ): Promise<void> => {
    setAvviso(undefined);
    setLavoro(durante);

    try {
      await azione();
      await carica();
      setAvviso({ testo: detto, tono: "ok" });
    } catch (causa) {
      setAvviso({ testo: spiega(causa, t("segnalazioni.non_ha_funzionato")), tono: "error" });
    } finally {
      setLavoro(undefined);
    }
  };

  return { agisci, avviso, lavoro };
}

/** Le proprie segnalazioni ([ADR 0047] Decisione 1): chiunque le rilegge e le ritira. */
export function SegnalazioniMie(): React.ReactElement {
  useT();
  const { token } = useSignedIn();
  const [mie, setMie] = useState<SegnalazioneView[] | undefined>();
  const carica = useCallback(async () => {
    setMie((await api.mieSegnalazioni(token)).segnalazioni);
  }, [token]);
  const { agisci, avviso, lavoro } = useGesti(carica);
  const occupato = lavoro !== undefined;

  useEffect(() => {
    void carica();
  }, [carica]);

  if (mie === undefined) {
    return <Parte caricamento />;
  }

  return (
    <Parte avviso={avviso} lavoro={lavoro}>
      <div className="card card--flush">
        <h2 className="gruppo">{t("segnalazioni.tue")}</h2>
        <p className="empty-inline">
          {mie.length === 0 ? t("segnalazioni.nessuna_tua") : t("segnalazioni.tue.spiega")}
        </p>
        {mie.map((segnalazione) => (
          <div className="row row--stack" key={segnalazione.id}>
            <span className="row__body">
              <span className="row__title">
                {nomeIstanza(segnalazione)} · {categoria(segnalazione)}
              </span>
              <span className="row__note">«{segnalazione.motivo}»</span>
              <span className="row__note">{meseEAnno(segnalazione.creataIl)}</span>
            </span>
            <span className="row__end row__end--actions">
              <Button
                disabled={occupato}
                onClick={() =>
                  void agisci(
                    t("segnalazioni.ritiro"),
                    () => api.ritiraSegnalazione(token, segnalazione.id),
                    t("segnalazioni.ritirata"),
                  )
                }
                variant="secondary"
              >
                {t("segnalazioni.ritira")}
              </Button>
            </span>
          </div>
        ))}
      </div>
    </Parte>
  );
}

/**
 * Le segnalazioni scritte in tutta la Casa, che vede chi modera perché ne
 * risponde, e la replica a quelle ricevute, che scrive chi amministra
 * ([ADR 0047] Decisione 6).
 */
export function SegnalazioniDellaCasa(): React.ReactElement {
  useT();
  const { token, user } = useSignedIn();
  const amministra = user.role === "instance_admin";
  const [diQui, setDiQui] = useState<SegnalazioneView[] | undefined>();
  const [replica, setReplica] = useState<ReplicaView | null>(null);
  const [testo, setTesto] = useState("");
  const carica = useCallback(async () => {
    const [tutte, sua] = await Promise.all([
      api.segnalazioniDiQui(token),
      api.replicaSegnalazioni(token),
    ]);

    setDiQui(tutte.segnalazioni);
    setReplica(sua.replica);
    setTesto(sua.replica?.testo ?? "");
  }, [token]);
  const { agisci, avviso, lavoro } = useGesti(carica);
  const occupato = lavoro !== undefined;

  useEffect(() => {
    void carica();
  }, [carica]);

  if (diQui === undefined) {
    return <Parte caricamento />;
  }

  return (
    <Parte avviso={avviso} lavoro={lavoro}>
      <div className="card card--flush">
        <h2 className="gruppo">{t("segnalazioni.di_qui")}</h2>
        <p className="empty-inline">
          {diQui.length === 0 ? t("segnalazioni.nessuna_di_qui") : t("segnalazioni.di_qui.spiega")}
        </p>
        {diQui.map((segnalazione) => (
          <div className="row row--stack" key={segnalazione.id}>
            <span className="row__body">
              <span className="row__title">
                {nomeIstanza(segnalazione)} · {categoria(segnalazione)}
              </span>
              <span className="row__note">«{segnalazione.motivo}»</span>
              <span className="row__note">
                {t("segnalazioni.scritta_da", {
                  chi: segnalazione.autore ?? "",
                  quando: meseEAnno(segnalazione.creataIl),
                })}
              </span>
            </span>
            <span className="row__end row__end--actions">
              <Button
                disabled={occupato}
                onClick={() =>
                  void agisci(
                    t("segnalazioni.ritiro"),
                    () => api.ritiraSegnalazione(token, segnalazione.id),
                    t("segnalazioni.rimossa"),
                  )
                }
                variant="secondary"
              >
                {t("segnalazioni.rimuovi")}
              </Button>
            </span>
          </div>
        ))}
      </div>
      <div className="card">
        <h2 className="gruppo">{t("segnalazioni.replica")}</h2>
        <p className="muted">{t("segnalazioni.replica.spiega")}</p>
        {amministra ? (
          <div className="stack">
            <TextAreaField
              hint={t("segnalazioni.replica.aiuto", { max: MAX_REPLICA })}
              label={t("segnalazioni.replica.campo")}
              maxLength={MAX_REPLICA}
              onChange={(evento) => setTesto(evento.target.value)}
              value={testo}
            />
            <div className="cluster">
              <Button
                disabled={occupato || testo.trim() === ""}
                onClick={() =>
                  void agisci(
                    t("segnalazioni.salvo"),
                    () => api.scriviReplica(token, testo),
                    t("segnalazioni.replica.salvata"),
                  )
                }
              >
                {t("segnalazioni.replica.salva")}
              </Button>
              {replica !== null && (
                <Button
                  disabled={occupato}
                  onClick={() =>
                    void agisci(
                      t("segnalazioni.salvo"),
                      () => api.togliReplica(token),
                      t("segnalazioni.replica.tolta"),
                    )
                  }
                  variant="quiet"
                >
                  {t("segnalazioni.replica.togli")}
                </Button>
              )}
            </div>
          </div>
        ) : (
          <p>{replica?.testo ?? t("segnalazioni.replica.nessuna")}</p>
        )}
      </div>
    </Parte>
  );
}
