/**
 * NavE2E370Test —— v3.7.0 代码导航真实 jar E2E
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
import cn.wxr.decompiler.core.NavIndex;
import cn.wxr.decompiler.core.Project;

import java.io.File;
import java.util.List;

/** 用真实 gson.jar 解包后建导航索引，验证方法查找/调用者/继承层级能查出结果 */
public class NavE2E370Test {
    static int pass = 0, fail = 0;

    static void ok(String name, boolean cond, Object detail) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name + "  -> " + detail); }
    }

    public static void main(String[] args) throws Exception {
        File jar = new File("_test/gson.jar");
        if (!jar.isFile()) {
            System.out.println("SKIP: gson.jar not found");
            return;
        }
        Project p = Project.open(jar, null);
        System.out.println("unpacked classes=" + p.classCount());
        NavIndex idx = new NavIndex(p);
        ok("index ready", idx.ready(), idx.error());

        // Gson 类查找
        List<NavIndex.Target> classes = idx.findClasses("Gson", null);
        ok("findClasses Gson>0", !classes.isEmpty(), classes.size());
        String gsonInternal = null;
        for (NavIndex.Target t : classes) {
            if ("com/google/gson/Gson".equals(t.internal)) { gsonInternal = t.internal; break; }
        }
        ok("Gson internal found", gsonInternal != null, gsonInternal);

        if (gsonInternal != null) {
            // toJson 方法定义
            List<NavIndex.Target> methods = idx.findMethods("toJson", gsonInternal);
            ok("findMethods toJson>0", !methods.isEmpty(), methods.size());
            boolean hasGsonToJson = false;
            NavIndex.Target toJson = null;
            for (NavIndex.Target t : methods) {
                if (t.internal.equals(gsonInternal)) { hasGsonToJson = true; if (toJson == null) toJson = t; }
            }
            ok("Gson.toJson in results", hasGsonToJson, methods.size());

            // 调用者
            if (toJson != null) {
                List<NavIndex.Target> callers = idx.callersOf(toJson.internal, toJson.sig);
                ok("callersOf toJson>=0", callers != null, callers == null ? "null" : callers.size());
                System.out.println("  Gson.toJson callers=" + callers.size());
            }

            // javaRel 映射
            ok("Gson.javaRel", "com/google/gson/Gson.java".equals(classes.get(0).javaRel())
                    || classes.get(0).javaRel().contains("Gson.java"), classes.get(0).javaRel());
        }

        // 继承层级（Gson 是 Object 直接子类，可能 hierarchy 为空也算正常）
        if (gsonInternal != null) {
            List<NavIndex.Target> h = idx.hierarchy(gsonInternal);
            ok("hierarchy returns list", h != null, h);
            System.out.println("  Gson hierarchy size=" + (h == null ? -1 : h.size()));
        }

        System.out.println("RESULT total=" + (pass + fail) + " pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
