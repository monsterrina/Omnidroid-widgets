#!/usr/bin/env bash
# One-time integration. Does not sync upstream, create a PR, or push automatically.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
patch=omniwidgets-integration-v1.2.1.patch
if [[ -f omnidroid-app/src/widgets/kotlin/com/omnidroid/app/widgets/HomeWidgets.kt ]]; then
  echo 'Les widgets sont déjà intégrés. Ne réapplique pas le patch.'
  exit 0
fi
if ! git diff --quiet || ! git diff --cached --quiet; then
  echo 'Des modifications suivies par Git sont en cours. Termine-les avant cette migration.' >&2
  exit 1
fi
test -f "$patch" || { echo "Fichier manquant à la racine : $patch" >&2; exit 1; }
echo 'Vérification du patch sur les sources du dépôt…'
if ! git apply --check "$patch"; then
  echo 'Les sources ont changé depuis la V1.2.1, ou un ancien patch a déjà été intégré. Aucune modification appliquée. Ne force pas le patch.' >&2
  exit 1
fi
git apply "$patch"
git add -- \
  omnidroid-app/build.gradle.kts \
  omnidroid-app/src/main/AndroidManifest.xml \
  omnidroid-app/src/main/java/com/omnidroid/app/shared/game/BaseGameActivity.kt \
  omnidroid-app/src/main/java/com/omnidroid/app/shared/game/GameSessionCoordinator.kt \
  omnidroid-app/src/main/java/com/omnidroid/app/shared/library/ArtworkEnrichmentWork.kt \
  omnidroid-app/src/main/java/com/omnidroid/app/shared/library/LibraryIndexWork.kt \
  omnidroid-app/src/main/java/com/omnidroid/app/shared/main/GameLaunchTaskHandler.kt \
  omnidroid-app/src/widgets \
  retrograde-app-shared/src/main/java/com/omnidroid/lib/library/db/dao/GameDao.kt
git diff --cached --check
git diff --cached --stat
git commit -m 'Integrate stable OmniWidgets V1.2.1 as isolated sources'
echo 'Intégration terminée. Exécute git push pour enregistrer le commit dans ton fork.'
