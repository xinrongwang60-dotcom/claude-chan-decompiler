/** v3.10.3 wxr：开发/配置文件五端兼容回归（选不到 / 打不开 / 高亮错） */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.ContentSniff;
import cn.wxr.decompiler.core.TextFile;

public class DevFileCompatTest {
    private static int pass, fail;

    public static void main(String[] args) {
        // 与 tools/selfcheck.py 的 DEVFILE_EXTS 保持一致
        String exts = ("txt text log ini conf cfg properties yml yaml toml env editorconfig gitignore "
                + "gitattributes dockerignore npmrc gitmodules babelrc eslintrc prettierrc "
                + "json jsonc json5 xml xsl xsd dtd wsdl tld tag fxml mxml pom svg "
                + "html htm xhtml jsp vue svelte hbs handlebars "
                + "css less scss sass js jsx mjs cjs mts cts ts tsx "
                + "java kt kts scala groovy gradle py pyw pyi ipynb "
                + "rb rake php phtml pl pm lua go rs swift c h cpp hpp cc cxx cs vb vbs "
                + "sql mysql pgsql sh bash zsh fish bat cmd ps1 psm1 awk sed "
                + "md markdown mdx rst tex csv tsv diff patch srt "
                + "asm s v sv vhdl proto thrift tcl lisp clj cljs cljc edn d idl "
                + "tf tfvars hcl graphql gql ex exs erl hrl hs lhs fs fsx fsproj jl sol "
                + "coffee ftl vm liquid pug twig nix m mm f f90 for sty el scm as nsi "
                + "bbcode pas dpr dfm zig nim make mk mf dockerfile cmake");
        for (String e : exts.split(" ")) {
            check("isTextExt ." + e, TextFile.isTextExt("sample." + e), true);
        }

        // 用户反馈的具体格式：扩展名映射必须给出正确语言，不能落回 PLAIN
        check("yml → YAML", Syntax.of("application.yml"), Syntax.Mode.YAML);
        check("yaml → YAML", Syntax.of("config.yaml"), Syntax.Mode.YAML);
        check("properties → PROP", Syntax.of("db.properties"), Syntax.Mode.PROP);
        check("hbs → HANDLEBARS", Syntax.of("template.hbs"), Syntax.Mode.HANDLEBARS);
        check("tf → INI", Syntax.of("main.tf"), Syntax.Mode.INI);
        check("graphql → SQL", Syntax.of("query.graphql"), Syntax.Mode.SQL);
        check("go → GO", Syntax.of("main.go"), Syntax.Mode.GO);
        check("scss → CSS", Syntax.of("style.scss"), Syntax.Mode.CSS);

        // 内容嗅探：SCSS 的 $var 不能再被误判成 PowerShell
        check("SCSS 内容嗅探", ContentSniff.sniffText("$c: red;\nbody { color: $c; }\n").lang, "scss");
        check("YAML 内容嗅探", ContentSniff.sniffText("server:\n  port: 8080\n").lang, "yaml");
        check("Properties 内容嗅探", ContentSniff.sniffText("server.port=8080\nkey=value\n").lang, "ini");
        check("PowerShell 仍能识别", ContentSniff.sniffText("Write-Host 'hi'\n$env:PATH\n").lang, "powershell");

        System.out.println("DevFileCompatTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static void check(String name, Object actual, Object expect) {
        boolean ok = String.valueOf(expect).equals(String.valueOf(actual));
        if (ok) pass++;
        else { fail++; System.out.println("FAIL " + name + ": expected=" + expect + " actual=" + actual); }
    }
}
