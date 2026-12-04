/**
 * Splash —— 启动动画（勿改视觉）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.Config;

import javax.imageio.ImageIO;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;

/** 启动动画：Claude 大小姐形象 + 星屑 + 进度条，约 2.6 秒后淡出 */
public final class Splash {
    private static final int DURATION = 2600;
    private static final int W = 480, H = 300;

    private Splash() {
    }

    public static void show(final Runnable onDone) {
        final JWindow win = new JWindow();
        final long start = System.currentTimeMillis();
        final BufferedImage img = loadImage();
        JPanel panel = new JPanel() {
            protected void paintComponent(Graphics g) {
                paintSplash(g, img, System.currentTimeMillis() - start);
            }
        };
        panel.setOpaque(true);
        panel.setBackground(ModernUI.SURFACE);
        win.setContentPane(panel);
        win.setSize(W, H);
        win.setLocationRelativeTo(null);
        win.setAlwaysOnTop(true);
        try {
            win.setBackground(new Color(0, 0, 0, 0));
            win.setOpacity(0.98f);
        } catch (Exception ignored) {
        }
        win.setVisible(true);
        final Timer timer = new Timer(33, new ActionListener() {
            private boolean fading;

            public void actionPerformed(ActionEvent e) {
                long t = System.currentTimeMillis() - start;
                if (t >= DURATION && !fading) {
                    fading = true;
                    try {
                        win.setOpacity(0.85f);
                    } catch (Exception ignored) {
                    }
                }
                if (t >= DURATION + 260) {
                    ((Timer) e.getSource()).stop();
                    win.dispose();
                    if (onDone != null) onDone.run();
                    return;
                }
                if (t >= DURATION) {
                    try {
                        float a = 1f - (t - DURATION) / 260f;
                        win.setOpacity(Math.max(0f, a));
                    } catch (Exception ignored) {
                    }
                }
                win.repaint();
            }
        });
        timer.start();
    }

    private static BufferedImage loadImage() {
        try {
            InputStream in = Splash.class.getResourceAsStream("/res/claude_chan_256.png");
            if (in != null) {
                try {
                    return ImageIO.read(in);
                } finally {
                    in.close();
                }
            }
            File f = new File(Config.get().appDir, "icons/claude_chan_256.png");
            if (f.isFile()) return ImageIO.read(f);
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void paintSplash(Graphics g, BufferedImage img, long t) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        float p = Math.min(1f, t / (float) DURATION);

        // 背景渐变 + 光晕
        for (int y = 0; y < H; y++) {
            float k = y / (float) H;
            g2.setColor(ModernUI.mix(ModernUI.SURFACE, ModernUI.ACCENT_SOFT, 0.15f + 0.45f * k));
            g2.drawLine(0, y, W, y);
        }
        g2.setColor(ModernUI.alpha(ModernUI.ACCENT, 28));
        g2.fillOval(-60, -80, 260, 260);
        g2.fillOval(W - 150, H - 120, 240, 240);

        // 星屑
        for (int i = 0; i < 18; i++) {
            double phase = (t / 900.0) + i * 0.7;
            int x = (int) ((i * 97 + 40) % (W - 40)) + 20;
            int y = (int) (H - ((t / 12.0 + i * 37) % (H + 80)));
            int a = (int) (90 + 90 * Math.abs(Math.sin(phase)));
            drawStar(g2, x, y, i % 3 == 0 ? 5 : 3, ModernUI.alpha(ModernUI.ACCENT, a));
        }

        // 头像
        int ix = 30, iy = 66, is = 150;
        if (img != null) {
            java.awt.Shape old = g2.getClip();
            g2.setClip(new RoundRectangle2D.Float(ix, iy, is, is, 32, 32));
            g2.drawImage(img.getScaledInstance(is, is, Image.SCALE_SMOOTH), ix, iy, null);
            g2.setClip(old);
            g2.setColor(ModernUI.alpha(ModernUI.ACCENT, 120));
            g2.setStroke(new BasicStroke(2f));
            g2.drawRoundRect(ix, iy, is, is, 32, 32);
        } else {
            g2.setColor(ModernUI.ACCENT_SOFT);
            g2.fillRoundRect(ix, iy, is, is, 32, 32);
        }

        // 标题（淡入 + 轻微上浮）
        float appear = Math.min(1f, t / 500f);
        int rise = (int) ((1 - appear) * 10);
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, appear));
        g2.setColor(ModernUI.TEXT);
        g2.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 26));
        g2.drawString("Claude 大小姐", 200, 128 + rise);
        g2.setColor(ModernUI.ACCENT);
        g2.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 20));
        g2.drawString("反编译工坊", 202, 158 + rise);
        g2.setColor(ModernUI.MUTED);
        g2.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        g2.drawString("现代 Java / APK 反编译 · 精致版 v" + Config.VERSION, 202, 184 + rise);
        g2.setComposite(AlphaComposite.SrcOver);

        // 阶段文字
        String stage = p < 0.4f ? "正在唤醒大小姐…" : p < 0.8f ? "加载反编译引擎…" : "准备就绪";
        g2.setColor(ModernUI.MUTED);
        g2.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        g2.drawString(stage, 202, 212);

        // 进度条
        int barX = 30, barY = H - 42, barW = W - 60, barH = 8;
        g2.setColor(ModernUI.alpha(ModernUI.BORDER, 160));
        g2.fillRoundRect(barX, barY, barW, barH, barH, barH);
        int fill = (int) (barW * ease(p));
        if (fill > 0) {
            g2.setColor(ModernUI.ACCENT);
            g2.fillRoundRect(barX, barY, fill, barH, barH, barH);
            int shimmer = (int) (fill * (0.6 + 0.4 * Math.sin(t / 160.0)));
            g2.setColor(ModernUI.alpha(Color.WHITE, 90));
            g2.fillRoundRect(barX + Math.max(0, shimmer - 24), barY + 1, 24, barH - 2, barH, barH);
        }
        g2.dispose();
    }

    private static float ease(float p) {
        return 1f - (1f - p) * (1f - p);
    }

    private static void drawStar(Graphics2D g2, int cx, int cy, int r, Color c) {
        g2.setColor(c);
        int[] xs = {cx, cx + r / 3, cx + r, cx + r / 3, cx, cx - r / 3, cx - r, cx - r / 3};
        int[] ys = {cy - r, cy - r / 3, cy, cy + r / 3, cy + r, cy + r / 3, cy, cy - r / 3};
        g2.fillPolygon(xs, ys, 8);
    }
}
