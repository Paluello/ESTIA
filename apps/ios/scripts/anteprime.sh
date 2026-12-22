#!/usr/bin/env bash
# Fotografa le schermate dell'app nel simulatore, con la Casa finta di
# Estia/App/Demo.swift: una foto per schermata in build/anteprime, più qualcuna
# di notte. Vuole l'app già costruita da simulatore.sh. Con --nel-registro ne
# scrive anche una copia piccola nel registro (base64), per chi legge la CI
# senza poter scaricare gli allegati.
set -euo pipefail
cd "$(dirname "$0")/.."
app="build/Build/Products/Debug-iphonesimulator/Estia.app"
test -d "$app"
fuori="build/anteprime"
mkdir -p "$fuori"
registro=no famiglia=iPhone
for a in "$@"; do
  case "$a" in
    --nel-registro) registro=si ;;
    --ipad) famiglia=iPad ;;
    *) echo "non conosco $a" >&2; exit 2 ;;
  esac
done

# Quello indicato in ESTIA_SIMULATORE (un UDID), altrimenti l'iPhone (o l'iPad)
# col sistema più recente che c'è.
simulatore="${ESTIA_SIMULATORE:-$(xcrun simctl list devices available -j | famiglia="$famiglia" node -e '
  const d = JSON.parse(require("fs").readFileSync(0, "utf8")).devices;
  const versione = (r) => (r.match(/iOS-(\d+)-(\d+)/) ?? [0, 0, 0]).slice(1).map(Number);
  const ios = Object.keys(d).filter((r) => r.includes("iOS") && d[r].some((x) => x.name.includes(process.env.famiglia)));
  ios.sort((a, b) => versione(b)[0] - versione(a)[0] || versione(b)[1] - versione(a)[1]);
  const telefoni = d[ios[0]].filter((x) => x.name.includes(process.env.famiglia));
  const scelto = telefoni.find((x) => /^iPhone \d+$|^iPad Pro 11/.test(x.name)) ?? telefoni[0];
  console.error(ios[0], scelto.name);
  console.log(scelto.udid);
')}"
xcrun simctl boot "$simulatore" 2>/dev/null || true
xcrun simctl bootstatus "$simulatore" -b >/dev/null
xcrun simctl status_bar "$simulatore" override --time 9:41 --batteryState charged --batteryLevel 100 || true
xcrun simctl install "$simulatore" "$app"

scatta() {
  local schermata="$1" nome="$2"; shift 2
  xcrun simctl terminate "$simulatore" org.estia.app 2>/dev/null || true
  xcrun simctl launch "$simulatore" org.estia.app -schermata "$schermata" -AppleLanguages "(it)" -AppleLocale it_IT "$@" >/dev/null
  sleep 5
  xcrun simctl io "$simulatore" screenshot --type=png "$fuori/$nome.png" >/dev/null 2>&1
}

xcrun simctl ui "$simulatore" appearance light
# La prima apertura è lenta: si butta.
# Sta fuori dalla cartella delle foto: se il giro
# si interrompe a metà, la CI non trova un file che sparisce mentre la impacchetta.
xcrun simctl launch "$simulatore" org.estia.app -schermata home >/dev/null
sleep 5
if [ "$famiglia" = iPad ]; then
  for s in home messaggi conversazione vicino notifiche profilo casa impostazioni post scrivi; do
    scatta "$s" "ipad-$s"
  done
  # Come se fosse girato: la disposizione larga, rimpicciolita (Demo.swift).
  for s in home conversazione impostazioni; do scatta "$s-orizzontale" "ipad-$s-orizzontale"; done
else
  for s in home rete messaggi conversazione notifiche profilo profilo-rete persona vicino nuovo-messaggio bozza casa vicina spenta vicine post scrivi scrivi-rete impostazioni impostazioni-giu trovarti invito cerca stretta \
    ingresso ingresso-invito ingresso-nome ingresso-password ingresso-presentati ingresso-attesa \
    ingresso-rientra ingresso-credenziali ingresso-numero ingresso-senza; do
    scatta "$s" "$s"
  done
  xcrun simctl ui "$simulatore" appearance dark
  for s in home profilo casa impostazioni; do scatta "$s" "$s-notte"; done
fi

if [ "$registro" = si ]; then
  for f in "$fuori"/*.png; do
    # Ogni giro scrive solo le sue.
    case "$famiglia-$(basename "$f")" in iPad-ipad-* ) ;; iPad-* | iPhone-ipad-*) continue ;; esac
    nome="$(basename "$f" .png)"
    sips -s format jpeg -s formatOptions 45 --resampleWidth "$([ "$famiglia" = iPad ] && echo 700 || echo 390)" "$f" --out "/tmp/$nome.jpg" >/dev/null
    echo "ANTEPRIMA-INIZIO $nome"
    base64 -i "/tmp/$nome.jpg" | fold -w 4000
    echo
    echo "ANTEPRIMA-FINE $nome"
  done
fi
