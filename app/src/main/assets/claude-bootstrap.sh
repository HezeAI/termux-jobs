#!/bin/bash
# Sourced only by a user-created Claude session in Ubuntu. No system installation.
source "${BASH_SOURCE[0]%/*}/agent-download.sh" || return $?
source "${BASH_SOURCE[0]%/*}/agent-cli-resolver.sh" || return $?
_jobs_claude_managed=$(jobs_agent_cli_managed claude) || _jobs_claude_managed=
_jobs_claude_binary=$_jobs_claude_managed
if [ -z "$_jobs_claude_binary" ]; then
    _jobs_claude_binary=$(jobs_agent_cli_private claude) ||
        _jobs_claude_binary=$(jobs_agent_cli_private_path claude) || return $?
fi
_jobs_claude_prepare() (
    set -eu
    if declare -F jobs_agent_stage >/dev/null;then jobs_agent_stage installing-components;fi
    root="$HOME/.local/share/termux-jobs/claude-code"
    mkdir -p "$root" || exit $?
    chmod 700 "$root" || exit $?
    say() { if [ "${JOBS_CLAUDE_LANGUAGE:-en}" = ru ]; then printf '%s\n' "$1"; else printf '%s\n' "$2"; fi; }
    for tool in curl tar sha256sum flock; do
        command -v "$tool" >/dev/null || { say "Не найден компонент: $tool" "Missing component: $tool" >&2; exit 1; }
    done
    exec 9>"$root/install.lock" || exit $?
    flock 9 || exit $?
    stage=$(mktemp -d "$root/.install-XXXXXXXX") || exit $?
    trap 'rm -rf -- "$stage"' EXIT
    binary=$_jobs_claude_binary
    directory=${binary%/*}
    version=${directory##*/}
    case "$version" in
        2.1.296) binary_hash=f1f6e96e0d8342b9dbf41d7e88255397a6a52ce3d8736ad6a4c6b59c9b62fefa;;
        *) binary_hash=6016f90cac783e367fb1aa97c768a2efb94a0128a5b46b70fb3d8fcbbd9dd444;;
    esac
    if [ -z "$_jobs_claude_managed" ] && [ ! -e "$directory" ] && [ ! -L "$directory" ]; then
        [ "$version" = "$(jobs_agent_cli_pinned_version claude)" ] || exit 1
        say 'Установка Claude Code…' 'Installing Claude Code…'
        jobs_agent_download claude-cli "$stage/claude.tgz" "https://registry.npmjs.org/@anthropic-ai/claude-code-linux-arm64/-/claude-code-linux-arm64-$version.tgz" || exit $?
        printf '%s  %s\n' 5460d42c696670f4fd2a7ec619719edda14a576b28ee3c289b348ade96efbf6d "$stage/claude.tgz" | sha256sum -c - >/dev/null || exit $?
        mkdir "$stage/runtime" || exit $?
        tar -xzf "$stage/claude.tgz" --no-same-owner -C "$stage/runtime" --strip-components=1 package/claude || exit $?
        printf '%s  %s\n' "$binary_hash" "$stage/runtime/claude" | sha256sum -c - >/dev/null || exit $?
        chmod 700 "$stage/runtime/claude" || exit $?
        [ "$(DISABLE_AUTOUPDATER=1 CLAUDE_CONFIG_DIR="$stage/probe" "$stage/runtime/claude" --version)" = "$version (Claude Code)" ] || exit 1
        mv -T -- "$stage/runtime" "$directory" || exit $?
    fi
    # Preserve any existing mismatched runtime; never silently overwrite it.
    if [ -z "$_jobs_claude_managed" ]; then
        printf '%s  %s\n' "$binary_hash" "$binary" | sha256sum -c - >/dev/null || exit $?
    fi
    node=$(type -P node || true)
    if [ -z "$node" ] || ! "$node" -e 'process.exit(Number(process.versions.node.split(".")[0])>=20?0:1)' >/dev/null 2>&1; then
        node="$root/node-v22.22.1-linux-arm64/bin/node"
        if [ ! -e "$root/node-v22.22.1-linux-arm64" ]; then
            say 'Установка компонента управления Claude…' 'Installing the Claude session controller…'
            jobs_agent_download node "$stage/node.tar.xz" 'https://nodejs.org/dist/v22.22.1/node-v22.22.1-linux-arm64.tar.xz' || exit $?
            printf '%s  %s\n' 0f3550d58d45e5d3cf7103d9e3f69937f09fe82fb5dd474c66a5d816fa58c9ee "$stage/node.tar.xz" | sha256sum -c - >/dev/null || exit $?
            tar -xJf "$stage/node.tar.xz" --no-same-owner -C "$stage" || exit $?
            mv "$stage/node-v22.22.1-linux-arm64" "$root/" || exit $?
        fi
        "$node" -e 'process.exit(Number(process.versions.node.split(".")[0])>=20?0:1)' || exit $?
    fi
    if declare -F jobs_agent_stage >/dev/null;then jobs_agent_stage checking-cli;fi
    [ "$(DISABLE_AUTOUPDATER=1 CLAUDE_CONFIG_DIR="$stage/probe" "$binary" --version)" = "$version (Claude Code)" ] || exit 1
    printf '%s\n' "$node" > "$root/controller-node" || exit $?
    chmod 600 "$root/controller-node" || exit $?
    say 'Claude Code готов. Авторизация выполняется в терминале.' 'Claude Code is ready. Sign in in the terminal.'
)
_jobs_claude_prepare
_jobs_claude_status=$?
[ "$_jobs_claude_status" -eq 0 ] || return "$_jobs_claude_status"
unset _jobs_claude_status
export JOBS_CLAUDE_BINARY="$_jobs_claude_binary"
export JOBS_CLAUDE_NODE="$(cat "$HOME/.local/share/termux-jobs/claude-code/controller-node")"
if declare -F jobs_agent_stage >/dev/null;then jobs_agent_stage ready;fi
unset -f _jobs_claude_prepare
unset _jobs_claude_managed _jobs_claude_binary
