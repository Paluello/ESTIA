import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import { Link, Navigate, Route, Routes, useLocation, useNavigate } from "react-router-dom";
import type { Location } from "react-router-dom";

import { Connection } from "../components/Connection.js";
import { PasswordProvvisoria } from "../components/PasswordProvvisoria.js";
import { RichiesteDiAccesso } from "../components/RichiesteDiAccesso.js";
import { t, tn, useT } from "../lingua.js";
import { Palazzo, type Parte } from "../palazzo/Palazzo.js";
import { crescita, finestreDi, inquadra, riquadroDi, type Vista } from "../palazzo/scena.js";
import { DaFareProvider, useDaFare } from "../screens/casa/da-fare.js";
import { Impostazioni } from "../screens/impostazioni/Hub.js";
import { CASA, IMPOSTAZIONI, puoVedere } from "../screens/impostazioni/registro.js";
import { Colonna } from "../screens/impostazioni/Sezione.js";
import { Join } from "../screens/Join.js";
import { Login } from "../screens/Login.js";
import { ModificaProfilo } from "../screens/ModificaProfilo.js";
import { Recover } from "../screens/Recover.js";
import { RestoreIdentity } from "../screens/RestoreIdentity.js";
import { Setup } from "../screens/Setup.js";
import { nomeIstanza, useApp } from "../state.js";
import { IconButton } from "../ui/index.js";
import { rottaDelSito } from "./rotte.js";
import { useOra, useStatoPalazzo } from "./stato-palazzo.js";
import "./sito.css";

/**
 * Il sito servito dalla Casa: il posto dove la si gestisce, e nient'altro
 * (ADR 0057). Bacheca, messaggi e profili stanno nelle app.
 *
 * C'è una scena sola, il palazzo, e resta montata sempre: entrare, aprire una
 * pagina e chiuderla spostano la vista, non cambiano schermata. Il pannello a
 * destra (in basso sul telefono) porta le stesse pagine dell'app per Mac.
 */
export interface SitoProps {
  /** `attesa`: si sta ancora leggendo l'identità di questo browser. */
  fase: "pronto" | "attesa" | "ripristino";
  onRestore: (passphrase: string) => Promise<void>;
  onSkip: () => void;
  /** Qualcosa da dire prima di entrare, sopra il modulo d'accesso. */
  avviso?: React.ReactNode;
}

export function Sito(props: SitoProps): React.ReactElement {
  return (
    <DaFareProvider>
      <Scena {...props} />
    </DaFareProvider>
  );
}

/** Quanto dura l'uscita del pannello: finché si muove, il contenuto resta. */
const CHIUSURA_MS = 700;
/** Sotto questa larghezza il pannello sale dal basso. Uguale in `sito.css`. */
const STRETTO = 760;
const PANNELLO = 460;

/** Qui Esc è del campo o della finestra, non del pannello. */
const DOVE_SI_SCRIVE = ["input", "textarea", "select", "dialog"].join();

const PARTI: Readonly<Record<Parte, string>> = {
  case: "/casa/rete",
  copie: "/casa/copie",
  cura: "/casa/manutenzione",
  persone: "/casa/persone",
  tu: "/impostazioni",
};

