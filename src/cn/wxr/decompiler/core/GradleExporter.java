/**
 * GradleExporter —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import cn.wxr.decompiler.engine.EngineLog;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 从反编译源码生成可打开的 Gradle 工程骨架；依赖由 import 自动推断 */
public final class GradleExporter {
    public static final class Result {
        public File root;
        public boolean android;
        public int javaFiles;
        public int resFiles;
        public String packageName = "";
        public final List<String> deps = new ArrayList<String>();
    }

    private static final String[][] DEP_MAP = {
            {"com.google.gson.", "com.google.code.gson:gson:2.10.1"},
            {"org.apache.commons.lang3.", "org.apache.commons:commons-lang3:3.14.0"},
            {"org.apache.commons.io.", "commons-io:commons-io:2.15.1"},
            {"org.apache.commons.codec.", "commons-codec:commons-codec:1.16.0"},
            {"okhttp3.", "com.squareup.okhttp3:okhttp:4.12.0"},
            {"com.squareup.okhttp3.", "com.squareup.okhttp3:okhttp:4.12.0"},
            {"retrofit2.", "com.squareup.retrofit2:retrofit:2.11.0"},
            {"com.google.android.material.", "com.google.android.material:material:1.12.0"},
            {"androidx.appcompat.", "androidx.appcompat:appcompat:1.7.0"},
            {"androidx.recyclerview.", "androidx.recyclerview:recyclerview:1.3.2"},
            {"androidx.constraintlayout.", "androidx.constraintlayout:constraintlayout:2.1.4"},
            {"androidx.lifecycle.", "androidx.lifecycle:lifecycle-runtime:2.8.4"},
            {"androidx.fragment.", "androidx.fragment:fragment:1.8.2"},
            {"androidx.core.", "androidx.core:core:1.13.1"},
            {"androidx.annotation.", "androidx.annotation:annotation:1.8.0"},
            {"io.reactivex.rxjava3.", "io.reactivex.rxjava3:rxjava:3.1.8"},
            {"io.reactivex.", "io.reactivex:rxjava:1.3.8"},
            {"javax.inject.", "javax.inject:javax.inject:1"},
            {"dagger.", "com.google.dagger:dagger:2.51.1"},
            {"org.slf4j.", "org.slf4j:slf4j-api:2.0.13"},
            {"kotlin.", "org.jetbrains.kotlin:kotlin-stdlib:1.9.24"},
    };

    private GradleExporter() {
    }

