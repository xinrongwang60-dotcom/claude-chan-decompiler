/**
 * WorkspaceTest —— 多工程工作区回归（v3.17.0）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-09
 *
 * 【为什么需要这个测试】
 *   左侧树能同时打开多个 jar，靠的是 Session.workspace + activeId 这套状态机。
 *   它有三个容易写错的点：
 *     1) 同一路径重复打开必须替换而不是叠加（否则树里出现两个同名根）；
 *     2) 关闭活动根必须自动切到下一个，不能留下 project=null 的空指针；
 *     3) 全部关完必须回到「未打开」状态，而不是停留在已关闭的工程上。
 *   任何一条错了，用户看到的就是"树在但点不动"或"关一个全没了"。
 *
 * 【覆盖】
 *   1) 打开两个不同包 → 工作区 2 个根，活动根是后打开的
 *   2) 重复打开同一路径 → 不叠加，只保留一个
 *   3) 切换到非活动根 → project 指针跟随
 *   4) 关闭非活动根 → 活动根不变
 *   5) 关闭活动根 → 自动切到剩余根
 *   6) 全部关闭 → project=null、inputPath 为空
 */
package cn.wxr.decompiler.core.http;

import cn.wxr.decompiler.core.Project;

import java.io.File;
import java.io.FileOutputStream;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

public class WorkspaceTest {

    static int pass = 0;
    static int fail = 0;

    static void check(String name, boolean ok, String why) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name);
        } else {
            fail++;
            System.out.println("  FAIL  " + name + " :: " + why);
        }
    }

    /** 造一个只含一个空条目的最小 jar（Project.open 需要能解包）。 */
    static File mkJar(String tag) throws Exception {
        File f = File.createTempFile("ws-" + tag, ".jar");
        f.deleteOnExit();
        JarOutputStream jos = new JarOutputStream(new FileOutputStream(f));
        jos.putNextEntry(new ZipEntry("a/"));
        jos.closeEntry();
        jos.putNextEntry(new ZipEntry("a/" + tag + ".txt"));
        jos.write(("hello " + tag).getBytes("UTF-8"));
        jos.closeEntry();
        jos.close();
        return f;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== WorkspaceTest ===");

        File a = mkJar("alpha");
        File b = mkJar("beta");

        ApiRoutes.Session s = new ApiRoutes.Session();

        // 1) 打开两个
        ApiRoutes.Session.OpenItem ia = s.addOpen(a, Project.open(a, null));
        check("打开 A 后工作区 1 个根", s.workspace.size() == 1, "size=" + s.workspace.size());
        check("A 成为活动根", ia.id.equals(s.activeId), "activeId=" + s.activeId);
        check("A 的 project 已就位", s.project == ia.project, "project 不一致");

        ApiRoutes.Session.OpenItem ib = s.addOpen(b, Project.open(b, null));
        check("打开 B 后工作区 2 个根", s.workspace.size() == 2, "size=" + s.workspace.size());
        check("B 成为活动根", ib.id.equals(s.activeId), "activeId=" + s.activeId);

        // 2) 重复打开同一路径
        s.addOpen(a, Project.open(a, null));
        check("重复打开 A 不叠加", s.workspace.size() == 2, "size=" + s.workspace.size());
        int samePath = 0;
        String ca = ApiRoutes.Session.canonical(a);
        for (ApiRoutes.Session.OpenItem it : s.workspace) if (it.path.equals(ca)) samePath++;
        check("同一路径只有一个条目", samePath == 1, "count=" + samePath);

        // 3) 切到 A
        ApiRoutes.Session.OpenItem curA = null;
        for (ApiRoutes.Session.OpenItem it : s.workspace) if (it.path.equals(ca)) curA = it;
        s.activate(curA);
        check("切换后 project 指向 A", s.project == curA.project, "project 不一致");
        check("切换后 inputPath 是 A 的规范路径", ca.equals(s.inputPath), "inputPath=" + s.inputPath);

        // 4) 关闭非活动根（B）
        s.closeOpen(ib.id);
        check("关闭非活动根后剩 1 个", s.workspace.size() == 1, "size=" + s.workspace.size());
        check("活动根仍是 A", curA.id.equals(s.activeId), "activeId=" + s.activeId);
        check("project 仍可用", s.project != null, "project 为 null");

        // 5) 再开 B，然后关闭活动根 B → 自动切 A
        ApiRoutes.Session.OpenItem ib2 = s.addOpen(b, Project.open(b, null));
        check("重新打开 B 后 2 个根", s.workspace.size() == 2, "size=" + s.workspace.size());
        s.closeOpen(ib2.id);
        check("关闭活动根后自动切到剩余根", curA.id.equals(s.activeId), "activeId=" + s.activeId);
        check("自动切换后 project 不为 null", s.project != null, "project 为 null");

        // 6) 全部关闭
        s.closeOpen(curA.id);
        check("全部关闭后工作区为空", s.workspace.isEmpty(), "size=" + s.workspace.size());
        check("全部关闭后 project=null", s.project == null, "project 非 null");
        check("全部关闭后 inputPath 为空", "".equals(s.inputPath), "inputPath=" + s.inputPath);
        check("全部关闭后 activeId 为空", "".equals(s.activeId), "activeId=" + s.activeId);

        // 7) 关闭不存在的 id 不应炸
        s.closeOpen("w999");
        check("关闭不存在的根不抛异常", s.workspace.isEmpty(), "size=" + s.workspace.size());

        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
