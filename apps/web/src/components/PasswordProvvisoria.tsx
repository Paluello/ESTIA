import { useEffect, useState } from "react";
import { Link, useLocation } from "react-router-dom";

import { api } from "../api.js";
import { useT } from "../lingua.js";
import { useSignedIn } from "../state.js";
import { Alert } from "../ui/index.js";

/**
 * Chi è entrato con una password data da chi amministra lo legge in cima a
 * ogni pagina, finché non la cambia (ADR 0058). Si rilegge a ogni pagina, così
 * sparisce appena cambiata.
 */
export function PasswordProvvisoria(): React.ReactElement | null {
  const { t } = useT();
  const { token } = useSignedIn();
  const { pathname } = useLocation();
  const [provvisoria, setProvvisoria] = useState(false);

  useEffect(() => {
    let vivo = true;
    api
      .statoPassword(token)
      .then((stato) => vivo && setProvvisoria(stato.provvisoria))
      .catch(() => undefined);
    return () => {
      vivo = false;
    };
  }, [pathname, token]);

  if (!provvisoria || pathname === "/impostazioni/account") {
    return null;
  }

  return (
    <Alert tone="neutral">
      <p>
        <strong>{t("account.password.provvisoria.titolo")}</strong>
      </p>
      <p>{t("account.password.provvisoria.testo")}</p>
      <Link className="btn btn--secondary" to="/impostazioni/account">
        {t("account.password.titolo")}
      </Link>
    </Alert>
  );
}
