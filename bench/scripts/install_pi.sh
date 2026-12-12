#!/usr/bin/env bash
# Installs what the Pi arm (bench.pi) needs outside the repository: Node.js, the Pi coding agent, and
# nginx for model_proxy.sh. Versions are pinned. Safe to run again: it only adds what is missing.
#
#   install_pi.sh           install
#   install_pi.sh status    show what is installed; exit 1 if something is missing or differs
#
# Run as root. Pi is third-party code: npm unpacks it without running package scripts, and it must
# only ever be started as a sandbox user, which bench.pi does. Node and Pi are deliberately not put
# on the default PATH: bench.pi calls them by path, so the sandbox PATH stays the one bench.run uses.
#
# Pi's package has no lockfile, so npm picks the versions of its dependencies at installation time.
set -euo pipefail

NODE_VERSION=22.24.0
NODE_SHA256=d97f6cf3dcda8aac8401ffc168b0e6b6debb387a10816752e40e4bc88de33fa2 # node-v22.24.0-linux-x64.tar.xz
PI_PACKAGE=@earendil-works/pi-coding-agent
PI_VERSION=1.9.1

NODE_DIR=/opt/node-v$NODE_VERSION-linux-x64
NODE_LINK=/opt/node
PI_DIR=$NODE_LINK/lib/node_modules/$PI_PACKAGE

node_version() { "$NODE_LINK/bin/node" --version 2>/dev/null || true; }
# read from the package, so that nothing of Pi runs as root
pi_version() { jq -r .version "$PI_DIR/package.json" 2>/dev/null || true; }
nginx_version() { nginx -v 2>&1 | sed 's/^nginx version: //' || true; }

status() {
  local rc=0
  if [ "$(node_version)" = "v$NODE_VERSION" ]; then
    echo "node   v$NODE_VERSION  $NODE_LINK/bin/node"
  else
    echo "node   wanted v$NODE_VERSION, found '$(node_version)'"; rc=1
  fi
  if [ "$(pi_version)" = "$PI_VERSION" ]; then
    echo "pi     $PI_VERSION  $PI_DIR"
  else
    echo "pi     wanted $PI_VERSION, found '$(pi_version)'"; rc=1
  fi
  if command -v nginx >/dev/null 2>&1; then
    echo "nginx  $(nginx_version)"
  else
    echo "nginx  missing"; rc=1
  fi
  return $rc
}

install() {
  [ "$(id -u)" = 0 ] || { echo "install_pi: must run as root" >&2; exit 1; }

  if ! command -v nginx >/dev/null 2>&1; then
    apt-get update -qq
    DEBIAN_FRONTEND=noninteractive apt-get install -y -qq --no-install-recommends nginx
    # only the instance model_proxy.sh starts is wanted, not the distribution's site on port 80
    service nginx stop >/dev/null 2>&1 || true
  fi

  if [ "$(node_version)" != "v$NODE_VERSION" ]; then
    local tmp tarball=node-v$NODE_VERSION-linux-x64.tar.xz
    tmp=$(mktemp -d)
    curl -fsSL -o "$tmp/$tarball" "https://nodejs.org/dist/v$NODE_VERSION/$tarball"
    echo "$NODE_SHA256  $tmp/$tarball" | sha256sum -c --quiet -
    tar -xJf "$tmp/$tarball" -C /opt --no-same-owner
    rm -rf "$tmp"
    ln -sfn "$NODE_DIR" "$NODE_LINK"
  fi

  if [ "$(pi_version)" != "$PI_VERSION" ]; then
    PATH="$NODE_LINK/bin:$PATH" npm install -g --ignore-scripts --no-fund --no-audit \
      --no-update-notifier "$PI_PACKAGE@$PI_VERSION"
  fi

  status
}

case "${1:-install}" in
  install) install ;;
  status) status ;;
  *) echo "usage: $0 [install|status]" >&2; exit 2 ;;
esac
