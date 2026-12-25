import { RimettiLeChiavi } from "../components/RimettiLeChiavi.js";
import { useT } from "../lingua.js";

interface RestoreIdentityProps {
  onRestore: (passphrase: string) => Promise<void>;
  onSkip: () => void | Promise<void>;
}

/** All'ingresso dell'app per computer, che le chat le mostra: nel sito non c'è. */
export function RestoreIdentity({ onRestore, onSkip }: RestoreIdentityProps): React.ReactElement {
  const { t } = useT();

  return (
    <main className="column column--narrow stack">
      <div className="card">
        <h1>{t("ripristino.titolo")}</h1>
        <p className="muted chiavi__testo">{t("ripristino.testo")}</p>
        <RimettiLeChiavi
          autoFocus
          onRimetti={onRestore}
          onSalta={onSkip}
          salta={t("ripristino.salta")}
        />
      </div>

      {/* Dopo i pulsanti: chi vuole solo entrare non deve passare di qui. */}
      <p className="muted chiavi__testo">{t("ripristino.conseguenza")}</p>
      <p className="muted chiavi__testo">{t("ripristino.cronologia")}</p>
    </main>
  );
}
