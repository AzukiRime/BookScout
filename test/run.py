from pathlib import Path
import sys, os, shutil, subprocess, zipfile
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from build import game, lib, meta, mc, root, target, libraries, compile_java

test = root.parent / "_bookscout_test"
mods = test / "mods"
mods.mkdir(parents=True,exist_ok=True)
(test / "natives").mkdir(exist_ok=True)
(test / "options.txt").write_text("version:3955\nlang:zh_cn\nonboardAccessibility:false\ntutorialStep:none\nenableVsync:false\nmaxFps:30\nguiScale:2\npauseOnLostFocus:false\n")
(test / "config/bookscout.properties").unlink(missing_ok=True)
for dep in ["Retraining-*.jar","FarmersDelight-*.jar","jei-*.jar"]:
    shutil.copy2(next((game/"mods").glob(dep)),mods)
shutil.copy2(target,mods/"bookscout.jar")
harness = mods / "smoke.jar"
compile_java([root / "test/Smoke.java"], harness)
with zipfile.ZipFile(harness,"a",zipfile.ZIP_DEFLATED) as z:
    z.writestr("META-INF/neoforge.mods.toml",'modLoader="javafml"\nloaderVersion="[4,)"\nlicense="MIT"\n[[mods]]\nmodId="booktest"\nversion="1.0"\ndisplayName="BookScout Test"\n')
    # Limit the TEST world pool so a real mod enchantment is rolled quickly.
    z.writestr("data/minecraft/tags/enchantment/tradeable.json",'{"replace":true,"values":["farmersdelight:backstabbing"]}')

args=[s for s in meta["arguments"]["jvm"] if isinstance(s,str)]
params=dict(natives_directory=(test/"natives").as_posix(),launcher_name="smoke",launcher_version="1",version_name="1.21.1",library_directory=lib.as_posix(),classpath_separator=";",classpath=";".join(p.as_posix() for p in libraries()))
for k,v in params.items():args=[a.replace("$"+"{"+k+"}",v) for a in args]
args=["-Xmx2400m","-Xms400m","-Dfile.encoding=UTF-8","-Duser.language=en","-Duser.country=US",*args,meta["mainClass"],"--username","BookTest","--version","1.21.1","--gameDir",test.as_posix(),"--assetsDir",(mc/"assets").as_posix(),"--assetIndex",meta["assetIndex"]["id"],"--uuid","0"*31+"1","--accessToken","0","--userType","legacy","--versionType","release","--width","854","--height","480",*meta["arguments"]["game"][-10:]]
if "--serial" in sys.argv:
    args[:0] = ["-Dbookscout.serial=true", "-Dbooktest.sample=30"]
(test/"args.txt").write_text("\n".join('"'+a+'"' for a in args))
with open(test/"console.log","w") as output:
    r=subprocess.run(["java","@args.txt"],cwd=test,stdout=output,stderr=subprocess.STDOUT,timeout=150)
print("status",r.returncode)
assert "BOOK_PASS" in (test/"console.log").read_text(errors="replace")
