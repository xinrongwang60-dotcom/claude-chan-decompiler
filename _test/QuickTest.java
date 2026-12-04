import cn.wxr.decompiler.core.IoUtil;
import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.core.SearchHit;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.FernflowerEngine;

import java.io.File;
import java.util.List;

/** 临时验收工具：java QuickTest <file|jar> [refs <word> | regex <pat> | class] */
public class QuickTest {
    public static void main(String[] args) throws Exception {
        File input = new File(args[0]);
        Engine e = new FernflowerEngine();
        System.out.println("engine available=" + e.available() + " " + e.unavailableReason());
        long t0 = System.currentTimeMillis();
        Project p = Project.open(input, e);
        System.out.println("open ms=" + (System.currentTimeMillis() - t0)
                + " files=" + p.relFiles().size() + " classes=" + p.classCount()
                + " warnings=" + p.warnings);
        if (args.length > 1 && "class".equals(args[1])) {
            int n = 0;
            for (String rel : p.classRels()) {
                StringBuilder msg = new StringBuilder();
                File j = p.ensureDecompiled(rel, msg);
                System.out.println(rel + " -> " + (j != null ? "OK " + j.length() + "B" : "FAIL " + msg));
                if (++n >= 3) break;
            }
            return;
        }
        if (args.length > 3 && "exportpkg".equals(args[1])) {
            p.ensureFullDecompiled(null);
            int n = IoUtil.copyJavaFiltered(p.decompiledDir, new File(args[2]), args[3]);
            System.out.println("exportpkg " + args[3] + " -> " + n + " files @ " + args[2]);
            return;
        }
        if (args.length > 2 && "refs".equals(args[1])) {
            List<SearchHit> hits = p.findReferences(args[2], 0, null, null);
            System.out.println("refs " + args[2] + " = " + hits.size());
            int n = 0;
            for (SearchHit h : hits) {
                System.out.println("  [" + h.tag + "] " + h.javaRel + ":" + h.line + "  " + h.text);
                if (++n >= 12) break;
            }
            return;
        }
        if (args.length > 2 && "regex".equals(args[1])) {
            List<SearchHit> hits = p.search(args[2], false, true, 2, null, null);
            System.out.println("regex method hits = " + hits.size());
            int n = 0;
            for (SearchHit h : hits) {
                System.out.println("  " + h.javaRel + ":" + h.line + "  " + h.text);
                if (++n >= 8) break;
            }
        }
    }
}
