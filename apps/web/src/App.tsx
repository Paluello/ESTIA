import type { AuthenticatedUser, InstancePublicView } from "@estia/contracts";
import { useCallback, useEffect, useState } from "react";
import { Navigate, Route, Routes } from "react-router-dom";

import { api } from "./api.js";
import { AppShell } from "./app/AppShell.js";
import {
  applicaPreferenze,
  marcaMigrazioneFatta,
  preferenzeDaServer,
  scriviPreferenzeLocali,
} from "./aspetto.js";
import { forgetLoadedMedia } from "./media.js";
import { leggiModo, scriviModo, type Modo } from "./modo.js";
import { Cerca } from "./screens/Cerca.js";
import { Home } from "./screens/Home.js";
import { Messaggi } from "./screens/Messaggi.js";
import { ModificaProfilo } from "./screens/ModificaProfilo.js";
import { Notifiche } from "./screens/Notifiche.js";
import { PostDetail } from "./screens/PostDetail.js";
import { Scrivi } from "./screens/Scrivi.js";
import { ImpostazioniLayout } from "./screens/impostazioni/Layout.js";
import { rottaDi, VOCI } from "./screens/impostazioni/registro.js";
import { Join } from "./screens/Join.js";
import { Login } from "./screens/Login.js";
import { Profilo } from "./screens/Profilo.js";
import { Recover } from "./screens/Recover.js";
import { Setup } from "./screens/Setup.js";
import { RestoreIdentity } from "./screens/RestoreIdentity.js";
import { esci, ricominciaDaCapo, ripristina, statoAllAccesso } from "./mls/motore.js";
import { clearSession, loadSession, storeSession } from "./session.js";
import { ambienteApp, dimenticaCasa, inApp, TOKEN_APP } from "./piattaforma/app.js";
import { IngressoApp } from "./screens/IngressoApp.js";
import { AppProvider } from "./state.js";
import { AvvisiProvider } from "./avvisi.js";
import { Alert, Button } from "./ui/index.js";
import { impostaLinguaDellaCasa, t, useT } from "./lingua.js";

type DeviceIdentityState = "loading" | "needs_restore" | "ready";

