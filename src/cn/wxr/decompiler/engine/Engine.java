/**
 * Engine —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.engine;

import java.io.File;
import java.util.List;

/** 反编译引擎抽象：新增引擎实现本接口即可被界面使用 */
public interface Engine {
    String name();

    boolean available();

    String unavailableReason();

    /** 整目录反编译：inDir 下全部 class 反编译并镜像输出到 outDir */
    void decompileDir(File inDir, File outDir, EngineLog log) throws Exception;

    /** 多个 class 文件（同一外部类及其内部类）反编译到 outDir 下任意位置；返回产出的 .java 列表 */
    List<File> decompileFiles(List<File> classFiles, File outDir, EngineLog log) throws Exception;

    /** 取消正在运行的反编译进程 */
    void destroy();
}
