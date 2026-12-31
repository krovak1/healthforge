#!/usr/bin/env bash
# Udělá všechno: uloží podpisový klíč na GitHub, nahraje změny, počká na sestavení a zveřejní vydání.
#   ./vse.sh            vydá verzi, která je v projektu
#   ./vse.sh --znovu    přepíše vydání stejné verze
set -euo pipefail
cd "$(dirname "$0")"
REPO="krovak1/healthforge"
VER=$(grep -m1 versionName app/build.gradle.kts | sed -E 's/.*"(.+)".*/\1/'); TAG="v$VER"
die() { echo; echo "✘ $*"; exit 1; }
command -v gh >/dev/null || die "Chybí GitHub CLI. Fedora: sudo dnf install gh, Windows: winget install GitHub.cli"
gh auth status >/dev/null 2>&1 || gh auth login -w -p https
if gh release view "$TAG" -R "$REPO" >/dev/null 2>&1 && [ "${1:-}" != "--znovu" ]; then die "Vydání $TAG už existuje. Zvyšte verzi v app/build.gradle.kts, nebo spusťte: ./vse.sh --znovu"; fi

echo "== 1/3 Podpisový klíč"
K="$HOME/healthforge-klic"
# klíč leží vedle projektu, nikdy v něm; poprvé se odloží do domovské složky pro příští verze
if [ ! -s "$K/healthforge-podpis.jks" ] && [ -s ../klic/healthforge-podpis.jks ]; then mkdir -p "$K"; cp ../klic/healthforge-podpis.jks ../klic/heslo.txt "$K/"; chmod 700 "$K"; fi
[ -s "$K/healthforge-podpis.jks" ] && [ -s "$K/heslo.txt" ] || die "Nenašel jsem klíč. Složka klic z balíku musí ležet vedle složky healthforge."
gh repo view "$REPO" >/dev/null 2>&1 || gh repo create "$REPO" --public --description "HealthForge: zdraví, digitální rovnováha a 26 widgetů pro Android, Health Connect, bez internetu"
base64 "$K/healthforge-podpis.jks" | tr -d '\r\n' | gh secret set KEYSTORE_BASE64 -R "$REPO"
tr -d '\r\n' < "$K/heslo.txt" | gh secret set KEYSTORE_PASSWORD -R "$REPO"

echo "== 2/3 Nahrávám změny"
bash "./nahraj na git.sh"

echo "== 3/3 Vydání $TAG"
last() { gh run list -R "$REPO" --workflow android.yml --event workflow_dispatch -L 1 --json databaseId --jq '.[0].databaseId // 0'; }
# nový repozitář svůj workflow pozná až chvíli po prvním nahrání
for _ in $(seq 30); do last >/dev/null 2>&1 && break; sleep 3; done
OLD=$(last); gh workflow run android.yml -R "$REPO" --ref main
ID=$OLD; for _ in $(seq 30); do sleep 3; ID=$(last); [ "$ID" != "$OLD" ] && break; done
[ "$ID" != "$OLD" ] || die "GitHub běh nespustil: https://github.com/$REPO/actions"
echo "Sestavuje se. Průběh: https://github.com/$REPO/actions/runs/$ID"
gh run watch "$ID" -R "$REPO" --exit-status --interval 15 >/dev/null || die "Sestavení selhalo: https://github.com/$REPO/actions/runs/$ID"
echo "✔ Hotovo: https://github.com/$REPO/releases/tag/$TAG"
