#!/bin/bash
# Nahraje HealthForge na GitHub (krovak1/healthforge). GitHub pak sám sestaví a vyzkouší APK. Vydání dělá vse.sh.
set -e
cd "$(dirname "$0")"
REPO="krovak1/healthforge"
VER=$(grep -m1 versionName app/build.gradle.kts | sed -E 's/.*"(.+)".*/\1/')
[ -d .git ] || { git init -b main; git config core.autocrlf input; }
if ! git remote get-url origin >/dev/null 2>&1; then
  if command -v gh >/dev/null && ! gh repo view "$REPO" >/dev/null 2>&1; then
    gh repo create "$REPO" --public --source . --remote origin --description "HealthForge: zdraví, digitální rovnováha a 26 widgetů pro Android, Health Connect, bez internetu"
  else
    git remote add origin "https://github.com/$REPO.git"
  fi
fi
# složka rozbalená ze zipu naváže na historii z GitHubu, soubory zůstanou, jak jsou
if ! git rev-parse -q --verify HEAD >/dev/null && git fetch -q origin main 2>/dev/null; then git update-ref refs/heads/main FETCH_HEAD; fi
git add -A
git commit -m "${1:-HealthForge $VER}" || echo "Žádné změny k uložení."
if git ls-remote --exit-code --heads origin main >/dev/null 2>&1; then
  git fetch -q origin main
  git merge-base --is-ancestor origin/main HEAD 2>/dev/null || { echo "Na GitHubu je novější verze. Nejdřív: git pull --rebase origin main"; exit 1; }
fi
git push -u origin main
echo "✔ Hotovo: https://github.com/$REPO"