    public static Result export(Project p, File target, EngineLog log) throws Exception {
        if (p == null) throw new IOException("请先打开文件");
        if (p.singleFile || p.classCount() == 0)
            throw new IOException("当前输入没有可导出的 class（支持 jar/war/zip/apk/dex/目录）");
        Result r = new Result();
        r.root = target;
        p.ensureFullDecompiled(log);
        if (!target.isDirectory() && !target.mkdirs())
            throw new IOException("无法创建导出目录: " + target);

        String manifest = null;
        String manifestRel = findManifest(p);
        ApkInfo apkInfo = null;
        if (p.input.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) {
            try {
                apkInfo = ApkInfo.parse(p.input);
            } catch (Exception ignored) {
            }
        }
        if (manifestRel != null) {
            File mf = p.fileInUnpacked(manifestRel);
            byte[] raw = TextLoader.head(mf, 16L * 1024 * 1024);
            if (raw.length >= 2 && (raw[0] & 0xFF) == 0x03 && (raw[1] & 0xFF) == 0x00) {
                try {
                    AxmlDecoder.Element root = AxmlDecoder.decode(raw);
                    manifest = AxmlDecoder.toXml(root);
                } catch (Exception ignored) {
                }
            } else if (raw.length > 0) {
                String txt = TextLoader.readText(mf, 16L * 1024 * 1024);
                if (txt != null) manifest = txt;
            }
        }
        if (manifest == null && apkInfo != null && apkInfo.manifestXml != null
                && !apkInfo.manifestXml.isEmpty()) manifest = apkInfo.manifestXml;
        r.android = manifest != null && (manifestRel != null || apkInfo != null);

        r.packageName = detectPackage(manifest, apkInfo);
        // 只允许合法 Java 包名，防止把 Manifest 内容原样注入生成的 build.gradle
        if (!r.packageName.matches("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*"))
            r.packageName = "com.example.decompiled";

        File moduleRoot = target;
        File srcDir;
        if (r.android) {
            moduleRoot = new File(target, "app");
            srcDir = new File(moduleRoot, "src/main/java");
        } else {
            srcDir = new File(target, "src/main/java");
        }
        r.javaFiles = IoUtil.copyJavaFiltered(p.decompiledDir, srcDir, "");

        if (r.android) {
            File main = new File(moduleRoot, "src/main");
            File res = new File(p.unpackedDir, "res");
            if (res.isDirectory()) r.resFiles += IoUtil.copyDir(res, new File(main, "res"));
            File assets = new File(p.unpackedDir, "assets");
            if (assets.isDirectory()) r.resFiles += IoUtil.copyDir(assets, new File(main, "assets"));
            File lib = new File(p.unpackedDir, "lib");
            if (lib.isDirectory()) r.resFiles += IoUtil.copyDir(lib, new File(main, "jniLibs"));
            if (manifest != null) write(new File(main, "AndroidManifest.xml"), manifest);
            write(new File(moduleRoot, "proguard-rules.pro"),
                    "# 反编译工程导出的混淆配置占位\n");
        } else {
            int[] cnt = {0};
            copyResources(p.unpackedDir, new File(target, "src/main/resources"), "", cnt, 0);
            r.resFiles = cnt[0];
        }

        r.deps.addAll(inferDeps(p.decompiledDir));
        writeGradleFiles(r, p, manifest);

        StringBuilder readme = new StringBuilder();
        readme.append("# ").append(projectName(p.input.getName())).append("（反编译导出）\n\n");
        readme.append("由 Claude 大小姐反编译工坊生成于 ")
                .append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new java.util.Date()))
                .append("。\n\n");
        readme.append("## 打开方式\n\n");
        readme.append("- 直接使用 IntelliJ IDEA / Android Studio 打开本目录（选择 `build.gradle`）。\n");
        readme.append("- 命令行需要 Gradle 8.5+；可先执行 `gradle wrapper --gradle-version 8.9`，再 `./gradlew build`。\n\n");
        readme.append("## 说明\n\n");
        readme.append("- 源码位于 `").append(r.android ? "app/src/main/java" : "src/main/java").append("`。\n");
        readme.append("- 依赖根据源码 `import` 自动推断，可能不完整；缺什么补什么。\n");
        readme.append("- 反编译源码可能存在无法编译的片段（尤其混淆严重或使用新语法时），需要手工修正。\n");
        if (r.android) {
            readme.append("- AndroidManifest.xml 为解码结果，资源（res/assets/jniLibs）已尽量复制；资源 ID 与代码中的常量可能需要重新生成。\n");
        }
        readme.append("- 推断到的依赖：\n");
        if (r.deps.isEmpty()) readme.append("  - （未识别到常见第三方库）\n");
        for (String d : r.deps) readme.append("  - `").append(d).append("`\n");
        write(new File(target, "README.md"), readme.toString());
        return r;
    }

    private static String findManifest(Project p) {
        String best = null;
        for (String rel : p.relFiles()) {
            if (!rel.equals("AndroidManifest.xml") && !rel.endsWith("/AndroidManifest.xml")) continue;
            if (rel.contains("/res/")) continue;
            if (best == null || rel.length() < best.length()) best = rel;
        }
        return best;
    }

    private static String detectPackage(String manifest, ApkInfo info) {
        if (info != null && info.packageName != null && !info.packageName.isEmpty()) return info.packageName;
        if (manifest == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("package\\s*=\\s*\"([A-Za-z0-9_.]+)\"").matcher(manifest);
        return m.find() ? m.group(1) : "";
    }

    /** 递归复制非 class/非元数据资源 */
    private static void copyResources(File src, File dst, String rel, int[] count, int depth) {
        if (depth > 10 || count[0] > 20000) return;
        File[] fs = src.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String r = rel.isEmpty() ? f.getName() : rel + "/" + f.getName();
            String lower = f.getName().toLowerCase(Locale.ROOT);
            if (f.isDirectory()) {
                if (r.equals("META-INF") || r.startsWith("META-INF/")) continue;
                copyResources(f, new File(dst, f.getName()), r, count, depth + 1);
                continue;
            }
            if (lower.endsWith(".class") || lower.endsWith(".dex") || lower.endsWith(".apk")
                    || lower.equals("androidmanifest.xml") || lower.equals("resources.arsc")) continue;
            if (lower.startsWith("meta-inf/") || r.startsWith("META-INF/")) continue;
            try {
                IoUtil.copyFile(f, new File(dst, f.getName()));
                count[0]++;
            } catch (IOException ignored) {
            }
        }
    }

    /** 扫描反编译源码 import，映射常见第三方库坐标 */
    private static List<String> inferDeps(File javaDir) {
        Set<String> deps = new LinkedHashSet<String>();
        List<File> files = new ArrayList<File>();
        collectJava(javaDir, files, 0);
        int scanned = 0;
        for (File f : files) {
            if (scanned++ > 50000) break;
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(
                        new FileInputStream(f), StandardCharsets.UTF_8));
                try {
                    String line;
                    int n = 0;
                    while ((line = br.readLine()) != null && n++ < 400) {
                        line = line.trim();
                        if (!line.startsWith("import ")) continue;
                        String imp = line.substring(7).trim();
                        if (imp.startsWith("static ")) imp = imp.substring(7).trim();
                        for (String[] map : DEP_MAP) {
                            if (imp.startsWith(map[0])) {
                                deps.add(map[1]);
                                break;
                            }
                        }
                    }
                } finally {
                    br.close();
                }
            } catch (IOException ignored) {
            }
        }
        List<String> out = new ArrayList<String>(deps);
        java.util.Collections.sort(out);
        return out;
    }

    private static void collectJava(File dir, List<File> out, int depth) {
        if (depth > 14 || out.size() > 50000) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collectJava(f, out, depth + 1);
            else if (f.getName().endsWith(".java")) out.add(f);
        }
    }

    private static void writeGradleFiles(Result r, Project p, String manifest) throws IOException {
        String name = projectName(p.input.getName());
        StringBuilder depBlock = new StringBuilder();
        for (String d : r.deps) depBlock.append("    implementation '").append(d).append("'\n");
        if (r.android) {
            write(new File(r.root, "settings.gradle"),
                    "pluginManagement {\n"
                            + "    repositories {\n        google()\n        mavenCentral()\n        gradlePluginPortal()\n    }\n}\n"
                            + "dependencyResolutionManagement {\n"
                            + "    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)\n"
                            + "    repositories {\n        google()\n        mavenCentral()\n    }\n}\n"
                            + "rootProject.name = '" + name + "'\ninclude ':app'\n");
            write(new File(r.root, "build.gradle"),
                    "plugins {\n    id 'com.android.application' version '8.5.2' apply false\n}\n");
            String minSdk = "21";
            String targetSdk = "34";
            try {
                if (p.input.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) {
                    ApkInfo info = ApkInfo.parse(p.input);
                    if (info.minSdk != null && info.minSdk.matches("\\d+")) minSdk = info.minSdk;
                    if (info.targetSdk != null && info.targetSdk.matches("\\d+")) targetSdk = info.targetSdk;
                }
            } catch (Exception ignored) {
            }
            StringBuilder bg = new StringBuilder();
            bg.append("plugins {\n    id 'com.android.application'\n}\n\n");
            bg.append("android {\n");
            bg.append("    namespace '").append(r.packageName).append("'\n");
            bg.append("    compileSdk ").append(targetSdk).append("\n\n");
            bg.append("    defaultConfig {\n");
            bg.append("        applicationId \"").append(r.packageName).append("\"\n");
            bg.append("        minSdk ").append(minSdk).append("\n");
            bg.append("        targetSdk ").append(targetSdk).append("\n");
            bg.append("        versionCode 1\n        versionName \"1.0\"\n    }\n\n");
            bg.append("    buildTypes {\n        release {\n            minifyEnabled false\n");
            bg.append("            proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'), 'proguard-rules.pro'\n");
            bg.append("        }\n    }\n\n");
            bg.append("    compileOptions {\n        sourceCompatibility JavaVersion.VERSION_1_8\n");
            bg.append("        targetCompatibility JavaVersion.VERSION_1_8\n    }\n}\n\n");
            bg.append("dependencies {\n");
            bg.append("    // 以下依赖由 import 自动推断，可能不完整\n");
            bg.append(depBlock);
            bg.append("}\n");
            write(new File(r.root, "app/build.gradle"), bg.toString());
            write(new File(r.root, "gradle.properties"), "android.useAndroidX=true\norg.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8\n");
            String sdk = detectAndroidSdk();
            if (sdk != null) write(new File(r.root, "local.properties"), "sdk.dir=" + sdk.replace("\\", "\\\\") + "\n");
        } else {
            write(new File(r.root, "settings.gradle"), "rootProject.name = '" + name + "'\n");
            StringBuilder bg = new StringBuilder();
            bg.append("plugins {\n    id 'java'\n}\n\n");
            bg.append("group = 'cn.wxr.decompiled'\nversion = '1.0.0'\n\n");
            bg.append("java {\n    sourceCompatibility = JavaVersion.VERSION_1_8\n");
            bg.append("    targetCompatibility = JavaVersion.VERSION_1_8\n}\n\n");
            bg.append("repositories {\n    mavenCentral()\n    google()\n}\n\n");
            bg.append("dependencies {\n    // 以下依赖由 import 自动推断，可能不完整\n");
            bg.append(depBlock);
            bg.append("}\n");
            write(new File(r.root, "build.gradle"), bg.toString());
            write(new File(r.root, "gradle.properties"), "org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8\n");
        }
    }

    private static String detectAndroidSdk() {
        String local = System.getenv("LOCALAPPDATA");
        String[] cands = local == null ? new String[0] : new String[]{local + "\\Android\\Sdk"};
        String[] extra = {"D:\\Android\\Sdk", "D:\\Android\\android-sdk", "C:\\Android\\Sdk"};
        for (String s : extra) {
            File f = new File(s);
            if (f.isDirectory()) return f.getAbsolutePath();
        }
        for (String s : cands) {
            File f = new File(s);
            if (f.isDirectory()) return f.getAbsolutePath();
        }
        return null;
    }

    private static String projectName(String input) {
        String n = input;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = n.replaceAll("[^A-Za-z0-9_\\-]", "_");
        if (n.isEmpty()) n = "decompiled";
        if (Character.isDigit(n.charAt(0))) n = "p_" + n;
        return n;
    }

    private static void write(File f, String text) throws IOException {
        File parent = f.getParentFile();
        if (parent != null) parent.mkdirs();
        Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
        try {
            w.write(text);
        } finally {
            w.close();
        }
    }
}
