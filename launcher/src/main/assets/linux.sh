# Lancé dans Termux par Multiboot. Arguments :
# conteneur, image Docker, nom d'hôte, puis les textes : remarque, premier démarrage, échec.
# Pour un système livré avec ses outils (Kali) : paquet, question, échec des outils.
name=$1 image=$2 host=$3 note=$4 first=$5 failed=$6 tools=$7 question=$8 broken=$9
red() { printf '\n\033[31m%s\033[0m\n' "$1"; }
fail() { red "$failed"; exit 1; }
present() { proot-distro list --quiet 2>/dev/null | grep -qxF -- "$name"; }
inside() { proot-distro login "$name" -- sh -c "$@"; }
# Vrai si les outils sont là, ou si l'on a choisi de s'en passer
complete() { inside '[ -e /root/.multiboot-minimal ] || [ "$(dpkg-query -W -f="\${db:Status-Status}" "$0" 2>/dev/null)" = installed ]' "$tools"; }

# La question cite la place libre, en Go
free=$(df -Pk "$HOME" 2>/dev/null | awk 'NR == 2 { printf "%d", $4 / 1000000 }')
question=${question/\{free\}/${free:-?}}

[ -n "$note" ] && printf '%s\n\n' "$note"
answer=
new=
if ! present; then
    new=1
    printf '%s ' "${question:-$first}"
    read -r answer || exit 1
    # « search » n'existe que depuis proot-distro 5, qui sait télécharger les images Docker
    if ! proot-distro search --help >/dev/null 2>&1; then
        pkg install -y proot-distro || fail
    fi
    # Un conteneur d'une ancienne version peut porter déjà ce nom
    present || proot-distro install --name "$name" "$image" || fail
fi
if [ -n "$tools" ] && ! complete; then
    if [ -z "$new" ]; then
        printf '%s ' "$question"
        read -r answer || exit 1
    fi
    case $answer in
        [mM]*) inside 'touch /root/.multiboot-minimal' ;;
        *)
            # Empêche la mise en veille de couper une installation qui dure
            termux-wake-lock 2>/dev/null
            # dpkg reprend d'abord ce qu'une coupure aurait laissé à moitié
            inside 'export DEBIAN_FRONTEND=noninteractive
                dpkg --configure -a
                apt-get update &&
                apt-get -y -o Acquire::Retries=5 -o Dpkg::Options::=--force-confold --fix-broken install &&
                apt-get -y -o Acquire::Retries=5 -o Dpkg::Options::=--force-confold install "$0" &&
                apt-get clean' "$tools"
            termux-wake-unlock 2>/dev/null
            complete || red "$broken"
            ;;
    esac
fi
exec proot-distro login --hostname "$host" "$name"