export function App(): React.ReactElement {
  useT();
  const [instance, setInstance] = useState<InstancePublicView | undefined>();
  const [user, setUser] = useState<AuthenticatedUser | undefined>();
  const [token, setToken] = useState<string | undefined>();
  const [modo, setModoState] = useState<Modo>(() => leggiModo());
  const [failure, setFailure] = useState<string | undefined>();
  const [ready, setReady] = useState(false);
  const [deviceIdentityState, setDeviceIdentityState] = useState<DeviceIdentityState>("ready");
  /** Nell'app, un dispositivo senza Casa: prima di tutto si entra (ADR 0044). */
  // Un'uscita le cui chiavi MLS non si sono cancellate: si dice, e si riprova
  // da capo a ogni avvio finché non riesce (vedi `finisciUscita`).
  const [uscitaIncompleta, setUscitaIncompleta] = useState(() => uscitaDaFinire());
  const [ingresso, setIngresso] = useState<{ erroreCassaforte: string | null } | undefined>();

  /**
   * Il dispositivo MLS di questo browser, all'accesso ([`motore`](./mls/motore.ts)).
   *
   * Se non si riesce a prepararlo — l'istanza non risponde, o la connessione
   * non è sicura e WebCrypto manca — si entra lo stesso: il resto di ESTIA non
   * dipende dalle chiavi, e la schermata dei messaggi dice da sola perché lì
   * non si scrive, invece di bloccare tutto qui.
   */
  const checkDeviceIdentity = async (sessionToken: string, username: string): Promise<void> => {
    try {
      const esito = await statoAllAccesso(sessionToken, username);
      setDeviceIdentityState(esito === "pronto" ? "ready" : "needs_restore");
    } catch {
      setDeviceIdentityState("ready");
    }
  };

  const refreshInstance = useCallback(async () => {
    const letta = await api.instance();

    // Chi non ha scelto una lingua legge quella della Casa (ADR 0046).
    impostaLinguaDellaCasa(letta.lingua);
    setInstance(letta);
  }, []);

  const refreshUser = useCallback(async () => {
    const stored = loadSession();

    if (stored === undefined) {
      return;
    }

    const aggiornato = await api.me(stored.token);

    storeSession({ token: stored.token, user: aggiornato });
    setUser(aggiornato);
    applicaPreferenze(aggiornato.appearance);
    scriviPreferenzeLocali(aggiornato.appearance);
  }, []);

  useEffect(() => {
    if (uscitaDaFinire()) {
      void finisciUscita().then((finita) => setUscitaIncompleta(!finita));
    }
  }, []);

  useEffect(() => {
    applicaPreferenze();

    void (async () => {
      try {
        if (inApp()) {
          const ambiente = await ambienteApp();
          if (ambiente.casa === null) {
            setIngresso({ erroreCassaforte: ambiente.errore_cassaforte });
            return;
          }
        }

        await refreshInstance();

        const stored = loadSession();

        if (stored !== undefined) {
          try {
            // The stored token may have been revoked from another device.
            const me = await api.me(stored.token);
            const { daApplicare, daMigrare } = preferenzeDaServer(me.appearance);

            if (daMigrare !== undefined) {
              try {
                const salvato = await api.updateAppearance(stored.token, daMigrare);
                me.appearance = salvato;
                marcaMigrazioneFatta();
              } catch {
                // La migrazione può aspettare il prossimo ingresso.
              }
            }

            applicaPreferenze(daApplicare);
            scriviPreferenzeLocali(daApplicare);
            setUser({ ...me, appearance: daApplicare });
            setToken(stored.token);
            setDeviceIdentityState("loading");
            void checkDeviceIdentity(stored.token, me.username);
          } catch {
            clearSession();
          }
        }
      } catch {
        setFailure(t("comune.istanza_irraggiungibile"));
      } finally {
        setReady(true);
      }
    })();
  }, [refreshInstance]);

  const signIn = useCallback((newToken: string, newUser: AuthenticatedUser) => {
    const { daApplicare, daMigrare } = preferenzeDaServer(newUser.appearance);
    const utente = { ...newUser, appearance: daApplicare };

    storeSession({ token: newToken, user: utente });
    setToken(newToken);
    setUser(utente);
    applicaPreferenze(daApplicare);
    scriviPreferenzeLocali(daApplicare);
    setDeviceIdentityState("loading");
    void checkDeviceIdentity(newToken, newUser.username);

    if (daMigrare === undefined) {
      return;
    }

    void (async () => {
      try {
        const salvato = await api.updateAppearance(newToken, daMigrare);
        marcaMigrazioneFatta();
        const aggiornato = { ...utente, appearance: salvato };
        storeSession({ token: newToken, user: aggiornato });
        setUser(aggiornato);
        applicaPreferenze(salvato);
        scriviPreferenzeLocali(salvato);
      } catch {
        // Si resta sulla cache locale finché non si riesce a scrivere.
      }
    })();
  }, []);

  const signOut = useCallback(() => {
    clearSession();
    // Nell'app uscire vuol dire lasciare la Casa: la sessione legata a questa
    // chiave è già chiusa dalla Casa, e si torna all'ingresso.
    if (inApp()) {
      void dimenticaCasa().catch(() => {});
      setIngresso({ erroreCassaforte: null });
    }
    // Via le chiavi MLS e lo stato dei gruppi: chi entra dopo su questo
    // browser non deve trovare niente.
    segnaUscitaDaFinire();
    void finisciUscita().then((finita) => setUscitaIncompleta(!finita));
    // Images already fetched go with the session that fetched them (ADR 0012).
    forgetLoadedMedia();
    setToken(undefined);
    setUser(undefined);
    setDeviceIdentityState("ready");
  }, []);

  const handleRestore = useCallback(
    async (passphrase: string) => {
      if (!token || !user) return;
      await ripristina(token, user.username, passphrase);
      setDeviceIdentityState("ready");
    },
    [token, user],
  );

  const handleSkipRestore = useCallback(async () => {
    if (!token || !user) return;
    setDeviceIdentityState("loading");
    await ricominciaDaCapo(token, user.username).catch(() => {});
    setDeviceIdentityState("ready");
  }, [token, user]);

  /** La lente sopravvive alla chiusura della pagina: è un contesto, non un gesto. */
  const setModo = useCallback((next: Modo) => {
    scriviModo(next);
    setModoState(next);
  }, []);

  if (!ready) {
    return <p className="center">{t("comune.un_momento")}</p>;
  }

  if (ingresso !== undefined) {
    return (
      <IngressoApp
        erroreCassaforte={ingresso.erroreCassaforte}
        onEntrato={(utente) => {
          setIngresso(undefined);
          setReady(false);
          void refreshInstance()
            .then(() => signIn(TOKEN_APP, utente))
            .catch(() => setFailure(t("comune.istanza_irraggiungibile")))
            .finally(() => setReady(true));
        }}
      />
    );
  }

  if (failure !== undefined || instance === undefined) {
    return (
      <main className="column column--narrow">
        <div className="card">
          <h1>{t("app.irraggiungibile.titolo")}</h1>
          <p className="muted">{t("app.irraggiungibile.testo")}</p>
        </div>
      </main>
    );
  }

  const state = {
    instance,
    modo,
    refreshInstance,
    refreshUser,
    setModo,
    signIn,
    signOut,
    token,
    user,
  };

  // Nothing else is reachable until someone has claimed this instance.
  if (instance.state === "unconfigured") {
    return (
      <AppProvider value={state}>
        <Setup />
      </AppProvider>
    );
  }

  if (user !== undefined && deviceIdentityState === "loading") {
    return <p className="center">{t("comune.un_momento")}</p>;
  }

  if (user !== undefined && deviceIdentityState === "needs_restore") {
    return (
      <AppProvider value={state}>
        <RestoreIdentity onRestore={handleRestore} onSkip={handleSkipRestore} />
      </AppProvider>
    );
  }

  /** Una schermata che non esiste per chi non è entrato. */
  const riservata = (schermata: React.ReactElement): React.ReactElement =>
    user === undefined ? <Navigate replace to="/accedi" /> : schermata;

  /**
   * E una che non esiste per chi non amministra: torna all'hub e non
   * all'accesso, perché chi è qui una sessione ce l'ha — semplicemente quella
   * pagina non è sua.
   */
  const amministra = (schermata: React.ReactElement): React.ReactElement =>
    user?.role === "instance_admin" ? schermata : <Navigate replace to="/impostazioni" />;

  return (
    <AppProvider value={state}>
      <AvvisiProvider>
        {uscitaIncompleta && user === undefined && (
          <div className="column column--narrow">
            <Alert tone="error">
              <p>{t("app.uscita_incompleta")}</p>
              <Button
                onClick={() => void finisciUscita().then((finita) => setUscitaIncompleta(!finita))}
                variant="secondary"
              >
                {t("app.uscita_riprova")}
              </Button>
            </Alert>
          </div>
        )}
        <Routes>
          <Route element={<AppShell />}>
            <Route index element={riservata(<Home />)} />
            <Route path="p/:id" element={riservata(<PostDetail />)} />
            <Route path="p/:instanceKey/:username/:id" element={riservata(<PostDetail />)} />
            <Route path="p/:id/c/:commentId" element={riservata(<PostDetail />)} />
            <Route
              path="p/:instanceKey/:username/:id/c/:commentId"
              element={riservata(<PostDetail />)}
            />
            <Route path="cerca" element={riservata(<Cerca />)} />
            <Route path="scrivi" element={riservata(<Scrivi />)} />
            <Route path="messaggi" element={riservata(<Messaggi />)} />
            <Route path="notifiche" element={riservata(<Notifiche />)} />
            <Route path="modifica-profilo" element={riservata(<ModificaProfilo />)} />
            {/* Il proprio profilo non ha un indirizzo suo: è la propria pagina,
                e ha lo stesso indirizzo che vedono gli altri. */}
            <Route
              path="profilo"
              element={
                user === undefined ? (
                  <Navigate replace to="/accedi" />
                ) : (
                  <Navigate replace to={`/@${user.username}`} />
                )
              }
            />
            <Route path="r/:instanceKey/:username" element={riservata(<Profilo />)} />
            <Route path="impostazioni" element={riservata(<ImpostazioniLayout />)}>
              {/* Le sezioni non si scrivono qui: escono dal registro, insieme
                  alla nav e al filtro che le cerca. `soloAdmin` decide da solo
                  che cosa va protetto — una voce non può essere di
                  amministrazione nella lista e aperta nella rotta. */}
              {VOCI.map((voce) => {
                const Schermata = voce.componente;

                return (
                  <Route
                    element={voce.soloAdmin === true ? amministra(<Schermata />) : <Schermata />}
                    key={voce.chiave}
                    path={rottaDi(voce)}
                  />
                );
              })}

              {/* I nomi di prima, che restano validi. */}
              <Route path="profilo" element={<Navigate replace to="/modifica-profilo" />} />
              <Route
                path="istanza"
                element={<Navigate replace to="/impostazioni/informazioni" />}
              />
              <Route
                path="amministrazione/persone"
                element={<Navigate replace to="/impostazioni/amministrazione/inviti" />}
              />
              <Route
                path="amministrazione/rete"
                element={<Navigate replace to="/impostazioni/amministrazione/estianet" />}
              />
              <Route
                path="amministrazione/collegate"
                element={<Navigate replace to="/impostazioni/amministrazione/estianet" />}
              />
            </Route>
            <Route path=":handle" element={riservata(<Profilo />)} />
          </Route>

          {/* I vecchi indirizzi restano validi: un segnalibro non deve rompersi
              perché l'interfaccia è cambiata. */}
          <Route path="/esplora" element={<Navigate replace to="/cerca" />} />
          <Route
            path="/dispositivi"
            element={<Navigate replace to="/impostazioni/dispositivi" />}
          />
          <Route
            path="/amministrazione"
            element={<Navigate replace to="/impostazioni/amministrazione/inviti" />}
          />

          <Route
            path="/accedi"
            element={user === undefined ? <Login /> : <Navigate replace to="/" />}
          />
          <Route path="/entra" element={<Join />} />
          <Route path="/recupera" element={<Recover />} />
          <Route path="*" element={<Navigate replace to="/" />} />
        </Routes>
      </AvvisiProvider>
    </AppProvider>
  );
}

/**
 * Il segno di un'uscita da finire. Resta finché le chiavi MLS e lo stato dei
 * gruppi non sono davvero cancellati: se il browser si chiude a metà, o
 * IndexedDB rifiuta, al prossimo avvio si riprova prima di tutto il resto.
 */
const USCITA_DA_FINIRE = "estia.uscita-da-finire";

function uscitaDaFinire(): boolean {
  try {
    return localStorage.getItem(USCITA_DA_FINIRE) !== null;
  } catch {
    return false;
  }
}

function segnaUscitaDaFinire(): void {
  try {
    localStorage.setItem(USCITA_DA_FINIRE, "1");
  } catch {
    // Senza localStorage resta il controllo all'accesso (`scartaSeDiAltri`).
  }
}

/** Cancella le chiavi MLS di questo browser; `false` se non ci è riuscito. */
async function finisciUscita(): Promise<boolean> {
  for (let tentativo = 1; tentativo <= 2; tentativo++) {
    try {
      await esci();
      try {
        localStorage.removeItem(USCITA_DA_FINIRE);
      } catch {
        // Niente da togliere.
      }
      return true;
    } catch {
      // Un secondo tentativo, poi si dice.
    }
  }
  return false;
}
