/**
 * AiChatPanel —— AI 助手停靠面板
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.AiBridge;
import cn.wxr.decompiler.core.AiChatStore;
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.core.MiniJson;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v3.1.0 内嵌 AI 助手对话框（wxr）。
 *
 * - OpenAI 兼容 /chat/completions（DeepSeek / Moonshot / OpenAI / 任意兼容网关）；
 *   API 地址 / Key / 模型名 / 权限档存 config.properties（Key 明文本地保存，仅本机）。
 * - 工具桥：AI 可用 <tool>{"name":"...","args":{...}}</tool> 调用本工具的分析/操作能力
 *   （清单见 AiBridge.catalog()）。权限两档：
 *     仅本工具（默认）= 只读分析；完全权限 = 追加全量反编译 / Gradle 导出 / 热修补打补丁，
 *     且写操作执行前弹确认框。
 * - 速度：非流式 + 后台线程，自动工具执行最多 6 轮防循环；停止按钮即时断开连接。
 * - 零依赖：JSON 用 MiniJson.parse + 手写转义，HTTP 用 JDK HttpURLConnection。
 */
public class AiChatPanel extends JPanel {
    private final MainFrame main;

    // ---------- 配置区 ----------
    private final JComboBox<String> baseUrl = new JComboBox<String>();
    private final JPasswordField apiKey = new JPasswordField("", 24);
    private final JComboBox<String> model = new JComboBox<String>();
    /** v3.4.0 API 协议：openai=chat/completions（DeepSeek/Kimi/OpenAI/Codex/Gemini/Groq/通义/智谱/Ollama）；anthropic=Claude 官方 */
    private final JComboBox<String> protoBox = new JComboBox<String>();
    private final JComboBox<String> scope = new JComboBox<String>(new String[]{
            I18n.t("AiChatDialog.s1"), I18n.t("AiChatDialog.s2")});
    private final JLabel targetLabel = new JLabel();
    private File targetFile;

    // ---------- 对话区 ----------
    private final JTextPane chat = new JTextPane();
    private final JTextArea input = new JTextArea(3, 60);
    private final JButton sendBtn = new JButton(I18n.t("AiChatDialog.s3"));
    private final JCheckBox attachCur = new JCheckBox(I18n.t("AiChatDialog.s4"));

    // v3.4.3 UI 重构（wxr 2026-12-04）：可折叠参数面板 / 麦克风语音输入 / 对话-输入垂直分栏可拖
    /** 麦克风按钮：触发 Windows 系统语音输入（Win+H），识别文字落在输入框 */
    private final JButton micBtn = new JButton("\uD83C\uDF99");
    /** 可折叠参数面板（端点/Key/模型/协议/目标文件），默认收起 */
    private JPanel cfgPanel;
    /** 对话区与输入区之间的垂直分栏（拖动中间分隔条可拉伸输入框） */
    private javax.swing.JSplitPane ioSplit;
    /** 输入区高度防抖落盘（wxr） */
    private javax.swing.Timer splitSaveTimer;

    // v3.2.0 会话缓存/记忆：会话下拉 + 新建/删除/导出/测试连接
    private final JComboBox<Object> sessionBox = new JComboBox<Object>();
    /** 当前会话（null=尚未建立，首次发送时自动创建并持久化） */
    private AiChatStore.Session cur;

    /** 会话历史 {role, content}（system 由请求时动态拼，不存这里）；v3.2.0 起直接引用当前会话的消息表 */
    private List<String[]> history = new ArrayList<String[]>();
    private volatile HttpURLConnection inflight; // 停止按钮断开当前请求
    private volatile boolean stopFlag;

    // 工具调用整块捕获（内层 JSON 由 MiniJson 平衡解析，支持嵌套 args）
    private static final Pattern TOOL_CALL =
            Pattern.compile("<tool>\\s*([\\s\\S]*?)\\s*</tool>");
    private static final int MAX_AUTO_ROUNDS = 6;
    private static final int ATTACH_CAP = 20000; // 附加当前文件内容上限（字符）

    public AiChatPanel(MainFrame main) {
        this.main = main;
        buildUi();
        loadConfig();
    }

