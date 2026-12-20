"""Headless OpticumeClient Design Sandbox runner (no Minecraft / Vulkan launch required).

Usage:
    python3 tools/design_sandbox.py [--all] [--theme NAME] [--out DIR]
"""
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, ROOT)

from compile_check_26 import BUILD, CLASSES, JAVAC, build_classpath, compile_sources  # noqa: E402

SANDBOX_SRC = os.path.join(ROOT, "tools", "design_sandbox", "DesignSandboxMain.java")
SANDBOX_CLASSES = os.path.join(BUILD, "sandbox-classes")
RESOURCES = os.path.join(ROOT, "src", "main", "resources")


def _resolve_java():
    bin_dir = os.path.dirname(JAVAC)
    exe = "java.exe" if sys.platform == "win32" else "java"
    return os.path.join(bin_dir, exe)


def main():
    if not os.path.isdir(CLASSES) or not os.listdir(CLASSES):
        print("build26/classes missing; run compile_check_26.py first.")
        return 2

    os.makedirs(SANDBOX_CLASSES, exist_ok=True)
    print("Compiling DesignSandboxMain...")
    res, _ = compile_sources(
        [SANDBOX_SRC],
        out_dir=SANDBOX_CLASSES,
        log_path=os.path.join(BUILD, "sandbox_compile_errors.log"),
        extra_cp=[CLASSES],
    )
    if res.returncode != 0:
        print(res.stderr or res.stdout)
        return res.returncode

    runtime_cp = [SANDBOX_CLASSES, CLASSES, RESOURCES] + build_classpath()
    runtime_cp = [p for p in dict.fromkeys(runtime_cp) if os.path.exists(p)]
    cmd = [
        _resolve_java(),
        "-Djava.awt.headless=true",
        "-Dfile.encoding=UTF-8",
        "-cp",
        os.pathsep.join(runtime_cp),
        "tools.design_sandbox.DesignSandboxMain",
    ] + sys.argv[1:]
    print("Running Opticume Design Sandbox...")
    return subprocess.run(cmd, check=False, cwd=ROOT).returncode


if __name__ == "__main__":
    sys.exit(main())
