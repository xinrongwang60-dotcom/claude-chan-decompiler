# -*- coding: utf-8 -*-
import subprocess, os
java = r"D:\wxr-workspace\IntelliJ IDEA 2026.1\jbr\bin\java.exe"
javap = java.replace("java.exe", "javap.exe")
jar = r"D:\wxr-workspace\IntelliJ IDEA 2026.1\plugins\java-decompiler\lib\java-decompiler.jar"
classes = [
    "org.jetbrains.java.decompiler.main.extern.IFernflowerPreferences",
    "org.jetbrains.java.decompiler.main.decompiler.ConsoleDecompiler",
    "org.jetbrains.java.decompiler.main.Fernflower",
]
for cls in classes:
    r = subprocess.run([javap, "-p", "-c", "-constants", "-cp", jar, cls], capture_output=True)
    out = (r.stdout + r.stderr).decode("utf-8", "replace")
    print("=====", cls, "exit", r.returncode, "=====")
    print(out[:9000])
