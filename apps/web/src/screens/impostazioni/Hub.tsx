import { t, useT } from "../../lingua.js";
import { ListRow } from "../../ui/index.js";
import { IMPOSTAZIONI } from "./registro.js";
import { Sezione } from "./Sezione.js";
import { useUscita } from "./uscita.js";

/** Impostazioni: ciò che riguarda chi guarda, uguale per tutti. */
export function Impostazioni(): React.ReactElement {
  useT();
  const { chiedi, foglio } = useUscita();

  return (
    <Sezione chiave="impostazioni" scopo={t("impostazioni.scopo")}>
      <div className="card card--flush">
        {IMPOSTAZIONI.map((voce) => (
          <ListRow
            icon={voce.icona}
            key={voce.chiave}
            note={voce.nota}
            title={voce.titolo}
            to={voce.to}
          />
        ))}
      </div>

      <div className="card card--flush">
        <ListRow
          chevron={false}
          icon="logout"
          onClick={chiedi}
          title={t("dispositivi.esci_da_questo")}
        />
      </div>

      {foglio}
    </Sezione>
  );
}
