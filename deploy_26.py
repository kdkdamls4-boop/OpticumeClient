"""Package and deploy OpticumeClient for Minecraft 26.3 (Mojang/official names, Java 25).

No intermediary, no TinyRemapper: classes compiled against the official-named client jar
are packaged as-is.

Usage: python deploy_26.py [--no-deploy] [--skip-compile] [--classes DIR]
"""
import json
import os
import shutil
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
BUILD = os.path.join(ROOT, "build26")
CLASSES = os.path.join(BUILD, "classes")
RESOURCES = os.path.join(ROOT, "src", "main", "resources")
LIBS_OUT = os.path.join(BUILD, "libs")
JAR_NAME = "opticumeclient-26.3.jar"
APPDATA = os.environ.get("APPDATA") or os.path.join(os.path.expanduser("~"), "AppData", "Roaming")
LAUNCHER = os.path.join(APPDATA, "ElyPrismLauncher")
MODS_DIR = os.path.join(LAUNCHER, "instances", "OPTIMUSPRIME", "minecraft", "mods")


def _read_gradle_properties():
    props = {}
    gp = os.path.join(ROOT, "gradle.properties")
    if os.path.isfile(gp):
        with open(gp, encoding="utf-8") as fh:
            for line in fh:
                line = line.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                k, v = line.split("=", 1)
                props[k.strip()] = v.strip()
    return props


_GRADLE_PROPS = _read_gradle_properties()
MOD_VERSION = _GRADLE_PROPS.get("mod_version", "1.6.0+mc26.3")
LOADER_VERSION = _GRADLE_PROPS.get("loader_version", "0.20.1")
MC_VERSION = _GRADLE_PROPS.get("minecraft_version", "26.3")

MANIFEST = (
    "Manifest-Version: 1.0\r\n"
    "Implementation-Title: OpticumeClient\r\n"
    f"Implementation-Version: {MOD_VERSION}\r\n"
    "Fabric-Jar-Type: classes\r\n"
    "Fabric-Mapping-Namespace: official\r\n"
    f"Fabric-Minecraft-Version: {MC_VERSION}\r\n"
    f"Fabric-Loader-Version: {LOADER_VERSION}\r\n\r\n"
)


def transform_mod_json(text):
    data = json.loads(text.replace("${version}", MOD_VERSION))
    data["depends"] = {
        "fabricloader": f">={LOADER_VERSION}",
        "minecraft": f"~{MC_VERSION}",
        "java": ">=25",
        "fabric-api": "*",
    }
    return json.dumps(data, indent=2, ensure_ascii=False)


def transform_mixin_cfg(text):
    data = json.loads(text)
    data.pop("refmap", None)  # official names: mixin resolves targets directly
    data["compatibilityLevel"] = "JAVA_25"
    return json.dumps(data, indent=2, ensure_ascii=False)


def package(classes_dir, jar_path):
    os.makedirs(os.path.dirname(jar_path), exist_ok=True)
    if os.path.exists(jar_path):
        os.remove(jar_path)
    with zipfile.ZipFile(jar_path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("META-INF/MANIFEST.MF", MANIFEST)
        if os.path.isdir(classes_dir):
            for root, _, files in os.walk(classes_dir):
                for f in files:
                    p = os.path.join(root, f)
                    z.write(p, os.path.relpath(p, classes_dir).replace("\\", "/"))
        for root, _, files in os.walk(RESOURCES):
            for f in files:
                p = os.path.join(root, f)
                arc = os.path.relpath(p, RESOURCES).replace("\\", "/")
                if arc == "META-INF/MANIFEST.MF" or f.endswith(".refmap.json"):
                    continue
                if f == "fabric.mod.json":
                    with open(p, encoding="utf-8") as fh:
                        z.writestr(arc, transform_mod_json(fh.read()).encode("utf-8"))
                elif f.endswith(".mixins.json"):
                    with open(p, encoding="utf-8") as fh:
                        z.writestr(arc, transform_mixin_cfg(fh.read()).encode("utf-8"))
                else:
                    z.write(p, arc)
    return jar_path


def deploy():
    argv = sys.argv[1:]
    classes_dir = CLASSES
    if "--classes" in argv:
        classes_dir = os.path.abspath(argv[argv.index("--classes") + 1])
    if "--skip-compile" not in argv:
        print("Invoking compile_check_26.py...")
        res = subprocess.run([sys.executable, os.path.join(ROOT, "compile_check_26.py")], capture_output=True, text=True)
        if res.returncode != 0:
            print("Compilation check FAILED:")
            print(res.stdout or res.stderr)
            sys.exit(res.returncode)
        print("Compilation check PASSED (0 errors).")

    jar_path = package(classes_dir, os.path.join(LIBS_OUT, JAR_NAME))
    print(f"Built {jar_path} ({os.path.getsize(jar_path)} bytes)")

    if "--no-deploy" in argv:
        return
    if not os.path.isdir(MODS_DIR):
        print(f"Mods dir not found: {MODS_DIR}")
        sys.exit(1)
    # Remove legacy optimusprime jars and duplicate opticumeclient jars to avoid Fabric Loader conflicts
    for f in os.listdir(MODS_DIR):
        low = f.lower()
        if low.endswith(".jar") and ((low.startswith("optimusprime") or low.startswith("opticumeclient")) and f != JAR_NAME):
            old_jar = os.path.join(MODS_DIR, f)
            os.remove(old_jar)
            print(f"REMOVED stale jar from mods dir: {f}")
    target = os.path.join(MODS_DIR, JAR_NAME)
    shutil.copy2(jar_path, target)
    print(f"DEPLOYED: {target}")


if __name__ == "__main__":
    deploy()

