#!/bin/sh
# Runs on the server, fed by deploy.sh: activates an uploaded release and returns to the
# previous one when the new one does not answer.
set -eu
commit=$1 address=$2
cd "$HOME/boyama"
release=releases/$commit
previous=$(readlink current 2>/dev/null || true)

# One Python environment per set of requirements, shared by the releases that pin the same ones.
venv=venvs/$(sha256sum "$release/server/requirements.txt" | cut -c1-16)
if [ ! -f "$venv/ready" ]; then
    rm -rf "$venv"
    mkdir -p venvs
    if command -v python3.13 >/dev/null; then
        python3.13 -m venv "$venv"
    else
        "$HOME/.uv/bin/uv" venv -q --seed --python 3.13 "$venv"
    fi
    "$venv/bin/python" -m pip install -q -r "$release/server/requirements.txt"
    touch "$venv/ready"
fi
ln -sfn "../../$venv" "$release/venv"

# A release that cannot be imported or set up is refused while the old one keeps running.
(umask 077
 cd "$release/server"
 ../venv/bin/python -c "import serve"
 ../venv/bin/python setup_instance.py --home "$HOME/boyama" \
     --connection "$HOME/boyama/production.properties" --public-ip "$address")

activate() {
    install -D -m 644 "$1/server/deploy/boyama.service" "$HOME/.config/systemd/user/boyama.service"
    ln -sfn "$1" current.new
    mv -T current.new current
    systemctl --user daemon-reload
    systemctl --user enable -q boyama
    systemctl --user restart boyama
}

healthy() {
    for attempt in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do
        curl -fs --max-time 3 --cacert identity/ca.pem https://127.0.0.1:18443/health >/dev/null && return 0
        sleep 1
    done
    return 1
}

activate "$release"
if ! healthy; then
    echo "Yeni sürüm yanıt vermedi: $commit" >&2
    if [ -n "$previous" ] && [ "$previous" != "$release" ] && activate "$previous" && healthy; then
        echo "Önceki sürüme dönüldü: ${previous##*/}" >&2
    fi
    exit 1
fi

# The five newest releases stay for going back; environments no release uses are removed.
touch "$release"
ls -1dt releases/*/ | tail -n +6 | xargs -r rm -rf
for environment in venvs/*/; do
    ls -l releases/*/venv | grep -q "/${environment%/}\$" || rm -rf "$environment"
done
echo "Etkin sürüm: $commit"
[ -z "$previous" ] || [ "$previous" = "$release" ] || echo "Bir önceki sürüm: ${previous##*/}"
