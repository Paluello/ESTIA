import { useRef, useState } from "react";
import { Link } from "react-router-dom";

import { t, useT } from "../lingua.js";
import { useDaFare } from "../screens/casa/da-fare.js";
import { haLaCasa } from "../screens/impostazioni/registro.js";
import { useApp } from "../state.js";
import { Icon, IconButton, ListRow, Sheet } from "../ui/index.js";

/**
 * Il pulsante in alto sul telefono.
 *
 * Per chi abita la Casa porta dritto alle impostazioni: un menù con una voce
 * sola sarebbe un tocco in più. Chi amministra ne ha due, e sul pulsante vede
 * quante cose lo aspettano.
 */
export function PulsanteMenu(): React.ReactElement {
  useT();
  const { user } = useApp();
  const { quante } = useDaFare();
  const [aperto, setAperto] = useState(false);
  const ancora = useRef<HTMLButtonElement>(null);

  if (user === undefined || !haLaCasa(user.role)) {
    return (
      <Link aria-label={t("nav.impostazioni")} className="btn btn--icon" to="/impostazioni">
        <Icon name="settings" size={22} />
      </Link>
    );
  }

  const chiudi = (): void => setAperto(false);
  const numero = quante > 99 ? "99+" : String(quante);

  return (
    <span className="pulsante-menu">
      <IconButton
        aria-expanded={aperto}
        aria-haspopup="dialog"
        icon="menu"
        label={
          quante > 0
            ? t("nav.notifiche_nuove", { n: quante, voce: t("nav.altro") })
            : t("nav.altro")
        }
        onClick={() => setAperto(true)}
        ref={ancora}
      />
      {quante > 0 && (
        <span aria-hidden="true" className="pallino">
          {numero}
        </span>
      )}

      <Sheet
        anchorRef={ancora}
        onClose={chiudi}
        open={aperto}
        title={t("nav.altro")}
        variant="piccolo"
      >
        <nav aria-label={t("nav.altro")} className="menu-altro">
          <ListRow
            alarm={quante > 0}
            icon="instance"
            note={t("casa.scopo")}
            onClick={chiudi}
            title={t("nav.casa")}
            to="/casa"
          />
          <ListRow
            icon="settings"
            note={t("impostazioni.scopo")}
            onClick={chiudi}
            title={t("nav.impostazioni")}
            to="/impostazioni"
          />
        </nav>
      </Sheet>
    </span>
  );
}
