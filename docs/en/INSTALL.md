# Installing an ESTIA home

You need a machine that stays on: a NAS, a mini-PC, an old laptop running Linux, a server. No domain, no certificates, no open ports on the router.

Pick **one** of the two ways. If something goes wrong, or you want to do it all by hand, there is the [detailed guide](INSTALL_DETAILS.md).

## On a Linux server or PC

```sh
curl -fsSL https://raw.githubusercontent.com/Paluello/ESTIA/main/install.sh | sh
```

If Docker is missing, it offers to install it. At the end it prints the address to open the home at.

## On a NAS

1. Install Docker from the app centre: it is called Container Manager on Synology, Container Station on QNAP, Docker on UGREEN.
2. Create a **project** (or "application") and paste [this file](../../infra/nas/docker-compose.yml). The only line to check is `ESTIA_LINGUA`: `en` or `it`.
3. Start it.

On Unraid there is a [template](../../infra/nas/estia-unraid.xml) to load.

## First setup

1. Open `http://machine-name.local:3000` from a phone or computer on the same network.
2. Type the **setup code**: it is at the top of the container logs. On a server, `docker logs estia | head -20`; on a NAS, the Log tab.
3. Name the home, decide whether to turn on **EstiaNet** (the app needs it to find the home from outside) and create your account.
4. **Write down the recovery code.** It appears once only: without it and without the password, the home cannot be reopened.

Without a browser, on a server: `estia configura`.

## Right after

- **Backups.** Your home → Maintenance: generate the key pair, keep the private one away from this machine, save. Then download an archive and put it somewhere else.
- **People.** Your home → People, or `estia invito`. Whoever gets the invite asks to join, and you approve.
- **The disk.** Photos are in plain text unless the machine's volume is encrypted: [what to choose](INSTALL_DETAILS.md#11-disk-encryption-and-the-choice-that-is-yours).

## Updating

First check that a backup exists: the database only goes forward.

| Where  | How                                                              |
| ------ | ---------------------------------------------------------------- |
| Server | `estia aggiorna`                                                 |
| NAS    | From the panel: pull the new ESTIA image and restart the project |

The data stays where it is. If you created the container on the NAS **by hand**, not from a project, first read [how to update it](INSTALL_DETAILS.md#12-updating).

## The port

There is one to remember, **3000**. Over TCP it serves the panel; over UDP, the direct connection with apps and other homes. If 3000 is taken, `install.sh` picks the first free one and tells you.

Nothing to open on the router. If the app's diagnostics always say "relay" and you want more speed, you can forward the **UDP** port alone.

## If something goes wrong

- [Table of symptoms](INSTALL_DETAILS.md#when-something-goes-wrong)
- [Restoring a backup](INSTALL_DETAILS.md#13-restoring)
