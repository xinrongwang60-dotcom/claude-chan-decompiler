# -*- coding: utf-8 -*-
import glob, os, subprocess
jars = glob.glob(r"D:\wxr-workspace\IntelliJ IDEA 2026.1\jbr\bin\java.exe")
java = jars[0] if jars else r"D:\wxr-workspace\IntelliJ IDEA 2026.1\jbr\bin\java.exe"
print("java exe:", java, os.path.isfile(java), flush=True)
jar = r"D:\wxr-workspace\IntelliJ IDEA 2026.1\plugins\java-decompiler\lib\java-decompiler.jar"
cmd = [java, "-cp", jar,
       "org.jetbrains.java.decompiler.main.decompiler.ConsoleDecompiler", "-h"]
r = subprocess.run(cmd, capture_output=True, timeout=60)
print("exit:", r.returncode)
print("STDOUT:\n" + r.stdout.decode("utf-8", "replace")[:6000])
print("STDERR:\n" + r.stderr.decode("utf-8", "replace")[:6000])
