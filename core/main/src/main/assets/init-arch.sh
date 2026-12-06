#!/bin/sh
set -e
export PATH=/bin:/sbin:/usr/bin:/usr/sbin:/usr/local/bin:/usr/local/sbin:/system/bin:/system/xbin
export HOME=/root
# Some rootfs variants omit /etc or ship resolv.conf as a dangling symlink.
# Ensure the parent exists and replace only a broken link before writing DNS.
mkdir -p /etc
if [ -L /etc/resolv.conf ] && [ ! -e /etc/resolv.conf ]; then rm -f /etc/resolv.conf; fi
[ -s /etc/resolv.conf ] || printf 'nameserver 1.1.1.1\nnameserver 8.8.8.8\n' > /etc/resolv.conf
[ -s /etc/hosts ] || printf '127.0.0.1 localhost\n::1 localhost ip6-localhost\n' > /etc/hosts
[ -f /linkerconfig/ld.config.txt ] || { mkdir -p /linkerconfig; : > /linkerconfig/ld.config.txt; }
export PS1='\[\033[1;32m\]\u@rearch\[\033[0m\]:\[\033[1;34m\]\w\[\033[0m\]# '
mkdir -p /etc/pacman.d
if [ -n "$DISTRO_MIRROR" ]; then
  printf 'Server = %s\n' "$DISTRO_MIRROR" > /etc/pacman.d/mirrorlist
fi
if [ ! -s /etc/pacman.d/mirrorlist ]; then
  printf 'Server = http://mirror.archlinuxarm.org/$arch/$repo\n' > /etc/pacman.d/mirrorlist
fi
if command -v pacman-key >/dev/null 2>&1; then
  if [ ! -s /etc/pacman.d/gnupg/pubring.gpg ]; then pacman-key --init; fi
  pacman-key --populate archlinuxarm || true
fi
if [ -f /etc/profile ]; then . /etc/profile; fi
if [ "$#" -eq 0 ]; then
  cd "$HOME"
  : "${LOGIN_SHELL:=/bin/bash}"
  export SHELL="$LOGIN_SHELL"
  if [ -x "$LOGIN_SHELL" ]; then exec "$LOGIN_SHELL" -l; fi
  exec /bin/bash -l
else
  exec "$@"
fi
