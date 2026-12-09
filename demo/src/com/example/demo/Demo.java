package com.example.demo;

/** 示例工程入口：跑一遍库存演示。 */
public final class Demo {

    private Demo() {
    }

    public static void main(String[] args) {
        Inventory inv = new Inventory();
        inv.add("机械键盘", 3, 499.0);
        inv.add("显示器", 2, 1299.0);
        inv.add("鼠标", 8, 129.0);
        inv.add("数据线", 20, 19.9);
        inv.printAll();

        System.out.println("\n== 搜索『显示』 ==");
        for (Inventory.Item it : inv.search("显示")) {
            System.out.println(it);
        }
    }
}
