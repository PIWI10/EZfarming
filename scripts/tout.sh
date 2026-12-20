#!/usr/bin/env bash
# Construit et teste Moisson pour toutes les versions de Minecraft ; les jars vont dans dist/.
#   scripts/tout.sh            : build + tests JUnit + tests en jeu (une fenêtre ~3 min par version)
#   scripts/tout.sh --sans-jeu : build + tests JUnit seulement
set -euo pipefail
cd "$(dirname "$0")/.."

VERSIONS=($(ls versions | sed "s/\.properties$//" | sort -V))
taches=(build)
if [[ "${1:-}" != "--sans-jeu" ]]; then
	taches+=(runClientGameTest)
fi

mkdir -p dist
version=$(grep '^version=' gradle.properties | cut -d= -f2)
for v in "${VERSIONS[@]}"; do
	echo "== Minecraft $v : ${taches[*]}"
	./gradlew "${taches[@]}" -Pminecraft_version="$v"
	cp "build/libs/ezfarming-${version}+mc${v}.jar" dist/
done
ls -l dist
