import { useState } from "react";

import { inviteLinkFor, isLocalOnlyHost } from "../invite-link.js";
import { useT } from "../lingua.js";
import { Alert, Button, QrCode } from "../ui/index.js";

/**
 * The link an administrator actually sends to somebody.
 *
 * Prefer `joinUrl` from the API (Host seen by the instance). In Vite against a
 * remote NAS, fall back to the proxied instance origin so the link is usable
 * on the LAN even when the admin UI is on 127.0.0.1.
 */

export interface InviteLinkProps {
  code: string;
  /** Full URL from the instance; preferred over the browser origin. */
  joinUrl?: string;
  /**
   * Il QR d'invito per l'app (`estia://invito?...`), che l'istanza dà solo a
   * rete accesa: chi lo inquadra chiede di entrare da fuori casa, senza link.
   */
  qr?: string;
}

function hostnameOf(url: string): string {
  try {
    return new URL(url).hostname;
  } catch {
    return "";
  }
}

export function InviteLink({ code, joinUrl, qr }: InviteLinkProps): React.ReactElement {
  const { t, tc } = useT();
  const [copied, setCopied] = useState<"link" | "app" | undefined>(undefined);
  const link = inviteLinkFor(code, joinUrl);
  const host = hostnameOf(link);
  const localOnly = isLocalOnlyHost(host);
  // Un link a localhost non porta nessuno da nessuna parte: con il QR in mano
  // (dall'app, o dal pannello a rete accesa) si manda solo il codice per l'app.
  const soloApp = localOnly && qr !== undefined;

  const copy = async (quale: "link" | "app", testo: string): Promise<void> => {
    try {
      // Only available in a secure context, which plain HTTP on a LAN is not —
      // hence the fallback, and hence the field being selectable anyway.
      await navigator.clipboard.writeText(testo);
      setCopied(quale);
    } catch {
      const field = document.getElementById(quale === "link" ? "invito-link" : "invito-app");

      if (field instanceof HTMLInputElement) {
        field.select();
      }
    }
  };

  return (
    <>
      <Alert tone="ok">
        <p>
          {tc("invito.link.testo", {
            solo_adesso: <strong>{t("invito.link.solo_adesso")}</strong>,
          })}
        </p>
        {!soloApp && (
          <>
            <div className="cluster">
              <input className="input grow" id="invito-link" readOnly value={link} />
              <Button onClick={() => void copy("link", link)}>
                {copied === "link" ? t("comune.copiato_breve") : t("comune.copia")}
              </Button>
            </div>
            <p className="field__hint">{t("invito.link.poi")}</p>
          </>
        )}
        {qr !== undefined && (
          <>
            <div className="qr-riquadro">
              <QrCode size={220} title={t("invito.qr.titolo")} value={qr} />
              <p className="muted qr-riquadro__nota">{t("invito.qr.nota")}</p>
            </div>
            <label className="field__label" htmlFor="invito-app">
              {t("invito.app.titolo")}
            </label>
            <div className="cluster">
              <input className="input grow" id="invito-app" readOnly value={qr} />
              <Button onClick={() => void copy("app", qr)}>
                {copied === "app" ? t("comune.copiato_breve") : t("comune.copia")}
              </Button>
            </div>
            <p className="field__hint">{t("invito.app.nota")}</p>
          </>
        )}
      </Alert>

      {/* Detto qui perché è qui che si scopre: un link a localhost sembra
          funzionare a chi lo manda e non si apre a nessun altro. */}
      {localOnly && !soloApp && (
        <Alert tone="error">
          {tc("invito.link.locale", {
            host: <strong>{host || t("invito.link.questo_computer")}</strong>,
          })}
        </Alert>
      )}
    </>
  );
}
