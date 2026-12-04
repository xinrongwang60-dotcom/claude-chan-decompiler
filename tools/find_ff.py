# -*- coding: utf-8 -*-
import os, glob, subprocess
print("remote:", subprocess.run(["git", "-C", r"D:\wxr-tools\decompiler-cn", "config", "--get", "remote.origin.url"],
                                capture_output=True).stdout.decode("utf-8", "replace").strip())
for p in glob.glob(r"D:\wxr-workspace\IntelliJ IDEA*\plugins\java-decompiler\lib\java-decompiler.jar"):
    print("jar:", p, os.path.getsize(p))
for p in [r"D:\jdk8\jdk8u512-b09\bin\java.exe", r"D:\wxr-workspace\IntelliJ IDEA\jbr\bin\java.exe"]:
    print("java:", p, os.path.isfile(p))
