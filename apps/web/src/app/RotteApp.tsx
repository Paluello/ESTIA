import { Navigate, Route, Routes } from "react-router-dom";

import { Cerca } from "../screens/Cerca.js";
import { Home } from "../screens/Home.js";
import { Messaggi } from "../screens/Messaggi.js";
import { ModificaProfilo } from "../screens/ModificaProfilo.js";
import { Notifiche } from "../screens/Notifiche.js";
import { PostDetail } from "../screens/PostDetail.js";
import { Scrivi } from "../screens/Scrivi.js";
import { LaCasa } from "../screens/casa/LaCasa.js";
import { Impostazioni } from "../screens/impostazioni/Hub.js";
import {
  CASA,
  haLaCasa,
  IMPOSTAZIONI,
  puoVedere,
  VECCHI_INDIRIZZI,
} from "../screens/impostazioni/registro.js";
import { Colonna } from "../screens/impostazioni/Sezione.js";
import { Join } from "../screens/Join.js";
import { Login } from "../screens/Login.js";
import { Profilo } from "../screens/Profilo.js";
import { Recover } from "../screens/Recover.js";
import { useApp } from "../state.js";
import { AppShell } from "./AppShell.js";

/**
 * Gli indirizzi dell'app per Mac e PC: bacheca, messaggi, profili, e in più le
 * impostazioni. Il sito servito dalla Casa ha i suoi, in `sito/Sito.tsx`, e
 * queste schermate non le porta con sé.
 */
export function RotteApp(): React.ReactElement {
  const { user } = useApp();

  /** Una schermata che non esiste per chi non è entrato. */
  const riservata = (schermata: React.ReactElement): React.ReactElement =>
    user === undefined ? <Navigate replace to="/accedi" /> : schermata;

  return (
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
        {/* Pagine, elenchi e permessi escono dal registro: una voce non può
            mancare dall'elenco ed essere aperta nella rotta. */}
        <Route element={riservata(<Colonna />)}>
          <Route path="impostazioni" element={<Impostazioni />} />
          {user !== undefined && haLaCasa(user.role) && <Route path="casa" element={<LaCasa />} />}
          {[...IMPOSTAZIONI, ...CASA]
            .filter((voce) => user !== undefined && puoVedere(voce, user.role))
            .map(({ chiave, componente: Pagina, to }) => (
              <Route element={<Pagina />} key={chiave} path={to} />
            ))}
          {/* Chi non ha il ruolo torna alle proprie impostazioni. */}
          <Route path="casa/*" element={<Navigate replace to="/impostazioni" />} />
          <Route path="impostazioni/*" element={<Navigate replace to="/impostazioni" />} />
        </Route>
        {Object.entries(VECCHI_INDIRIZZI).map(([prima, adesso]) => (
          <Route element={<Navigate replace to={adesso} />} key={prima} path={prima} />
        ))}
        <Route path=":handle" element={riservata(<Profilo />)} />
      </Route>

      {/* I vecchi indirizzi restano validi: un segnalibro non deve rompersi
          perché l'interfaccia è cambiata. */}
      <Route path="/esplora" element={<Navigate replace to="/cerca" />} />

      <Route
        path="/accedi"
        element={user === undefined ? <Login /> : <Navigate replace to="/" />}
      />
      <Route path="/entra" element={<Join />} />
      <Route path="/recupera" element={<Recover />} />
      <Route path="*" element={<Navigate replace to="/" />} />
    </Routes>
  );
}
