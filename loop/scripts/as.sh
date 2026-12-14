#!/bin/sh
# as.sh USER COMMAND: run COMMAND with bash as USER, in USER's home, with a clean environment
# (none of the caller's variables). Extra variables: pass them as VAR=value in COMMAND.
u=$1; shift
exec setpriv --reuid "$u" --regid "$u" --init-groups \
  env -i HOME=/home/$u USER=$u LOGNAME=$u SHELL=/bin/bash TERM=xterm-256color LANG=C.UTF-8 LC_ALL=C.UTF-8 \
  JAVA_HOME=/usr/lib/jvm/temurin-25-jdk-amd64 \
  PATH=/opt/node/bin:/usr/local/bin:/usr/bin:/bin \
  bash -c 'cd ~ && '"$1"
