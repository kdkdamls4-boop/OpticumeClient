"""Compile and run standalone JDK 25 Java unit tests for OpticumeClient.

Usage:
    python run_java_tests_26.py [--compile]
"""
import glob
import os
import subprocess
import sys

from compile_check_26 import (
    BUILD,
    CLASSES,
    JAVAC,
    ROOT,
    build_classpath,
    compile_sources,
)

TESTS_SRC = os.path.join(ROOT, "tests_java")
TEST_CLASSES = os.path.join(BUILD, "test-classes")
RESOURCES = os.path.join(ROOT, "src", "main", "resources")


def _resolve_java_bin(javac_path):
    if not javac_path:
        return None
    bin_dir = os.path.dirname(javac_path)
    exe = "java.exe" if sys.platform == "win32" else "java"
    cand = os.path.join(bin_dir, exe)
    return cand if os.path.exists(cand) else None


def main():
    force_compile = "--compile" in sys.argv[1:]
    if not JAVAC or not os.path.exists(JAVAC):
        print(f"JDK 25 javac not found: {JAVAC}")
        return 2
    java_bin = _resolve_java_bin(JAVAC)
    if not java_bin:
        print(f"JDK 25 java runtime not found next to {JAVAC}")
        return 2

    if force_compile or not os.path.isdir(CLASSES) or not os.listdir(CLASSES):
        main_sources = glob.glob(os.path.join(ROOT, "src", "main", "java", "**", "*.java"), recursive=True)
        print(f"Compiling {len(main_sources)} main sources before Java tests...")
        res, _ = compile_sources(main_sources, out_dir=CLASSES, log_path=os.path.join(BUILD, "compile_errors.log"))
        if res.returncode != 0:
            print(res.stderr[-2000:])
            return res.returncode

    test_sources = sorted(glob.glob(os.path.join(TESTS_SRC, "**", "*.java"), recursive=True))
    if not test_sources:
        print(f"No Java test files found under {TESTS_SRC}")
        return 2

    print(f"Compiling {len(test_sources)} Java test sources...")
    res, _ = compile_sources(
        test_sources,
        out_dir=TEST_CLASSES,
        log_path=os.path.join(BUILD, "test_compile_errors.log"),
        extra_cp=[CLASSES],
    )
    if res.returncode != 0:
        print("Java test compilation FAILED:")
        print((res.stderr or res.stdout)[-3000:])
        return res.returncode

    runtime_cp = [TEST_CLASSES, CLASSES, RESOURCES] + build_classpath()
    runtime_cp = [p for p in dict.fromkeys(runtime_cp) if os.path.exists(p)]
    cmd = [
        java_bin,
        "-Dfile.encoding=UTF-8",
        "-Dstdout.encoding=UTF-8",
        "-Dstderr.encoding=UTF-8",
        "-cp",
        os.pathsep.join(runtime_cp),
        "dev.opticumeclient.tests.TestRunner",
    ]
    print("Running dev.opticumeclient.tests.TestRunner...")
    run_res = subprocess.run(cmd, check=False, cwd=ROOT)
    return run_res.returncode


if __name__ == "__main__":
    sys.exit(main())
