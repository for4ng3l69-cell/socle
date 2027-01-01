# Lancé dans Termux par Multiboot. Arguments :
# conteneur, image Docker, nom d'hôte, puis les textes : remarque, premier démarrage, échec.
name=$1 image=$2 host=$3 note=$4 first=$5 failed=$6
fail() { printf '\n\033[31m%s\033[0m\n' "$failed"; exit 1; }

[ -n "$note" ] && printf '%s\n\n' "$note"
if ! proot-distro list --quiet 2>/dev/null | grep -qxF -- "$name"; then
    printf '%s ' "$first"
    read -r _ || exit 1
    # « search » n'existe que depuis proot-distro 5, qui sait télécharger les images Docker
    if ! proot-distro search --help >/dev/null 2>&1; then
        pkg install -y proot-distro || fail
    fi
    # Un conteneur d'une ancienne version peut porter déjà ce nom
    proot-distro list --quiet 2>/dev/null | grep -qxF -- "$name" ||
        proot-distro install --name "$name" "$image" || fail
fi
exec proot-distro login --hostname "$host" "$name"
