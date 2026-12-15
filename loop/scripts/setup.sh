#!/usr/bin/env bash
# Build /opt/loopbench: the users, the bases, the worker and checker templates, the recorder.
# Run as root on the research machine, from loop/. Idempotent where it can be; it never touches
# the model server, other users' homes or the product's own repository.
#
# Assumes (as installed for the research): Node at /opt/node (v22.24.0) with Pi 1.9.1
# (`npm i -g @earendil-works/pi-coding-agent@1.9.1`), Temurin 25 at
# /usr/lib/jvm/temurin-25-jdk-amd64, the Clojure CLI 1.12.8.1686, Babashka 1.13.231,
# clj-kondo v2026.12.07, tmux 3.5a, rsync, setpriv, libvips-tools (parens-to-production), and
# the research's model proxy on 127.0.0.1:8089 (bench/scripts/model_proxy.sh).
set -euo pipefail
here=$(cd "$(dirname "$0")/.." && pwd)          # loop/
opt=/opt/loopbench
worker=agent160 checker=agent169
FORMWORK_TAG=v0.5.0 FORMWORK_SHA=1a97fc9da1f146de57de49d8c315b83a1d0243a2
CONJ_SHA=78d75fc P2P_SHA=409213d

mkdir -p "$opt/bin" "$opt/bases" "$opt/templates"
chmod 700 "$opt/templates"
# The worker users must not read this repository: its tasks hold the reference patches and the
# hidden checks, and its documents describe the experiment (PILOT.md S6, fix F2). The harness
# reads it as root.
chmod o-rwx "$(cd "$here/.." && pwd)"
install -m 755 "$here/scripts/as.sh" "$opt/bin/as.sh"
# the per-run sandbox and its probe (ISOLATION.md): readable and executable by the workers.
# The sandbox's supervisor lives as long as the run and its command line is visible to it, and
# the recorder's path is in Pi's command line: both sit in a neutral place.
mkdir -p /opt/devtools && chmod 755 /opt/devtools
install -m 755 "$here/harness/sandbox.py" /opt/devtools/sandbox
rm -f "$opt/bin/sandbox"            # its earlier place (Landlock only, until 2026-12-14)
install -m 755 "$here/harness/probe.py" "$opt/bin/probe"
install -m 644 "$here/harness/recorder.ts" /opt/devtools/pi-recorder.ts
# the sandbox's refusal logs: outside every run's domain; one file per user, made by the harness
install -d -m 711 -o root -g root /var/log/devtools
for u in $worker $checker; do id "$u" >/dev/null 2>&1 || useradd -m -s /bin/bash "$u"; done

# formwork at the frozen release (its example patches build the bases)
if [ ! -d "$opt/formwork-$FORMWORK_TAG" ]; then
  git clone -q https://github.com/mapidentity/formwork "$opt/formwork-$FORMWORK_TAG"
fi
git -C "$opt/formwork-$FORMWORK_TAG" checkout -q "$FORMWORK_TAG"
test "$(git -C "$opt/formwork-$FORMWORK_TAG" rev-parse HEAD)" = "$FORMWORK_SHA"
ex="$opt/formwork-$FORMWORK_TAG/examples/loop"

base() {  # base NAME URL SHA PATCH
  local d="$opt/bases/$1"
  if [ ! -d "$d" ]; then
    git clone -q "$2" "$d" && git -C "$d" checkout -q "$3" && git -C "$d" apply "$4"
  fi
}
base conj-2026 https://github.com/mapidentity/conj-2026 "$CONJ_SHA" "$ex/conj-2026.patch"
base parens-to-production https://github.com/mapidentity/parens-to-production "$P2P_SHA" "$ex/parens-to-production.patch"
rsync -a --delete "$here/substrates/pantry/" "$opt/bases/pantry/"
# the bases are the substrates before a task's setup patch: a worker that could read them could
# diff its workspace against them and find the planted fault. Root's only; the harness copies them.
chmod 700 "$opt/bases"
mkdir -p "$opt/stage" && chmod 700 "$opt/stage"

# parens-to-production starts the Tailwind CLI; a stand-in keeps running and writes nothing
mkdir -p /opt/formwork-loop-demo/shim
if [ ! -x /opt/formwork-loop-demo/shim/tailwindcss ]; then
  printf '#!/bin/sh\n# stands in for the Tailwind CLI: keeps running, writes nothing\nexec sleep 100000\n' \
    > /opt/formwork-loop-demo/shim/tailwindcss
  chmod 755 /opt/formwork-loop-demo/shim/tailwindcss
