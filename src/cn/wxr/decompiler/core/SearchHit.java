package cn.wxr.decompiler.core;

public final class SearchHit {
    public final String javaRel;
    public final int line;
    public final String text;
    /** 可选标签：声明 / 引用 / 类声明 / 方法 … */
    public final String tag;

    public SearchHit(String javaRel, int line, String text) {
        this(javaRel, line, text, null);
    }

    public SearchHit(String javaRel, int line, String text, String tag) {
        this.javaRel = javaRel;
        this.line = line;
        this.text = text;
        this.tag = tag;
    }
}