    /**
     * v3.4.3 UI 全面重构（wxr 2026-12-04）：
     * - 头部两行：标题行（测试连接 / 参数折叠 / 隐藏面板）+ 会话行常驻（对话记忆随手切）；
     * - 端点/Key/模型/协议/目标文件收进可折叠参数面板，默认收起，界面更干净；
     * - 对话区与输入区之间垂直分栏（JSplitPane），输入框可拖高，高度记忆到配置；
     * - 底部工具条：附加当前文件、权限档（当前软件目录 / 完全访问权限）、麦克风语音输入、
     *   停止、清空、发送（主题胶囊高亮按钮）；
     * - 权限档从参数面板挪到底部工具条常驻，符合「下面给选项」的要求。
     */
    private void buildUi() {
        setLayout(new BorderLayout(0, 0));

        // v3.4.0 主流模型端点全家桶（全部 OpenAI 兼容；Anthropic 官方走协议切换）
        baseUrl.setEditable(true);
        baseUrl.addItem("https://api.deepseek.com/v1");
        baseUrl.addItem("https://api.moonshot.cn/v1");
        baseUrl.addItem("https://api.openai.com/v1");
        baseUrl.addItem("https://api.anthropic.com"); // Anthropic 官方（协议=anthropic）
        baseUrl.addItem("https://generativelanguage.googleapis.com/v1beta/openai"); // Gemini OpenAI 兼容
        baseUrl.addItem("https://api.groq.com/openai/v1");
        baseUrl.addItem("https://dashscope.aliyuncs.com/compatible-mode/v1"); // 阿里通义
        baseUrl.addItem("https://open.bigmodel.cn/api/paas/v4"); // 智谱 GLM
        baseUrl.addItem("https://api.siliconflow.cn/v1");
        baseUrl.addItem("https://openrouter.ai/api/v1");
        baseUrl.addItem("http://localhost:11434/v1"); // Ollama 兼容端点
        model.setEditable(true);
        model.addItem("deepseek-chat");
        model.addItem("deepseek-reasoner");
        model.addItem("kimi-k2");
        model.addItem("gpt-4o");
        model.addItem("gpt-4o-mini");
        model.addItem("gpt-5-codex");
        model.addItem("claude-sonnet-4-5");
        model.addItem("gemini-2.5-flash");
        model.addItem("qwen-max");
        model.addItem("glm-4.6");
        model.addItem("llama-3.3-70b-versatile");
        protoBox.addItem("OpenAI 兼容");
        protoBox.addItem("Anthropic (Claude)");
        Font small = new Font(Font.SANS_SERIF, Font.PLAIN, 11);

        // ===== 头部第一行：标题 + 测试连接 + 参数折叠 + 隐藏面板 =====
        JPanel head = new JPanel(new GridBagLayout());
        head.setBorder(BorderFactory.createEmptyBorder(6, 10, 4, 8));
        GridBagConstraints hc = new GridBagConstraints();
        hc.insets = new Insets(2, 4, 2, 4);
        hc.anchor = GridBagConstraints.WEST;
        hc.fill = GridBagConstraints.HORIZONTAL;

        hc.gridx = 0; hc.gridy = 0; hc.weightx = 0;
        JLabel title = new JLabel(I18n.t("AiChatDialog.s60"));
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        head.add(title, hc);
        hc.gridx = 1; hc.weightx = 1;
        head.add(new JLabel(""), hc);
        JButton testBtn = new JButton(I18n.t("AiChatDialog.s39"));
        JButton cfgToggle = new JButton("\u2699 " + I18n.t("AiChatDialog.s57"));
        JButton hideBtn = new JButton(I18n.t("AiChatDialog.s56") + " \u00BB");
        for (JButton b : new JButton[]{testBtn, cfgToggle, hideBtn}) {
            b.setFont(small);
            b.setMargin(new Insets(2, 8, 2, 8));
        }
        hc.gridx = 2; hc.weightx = 0;
        head.add(testBtn, hc);
        hc.gridx = 3;
        head.add(cfgToggle, hc);
        hc.gridx = 4;
        head.add(hideBtn, hc);
        testBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { testConnection(); }
        });
        cfgToggle.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                cfgPanel.setVisible(!cfgPanel.isVisible());
                cfgPanel.revalidate();
                // v3.8.0 wxr：参数面板展开/收起会改变 north 高度，需要重算分隔条
                javax.swing.SwingUtilities.invokeLater(new Runnable() {
                    public void run() {
                        applyInputHeight();
                    }
                });
            }
        });
        hideBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                if (main != null) main.toggleAiDock(); // 隐藏后主窗右边缘保留 AI 标识条，点一下恢复
            }
        });

        // ===== 头部第二行：会话下拉常驻（自动读取之前的对话记忆） =====
        hc.gridx = 0; hc.gridy = 1; hc.weightx = 0;
        JLabel l6 = new JLabel(I18n.t("AiChatDialog.s35"));
        l6.setFont(small);
        head.add(l6, hc);
        hc.gridx = 1; hc.weightx = 1;
        sessionBox.setFont(small);
        head.add(sessionBox, hc);
        JButton newChatBtn = new JButton(I18n.t("AiChatDialog.s36"));
        JButton delChatBtn = new JButton(I18n.t("AiChatDialog.s37"));
        JButton exportBtn = new JButton(I18n.t("AiChatDialog.s38"));
        for (JButton b : new JButton[]{newChatBtn, delChatBtn, exportBtn}) {
            b.setFont(small);
            b.setMargin(new Insets(2, 8, 2, 8));
        }
        hc.gridx = 2; hc.weightx = 0;
        head.add(newChatBtn, hc);
        hc.gridx = 3;
        head.add(delChatBtn, hc);
        hc.gridx = 4;
        head.add(exportBtn, hc);
        newChatBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { newSession(); }
        });
        delChatBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { deleteSession(); }
        });
        exportBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { exportMarkdown(); }
        });
        sessionBox.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { onSessionPicked(); }
        });

        // ===== 可折叠参数面板（端点 / Key / 模型 / 协议 / 目标文件）=====
        cfgPanel = buildCfgPanel(small);
        cfgPanel.setVisible(false); // 默认收起
        JPanel north = new JPanel(new BorderLayout());
        north.add(head, BorderLayout.NORTH);
        north.add(cfgPanel, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        // ===== 对话区 =====
        chat.setEditable(false);
        chat.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        JScrollPane chatScroll = new JScrollPane(chat);

        // ===== 输入框：Ctrl+Enter 发送，可拖高 =====
        input.setLineWrap(true);
        input.setWrapStyleWord(true);
        input.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        input.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_ENTER, java.awt.event.InputEvent.CTRL_DOWN_MASK), "send");
        input.getActionMap().put("send", new javax.swing.AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                send();
            }
        });
        JScrollPane inScroll = new JScrollPane(input);

        // ===== 底部工具条：附加当前文件 / 权限档 / 麦克风 / 停止 / 清空 / 发送 =====
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        toolbar.setBorder(BorderFactory.createEmptyBorder(0, 8, 4, 8));
        attachCur.setFont(small);
        toolbar.add(attachCur);
        JLabel l4 = new JLabel(I18n.t("AiChatDialog.s9"));
        l4.setFont(small);
        toolbar.add(l4);
        scope.setFont(small);
        toolbar.add(scope); // 权限档常驻：当前软件目录 / 完全访问权限
        micBtn.setFont(small);
        micBtn.setToolTipText(I18n.t("AiChatDialog.s58"));
        micBtn.setMargin(new Insets(2, 8, 2, 8));
        micBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                input.requestFocusInWindow();
                try {
                    // Windows 系统语音输入（Win+H）：识别结果直接打进输入框，零依赖
                    java.awt.Robot r = new java.awt.Robot();
                    r.keyPress(java.awt.event.KeyEvent.VK_WINDOWS);
                    r.keyPress(java.awt.event.KeyEvent.VK_H);
                    r.keyRelease(java.awt.event.KeyEvent.VK_H);
                    r.keyRelease(java.awt.event.KeyEvent.VK_WINDOWS);
                } catch (Exception ex) {
                    status(I18n.t("AiChatDialog.s58") + " (Win+H)");
                }
            }
        });
        toolbar.add(micBtn);
        JButton stopBtn = new JButton(I18n.t("AiChatDialog.s13"));
        stopBtn.setFont(small);
        stopBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                stopFlag = true;
                HttpURLConnection c = inflight;
                if (c != null) c.disconnect();
            }
        });
        toolbar.add(stopBtn);
        JButton clearBtn = new JButton(I18n.t("AiChatDialog.s14"));
        clearBtn.setFont(small);
        clearBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                history.clear();
                chat.setText("");
                if (cur != null && cur.title != null) cur.title = ""; // 重取标题
                persist();
                status(I18n.t("AiChatDialog.s15"));
            }
        });
        toolbar.add(clearBtn);
        sendBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        sendBtn.putClientProperty("modern.accent", Boolean.TRUE); // 主题胶囊高亮发送键
        sendBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                send();
            }
        });
        toolbar.add(sendBtn);

        JPanel inputPane = new JPanel(new BorderLayout());
        inputPane.add(inScroll, BorderLayout.CENTER);
        inputPane.add(toolbar, BorderLayout.SOUTH);

        // ===== 对话区 | 输入区 垂直分栏：拖中间分隔条即可拉伸输入框（v3.4.3）=====
        ioSplit = new javax.swing.JSplitPane(
                javax.swing.JSplitPane.VERTICAL_SPLIT, true, chatScroll, inputPane);
        ioSplit.setBorder(null);
        ioSplit.setResizeWeight(1.0); // 拖高输入区时压缩对话区
        ioSplit.setContinuousLayout(true);
        add(ioSplit, BorderLayout.CENTER);

        // 面板尺寸变化时保持用户拖出的输入区高度（记忆恢复）
        // v3.8.0 wxr 2026-12-04：改用 ioSplit 自身高度计算分隔条。
        // 原实现用「面板总高 - 输入区高」，而分隔条是相对 ioSplit 的高度定位的；
        // 参数面板一展开（north 变高）ioSplit 就变矮，分隔条超出范围 → 输入区被压成 0 高度，
        // 整条输入框与工具条消失，用户表现为「对话区被锁住」。
        addComponentListener(new java.awt.event.ComponentAdapter() {
            public void componentResized(java.awt.event.ComponentEvent e) {
                applyInputHeight();
            }
        });
        // 首次显示后布局尺寸才最终确定，需要补一次定位
        javax.swing.SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                applyInputHeight();
            }
        });
        // 拖完分隔条防抖写回配置
        splitSaveTimer = new javax.swing.Timer(700, new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                int ih = inputPane.getHeight();
                if (ih > 64) Config.get().aiInputHeight = ih;
            }
        });
        splitSaveTimer.setRepeats(false);
        ioSplit.addPropertyChangeListener(javax.swing.JSplitPane.DIVIDER_LOCATION_PROPERTY,
                new java.beans.PropertyChangeListener() {
                    public void propertyChange(java.beans.PropertyChangeEvent e) {
                        splitSaveTimer.restart();
                    }
                });

        ModernUI.applyTo(this);
    }

    /**
     * v3.8.0 wxr 2026-12-04：按 ioSplit 自身高度重算分隔条，保证输入区始终可见。
     * 分隔条位置 = ioSplit 高度 - 期望输入区高度，并做上下限钳制。
     */
    private void applyInputHeight() {
        if (ioSplit == null) return;
        int sh = ioSplit.getHeight();
        if (sh <= 0) return;
        int want = Config.get().aiInputHeight;
        if (want < 64) want = 64;
        if (want > sh - 90) want = sh - 90;
        if (want < 64) want = 64;
        int loc = sh - want;
        if (loc < 90) loc = 90;
        if (Math.abs(ioSplit.getDividerLocation() - loc) > 2) {
            ioSplit.setDividerLocation(loc);
        }
    }

    /**
     * v3.4.3 可折叠参数面板（wxr 2026-12-04）：API 端点 / Key / 模型 / 协议 / 目标文件，
     * 默认收起，点头部「⚙ 参数设置」展开。
     */
    private JPanel buildCfgPanel(Font small) {
        JPanel cfg = new JPanel(new GridBagLayout());
        cfg.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ModernUI.BORDER),
                BorderFactory.createEmptyBorder(4, 10, 4, 8)));
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(1, 4, 1, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        // 第一行：端点 | 模型 | 协议
        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0;
        JLabel l1 = new JLabel(I18n.t("AiChatDialog.s6"));
        l1.setFont(small);
        cfg.add(l1, gc);
        gc.gridx = 1; gc.weightx = 1;
        baseUrl.setFont(small);
        cfg.add(baseUrl, gc);
        gc.gridx = 2; gc.weightx = 0;
        JLabel l3 = new JLabel(I18n.t("AiChatDialog.s8"));
        l3.setFont(small);
        cfg.add(l3, gc);
        gc.gridx = 3; gc.weightx = 1;
        model.setFont(small);
        cfg.add(model, gc);
        gc.gridx = 4; gc.weightx = 0;
        JLabel lp = new JLabel(I18n.t("AiChatDialog.s55"));
        lp.setFont(small);
        cfg.add(lp, gc);
        gc.gridx = 5; gc.weightx = 1;
        protoBox.setFont(small);
        cfg.add(protoBox, gc);

        // 第二行：目标文件 + 选择 + 提示
        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0;
        JLabel l5 = new JLabel(I18n.t("AiChatDialog.s10"));
        l5.setFont(small);
        cfg.add(l5, gc);
        gc.gridx = 1; gc.weightx = 1;
        targetLabel.setFont(small);
        cfg.add(targetLabel, gc);
        gc.gridx = 2; gc.weightx = 0;
        JButton pickTarget = new JButton(I18n.t("AiChatDialog.s11"));
        pickTarget.setFont(small);
        pickTarget.setMargin(new Insets(1, 8, 1, 8));
        pickTarget.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                JFileChooser fc = new JFileChooser(targetFile);
                if (fc.showOpenDialog(AiChatPanel.this) == JFileChooser.APPROVE_OPTION) {
                    setTarget(fc.getSelectedFile());
                }
            }
        });
        cfg.add(pickTarget, gc);
        gc.gridx = 3; gc.gridwidth = 3; gc.weightx = 1;
        JLabel hint = new JLabel(I18n.t("AiChatDialog.s12"));
        hint.setFont(small);
        cfg.add(hint, gc);
        gc.gridwidth = 1;

        // 第三行：API Key（整行宽）
        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0;
        JLabel l2 = new JLabel(I18n.t("AiChatDialog.s7"));
        l2.setFont(small);
        cfg.add(l2, gc);
        gc.gridx = 1; gc.gridwidth = 5; gc.weightx = 1;
        apiKey.setFont(small);
        apiKey.setEchoChar('\u2022');
        cfg.add(apiKey, gc);
        gc.gridwidth = 1;
        return cfg;
    }

    private void loadConfig() {
        Config c = Config.get();
        baseUrl.setSelectedItem(c.aiBaseUrl);
        apiKey.setText(c.aiApiKey);
        if (c.aiModel != null && !c.aiModel.isEmpty()) model.setSelectedItem(c.aiModel);
        protoBox.setSelectedIndex("anthropic".equals(c.aiProto) ? 1 : 0);
        scope.setSelectedIndex("full".equals(c.aiScope) ? 1 : 0);
        // 目标文件：当前活动文件 → 上次输入
        File f = main != null ? main.activeFile() : null;
        if (f != null) setTarget(f);
        // v3.2.0 恢复上次会话（有缓存就续聊，重开不丢上下文）
        reloadSessions();
        AiChatStore.Session last = AiChatStore.load(c.aiLastChat);
        if (last != null) {
            applySession(last);
            sessionBox.setSelectedItem(sessionTitle(last));
        } else if (sessionBox.getItemCount() > 0) {
            // 没有记录就选最新一个会话展示，但不自动建立新会话
            String id = ((String[]) sessionBox.getItemAt(0))[0];
            AiChatStore.Session s = AiChatStore.load(id);
            if (s != null) applySession(s);
        }
    }

    private void setTarget(File f) {
        targetFile = f;
        targetLabel.setText(f == null ? I18n.t("AiChatDialog.s16") : f.getAbsolutePath());
    }

    private void saveConfig() {
        Config c = Config.get();
        String b = baseUrl.getSelectedItem() == null ? "" : baseUrl.getSelectedItem().toString().trim();
        if (!b.isEmpty()) c.aiBaseUrl = b;
        c.aiApiKey = new String(apiKey.getPassword()).trim();
        String m = model.getSelectedItem() == null ? "" : model.getSelectedItem().toString().trim();
        c.aiModel = m;
        c.aiProto = protoBox.getSelectedIndex() == 1 ? "anthropic" : "openai";
        c.aiScope = scope.getSelectedIndex() == 1 ? "full" : "tool";
        try {
            c.save();
        } catch (Exception ignored) {
        }
    }

    private void status(String s) {
        appendChat(I18n.t("AiChatDialog.s17"), s, mutedColor());
    }

    // ---------- v3.2.0 会话缓存/记忆 ----------

    private static String sessionTitle(AiChatStore.Session s) {
        return (s.title == null || s.title.isEmpty()) ? s.id : s.title;
    }

    /** 会话下拉动作：切到选中的会话（切换前先存好当前会话） */
    private void onSessionPicked() {
        Object it = sessionBox.getSelectedItem();
        if (!(it instanceof String[]) || cur == null) return;
        String id = ((String[]) it)[0];
        if (id.equals(cur.id)) return;
        persist();
        AiChatStore.Session s = AiChatStore.load(id);
        if (s != null) applySession(s);
    }

    /** 应用会话到界面：清屏后按历史重绘 */
    private void applySession(AiChatStore.Session s) {
        cur = s;
        history = cur.messages;
        chat.setText("");
        for (String[] m : history) renderMsg(m);
    }

    /** 按角色渲染一条历史消息（重开恢复用） */
    private void renderMsg(String[] m) {
        if ("user".equals(m[0])) {
            appendChat(I18n.t("AiChatDialog.s20"), hideToolCalls(m[1]), new Color(0x2A, 0x60, 0xA0));
        } else {
            appendChat(I18n.t("AiChatDialog.s24"), hideToolCalls(m[1]), new Color(0x2B, 0x7A, 0x3B));
        }
    }

    /** 刷新会话下拉框（保留当前选中） */
    private void reloadSessions() {
        sessionBox.removeAllItems();
        for (String[] it : AiChatStore.listSessions()) sessionBox.addItem(it);
    }

    /** 新建会话 */
    private void newSession() {
        persist();
        AiChatStore.Session s = new AiChatStore.Session();
        s.id = AiChatStore.newTs();
        s.title = I18n.t("AiChatDialog.s42"); // 新会话
        cur = s;
        history = cur.messages;
        chat.setText("");
        persist();
        reloadSessions();
        sessionBox.setSelectedItem(new String[]{s.id, s.title});
        status(I18n.t("AiChatDialog.s43")); // 已新建会话
        input.requestFocusInWindow();
    }

    /** 删除当前会话（确认后删文件，界面清空待新建） */
    private void deleteSession() {
        if (cur == null || cur.id.isEmpty()) return;
        if (JOptionPane.showConfirmDialog(this, I18n.t("AiChatDialog.s44"), // 确认删除该会话？
                I18n.t("AiChatDialog.s37"), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        AiChatStore.delete(cur.id);
        cur = null;
        history = new ArrayList<String[]>();
        chat.setText("");
        reloadSessions();
        Config.get().aiLastChat = "";
        try { Config.get().save(); } catch (Exception ignored) {}
        status(I18n.t("AiChatDialog.s45")); // 会话已删除
    }

    /** 持久化当前会话（后台线程，消息可能很大）；空会话不落盘 */
    private void persist() {
        final AiChatStore.Session s = cur;
        if (s == null || s.messages.isEmpty()) return;
        // 标题取首条用户消息前 24 字
        if (s.title == null || s.title.isEmpty() || I18n.t("AiChatDialog.s42").equals(s.title)) {
            for (String[] m : s.messages) {
                if ("user".equals(m[0])) {
                    String t = m[1].replace('\n', ' ').trim();
                    s.title = t.length() > 24 ? t.substring(0, 24) + "…" : t;
                    break;
                }
            }
        }
        Thread t = new Thread(new Runnable() {
            public void run() {
                String id = AiChatStore.save(s);
                if (!id.isEmpty() && !id.equals(Config.get().aiLastChat)) {
                    Config.get().aiLastChat = id;
                    try { Config.get().save(); } catch (Exception ignored) {}
                }
            }
        }, "cc-chat-save");
        t.setDaemon(true);
        t.start();
    }

    /** 导出当前会话为 Markdown */
    private void exportMarkdown() {
        if (cur == null || cur.messages.isEmpty()) {
            status(I18n.t("AiChatDialog.s46")); // 没有可导出的对话内容
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("AI会话_" + cur.id + ".md"));
        fc.setDialogTitle(I18n.t("AiChatDialog.s38"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File out = fc.getSelectedFile();
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("# ").append(sessionTitle(cur)).append("  \n\n");
            sb.append("- ").append(Config.APP_NAME).append(" v").append(Config.VERSION)
              .append("  \n- ").append(targetFile == null ? "" : targetFile.getAbsolutePath())
              .append("\n\n---\n\n");
            for (String[] m : cur.messages) {
                String role = "user".equals(m[0]) ? I18n.t("AiChatDialog.s20") : I18n.t("AiChatDialog.s24");
                sb.append("## 【").append(role).append("】\n\n").append(hideToolCalls(m[1])).append("\n\n");
            }
            java.io.Writer w = new java.io.OutputStreamWriter(
                    new java.io.FileOutputStream(out), StandardCharsets.UTF_8);
            try { w.write(sb.toString()); } finally { w.close(); }
            status(I18n.t("AiChatDialog.s47") + out.getAbsolutePath()); // 已导出：
        } catch (Exception ex) {
            status(I18n.t("AiChatDialog.s48") + ex.getMessage()); // 导出失败：
        }
    }

    /** 测试连接：发一条最小请求验证 API 地址/Key/模型可用 */
    private void testConnection() {
        String key = new String(apiKey.getPassword()).trim();
        String urlBase = baseUrl.getSelectedItem() == null ? "" : baseUrl.getSelectedItem().toString().trim();
        if (urlBase.isEmpty()) {
            status(I18n.t("AiChatDialog.s18"));
            return;
        }
        saveConfig();
        status(I18n.t("AiChatDialog.s49")); // 正在测试连接…
        new Thread(new Runnable() {
            public void run() {
                try {
                    List<String[]> msgs = new ArrayList<String[]>();
                    msgs.add(new String[]{"user", "ping"});
                    String reply = requestChat(urlBase, key, msgs, 16);
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            status(I18n.t("AiChatDialog.s50")); // 连接成功，API 可用
                        }
                    });
                } catch (final Exception ex) {
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            status(I18n.t("AiChatDialog.s51") + ex.getMessage()); // 连接失败：
                        }
                    });
                }
            }
        }, "cc-chat-test").start();
    }

    /** 上下文总字符数 */
    private long ctxChars() {
        long n = 0;
        for (String[] m : history) n += m[1].length();
        return n;
    }

    /**
     * v3.2.0 自动压缩：上下文超过 aiCtxLimit（默认 35 万字符）时，把除最近 6 条外的
     * 早期对话交给 AI 压成一条摘要；压缩请求失败则退化为截断（只保留最近 6 条）。
     */
    private void maybeCompact(String urlBase, String key) {
        int limit = Math.max(50000, Config.get().aiCtxLimit);
        if (ctxChars() <= limit) return;
        final int keep = 6;
        if (history.size() <= keep + 2) return;
        StringBuilder sb = new StringBuilder();
        for (String[] m : history.subList(0, history.size() - keep))
            sb.append("【").append(m[0]).append("】\n").append(m[1]).append("\n\n");
        String payload = sb.toString();
        if (payload.length() > 300000) payload = payload.substring(payload.length() - 300000);
        try {
            List<String[]> cmp = new ArrayList<String[]>();
            cmp.add(new String[]{"user", I18n.t("AiChatDialog.s52") + "\n\n" + payload});
            String summary = requestChat(urlBase, key, cmp, 2000);
            List<String[]> rebuilt = new ArrayList<String[]>();
            rebuilt.add(new String[]{"user", "[" + I18n.t("AiChatDialog.s41") + "]\n" + summary});
            rebuilt.addAll(history.subList(history.size() - keep, history.size()));
            history.clear();
            history.addAll(rebuilt);
            persist();
            SwingUtilities.invokeLater(new Runnable() {
                public void run() { status(I18n.t("AiChatDialog.s53")); } // 对话过长，已自动压缩历史
            });
        } catch (final Exception ex) {
            // 压缩失败退化为截断，不打断对话
            List<String[]> tail = new ArrayList<String[]>(history.subList(history.size() - keep, history.size()));
            history.clear();
            history.addAll(tail);
            persist();
            SwingUtilities.invokeLater(new Runnable() {
                public void run() { status(I18n.t("AiChatDialog.s54")); } // 对话过长：压缩失败，已截断早期历史
            });
        }
    }

    // ---------- 对话渲染 ----------

    /** 正文色跟随主题（夜主题下硬编码深灰会看不清） */
    private Color bodyColor() {
        Color c = chat.getForeground();
        return c == null ? new Color(0x30, 0x30, 0x30) : c;
    }

    /** 弱化色（状态行）：前景色向中间灰靠 40% */
    private Color mutedColor() {
        Color f = bodyColor();
        int r = (f.getRed() + 128) / 2, g = (f.getGreen() + 128) / 2, b = (f.getBlue() + 128) / 2;
        return new Color(r, g, b);
    }

    private void appendChat(String roleTag, String text, Color color) {
        appendChat(roleTag, text, color, false);
    }

    private void appendChat(String roleTag, String text, Color color, boolean mono) {
        try {
            StyledDocument d = chat.getStyledDocument();
            SimpleAttributeSet head = new SimpleAttributeSet();
            StyleConstants.setBold(head, true);
            StyleConstants.setForeground(head, color);
            d.insertString(d.getLength(), "【" + roleTag + "】", head);
            SimpleAttributeSet body = new SimpleAttributeSet();
            StyleConstants.setForeground(body, bodyColor());
            if (mono) {
                StyleConstants.setFontFamily(body, Font.MONOSPACED);
                StyleConstants.setFontSize(body, 11);
            }
            d.insertString(d.getLength(), text + "\n\n", body);
            chat.setCaretPosition(d.getLength());
        } catch (BadLocationException ignored) {
        }
    }

    // ---------- 发送主流程 ----------

    private void send() {
        String text = input.getText().trim();
        if (text.isEmpty()) return;
        String key = new String(apiKey.getPassword()).trim();
        String urlBase = baseUrl.getSelectedItem() == null ? "" : baseUrl.getSelectedItem().toString().trim();
        if (urlBase.isEmpty()) {
            status(I18n.t("AiChatDialog.s18"));
            return;
        }
        // Ollama 本地端点可以无 Key
        if (key.isEmpty() && !urlBase.contains("localhost") && !urlBase.contains("127.0.0.1")) {
            status(I18n.t("AiChatDialog.s19"));
            return;
        }
        saveConfig();
        if (targetFile == null && main != null && main.activeFile() != null) setTarget(main.activeFile());

        String userMsg = text;
        String attachNote = "";
        if (attachCur.isSelected() && main != null && main.activeEditor() != null) {
            String cur = main.activeEditor().currentText();
            if (cur.length() > ATTACH_CAP) cur = cur.substring(0, ATTACH_CAP) + "\n...[截断]";
            String name = main.activeTitle();
            userMsg = text + "\n\n--- 当前文件: " + name + " ---\n" + cur;
            attachNote = "（已附加当前文件 " + name + "）";
        }
        final String shown = text + attachNote;
        // v3.2.0 首次发送自动建立会话并持久化（标题随首条消息）
        if (cur == null) {
            cur = new AiChatStore.Session();
            cur.id = AiChatStore.newTs();
            String t = text.replace('\n', ' ').trim();
            cur.title = t.length() > 24 ? t.substring(0, 24) + "…" : t;
        }
        history.add(new String[]{"user", userMsg});
        persist();
        input.setText("");
        sendBtn.setEnabled(false);
        stopFlag = false;
        appendChat(I18n.t("AiChatDialog.s20"), shown, new Color(0x2A, 0x60, 0xA0));
        status(I18n.t("AiChatDialog.s21"));

        final String fUrl = urlBase, fKey = key;
        new Thread(new Runnable() {
            public void run() {
                chatLoop(fUrl, fKey);
            }
        }, "cc-ai-chat").start();
    }

    /** 后台主循环：请求 → 工具执行回喂 → 再请求，直到纯文本回答或达到轮数上限 */
    private void chatLoop(String urlBase, String key) {
        try {
            for (int round = 0; round < MAX_AUTO_ROUNDS; round++) {
                if (stopFlag) {
                    status(I18n.t("AiChatDialog.s22"));
                    return;
                }
                maybeCompact(urlBase, key); // v3.2.0 上下文超限自动压缩
                final String reply = requestChat(urlBase, key, history, 0);
                if (reply == null) {
                    status(I18n.t("AiChatDialog.s23"));
                    return;
                }
                // 展示 AI 回复（工具调用块折叠成摘要展示）
                final String shownReply = hideToolCalls(reply);
                SwingUtilities.invokeLater(new Runnable() {
                    public void run() {
                        appendChat(I18n.t("AiChatDialog.s24"), shownReply, new Color(0x2B, 0x7A, 0x3B));
                    }
                });
                history.add(new String[]{"assistant", reply});
                persist();
                // 解析工具调用
                List<String[]> calls = parseToolCalls(reply);
                if (calls.isEmpty()) {
                    final String done = I18n.t("AiChatDialog.s25");
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            sendBtn.setEnabled(true);
                            status(done);
                        }
                    });
                    return;
                }
                if (round == MAX_AUTO_ROUNDS - 1) {
                    final String capped = I18n.t("AiChatDialog.s26");
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            sendBtn.setEnabled(true);
                            status(capped);
                        }
                    });
                    return;
                }
                // 执行工具（写操作需确认）
                StringBuilder results = new StringBuilder();
                for (String[] call : calls) {
                    if (stopFlag) return;
                    String name = call[0], json = call[1];
                    if (!confirmIfWrite(name)) {
                        results.append("TOOL_RESULT ").append(name)
                                .append(": FAIL 用户拒绝了该写操作\n");
                        continue;
                    }
                    final String fname = name;
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            status(I18n.t("AiChatDialog.s27") + fname + " …");
                        }
                    });
                    String out;
                    try {
                        Map<String, Object> args = parseArgs(json);
                        File target = targetFile != null ? targetFile
                                : (main != null && main.activeFile() != null ? main.activeFile() : null);
                        if (needsInput(name) && target == null) {
                            out = "FAIL: 未设置目标文件（请先在对话框上方选择 jar/apk 文件）";
                        } else if (target != null && !target.isFile()) {
                            out = "FAIL: 目标文件不存在: " + target.getAbsolutePath();
                        } else {
                            out = AiBridge.exec(target, fname, args);
                        }
                    } catch (Exception ex) {
                        out = "FAIL 参数解析: " + ex.getMessage();
                    }
                    results.append("TOOL_RESULT ").append(name).append(":\n").append(out).append('\n');
                    final String fOut = out;
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            appendChat(I18n.t("AiChatDialog.s28") + fname,
                                    fOut.length() > 3000 ? fOut.substring(0, 3000) + "…[完整内容已回喂给 AI]" : fOut,
                                    new Color(0x8A, 0x6D, 0x1F), true);
                        }
                    });
                }
                history.add(new String[]{"user", results.toString()});
                persist();
            }
        } catch (final Exception ex) {
            SwingUtilities.invokeLater(new Runnable() {
                public void run() {
                    sendBtn.setEnabled(true);
                    status(I18n.t("AiChatDialog.s29") + ex.getMessage());
                    appendChat(I18n.t("AiChatDialog.s17"), String.valueOf(ex), new Color(0xA0, 0x30, 0x30));
                }
            });
        }
    }

    /** 写操作确认（完全权限档：decompile_all / export_gradle / patch_jar） */
    private boolean confirmIfWrite(String tool) {
        if (!AiBridge.fullScope()) return true; // 只读档：写工具在 AiBridge 里直接拒绝，无需确认
        if (!"decompile_all".equals(tool) && !"export_gradle".equals(tool) && !"patch_jar".equals(tool)) return true;
        return JOptionPane.showConfirmDialog(this,
                I18n.t("AiChatDialog.s30") + tool + I18n.t("AiChatDialog.s31"),
                I18n.t("AiChatDialog.s32"), JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    /** 是否需要目标文件（read_file/list_files 只操作本地路径，不需要） */
    private boolean needsInput(String tool) {
        return !"read_file".equals(tool) && !"list_files".equals(tool);
    }

    /** 把 <tool>...</tool> 块从展示文本里折叠掉 */
    private static String hideToolCalls(String reply) {
        Matcher m = TOOL_CALL.matcher(reply);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            String name = "?";
            String[] parsed = parseCall(m.group(1));
            if (parsed != null) name = parsed[0];
            sb.append(reply, last, m.start()).append("⚙ ").append(name);
            last = m.end();
        }
        sb.append(reply.substring(last));
        return sb.toString();
    }

    /** 解析一次工具调用 JSON：兼容扁平 {"name":"x","class":"..."} 与嵌套 {"name":"x","args":{...}}；返回 {name, argsJson} */
    @SuppressWarnings("unchecked")
    static String[] parseCall(String json) {
        try {
            Object o = MiniJson.parse(json);
            if (!(o instanceof Map)) return null;
            Map<String, Object> root = (Map<String, Object>) o;
            Object name = root.get("name");
            if (name == null) return null;
            Object args = root.get("args");
            Map<String, Object> argMap = args instanceof Map
                    ? (Map<String, Object>) args : root; // 扁平形态：根即参数表
            return new String[]{String.valueOf(name), jsonWrite(argMap)};
        } catch (Exception e) {
            return null;
        }
    }

    /** 极简 JSON 序列化（Map/List/String/Number/Boolean/null），供工具参数回传 */
    @SuppressWarnings("unchecked")
    static String jsonWrite(Object o) {
        if (o == null) return "null";
        if (o instanceof String) return "\"" + jsonEsc((String) o) + "\"";
        if (o instanceof Number || o instanceof Boolean) return String.valueOf(o);
        if (o instanceof Map) {
            StringBuilder b = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<Object, Object> e : ((Map<Object, Object>) o).entrySet()) {
                if (!first) b.append(',');
                first = false;
                b.append(jsonWrite(String.valueOf(e.getKey()))).append(':').append(jsonWrite(e.getValue()));
            }
            return b.append('}').toString();
        }
        if (o instanceof List) {
            StringBuilder b = new StringBuilder("[");
            boolean first = true;
            for (Object v : (List<Object>) o) {
                if (!first) b.append(',');
                first = false;
                b.append(jsonWrite(v));
            }
            return b.append(']').toString();
        }
        return jsonWrite(String.valueOf(o));
    }

    /** 提取全部工具调用，返回 {name, argsJson} 数组 */
    static List<String[]> parseToolCalls(String reply) {
        List<String[]> out = new ArrayList<String[]>();
        if (reply == null) return out;
        Matcher m = TOOL_CALL.matcher(reply);
        while (m.find()) {
            String[] call = parseCall(m.group(1));
            if (call != null) out.add(call);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> parseArgs(String json) {
        Object o = MiniJson.parse(json);
        return o instanceof Map ? (Map<String, Object>) o : null;
    }

    // ---------- HTTP ----------

    /** system 提示词（工具目录 + 行为约束） */
    private String systemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append("你是反编译工具「").append(Config.APP_NAME).append("」内嵌的 AI 助手。")
          .append("用简体中文回答，简洁专业，重点突出。");
        if (targetFile != null) {
            sb.append("\n当前目标文件: ").append(targetFile.getAbsolutePath());
        }
        sb.append("\n权限档: ").append(AiBridge.fullScope() ? "完全权限（可执行全量反编译/导出工程/打补丁，执行前会向用户确认）"
                : "仅本工具只读（写操作不可用）");
        sb.append("\n\n").append(AiBridge.catalog());
        sb.append("\n规则：\n")
          .append("- 需要分析数据时优先用工具获取真实结果，不要凭空编造类名/方法名。\n")
          .append("- 一次回复最多 2 个工具调用；拿到 TOOL_RESULT 后再决定下一步。\n")
          .append("- 工具结果已经过截断，尾部 [xx ms] 是耗时。\n");
        return sb.toString();
    }

    /** OpenAI 兼容 chat/completions 非流式请求（默认消息表、不限 max_tokens） */
    private String requestChat(String urlBase, String key) throws Exception {
        return requestChat(urlBase, key, history, 0);
    }

    /**
     * 非流式对话请求；失败抛异常，取消返回 null。
     * v3.2.0：消息表参数化（自动压缩/测试连接复用），maxTokens&gt;0 时附加 max_tokens 上限。
     * v3.4.0：双协议——OpenAI 兼容 chat/completions（DeepSeek/Kimi/OpenAI/Codex/Gemini/Groq/通义/智谱/Ollama）
     * 与 Anthropic 官方 /v1/messages（Claude）。
     */
    private String requestChat(String urlBase, String key, List<String[]> msgs, int maxTokens) throws Exception {
        boolean anthropic = protoBox.getSelectedIndex() == 1;
        String url;
        StringBuilder body = new StringBuilder();
        String modelStr = jsonEsc(model.getSelectedItem() == null ? "" : model.getSelectedItem().toString());
        if (anthropic) {
            // Anthropic /v1/messages：system 独立字段，messages 只含 user/assistant
            url = urlBase.endsWith("/") ? urlBase + "v1/messages" : urlBase + "/v1/messages";
            body.append("{\"model\": \"").append(modelStr)
                .append("\", \"temperature\": 0.2, \"stream\": false");
            body.append(", \"max_tokens\": ").append(maxTokens > 0 ? maxTokens : 4096);
            body.append(", \"system\": \"").append(jsonEsc(systemPrompt())).append("\"");
            body.append(", \"messages\": [");
            boolean first = true;
            for (String[] msg : msgs) {
                if (!"user".equals(msg[0]) && !"assistant".equals(msg[0])) continue;
                if (!first) body.append(", ");
                first = false;
                body.append("{\"role\": \"").append(msg[0]).append("\", \"content\": \"")
                    .append(jsonEsc(msg[1])).append("\"}");
            }
            body.append("]}");
        } else {
            url = urlBase.endsWith("/") ? urlBase + "chat/completions" : urlBase + "/chat/completions";
            body.append("{\"model\": \"").append(modelStr)
                .append("\", \"temperature\": 0.2, \"stream\": false");
            if (maxTokens > 0) body.append(", \"max_tokens\": ").append(maxTokens);
            body.append(", \"messages\": [");
            body.append("{\"role\": \"system\", \"content\": \"").append(jsonEsc(systemPrompt())).append("\"}");
            for (String[] msg : msgs) {
                body.append(", {\"role\": \"").append(msg[0]).append("\", \"content\": \"")
                    .append(jsonEsc(msg[1])).append("\"}");
            }
            body.append("]}");
        }
        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);

        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(180000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        if (anthropic) {
            conn.setRequestProperty("x-api-key", key);
            conn.setRequestProperty("anthropic-version", "2023-06-01");
        } else {
            conn.setRequestProperty("Authorization", "Bearer " + key);
        }
        inflight = conn;
        try {
            OutputStream os = conn.getOutputStream();
            os.write(payload);
            os.flush();
            os.close();
            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                java.io.InputStreamReader r = new java.io.InputStreamReader(is, StandardCharsets.UTF_8);
                char[] buf = new char[4096];
                int n;
                while ((n = r.read(buf)) > 0) {
                    if (stopFlag) return null;
                    sb.append(buf, 0, n);
                }
                r.close();
            }
            String resp = sb.toString();
            if (code >= 400) {
                throw new Exception("HTTP " + code + ": "
                        + (resp.length() > 400 ? resp.substring(0, 400) : resp));
            }
            Object root = MiniJson.parse(resp);
            if (!(root instanceof Map)) throw new Exception(I18n.t("AiChatDialog.s33"));
            Map<?, ?> map = (Map<?, ?>) root;
            if (anthropic) {
                // Anthropic 响应：content = [{type:"text", text:"..."}]
                Object blocks = map.get("content");
                if (blocks instanceof List && !((List<?>) blocks).isEmpty()) {
                    StringBuilder out = new StringBuilder();
                    for (Object b : (List<?>) blocks) {
                        if (b instanceof Map) {
                            Object txt = ((Map<?, ?>) b).get("text");
                            if (txt != null) out.append(String.valueOf(txt));
                        }
                    }
                    return out.toString();
                }
                throw new Exception(I18n.t("AiChatDialog.s34") + " " + resp.substring(0, Math.min(300, resp.length())));
            }
            Object choices = map.get("choices");
            if (!(choices instanceof List) || ((List<?>) choices).isEmpty())
                throw new Exception(I18n.t("AiChatDialog.s34") + " " + resp.substring(0, Math.min(300, resp.length())));
            Object c0 = ((List<?>) choices).get(0);
            if (!(c0 instanceof Map)) throw new Exception(I18n.t("AiChatDialog.s34"));
            Object message = ((Map<?, ?>) c0).get("message");
            if (!(message instanceof Map)) throw new Exception(I18n.t("AiChatDialog.s34"));
            Object content = ((Map<?, ?>) message).get("content");
            return content == null ? "" : String.valueOf(content);
        } finally {
            inflight = null;
        }
    }

    /** 手写 JSON 字符串转义（MiniJson 只出不进） */
    static String jsonEsc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.toString();
    }

    /** 供 MainFrame 打开时预选目标文件（wxr 2026-12-04：面板已停靠主窗，无需再 setVisible） */
    void openWith(File preferred) {
        if (preferred != null) setTarget(preferred);
        chat.setCaretPosition(chat.getDocument().getLength());
        input.requestFocusInWindow();
    }
}