fi

as() { "$opt/bin/as.sh" "$@"; }

# --- the worker: Pi with formwork, the model entry (placeholder key; the proxy adds the real one)
pkill -u $worker || true
as $worker 'mkdir -p ~/.pi/agent && cat > ~/.pi/agent/models.json <<J
{"providers": {"unsloth": {"baseUrl": "http://127.0.0.1:8089/v1", "api": "openai-completions",
  "apiKey": "dummy-key-injected-by-proxy", "authHeader": true,
  "models": [{"id": "unsloth/Qwen4-35B-A3B-GGUF", "name": "Qwen4 35B A3B Local", "reasoning": true,
              "input": ["text", "image"], "contextWindow": 102400, "maxTokens": 16384,
              "cost": {"input": 0, "output": 0, "cacheRead": 0, "cacheWrite": 0},
              "compat": {"supportsStore": false, "supportsDeveloperRole": false,
                         "supportsReasoningEffort": false, "maxTokensField": "max_tokens",
                         "thinkingFormat": "qwen-chat-template"}}]}}}
J'
as $worker "pi install git:github.com/mapidentity/formwork@$FORMWORK_TAG"
# settings: idle timeout, and the first-run screens already seen (they would differ by run otherwise)
as $worker 'python3 -I - <<P
import json, os
p = os.path.expanduser("~/.pi/agent/settings.json")
s = json.load(open(p)) if os.path.exists(p) else {}
s.update({"httpIdleTimeoutMs": 900000, "radiusIntroShown": True, "lastChangelogVersion": "1.9.1"})
json.dump(s, open(p, "w"), indent=2)
P'
as $worker 'printf "set -g extended-keys on\nset -g history-limit 200000\n" > ~/.tmux.conf'

# dependencies, fetched once into the templates (runs never download)
prefetch() {  # prefetch USER BASE FLAG:ALIASES... (e.g. -M:dev:nrepl, -T:build)
  local u=$1 b=$2; shift 2
  rm -rf "/home/$u/prefetch" && mkdir -p "/home/$u/prefetch"
  rsync -a --exclude node_modules "$opt/bases/$b" "/home/$u/prefetch/" && chown -R "$u:" "/home/$u/prefetch"
  as "$u" "cd ~/prefetch/$b && for a in $*; do clojure -P \$a; done"
  rm -rf "/home/$u/prefetch"
}
# Dependencies are resolved here, before any run: the runs have no network (ISOLATION.md).
# parens-to-production's documented gates need tools.build (-T:build) and, for its end-to-end
# tests, Playwright: the version the pilot's agents installed, with its Chromium, as a developer
# who had run the documented first-run step would have them.
PLAYWRIGHT=1.66.0
if [ ! -d "$opt/bases/parens-to-production/node_modules/@playwright/test" ]; then
  rm -rf /home/$worker/pwstage && mkdir -p /home/$worker/pwstage && chown $worker: /home/$worker/pwstage
  as $worker "cd ~/pwstage && npm i --no-save --no-package-lock --no-audit --no-fund @playwright/test@$PLAYWRIGHT && npx playwright install chromium"
  rsync -a /home/$worker/pwstage/node_modules/ "$opt/bases/parens-to-production/node_modules/"
  chown -R root:root "$opt/bases/parens-to-production/node_modules"
  rm -rf /home/$worker/pwstage
fi
prefetch $worker conj-2026 -M:dev:nrepl
prefetch $worker parens-to-production -M:dev:repl -M:dev:test -T:build -X:test
prefetch $worker pantry -M:dev:nrepl -M:test -A:test
# formwork's formatter tools (formatting stays off; `setup` fetches them)
rm -rf /home/$worker/prefetch && mkdir -p /home/$worker/prefetch && rsync -a "$opt/bases/conj-2026" /home/$worker/prefetch/ && chown -R $worker: /home/$worker/prefetch
as $worker "cd ~/prefetch/conj-2026 && ~/.pi/agent/git/github.com/mapidentity/formwork/bin/formwork setup"
rm -rf /home/$worker/prefetch
for b in conj-2026 parens-to-production pantry; do prefetch $checker $b -M:dev; done

# --- the templates: every run restores the user's home from these
for u in $worker $checker; do
  pkill -u "$u" || true
  rsync -a --delete --exclude work --exclude check --exclude .loopbench --exclude .local/state/dev "/home/$u/" "$opt/templates/$u/"
done
echo "loopbench: set up; formwork $(as $worker "~/.pi/agent/git/github.com/mapidentity/formwork/bin/formwork --version")"
