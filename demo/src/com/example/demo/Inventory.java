package com.example.demo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 示例工程：一个简单的库存管理类。
 *
 * 用于演示反编译效果——包含泛型、lambda、内部类、异常处理、switch 等常见语法。
 */
public class Inventory {

    /** 商品条目（静态内部类）。 */
    public static class Item {
        private final String name;
        private final int quantity;
        private final double price;

        public Item(String name, int quantity, double price) {
            this.name = name;
            this.quantity = quantity;
            this.price = price;
        }

        public String getName() { return name; }
        public int getQuantity() { return quantity; }
        public double getPrice() { return price; }

        public double total() { return quantity * price; }

        @Override
        public String toString() {
            return String.format("%-12s x%-4d @ %.2f = %.2f", name, quantity, price, total());
        }
    }

    private final List<Item> items = new ArrayList<>();

    public void add(String name, int quantity, double price) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("数量必须为正数: " + quantity);
        }
        items.add(new Item(name, quantity, price));
    }

    /** 按总价降序返回，演示 stream + lambda + 比较器。 */
    public List<Item> sortedByValue() {
        return items.stream()
                .sorted(Comparator.comparingDouble(Item::total).reversed())
                .collect(Collectors.toList());
    }

    /** 按关键字过滤，演示谓词与字符串处理。 */
    public List<Item> search(String keyword) {
        String kw = keyword == null ? "" : keyword.toLowerCase();
        return items.stream()
                .filter(i -> i.getName().toLowerCase().contains(kw))
                .collect(Collectors.toList());
    }

    public double grandTotal() {
        double sum = 0;
        for (Item i : items) {
            sum += i.total();
        }
        return sum;
    }

    /** 库存健康度，演示 switch 表达式。 */
    public String health() {
        int n = items.size();
        switch (n) {
            case 0:  return "EMPTY";
            case 1:
            case 2:  return "LOW";
            default: return n > 10 ? "PLENTY" : "NORMAL";
        }
    }

    public void printAll() {
        System.out.println("== 库存清单 ==");
        for (Item i : sortedByValue()) {
            System.out.println(i);
        }
        System.out.printf("合计: %.2f (%s)%n", grandTotal(), health());
    }
}
