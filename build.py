"""Build against the installed Mojang-named NeoForge client using JDK 21."""
from pathlib import Path
import json, os, subprocess, tempfile, zipfile

root = Path(__file__).resolve().parent
instance = os.getenv("MC_GAME")
if not instance and (root / ".mc-game").is_file():
    instance = (root / ".mc-game").read_text(encoding="utf-8-sig").strip()
if not instance:
    raise SystemExit("Set MC_GAME to your NeoForge instance directory. See README.md.")
game = Path(instance).expanduser().resolve()
mc = game.parents[1]
lib = mc / "libraries"
meta = json.loads((game / (game.name + ".json")).read_text(encoding="utf-8-sig"))
target = root / "BookScout-1.2.0-neoforge-1.21.1.jar"

def libraries():
    result = {}
    for entry in meta["libraries"]:
        name = entry["name"].split(":")
        if "natives-" in entry["name"] and not entry["name"].endswith("natives-windows"):
            continue
        path = lib / entry["downloads"]["artifact"]["path"]
        if path.exists():
            result[tuple(name[:2] + name[3:])] = path
    return list(result.values())

def compile_java(sources, dest, extra=()):
    with tempfile.TemporaryDirectory() as tmp:
        out = Path(tmp)
        rt = next((game / "mods").glob("Retraining-neoforge-1.21-2.0.0.jar"))
        nf = lib / "net/neoforged/neoforge/21.1.248"
        client = next((lib / "net/minecraft/client/1.21.1-20240808.144430").glob("*srg.jar"))
        cp = [*extra, rt, *nf.glob("*-client.jar"), *nf.glob("*-universal.jar"), client, *libraries()]
        # Keep the JDK argument file ASCII, including on a Chinese Windows system.
        import shutil
        shutil.copyfile(rt, out / "retraining.jar")
        cp[cp.index(rt)] = out / "retraining.jar"
        jei = next((game / "mods").glob("jei-1.21.1-neoforge-*.jar"))
        shutil.copyfile(jei, out / "jei.jar")
        cp.append(out / "jei.jar")
        args = out / "javac.args"
        args.write_text('-cp "' + os.pathsep.join(p.as_posix() for p in cp) + '"', encoding="utf-8")
        classes = out / "classes"
        subprocess.run(["javac", "-proc:none", "--release", "21", "-encoding", "UTF-8",
                        "@" + str(args), "-d", str(classes), *sources], check=True)
        with zipfile.ZipFile(dest, "w", zipfile.ZIP_DEFLATED) as z:
            for path in sorted(classes.rglob("*.class")):
                z.write(path, path.relative_to(classes))

if __name__ == "__main__":
    compile_java(sorted((root / "src").rglob("*.java")), target)
    resources = root / "resources"
    with zipfile.ZipFile(target, "a", zipfile.ZIP_DEFLATED) as z:
        for path in sorted(resources.rglob("*")):
            if path.is_file():
                z.write(path, path.relative_to(resources))
    print(target)
