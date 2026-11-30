import { DISPLAY_NAME_MAX_LENGTH, type ProfileView } from "@estia/contracts";
import { useEffect, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";

import { api } from "../api.js";
import { spiega } from "../errori.js";
import { useT } from "../lingua.js";
import { prepareAvatar } from "../media.js";
import { useSignedIn } from "../state.js";
import { Alert, Avatar, Button, ListRow, TextAreaField, TextField } from "../ui/index.js";

const BIO_MAX = 500;

/**
 * Modificare il profilo: una pagina sua, non una voce delle impostazioni.
 *
 * Come su Threads: annulla a sinistra, salva a destra, e in mezzo solo ciò
 * che gli altri vedono di te — nome, handle, bio. La presenza (chi ti trova)
 * è un salto da qui, ma resta una scelta distinta e non si confonde col nome.
 *
 * Il **nome utente non si cambia**: è l'identità su cui poggiano i follow.
 */
export function ModificaProfilo(): React.ReactElement {
  const { refreshUser, token, user } = useSignedIn();
  const navigate = useNavigate();
  const { t, tc } = useT();
  const [profilo, setProfilo] = useState<ProfileView | undefined>();
  const [nome, setNome] = useState("");
  const [bio, setBio] = useState("");
  const [errore, setErrore] = useState<string | undefined>();
  const [salvando, setSalvando] = useState(false);
  const [foto, setFoto] = useState<"ferma" | "carico">("ferma");
  const sceltaFoto = useRef<HTMLInputElement>(null);

  useEffect(() => {
    void api.profile(token).then((mio) => {
      setProfilo(mio);
      setNome(mio.displayName);
      setBio(mio.bio);
    });
  }, [token]);

  const annulla = (): void => {
    void navigate(user !== undefined ? `/@${user.username}` : "/");
  };

  const salva = async (): Promise<void> => {
    if (profilo === undefined) {
      return;
    }

    setSalvando(true);
    setErrore(undefined);

    try {
      await api.updateProfile(token, {
        bio,
        displayName: nome,
        openFollows: profilo.openFollows,
        presence: profilo.presence,
      });
      await refreshUser();
      void navigate(`/@${profilo.username}`);
    } catch (causa) {
      setErrore(spiega(causa, t("modifica.errore")));
      setSalvando(false);
    }
  };

  /** La foto si cambia subito, non con «Fine»: è un file, non un campo del modulo. */
  const cambiaFoto = async (file: File): Promise<void> => {
    setFoto("carico");
    setErrore(undefined);
    try {
      const caricata = await api.uploadMedia(token, await prepareAvatar(file));
      const { avatarId } = await api.setAvatar(token, caricata.id);
      setProfilo((prima) => (prima === undefined ? prima : { ...prima, avatarId }));
      await refreshUser();
    } catch (causa) {
      setErrore(spiega(causa, t("modifica.foto.errore")));
    } finally {
      setFoto("ferma");
    }
  };

  const togliFoto = async (): Promise<void> => {
    setFoto("carico");
    setErrore(undefined);
    try {
      await api.removeAvatar(token);
      setProfilo((prima) => {
        if (prima === undefined) {
          return prima;
        }
        const resto = { ...prima };
        delete resto.avatarId;
        return resto;
      });
      await refreshUser();
    } catch (causa) {
      setErrore(spiega(causa, t("modifica.foto.errore")));
    } finally {
      setFoto("ferma");
    }
  };

  if (profilo === undefined) {
    return (
      <main className="column column--feed">
        <p className="muted feed-pad">{t("comune.carico")}</p>
      </main>
    );
  }

  const cambiato = nome !== profilo.displayName || bio !== profilo.bio;

  return (
    <main className="column column--feed">
      <header className="modifica-head">
        <Button onClick={annulla} variant="quiet">
          {t("comune.annulla")}
        </Button>
        <h1 className="modifica-head__titolo">{t("modifica.titolo")}</h1>
        <Button disabled={!cambiato || salvando} onClick={() => void salva()} variant="quiet">
          {salvando ? "…" : t("modifica.fine")}
        </Button>
      </header>

      <div className="modifica-corpo">
        {errore !== undefined && <Alert tone="error">{errore}</Alert>}

        <div className="modifica-cima">
          <div className="modifica-campi">
            <TextField
              label={t("modifica.nome")}
              maxLength={DISPLAY_NAME_MAX_LENGTH}
              onChange={(event) => setNome(event.target.value)}
              value={nome}
            />
            <TextField
              disabled
              hint={t("modifica.utente_aiuto")}
              label={t("comune.nome_utente")}
              readOnly
              value={`@${profilo.username}`}
            />
          </div>
          <div className="modifica-foto">
            <Avatar
              avatarId={profilo.avatarId}
              displayName={nome || profilo.displayName}
              size="xl"
              username={profilo.username}
            />
            <input
              accept="image/jpeg,image/png,image/webp"
              aria-label={t("modifica.foto.scegli")}
              hidden
              onChange={(event) => {
                const file = event.target.files?.[0];
                event.target.value = "";
                if (file !== undefined) {
                  void cambiaFoto(file);
                }
              }}
              ref={sceltaFoto}
              type="file"
            />
            <Button
              disabled={foto === "carico"}
              onClick={() => sceltaFoto.current?.click()}
              variant="quiet"
            >
              {foto === "carico"
                ? "…"
                : profilo.avatarId === undefined
                  ? t("modifica.foto.aggiungi")
                  : t("modifica.foto.cambia")}
            </Button>
            {profilo.avatarId !== undefined && (
              <Button disabled={foto === "carico"} onClick={() => void togliFoto()} variant="quiet">
                {t("modifica.foto.togli")}
              </Button>
            )}
          </div>
        </div>

        <TextAreaField
          hint={t("modifica.bio_rimasti", { n: BIO_MAX - bio.length })}
          label={t("modifica.bio")}
          maxLength={BIO_MAX}
          onChange={(event) => setBio(event.target.value)}
          rows={4}
          value={bio}
        />

        <div className="list-block">
          <ListRow
            icon="globe"
            note={t("modifica.presenza.nota")}
            title={t("sezioni.presenza")}
            to="/impostazioni/presenza"
          />
        </div>

        <p className="muted">
          {tc("modifica.altre", { menu: <Link to="/impostazioni">{t("profilo.menu")}</Link> })}
        </p>
      </div>
    </main>
  );
}