function Scena({ avviso, fase, onRestore, onSkip }: SitoProps): React.ReactElement {
  useT();
  const { instance, user } = useApp();
  const location = useLocation();
  const navigate = useNavigate();
  const stato = useStatoPalazzo();
  const ora = useOra();

  const entrato = user !== undefined;
  const daConfigurare = instance.state === "unconfigured";
  const rotta = rottaDelSito(location.pathname, user?.role);
  const vista: Vista =
    daConfigurare || fase !== "pronto" || user === undefined
      ? "soglia"
      : "vista" in rotta
        ? rotta.vista
        : "fuori";
  const aperto = vista !== "fuori" && fase !== "attesa";

  /* La pagina mostrata sopravvive un attimo alla chiusura, mentre scivola via. */
  const [mostrata, setMostrata] = useState<Location | undefined>(aperto ? location : undefined);
  const pagina = aperto ? location : mostrata;

  useEffect(() => {
    if (aperto) {
      setMostrata(location);
      return;
    }

    const timer = setTimeout(() => setMostrata(undefined), CHIUSURA_MS);
    return () => clearTimeout(timer);
  }, [aperto, location]);

  /* La vista: quanto spazio c'è, e che cosa ci deve stare. */
  const alto = useRef<HTMLElement>(null);
  const menu = useRef<HTMLElement>(null);
  const [inquadratura, setInquadratura] = useState("");
  const [ferma, setFerma] = useState(true);
  const su = crescita(stato.abitanti.length);
  const mia = finestreDi(stato.abitanti).find((finestra) => finestra.chi?.io === true);
  const miaX = mia?.x;
  const miaY = mia?.y;

  const misura = useCallback((): void => {
    const largo = window.innerWidth;
    const altezza = window.innerHeight;
    const stretto = largo <= STRETTO;
    const finestra =
      miaX === undefined || miaY === undefined ? undefined : { posto: 0, x: miaX, y: miaY };
    const riquadro = riquadroDi(vista, su, finestra);

    if (vista === "fuori") {
      const sotto = altezza - (menu.current?.offsetHeight ?? 0);

      if (stretto) {
        const testo = alto.current;
        const sopra = testo === null ? 0 : testo.offsetTop + testo.offsetHeight;

        // La cantina si intravede: sul telefono conta di più la facciata.
        setInquadratura(
          inquadra(
            { alto: Math.min(sopra, altezza * 0.42), basso: sotto, destra: largo, sinistra: 0 },
            { ...riquadro, h: riquadro.h - 150 },
          ),
        );
        return;
      }

      setInquadratura(
        inquadra(
          { alto: altezza * 0.03, basso: sotto, destra: largo, sinistra: 0 },
          riquadro,
          largo * 0.62,
        ),
      );
      return;
    }

    setInquadratura(
      stretto
        ? inquadra({ alto: 8, basso: altezza * 0.4, destra: largo, sinistra: 0 }, riquadro)
        : inquadra(
            {
              alto: altezza * 0.05,
              basso: altezza * 0.95,
              destra: largo - PANNELLO - 44,
              sinistra: 22,
            },
            riquadro,
          ),
    );
  }, [miaX, miaY, su, vista]);

  useLayoutEffect(() => {
    misura();
    window.addEventListener("resize", misura);

    // Il testo in alto cambia altezza coi caratteri e con quello che dice.
    const osserva = new ResizeObserver(misura);
    for (const pezzo of [alto.current, menu.current]) {
      if (pezzo !== null) {
        osserva.observe(pezzo);
      }
    }

    return () => {
      window.removeEventListener("resize", misura);
      osserva.disconnect();
    };
    // `entrato`: il testo e il menu compaiono con lui.
  }, [entrato, misura]);

  // La scena nasce già inquadrata, e si muove solo dal primo gesto in poi.
  useEffect(() => {
    const frame = requestAnimationFrame(() => requestAnimationFrame(() => setFerma(false)));
    return () => cancelAnimationFrame(frame);
  }, []);

  /* Il fuoco segue la vista: dentro il pannello, e poi da dove si era partiti. */
  const pannello = useRef<HTMLDivElement>(null);
  const partenza = useRef<string | undefined>(undefined);
  const vistaPrima = useRef(vista);

  useEffect(() => {
    if (vistaPrima.current === vista) {
      return;
    }

    vistaPrima.current = vista;

    if (vista === "fuori") {
      const voce = partenza.current;
      const collegamenti = menu.current?.querySelectorAll("a") ?? [];

      [...collegamenti]
        .find((link) => link.getAttribute("href") === voce)
        ?.focus({ preventScroll: true });
    } else if (vista !== "soglia") {
      partenza.current = PARTI[vista];
      pannello.current?.focus({ preventScroll: true });
    }
  }, [vista]);

  const chiudibile = vista !== "fuori" && fase === "pronto" && !daConfigurare && user !== undefined;

  useEffect(() => {
    if (!chiudibile) {
      return;
    }

    const esc = (evento: KeyboardEvent): void => {
      const dove = evento.target;
      const scrivendo = dove instanceof HTMLElement && dove.closest(DOVE_SI_SCRIVE) !== null;

      if (
        evento.key === "Escape" &&
        !evento.defaultPrevented &&
        !scrivendo &&
        document.querySelector("dialog[open]") === null
      ) {
        void navigate("/");
      }
    };

    document.addEventListener("keydown", esc);
    return () => document.removeEventListener("keydown", esc);
  }, [chiudibile, navigate]);

  const toccabili = new Set<Parte>(
    vista !== "fuori" || user === undefined
      ? []
      : (Object.keys(PARTI) as Parte[]).filter(
          (parte) => "vista" in rottaDelSito(PARTI[parte], user.role),
        ),
  );
  // Chi non amministra tocca il palazzo, e trova la propria finestra.
  if (vista === "fuori" && user !== undefined && !toccabili.has("persone")) {
    toccabili.add("persone");
  }

  return (
    <div className="sito palazzo-luce" data-ora={ora} data-vista={vista}>
      {/* La scena resta montata mentre ci si sposta: per questo sta qui. */}
      {!daConfigurare && fase === "pronto" && "vai" in rotta && <Navigate replace to={rotta.vai} />}

      <div className="sito__scena">
        <Palazzo
          ferma={ferma}
          inquadratura={inquadratura}
          onTocca={(parte) =>
            void navigate(
              user !== undefined && "vai" in rottaDelSito(PARTI[parte], user.role)
                ? PARTI.tu
                : PARTI[parte],
            )
          }
          ora={ora}
          stato={stato}
          toccabili={toccabili}
          vista={vista}
        />
      </div>

      {user !== undefined && (
        <>
          <header className="sito__alto" ref={alto}>
            <h1 className="sito__nome">{nomeIstanza(instance)}</h1>
            <ComeSta />
            <Connection />
            <PasswordProvvisoria />
          </header>
          <Menu ref={menu} />
          <RichiesteDiAccesso />
        </>
      )}

      <div
        className="sito__foglio"
        data-aperto={aperto}
        inert={!aperto}
        ref={pannello}
        tabIndex={-1}
      >
        {chiudibile && (
          <IconButton
            className="sito__chiudi"
            icon="close"
            label={t("sito.torna_fuori")}
            onClick={() => void navigate("/")}
          />
        )}
        {avviso}
        <Contenuto
          fase={fase}
          onRestore={onRestore}
          onSkip={onSkip}
          {...(pagina === undefined ? {} : { pagina })}
        />
      </div>
    </div>
  );
}

