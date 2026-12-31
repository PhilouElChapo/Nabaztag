"""Contrôle obligatoire avant chaque envoi : les règles PhilFactory appliquées à Nabaztag+ (modèle : PhilCut).

    python3 outils_dev/avant_envoi.py              règles, compilation et essais
    python3 outils_dev/avant_envoi.py --rapide     règles seulement (lancé aussi par GitHub, qui bloque la publication)
    python3 outils_dev/avant_envoi.py --installer  git refuse désormais un envoi qui ne passe pas ce contrôle

Méthode : on envoie d'abord sur la branche « essai » (règles ci-dessous, puis GitHub compile et essaie, sans publier).
L'envoi sur « main », qui publie, est refusé tant que GitHub n'a pas réussi tous les essais de ce même commit.
"""
import glob
import os
import re
import subprocess
import sys

RACINE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
os.chdir(RACINE)
MAIN = "android/app/src/main"
KT = sorted(glob.glob(MAIN + "/java/**/*.kt", recursive=True))

# Sécurité : toute permission ajoutée doit l'être ici aussi, avec sa raison
PERMISSIONS = {
    MAIN + "/AndroidManifest.xml": {"INTERNET", "ACCESS_NETWORK_STATE", "POST_NOTIFICATIONS",   # Terrier ; écoute en fond avec du réseau ; confirmation oui ou non
                                       "RECEIVE_BOOT_COMPLETED", "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION"},   # surveillance du lapin et arrivées (demandé le 31/12/2026)
    "android/app/src/github/AndroidManifest.xml": {"REQUEST_INSTALL_PACKAGES", "UPDATE_PACKAGES_WITHOUT_USER_ACTION"},  # mise à jour
}
# Appli distribuée : rien de l'auteur dans l'interface. Les lignes du dépôt GitHub sont exclues.
PERSONNEL = re.compile(r"philippe|delaye|saint-vallier|cannes|pharmacie|0019db", re.I)
CLEFS = re.compile(r"sk-ant-[\w-]{10}|AIza[\w-]{20}|APA91[\w-]{20}|BEGIN (RSA |EC )?PRIVATE KEY")
MAJUSCULES = re.compile(r"[ÀÂÉÈÊËÎÏÔÙÛÇ]")


def lire(p):
    with open(p, encoding="utf-8") as h:
        return h.read()


def git(*a):
    return subprocess.run(["git", *a], capture_output=True, text=True).stdout


def regles():
    f = []
    version = lire("android/version.txt").strip()
    if f"## {version}\n" not in lire("docs/nouveautes.md"):
        f.append(f"docs/nouveautes.md ne parle pas de la {version}")
    if git("diff", "--name-only", "origin/main", "--", "android/app/src/main") and git("show", "origin/main:android/version.txt").strip() == version:
        f.append(f"l'appli change mais pas son numéro ({version})")
    for p in git("ls-files", "-co", "--exclude-standard").split("\n"):
        if p and os.path.isfile(p) and not p.endswith((".png", ".jpg", ".ico")) and p != "outils_dev/avant_envoi.py":
            if CLEFS.search(open(p, encoding="utf-8", errors="ignore").read()):
                f.append(f"clef secrète dans {p}")
        if p.endswith((".jks", ".keystore")):
            f.append(f"clef de signature dans le dépôt : {p}")
    for p, permises in PERMISSIONS.items():
        de_trop = set(re.findall(r'uses-permission[^>]*"android\.permission\.(\w+)"', lire(p))) - permises
        if de_trop:
            f.append(f"permission non justifiée dans {p} : {', '.join(sorted(de_trop))}")
    m = lire(MAIN + "/AndroidManifest.xml")
    if 'allowBackup="false"' not in m:
        f.append("les sauvegardes Android emporteraient le jeton (allowBackup)")
    # MainActivity (icone de l'appli) et Declencheur (Tasker, protege par une clef tiree au hasard)
    if m.count('android:exported="true"') != 2:
        f.append("un composant de plus est ouvert aux autres applis : à justifier ici")
    for p in KT:
        t = lire(p)
        n = os.path.basename(p)
        for i, l in enumerate(t.split("\n"), 1):
            if l.strip().startswith(("//", "*", "/*", "package", "import")):
                continue
            textes = " ".join(re.findall(r'"([^"]*)"', l))
            if "PhilouElChapo" not in textes and PERSONNEL.search(textes):
                f.append(f"{n}:{i} : donnée personnelle dans l'interface")
            if MAJUSCULES.search(textes):
                f.append(f"{n}:{i} : majuscule accentuée")
            if re.search(r"\bclés?\b", textes):
                f.append(f"{n}:{i} : écrire « clef »")
            if '"http://' in l:
                f.append(f"{n}:{i} : adresse non chiffrée")
        if "PasswordVisualTransformation()" in t and "VisualTransformation.None" not in t:
            f.append(f"{n} : champ masqué sans œil pour l'afficher")
        if "TextOverflow.Ellipsis" in t:
            f.append(f"{n} : texte coupé par des points de suspension")
    return f


def fabriquer():
    r = subprocess.run(["gradle", "--no-daemon", "-q", "testGithubReleaseUnitTest", "assembleGithubRelease", "lintVitalGithubRelease",
                        "compileGithubDebugAndroidTestKotlin"], cwd="android", capture_output=True, text=True)
    if r.returncode == 0:
        return []
    l = [x for x in (r.stdout + r.stderr).split("\n") if re.search(r"^e: |error:|FAILED|went wrong|Could not|expected", x)]
    return ["fabrication : " + x[:300] for x in l[:12]] or ["fabrication impossible : " + r.stderr[-400:]]


if "--installer" in sys.argv:
    p = ".git/hooks/pre-push"
    with open(p, "w", encoding="utf-8") as h:
        h.write("#!/bin/sh\nexec python3 outils_dev/avant_envoi.py --envoi\n")
    os.chmod(p, 0o755)
    print("Contrôle installé : un envoi qui échoue est refusé.")
    sys.exit()
fautes = regles()
if "--envoi" in sys.argv:
    for l in sys.stdin.read().splitlines():
        _, sha, cible, _ = l.split()
        if cible == "refs/heads/main" and set(sha) != {"0"}:
            v = subprocess.run(["gh", "api", f"repos/PhilouElChapo/Nabaztag/actions/workflows/android.yml/runs?head_sha={sha}", "--jq",
                                "[.workflow_runs[].conclusion]|index(\"success\")!=null"], capture_output=True, text=True).stdout.strip()
            if v != "true":
                fautes.append(f"GitHub n'a pas encore validé {sha[:7]} : l'envoyer d'abord sur la branche essai")
elif not fautes and "--rapide" not in sys.argv:
    fautes = fabriquer()
for x in fautes:
    print(("::error title=Règles::" if os.environ.get("GITHUB_ACTIONS") else "✕ ") + x)
print(f"{len(fautes)} faute(s) — " + ("NE PAS ENVOYER" if fautes else "envoi possible"))
sys.exit(1 if fautes else 0)
