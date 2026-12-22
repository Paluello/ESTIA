import { useEffect } from "react";
import { Outlet, useLocation } from "react-router-dom";

import { applicaPreferenze } from "../aspetto.js";
import { Connection } from "../components/Connection.js";
import { RichiesteDiAccesso } from "../components/RichiesteDiAccesso.js";
import { PasswordProvvisoria } from "../components/PasswordProvvisoria.js";
import { NotificheProvider } from "../notifiche.js";
import { useApp } from "../state.js";
import { DaFareProvider } from "../screens/casa/da-fare.js";
import { inSistema } from "./destinazioni.js";
import { Sidebar } from "./Sidebar.js";
import { TabBar } from "./TabBar.js";
import { ThreadNavProvider } from "./thread-nav.js";
import { TopBar } from "./TopBar.js";
import { t, useT } from "../lingua.js";

/**
 * La cornice: top bar + contenuto + tab (mobile) oppure sidebar in overlay (desktop).
 */
export function AppShell(): React.ReactElement {
  useT();
  const { modo } = useApp();
  const { pathname } = useLocation();
  const inImpostazioni = inSistema(pathname);

  useEffect(() => {
    applicaPreferenze();
  }, []);

  useEffect(() => {
    const root = document.documentElement;

    root.dataset.modo = modo;
    root.dataset.modoTransit = "";
    const fine = globalThis.setTimeout(() => {
      delete root.dataset.modoTransit;
    }, 220);

    return () => globalThis.clearTimeout(fine);
  }, [modo]);

  /*
   * Nelle impostazioni la lente non c'entra — nemmeno su Aspetto, che resta
   * una sezione come le altre: solo il contrasto del testo. I campioni della
   * palette portano i propri colori e si vedono comunque.
   */
  useEffect(() => {
    const root = document.documentElement;

    if (inImpostazioni) {
      root.dataset.neutro = "";
      return () => {
        delete root.dataset.neutro;
      };
    }

    delete root.dataset.neutro;
  }, [inImpostazioni]);

  return (
    <ThreadNavProvider>
      <NotificheProvider>
        <DaFareProvider>
          <div className="app">
            <a className="skip-link" href="#contenuto">
              {t("app.vai_al_contenuto")}
            </a>

            <Sidebar />

            {/*
             * La lente fluttua sopra il contenuto: `.app__main` occupa tutta
             * l'altezza e scorre sotto; la barra non gli sottrae spazio.
             */}
            <div className="app__frame">
              <TopBar />
              <div className="app__main" id="contenuto" tabIndex={-1}>
                <Connection />
                <PasswordProvvisoria />
                <Outlet />
              </div>
            </div>

            <TabBar />
            <RichiesteDiAccesso />
          </div>
        </DaFareProvider>
      </NotificheProvider>
    </ThreadNavProvider>
  );
}