/** Che cosa c'è nel pannello. */
function Contenuto({
  fase,
  onRestore,
  onSkip,
  pagina,
}: Omit<SitoProps, "avviso"> & { pagina?: Location }): React.ReactElement | null {
  const { instance, user } = useApp();

  if (instance.state === "unconfigured") {
    return <Setup />;
  }

  if (fase === "ripristino") {
    return <RestoreIdentity onRestore={onRestore} onSkip={onSkip} />;
  }

  if (fase === "attesa" || pagina === undefined) {
    return null;
  }

  return (
    <Routes location={pagina}>
      <Route element={<Join />} path="/entra" />
      <Route element={<Recover />} path="/recupera" />
      {user === undefined ? (
        <Route element={<Login />} path="/accedi" />
      ) : (
        <>
          <Route element={<Colonna />}>
            <Route element={<Impostazioni />} path="/impostazioni" />
            {[...IMPOSTAZIONI, ...CASA]
              .filter((voce) => puoVedere(voce, user.role))
              .map(({ chiave, componente: Pagina, to }) => (
                <Route element={<Pagina />} key={chiave} path={to} />
              ))}
          </Route>
          <Route element={<ModificaProfilo />} path="/modifica-profilo" />
        </>
      )}
      <Route element={null} path="*" />
    </Routes>
  );
}

/** Una frase su come sta la Casa, e il gesto che serve adesso. */
function ComeSta(): React.ReactElement {
  useT();
  const { instance, user } = useApp();
  const { caricato, faccende, richieste } = useDaFare();

  if (user?.role !== "instance_admin") {
    return (
      <>
        <p className="sito__come">
          {t("sito.membro", {
            nome:
              user === undefined || user.displayName === ""
                ? (user?.username ?? "")
                : user.displayName,
          })}
        </p>
        <Link className="sito__gesto" to="/impostazioni/dispositivi">
          {t("sito.collega_app")}
        </Link>
      </>
    );
  }

  const [primo] = richieste;
  const [faccenda] = faccende;

  return (
    <>
      <p aria-live="polite" className="sito__come">
        {primo !== undefined && (
          <>
            {richieste.length === 1
              ? t("sito.bussa", {
                  nome: primo.displayName === "" ? primo.username : primo.displayName,
                })
              : t("sito.bussano", { n: richieste.length })}{" "}
          </>
        )}
        {faccenda !== undefined && (
          <>
            {faccenda.titolo}
            {". "}
            {primo === undefined && faccenda.nota}
          </>
        )}
        {caricato && primo === undefined && faccenda === undefined && (
          <>{t("sito.tutto_a_posto")} </>
        )}
        {primo === undefined && faccenda === undefined && tn("sito.abitano", instance.memberCount)}
      </p>
      {primo !== undefined ? (
        <Link className="sito__gesto" to="/casa/persone">
          {t("sito.vai_alla_porta")}
        </Link>
      ) : (
        faccenda !== undefined && (
          <Link className="sito__gesto" to={faccenda.to}>
            {faccenda.azione}
          </Link>
        )
      )}
    </>
  );
}

/** Le parti della Casa, a parole: è la strada di chi usa la tastiera o la voce. */
function Menu({ ref }: { ref: React.Ref<HTMLElement> }): React.ReactElement {
  useT();
  const { user } = useApp();
  const { faccende, richieste } = useDaFare();
  const ruolo = user?.role ?? "member";
  const pagine = CASA.filter((voce) => puoVedere(voce, ruolo));

  const quante = (to: string): number =>
    faccende.filter((faccenda) => faccenda.to === to).length +
    (to === PARTI.persone ? richieste.length : 0);

  return (
    <nav aria-label={t("sito.menu")} className="sito__menu" ref={ref}>
      {pagine.map((voce) => {
        const n = quante(voce.to);

        return (
          <Link
            key={voce.chiave}
            to={voce.to}
            {...(n > 0 ? { "aria-label": t("nav.notifiche_nuove", { n, voce: voce.titolo }) } : {})}
          >
            {voce.titolo}
            {n > 0 && (
              <span aria-hidden="true" className="sito__quante">
                {n}
              </span>
            )}
          </Link>
        );
      })}
      <Link to={PARTI.tu}>{pagine.length === 0 ? t("sito.il_tuo_account") : t("sito.tu")}</Link>
    </nav>
  );
}
