#!/usr/bin/env bash
# Play the in-game test without a window on your desktop: a headless Wayland compositor (sway) gets
# its own socket and the game renders into it. Same setup as .github/workflows/ingame.yml.
#
#   scripts/ingame.sh            every supported Minecraft version, one after the other
#   scripts/ingame.sh 26.4 26.1.2
#
# Extra environment: MOISSON_GRADLE_ARGS (passed to gradle), MOISSON_SOFTWARE=1 (software rendering, like CI).
# Logs and screenshots of each version are copied to build/ingame/<mc>/.
set -uo pipefail
cd "$(dirname "$0")/.."

if [ "$#" -gt 0 ]; then
	versions=("$@")
else
	versions=()
	for file in versions/*.properties; do
		name=${file##*/}
		versions+=("${name%.properties}")
	done
fi

runtime=$(mktemp -d)
chmod 700 "$runtime"
printf 'output HEADLESS-1 resolution 1280x720\n' > "$runtime/sway.conf"
XDG_RUNTIME_DIR="$runtime" WLR_BACKENDS=headless WLR_LIBINPUT_NO_DEVICES=1 WLR_RENDERER=pixman LIBSEAT_BACKEND=noop \
	sway -c "$runtime/sway.conf" > "$runtime/sway.log" 2>&1 &
sway_pid=$!
cleanup() {
	kill "$sway_pid" 2>/dev/null
	rm -r -f -- "$runtime"
}
trap cleanup EXIT
socket=
for _ in $(seq 1 100); do
	socket=$(ls "$runtime" 2>/dev/null | grep -m1 -E '^wayland-[0-9]+$')
	[ -n "$socket" ] && break
	sleep 0.2
done
if [ -z "$socket" ]; then
	cat "$runtime/sway.log"
	exit 1
fi

# 26.3+ try Vulkan first; a headless compositor has no Vulkan presentation: the runner below sets
# VK_DRIVER_FILES=/dev/null so the game falls back to OpenGL.

mkdir -p build/ingame
swaysock=$(ls "$runtime"/sway-ipc.*.sock 2>/dev/null | head -1)
status=0
for mc in "${versions[@]}"; do
	echo "==> In-game test, Minecraft $mc"
	# Started by sway itself, so the game also gets sway's XWayland (Minecraft 26.1/26.2 use GLFW on X11).
	done_file="$runtime/done-$mc"
	cat > "$runtime/run-$mc.sh" <<RUN
#!/usr/bin/env bash
cd "$PWD"
export JAVA_HOME="${JAVA_HOME:-}" PATH="$PATH"
export SDL_VIDEO_DRIVER=wayland ALSOFT_DRIVERS=null VK_DRIVER_FILES=/dev/null VK_ICD_FILENAMES=/dev/null
export MOISSON_SCENARIOS="${MOISSON_SCENARIOS:-}" MOISSON_TEST_PORT="${MOISSON_TEST_PORT:-25593}" MOISSON_VIDEO="${MOISSON_VIDEO:-}"
${MOISSON_SOFTWARE:+export LIBGL_ALWAYS_SOFTWARE=1}
./gradlew runClientGameTest -Pminecraft_version="$mc" --no-daemon --console=plain ${MOISSON_GRADLE_ARGS:-} > "$runtime/gradle-$mc.log" 2>&1
echo \$? > "$done_file"
RUN
	chmod +x "$runtime/run-$mc.sh"
	swaymsg -s "$swaysock" exec "$runtime/run-$mc.sh" > /dev/null
	while [ ! -f "$done_file" ]; do sleep 2; done
	cat "$runtime/gradle-$mc.log"
	if [ "$(cat "$done_file")" = 0 ]; then
		result=PASS
	else
		result=FAIL
		status=1
	fi
	out="build/ingame/$mc"
	mkdir -p "$out" && find "$out" -mindepth 1 -delete
	cp -r build/run/clientGameTest/screenshots/. "$out/" 2>/dev/null
	cp build/run/clientGameTest/logs/latest.log "$out/" 2>/dev/null
	echo "==> Minecraft $mc: $result"
	echo "$(date +%H:%M) $mc $result" >> build/ingame/summary.txt
done
exit $status
