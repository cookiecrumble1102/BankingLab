package bank.gui;

import bank.api.*;
import bank.core.Banking;
import bank.simulation.Main;
import bank.audit.AuditJournal;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.text.NumberFormat;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;

/**
 * GUI only. Banking logic stays in bank.core / bank.api.
 * One active account per window; multiple windows can share one Bank instance.
 */
public final class BankApp {
    private static final Color GOLD = new Color(255, 209, 24);
    private static final Color INK = new Color(19, 20, 26);
    private static final String[] TIPS = {
        "Вы всегда можете обменять свои деньги на NAE-баллы в личном кабинете.",
        "Если возникла проблема — обратитесь в поддержку, там только уважительное общение и никаких NAEздов!",
        "NAEезжаем на конкурентов удобным сервисом!",
        "Ваш кэшбэк уже NAE... даётся.",
        "Кто-то зNAEт, куда пропали все деньги со счёта?",
        "А вам не нужны NAE-баллы?",
        "Приведите друга по реферальной ссылке и каждый получите NAE-баллы!"
    };
    private static final String[] HELLOS = {
        "Привет!",
        "Привіт!",
        "Hello!",
        "Hallo!",
        "こんにちは!",
        "Ciao!"
    };
    private static final String FONT = chooseFont();
    

    private final Bank bank;
    private final TransactionJournal journal;
    private JPanel historyList;
    private List<Transaction> displayedHistory;
    private String historyFilter = "Все";
    private final JFrame frame = new JFrame("NAE-Банк");
    private boolean dark = true;
    private boolean busy;
    private boolean polling;
    private long revision;
    private Long account;
    private Map<Long, Long> snapshot = Map.of();

    private String screen = "welcome";
    private String error = "";
    private String toValue = "";
    private String amountValue = "";
    private String messageValue = "";
    private String initialValue = "10000";
    private int helloIndex = -1;

    private Color bg, surface, surfaceHi, fg, muted, line, good, bad, shadow;
    private Motion root;
    private JPanel body;
    private JLabel balanceLabel, hintLabel, errorLabel;
    private JTextField toField, amountField, messageField;
    private JButton submitButton;
    private javax.swing.Timer pollTimer;
    private javax.swing.Timer transition;
    private float hintFade = 1f;
    private long resultAmount, resultTo;
    private boolean success;
    private Point dragStart;
    private final Random random = new Random();

    public BankApp(Bank bank, TransactionJournal journal) {
        this.bank = Objects.requireNonNull(bank);
        this.journal = Objects.requireNonNull(journal);
    }

    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        TransactionJournal journal = new AuditJournal();
        SwingUtilities.invokeLater(() -> new BankApp(new Banking(journal), journal).show());
    }

    private static String chooseFont() {
        var names = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String s : new String[]{"Inter", "Segoe UI Variable", "Segoe UI", "Roboto", "Noto Sans", "SansSerif"}) {
            if (names.contains(s) && new Font(s, 0, 14).canDisplayUpTo("Счёт Привіт ₽") < 0) return s;
        }
        return "SansSerif";
    }

    private Font font(int size, boolean bold) {
        return new Font(FONT, bold ? Font.BOLD : Font.PLAIN, size);
    }

    private void palette() {
        bg = dark ? new Color(17, 18, 23) : new Color(244, 246, 250);
        surface = dark ? new Color(29, 31, 39) : Color.WHITE;
        surfaceHi = dark ? new Color(33, 37, 48) : new Color(252, 253, 255);
        fg = dark ? new Color(247, 249, 252) : INK;
        muted = dark ? new Color(168, 174, 190) : new Color(98, 105, 119);
        line = dark ? new Color(58, 63, 79) : new Color(226, 229, 236);
        good = dark ? new Color(134, 226, 179) : new Color(24, 128, 84);
        bad = dark ? new Color(255, 158, 158) : new Color(184, 44, 59);
        shadow = dark ? new Color(0, 0, 0, 60) : new Color(10, 17, 29, 14);
    }

    private static Graphics2D smooth(Graphics g) {
        Graphics2D a = (Graphics2D) g.create();
        a.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        a.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        a.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        a.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        
        return a;
    }

    private static Color mix(Color a, Color b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return new Color(
                (int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t),
                (int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t)
        );
    }

    public void show() {
        palette();
        frame.setUndecorated(true);
        frame.setBackground(bg);
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.setSize(435, 660);
        frame.setMinimumSize(new Dimension(390, 560));
        frame.setLocationByPlatform(true);
        frame.addWindowListener(new WindowAdapter() {
            public void windowClosed(WindowEvent e) {
                if (pollTimer != null) pollTimer.stop();
                if (transition != null) transition.stop();
            }
        });
        navigate("loading", false);
        frame.setVisible(true);
        later(1300, () -> navigate("welcome", true));
        pollTimer = new javax.swing.Timer(500, e -> poll());
        pollTimer.start();
        poll();
    }

    private void later(int ms, Runnable r) {
        javax.swing.Timer t = new javax.swing.Timer(ms, e -> { if (frame.isDisplayable()) r.run(); });
        t.setRepeats(false);
        t.start();
    }

    private JPanel vertical() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        return p;
    }

    private JPanel row() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        return p;
    }

    private JLabel text(String s, int size, boolean bold, Color color) {
        JLabel l = new JLabel(s) { protected void paintComponent(Graphics g) { Graphics2D a=smooth(g); super.paintComponent(a); a.dispose(); } };
        Font f=font(size,bold); l.setFont(f.canDisplayUpTo(s)<0?f:new Font("Dialog",bold?Font.BOLD:Font.PLAIN,size));
        l.setForeground(color);
        return l;
    }

    private void add(JPanel p, JComponent c, int gap) {
        JPanel slot = new JPanel(new BorderLayout());
        slot.setOpaque(false);
        slot.add(c, BorderLayout.CENTER);
        slot.setAlignmentX(.5f);
        slot.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        p.add(slot);
        if (gap > 0) p.add(Box.createVerticalStrut(gap));
    }

    private void center(JPanel p, JComponent c, int gap) {
        c.setAlignmentX(.5f);
        p.add(c);
        if (gap > 0) p.add(Box.createVerticalStrut(gap));
    }

    private JPanel glassCard(int radius) {
        JPanel p = new JPanel() {
            protected void paintComponent(Graphics g) {
                Graphics2D a = smooth(g);
                a.setColor(shadow);
                a.fillRoundRect(0, 3, getWidth(), Math.max(0, getHeight() - 3), radius, radius);
                a.setColor(surface);
                a.fillRoundRect(0, 0, getWidth(), getHeight() - 3, radius, radius);
                a.setColor(line);
                a.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 4, radius, radius);
                a.dispose();
            }
        };
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(18, 18, 21, 18));
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        return p;
    }

    private JButton button(String name, boolean primary, Runnable action) {
        JButton b = new JButton(name) {
            float hover, press;
            final javax.swing.Timer anim = new javax.swing.Timer(16, e -> {
                float goal = isEnabled() && getModel().isRollover() ? 1f : 0f;
                float down = isEnabled() && getModel().isPressed() ? 1f : 0f;
                press += (down - press) * .28f;
                hover += (goal - hover) * .22f;
                if (Math.abs(goal - hover) < .02f && Math.abs(down - press) < .02f) {
                    press = down;
                    hover = goal;
                    ((javax.swing.Timer) e.getSource()).stop();
                }
                repaint();
            });
            {
                getModel().addChangeListener(e -> { if (!anim.isRunning()) anim.start(); });
            }
            protected void paintComponent(Graphics g) {
                Graphics2D a = smooth(g);
                Color base = primary ? GOLD : surfaceHi;
                if (!isEnabled()) base = mix(base, bg, .55f);
                Color hi = primary ? new Color(255, 232, 124) : mix(surfaceHi, fg, .08f);
                a.setColor(mix(mix(base, hi, hover), INK, press * .12f));
                a.fillRoundRect(0, 0, getWidth(), getHeight(), 24, 24);
                a.setColor(primary ? new Color(255, 215, 76, 180) : line);
                a.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24);
                a.setFont(getFont());
                a.setColor(isEnabled() ? (primary ? INK : fg) : muted);
                FontMetrics fm = a.getFontMetrics();
                a.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                a.dispose();
            }
        };
        b.setFont(font(14, true));
        b.setOpaque(false);
        b.setContentAreaFilled(false);
        b.setBorder(new EmptyBorder(11, 14, 11, 14));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        b.addActionListener(e -> action.run());
        return b;
    }

    private JButton iconButton(String name, Runnable action) {
        JButton b = button(name, false, action);
        b.setFont(font(13, true));
        b.setPreferredSize(new Dimension(34, 34));
        b.setMaximumSize(new Dimension(34, 34));
        return b;
    }

    private JTextField field(JPanel p, String title, String value, String placeholder) {
        add(p, text(title, 13, true, muted), 6);
        JTextField f = new JTextField(value) {
            protected void paintComponent(Graphics g) {
                Graphics2D a = smooth(g);
                a.setColor(surfaceHi);
                a.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20);
                super.paintComponent(a);
                if (getText().isEmpty() && !hasFocus()) {
                    a.setColor(muted);
                    a.setFont(getFont());
                    FontMetrics fm = a.getFontMetrics();
                    a.drawString(placeholder, 14, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                }
                a.setColor(hasFocus() ? GOLD : line);
                a.setStroke(new BasicStroke(hasFocus() ? 2f : 1f));
                a.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 20, 20);
                a.dispose();
            }
        };
        f.setOpaque(false);
        f.setFont(font(16, false));
        f.setForeground(fg);
        f.setCaretColor(fg);
        f.setSelectionColor(mix(surfaceHi, GOLD, .32f));
        f.setBorder(new EmptyBorder(10, 14, 10, 14));
        f.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        f.setPreferredSize(new Dimension(200, 46));
        f.addFocusListener(new FocusAdapter() {
            public void focusGained(FocusEvent e) { f.repaint(); }
            public void focusLost(FocusEvent e) { f.repaint(); }
        });
        add(p, f, 8);
        return f;
    }

    private void listen(JTextField f, Runnable r) {
        f.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { r.run(); }
            public void removeUpdate(DocumentEvent e) { r.run(); }
            public void changedUpdate(DocumentEvent e) { r.run(); }
        });
    }

    private JLabel logo(String kind, int w, int h) {
        JLabel l = new JLabel();
        var url = BankApp.class.getResource("assets/" + kind + "-" + (dark ? "dark" : "light") + ".png");
        if (url != null) {
            ImageIcon i = new ImageIcon(url);
            l.setIcon(new ImageIcon(i.getImage().getScaledInstance(w, h, Image.SCALE_SMOOTH)));
        } else {
            l.setText("NAE");
        }
        return l;
    }

    private void navigate(String next, boolean animate) {
        if (transition != null) transition.stop();
        screen = next;
        error = "";
        if ("welcome".equals(next)) helloIndex = (helloIndex + 1) % HELLOS.length;
        build(animate);
    }

    private JPanel createHeader() {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        JPanel header = new JPanel() {
            protected void paintComponent(Graphics g) {
                Graphics2D a = smooth(g);
                a.setColor(surface);
                a.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
                a.setColor(line);
                a.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 22, 22);
                a.dispose();
            }
        };
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(6, 8, 6, 8));
        header.setLayout(new BoxLayout(header, BoxLayout.X_AXIS));

        JPanel brand = row();
        JLabel smallLogo = logo("mini", 58, 40);
        brand.add(smallLogo);
        brand.add(Box.createHorizontalStrut(8));
        

        JPanel tools = row();
        JButton newWindow = button("+ Окно", false, () -> {
            BankApp app = new BankApp(bank, journal);
            app.dark = dark;
            app.show();
        });
        newWindow.setMaximumSize(newWindow.getPreferredSize());
        tools.add(newWindow);
        tools.add(Box.createHorizontalStrut(6));
        JButton themeButton=button(dark ? "Свет" : "Тьма", false, () -> { dark = !dark; build(false); });
        themeButton.setMaximumSize(themeButton.getPreferredSize());
        tools.add(themeButton);
        tools.add(Box.createHorizontalStrut(6));
        tools.add(iconButton("—", () -> frame.setState(Frame.ICONIFIED)));
        tools.add(Box.createHorizontalStrut(6));
        tools.add(iconButton("×", frame::dispose));

        brand.setMaximumSize(brand.getPreferredSize());
        header.add(brand);
        header.add(Box.createHorizontalGlue());
        header.add(tools);

        MouseAdapter drag = new MouseAdapter() {
            public void mousePressed(MouseEvent e) { dragStart = e.getPoint(); }
            public void mouseDragged(MouseEvent e) {
                if (dragStart == null) return;
                Point p = frame.getLocation();
                frame.setLocation(p.x + e.getX() - dragStart.x, p.y + e.getY() - dragStart.y);
            }
        };
        header.addMouseListener(drag);
        header.addMouseMotionListener(drag);
        wrapper.add(header, BorderLayout.CENTER);
        return wrapper;
    }

    private void build(boolean animate) {
        if(transition!=null) transition.stop();
        palette();
        balanceLabel = null;
        hintLabel = null;
        submitButton = null;
        errorLabel = null;
        historyList = null;
        displayedHistory = null;

        root = new Motion();
        root.setLayout(new BorderLayout(0, 14));
        root.setBackground(bg);
        root.setBorder(new EmptyBorder(14, 14, 14, 14));

        root.add(createHeader(), BorderLayout.NORTH);

        body = new Page();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(2, 4, 8, 4));

        switch (screen) {
            case "welcome" -> welcome();
            case "create" -> createScreen();
            case "home" -> home();
            case "history" -> history();
            case "transfer" -> transferScreen();
            case "loading" -> loading();
            case "result" -> resultScreen();
            case "sending" -> sending();
        }

        {
            JScrollPane scroll = new JScrollPane(body);
            scroll.setBorder(null);
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.getVerticalScrollBar().setUnitIncrement(18);
            scroll.getVerticalScrollBar().setPreferredSize(new Dimension(7, 0));
            scroll.getVerticalScrollBar().setUI(new javax.swing.plaf.basic.BasicScrollBarUI() {
                protected JButton createDecreaseButton(int o) { return zero(); }
                protected JButton createIncreaseButton(int o) { return zero(); }
                private JButton zero() { JButton b = new JButton(); b.setPreferredSize(new Dimension()); return b; }
                protected void configureScrollBarColors() { thumbColor = mix(line, muted, .4f); trackColor = new Color(0, 0, 0, 0); }
                protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
                    Graphics2D a = smooth(g);
                    a.setColor(thumbColor);
                    a.fillRoundRect(r.x + 1, r.y, Math.max(4, r.width - 2), r.height, 6, 6);
                    a.dispose();
                }
                protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
            });
            root.add(scroll, BorderLayout.CENTER);
        }

        frame.setContentPane(root);
        if (animate) root.enter();
        frame.revalidate();
        frame.repaint();
    }

    private final class Page extends JPanel implements Scrollable { public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();} public int getScrollableUnitIncrement(Rectangle r,int o,int d){return 18;} public int getScrollableBlockIncrement(Rectangle r,int o,int d){return Math.max(18,r.height-18);} public boolean getScrollableTracksViewportWidth(){return true;} public boolean getScrollableTracksViewportHeight(){return getParent() instanceof JViewport v && v.getHeight()>getPreferredSize().height;} }

    private void back(String dest) {
        add(body, button("‹ Назад", false, () -> navigate(dest, true)), 14);
    }

    private void heading(String title, String subtitle) {
        add(body, text(title, 30, true, fg), 4);
        add(body, text(subtitle, 14, false, muted), 18);
    }

    private String hello() {
        return HELLOS[Math.floorMod(helloIndex, HELLOS.length)];
    }

    private void welcome() {
        center(body, new Art("welcome"), 12);
        heading(hello(), "Выберите счёт, чтобы войти");
        add(body, button("+ Создать счёт", true, () -> {
            initialValue = "10000";
            navigate("create", true);
        }), 16);

        add(body, button("Симуляция на 100 тестовых счетах", false, this::simulate), 16);
        JPanel list = glassCard(28);
        add(list, text("Ваши счета", 16, true, fg), 10);
        if (snapshot.isEmpty()) add(list, text("Пока нет счетов", 14, false, muted), 0);
        for (var id : snapshot.keySet()) {
            add(list, button("Счёт #" + id + "  ›", false, () -> {
                account = id;
                navigate("home", true);
            }), 8);
        }
        add(body, list, 0);
    }

    private boolean simulating;

    private void simulate() {
        if (simulating) return;
        simulating = true;
        new SwingWorker<String, Void>() {
            protected String doInBackground() throws Exception {
                return Main.runStandardScenario();
            }

            protected void done() {
                simulating = false;
                if (!frame.isDisplayable()) return;
                try {
                    JOptionPane.showMessageDialog(frame, get(), "Симуляция", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(frame, e.getCause(), "Ошибка симуляции", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void createScreen() {
        back("welcome");
        heading("Новый счёт", "Начните с удобной вам суммы");
        center(body, new Art("create"), 16);
        JTextField start = field(body, "Начальный баланс", initialValue, "0");
        listen(start, () -> initialValue = start.getText());
        add(body, button("Открыть счёт", true, () -> {
            try {
                long n = Long.parseLong(start.getText().trim());
                if (n < 0) throw new NumberFormatException();
                long[] id = {0};
                operation(() -> {
                    synchronized (bank) {
                        long next = 1;
                        while (bank.balances().containsKey(next)) next++;
                        bank.createAccount(next, n);
                        id[0] = next;
                    }
                    return OperationStatus.SUCCESS;
                }, () -> {
                    account = id[0];
                    navigate("home", true);
                }, "create");
            } catch (NumberFormatException e) {
                showError("Введите целое неотрицательное число");
            }
        }), 10);
        errorArea();
    }

    private void home() {
        heading("Личный кабинет", "Счёт #" + account + "  •  NAE Банк");
        JPanel card = glassCard(30);
        add(card, text("Доступный баланс", 14, false, muted), 8);
        balanceLabel = text(money(snapshot.getOrDefault(account, 0L)), 35, true, fg);
        add(card, balanceLabel, 4);
        add(card, text("баланс счёта", 13, false, muted), 12);
        center(card, new Art("card"), 0);
        add(body, card, 18);
        add(body, button("Перевести деньги  →", true, () -> {
            toValue = ""; amountValue = ""; messageValue = "";
            navigate("transfer", true);
        }), 10);
        add(body, button("Пополнить счёт", false, () -> changeBalance(true)), 10);
        add(body, button("Снять деньги", false, () -> changeBalance(false)), 10);
        add(body, button("История операций", false, () -> {
            historyFilter = "Все";
            navigate("history", true);
        }), 10);
        errorArea();
        add(body, button("Выйти из счёта", false, () -> {
            account = null;
            navigate("welcome", true);
        }), 0);
    }

    private void changeBalance(boolean deposit) {
        String title = deposit ? "Пополнение" : "Снятие";
        String input = JOptionPane.showInputDialog(frame, "Сумма в рублях", title, JOptionPane.PLAIN_MESSAGE);
        if (input == null) return;
        try {
            long amount = Long.parseLong(input.trim());
            if (amount <= 0) throw new NumberFormatException();
            long id = account;
            operation(() -> deposit ? bank.deposit(id, amount) : bank.withdraw(id, amount),
                    () -> navigate("home", true), "home");
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(frame, "Введите целое положительное число", title, JOptionPane.ERROR_MESSAGE);
        }
    }

    private void history() {
        back("home");
        heading("История операций", "Счёт #" + account);
        JPanel filters = new JPanel(new GridLayout(1, 3, 6, 0));
        filters.setOpaque(false);
        for (String filter : List.of("Все", "Входящие", "Исходящие")) {
            filters.add(button(filter, filter.equals(historyFilter), () -> {
                historyFilter = filter;
                build(false);
            }));
        }
        add(body, filters, 12);
        historyList = vertical();
        historyList.setAlignmentX(.5f);
        body.add(historyList);
        refreshHistory();
    }

    private void refreshHistory() {
        if (historyList == null || account == null) return;
        List<Transaction> entries = HistorySupport.forAccount(journal.snapshot(), account, historyFilter);
        if (entries.equals(displayedHistory)) return;
        displayedHistory = entries;
        historyList.removeAll();
        if (entries.isEmpty()) {
            JPanel empty = glassCard(24);
            center(empty, text("Пока нет операций", 17, true, fg), 8);
            center(empty, text("Здесь появятся ваши транзакции", 13, false, muted), 0);
            add(historyList, empty, 0);
        }
        for (Transaction tx : entries) {
            boolean ok = HistorySupport.successful(tx);
            boolean incoming = HistorySupport.incoming(tx, account);
            String title = switch (tx.type()) {
                case CREATE_ACCOUNT -> "Открытие счёта";
                case DEPOSIT -> "Пополнение";
                case WITHDRAW -> "Снятие средств";
                case TRANSFER -> incoming ? "Входящий перевод" : "Исходящий перевод";
            };
            JPanel item = glassCard(24);
            add(item, text(title, 15, true, fg), 6);
            String amount = (ok ? (incoming ? "+" : "−") : "") + money(tx.amount());
            add(item, text(amount, 22, true, ok && incoming ? good : ok ? fg : muted), 6);
            if (tx.type() == TransactionType.TRANSFER) {
                Long other = incoming ? tx.fromAccountId() : tx.toAccountId();
                add(item, text((incoming ? "От счёта #" : "На счёт #") + other, 13, false, muted), 5);
            }
            add(item, text(ok ? "Выполнено" : "Отклонено: " + (tx.status() == null ? "нет статуса" : status(tx.status())), 13, false, ok ? muted : bad), 0);
            if (tx.message() != null && !tx.message().isBlank()) {
                JTextArea note = new JTextArea(tx.message());
                note.setFont(font(13, false));
                note.setForeground(muted);
                note.setOpaque(false);
                note.setEditable(false);
                note.setLineWrap(true);
                note.setWrapStyleWord(true);
                note.setSize(new Dimension(260, Short.MAX_VALUE));
                note.setBorder(new EmptyBorder(7, 0, 0, 0));
                add(item, note, 0);
            }
            add(historyList, item, 8);
        }
        historyList.revalidate();
        historyList.repaint();
        body.revalidate();
    }

    private void transferScreen() {
        back("home");
        heading("Перевод", "Со счёта #" + account);
        JPanel mini = glassCard(24);
        add(mini, text("Доступно", 13, false, muted), 4);
        balanceLabel = text(money(snapshot.getOrDefault(account, 0L)), 23, true, fg);
        add(mini, balanceLabel, 0);
        add(body, mini, 10);
        toField = field(body, "Кому", toValue, "Номер счёта");
        hintLabel = new JLabel(" ") {
            protected void paintComponent(Graphics g) {
                Graphics2D a = smooth(g);
                a.setComposite(AlphaComposite.SrcOver.derive(hintFade));
                super.paintComponent(a);
                a.dispose();
            }
        };
        hintLabel.setFont(font(13, false));
        add(body, hintLabel, 8);
        amountField = field(body, "Сумма", amountValue, "0");
        messageField = field(body, "Сообщение", messageValue, "Необязательно");
        submitButton = button("Отправить  →", true, this::send);
        add(body, submitButton, 10);
        errorArea();
        listen(toField, () -> { toValue = toField.getText(); validateFields(); });
        listen(amountField, () -> { amountValue = amountField.getText(); validateFields(); });
        listen(messageField, () -> messageValue = messageField.getText());
        validateFields();
    }

    private void loading() {
        JPanel shell = new JPanel(new GridBagLayout());
        shell.setOpaque(false);
        JPanel inner = vertical();
        inner.setOpaque(false);
        inner.setBorder(new EmptyBorder(28, 16, 28, 16));
        inner.setMaximumSize(new Dimension(320, 400));
        center(inner, logo("full", 260, 146), 14);
        center(inner, new Art("loading"), 16);
        JLabel tip = text("<html><div style='width:250px;text-align:center;'>"+TIPS[random.nextInt(TIPS.length)]+"</div></html>", 15, false, muted);
        tip.setHorizontalAlignment(SwingConstants.CENTER);
        center(inner, tip, 0);
        shell.add(inner);
        body.setLayout(new BorderLayout());
        body.add(shell, BorderLayout.CENTER);
    }

    private void sending() {
        JPanel shell = new JPanel(new GridBagLayout());
        shell.setOpaque(false);
        JPanel inner = vertical();
        inner.setOpaque(false);
        inner.setBorder(new EmptyBorder(40, 16, 40, 16));
        inner.setMaximumSize(new Dimension(340, 400));
        center(inner, new Art("sending"), 20);
        center(inner, text("Перевод в пути", 23, true, fg), 8);
        center(inner, text(money(resultAmount), 28, true, fg), 8);
        center(inner, text("Счёт #" + account + "  →  Счёт #" + resultTo, 14, false, muted), 0);
        shell.add(inner);
        body.setLayout(new BorderLayout());
        body.add(shell, BorderLayout.CENTER);
    }

    private void resultScreen() {
        center(body, new Art(success ? "success" : "failure"), 18);
        heading(success ? "Деньги отправлены" : "Не получилось",
                success ? "Получатель • Счёт #" + resultTo : "Операция не выполнена");
        if (success) add(body, text(money(resultAmount), 36, true, fg), 22);
        else add(body, text(error, 14, false, bad), 18);
        add(body, button("В личный кабинет", true, () -> navigate("home", true)), 10);
        if (!success) add(body, button("Повторить", false, () -> navigate("transfer", true)), 0);
    }

    private void errorArea() {
        errorLabel = text(error, 13, false, bad);
        add(body, errorLabel, 0);
    }

    private void showError(String s) {
        error = s;
        if (errorLabel != null) errorLabel.setText(s);
    }

    private Long number(String s) {
        try { return Long.valueOf(s.trim()); } catch (Exception e) { return null; }
    }

    private void validateFields() {
        if (hintLabel == null) return;
        Long id = number(toValue), n = number(amountValue);
        boolean exists = id != null && snapshot.containsKey(id);
        boolean same = Objects.equals(id, account);
        String s = toValue.isBlank() ? "Введите ID получателя"
                : !exists ? "Счёт не найден"
                : same ? "Это ваш счёт"
                : "Счёт #" + id + " найден";
        if (!s.equals(hintLabel.getText())) {
            hintLabel.setText(s);
            hintLabel.setForeground(toValue.isBlank() ? muted : exists && !same ? good : bad);
            hintFade = 0f;
            JLabel target = hintLabel;
            javax.swing.Timer t = new javax.swing.Timer(16, e -> {
                if (hintLabel != target) { ((javax.swing.Timer) e.getSource()).stop(); return; }
                hintFade = Math.min(1f, hintFade + .09f);
                target.repaint();
                if (hintFade >= 1f) ((javax.swing.Timer) e.getSource()).stop();
            });
            t.start();
        }
        if (submitButton != null) submitButton.setEnabled(!busy && exists && !same && n != null && n > 0);
    }

    private void send() {
        Long id = number(toValue), n = number(amountValue), from = account;
        if (id == null || n == null || from == null) return;
        resultTo = id;
        resultAmount = n;
        String msg = messageValue;
        operation(() -> bank.transfer(from, id, n, msg), () -> {
            success = true;
            navigate("sending", true);
            later(1550, () -> navigate("result", true));
        }, "transfer");
    }

    private void operation(Supplier<OperationStatus> op, Runnable ok, String origin) {
        if (busy) return;
        busy = true;
        revision++;
        navigate("loading", true);
        new SwingWorker<OperationStatus, Void>() {
            Map<Long, Long> after;
            protected OperationStatus doInBackground() {
                OperationStatus s = op.get();
                after = new TreeMap<>(bank.balances());
                return s;
            }
            protected void done() {
                if (!frame.isDisplayable()) return;
                later(850, () -> {
                    busy = false;
                    try {
                        OperationStatus s = get();
                        snapshot = after;
                        if (s == OperationStatus.SUCCESS) {
                            ok.run();
                        } else {
                            success = false;
                            error = status(s);
                            if (origin.equals("transfer")) {
                                screen = "result";
                                build(true);
                            } else {
                                navigate(origin, true);
                                showError(status(s));
                            }
                        }
                    } catch (Exception e) {
                        navigate(origin, true);
                        showError("Ошибка операции");
                    }
                });
            }
        }.execute();
    }

    private String status(OperationStatus s) {
        return switch (s) {
            case SUCCESS -> "Готово";
            case INSUFFICIENT_FUNDS -> "Недостаточно средств";
            case ACCOUNT_NOT_FOUND -> "Счёт не найден";
            case INVALID_AMOUNT -> "Некорректная сумма";
            case SAME_ACCOUNT -> "Нельзя переводить себе";
            case BALANCE_OVERFLOW -> "Переполнение баланса";
        };
    }

    private String money(long n) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("ru-RU")).format(n) + " ₽";
    }

    private void poll() {
        if (polling || busy || !frame.isDisplayable()) return;
        polling = true;
        long rev = revision;
        new SwingWorker<Map<Long, Long>, Void>() {
            protected Map<Long, Long> doInBackground() { return new TreeMap<>(bank.balances()); }
            protected void done() {
                polling = false;
                if (busy || rev != revision || !frame.isDisplayable()) return;
                try {
                    Map<Long, Long> map = get();
                    boolean idsChanged = !snapshot.keySet().equals(map.keySet());
                    snapshot = map;
                    if (screen.equals("welcome") && idsChanged) build(false);
                    if (balanceLabel != null && account != null) {
                        String value = money(map.getOrDefault(account, 0L));
                        if (!value.equals(balanceLabel.getText())) {
                            balanceLabel.setText(value);
                            JLabel target = balanceLabel;
                            target.setForeground(GOLD);
                            long flashStart = System.nanoTime();
                            javax.swing.Timer fade = new javax.swing.Timer(16, e -> {
                                float t = Math.min(1f, (System.nanoTime()-flashStart)/550_000_000f);
                                if (balanceLabel != target || t >= 1f) { ((javax.swing.Timer)e.getSource()).stop(); if(balanceLabel==target) target.setForeground(fg); }
                                else target.setForeground(mix(GOLD, fg, t*t*(3-2*t)));
                            }); fade.start();
                        }
                    }
                    validateFields();
                    if (screen.equals("history")) refreshHistory();
                } catch (Exception ignored) { }
            }
        }.execute();
    }

    private final class Motion extends JPanel {
        float progress = 1f;
        void enter() {
            progress = 0f;
            long start = System.nanoTime();
            transition = new javax.swing.Timer(16, e -> {
                progress = Math.min(1f, (System.nanoTime() - start) / 320_000_000f);
                repaint();
                if (progress >= 1f) ((javax.swing.Timer) e.getSource()).stop();
            });
            transition.start();
        }
        public void paint(Graphics g) {
            super.paint(g);
            if(progress<1f){ Graphics2D a=smooth(g); float eased=1f-(float)Math.pow(1f-progress,3); a.setComposite(AlphaComposite.SrcOver.derive(1f-eased)); a.setColor(bg); a.fillRect(0,0,getWidth(),getHeight()); a.dispose(); }
        }
    }

    private final class Art extends JComponent {
        final String kind;
        final long start = System.nanoTime();
        javax.swing.Timer timer;

        Art(String k) {
            kind = k;
            int h = switch (k) {
                case "loading" -> 76;
                case "sending" -> 156;
                case "success", "failure" -> 140;
                default -> 110;
            };
            setPreferredSize(new Dimension(310, h));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
            setMinimumSize(new Dimension(100, h));
        }

        public void addNotify() {
            super.addNotify();
            timer = new javax.swing.Timer(16, e -> {
                repaint();
                if ((kind.equals("success") || kind.equals("failure") || kind.equals("sending")) && System.nanoTime() - start > 1_500_000_000L) {
                    ((javax.swing.Timer) e.getSource()).stop();
                }
            });
            timer.start();
        }

        public void removeNotify() {
            if (timer != null) timer.stop();
            super.removeNotify();
        }

        private void drawCard(Graphics2D a, int x, int y, int w, int h) {
            a.setColor(mix(surfaceHi, fg, .08f));
            a.fillRoundRect(x + 12, y + 10, w, h, 22, 22);
            a.setColor(GOLD);
            a.fillRoundRect(x, y, w, h, 22, 22);
            a.setColor(INK);
            a.setFont(font(22, true));
            a.drawString("NAE", x + 14, y + 30);
            a.setColor(new Color(157, 122, 10));
            a.fillRoundRect(x + 13, y + h - 24, 28, 15, 6, 6);
            a.setColor(INK);
            a.setStroke(new BasicStroke(2));
            a.drawArc(x + w - 34, y + 12, 17, 17, -55, 110);
            a.drawArc(x + w - 39, y + 8, 26, 26, -55, 110);
        }

        private void drawSpark(Graphics2D a, int cx, int cy, int r) {
            a.drawLine(cx - r, cy, cx + r, cy);
            a.drawLine(cx, cy - r, cx, cy + r);
        }

        protected void paintComponent(Graphics g) {
            Graphics2D a = smooth(g);
            double time = (System.nanoTime() - start) / 1e9;
            int x = getWidth() / 2, y = getHeight() / 2;
            float p = (float) Math.min(1, time / 1.0);

            if (kind.equals("loading")) {
                // Periodic easing with continuous position and velocity at the loop boundary.
                double turn = time / 1.15;
                double phase = turn % 1.0;
                double eased = phase - .78 * Math.sin(2 * Math.PI * phase) / (2 * Math.PI);
                float angle = (float)(-360 * (Math.floor(turn) + eased));
                float sweep = (float)(75 + 65 * (.5 - .5 * Math.cos(2 * Math.PI * phase)));
                a.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                a.setColor(line);
                a.drawOval(x-25,y-25,50,50);
                a.setColor(GOLD);
                a.draw(new Arc2D.Float(x-25,y-25,50,50,angle,sweep,Arc2D.OPEN));
            } else if (kind.equals("sending")) {
                // Decorative completion animation, only reached after SUCCESS from Bank.
                int width = Math.min(250, getWidth()-28), left = x-width/2, top = y-8;
                float t = (float)Math.min(1, time/1.15);
                float eased = 1-(float)Math.pow(1-t,3);
                a.setFont(font(13,true)); a.setColor(muted);
                String from = "#"+account, dest = "#"+resultTo;
                a.drawString(from,left,top-18);
                a.drawString(dest,left+width-a.getFontMetrics().stringWidth(dest),top-18);
                a.setColor(line); a.fillRoundRect(left,top,width,16,16,16);
                int filled = Math.round(width*eased);
                if(filled>0){
                    a.setColor(GOLD); a.fillRoundRect(left,top,filled,16,16,16);
                    Shape oldClip=a.getClip();
                    a.clip(new RoundRectangle2D.Float(left,top,filled,16,16,16));
                    float shine=left-60+(float)((width+120)*Math.min(1,time/1.15));
                    a.setPaint(new GradientPaint(shine-30,top,new Color(255,255,255,0),shine,top,new Color(255,255,255,115),true));
                    a.fillRect((int)shine-30,top,60,16); a.setClip(oldClip);
                }
                a.setFont(font(25,true)); a.setColor(fg);
                String pct=Math.round(eased*100)+"%";
                a.drawString(pct,x-a.getFontMetrics().stringWidth(pct)/2,top+51);
            } else if (kind.equals("success")) {
                a.setColor(mix(surfaceHi, good, .18f));
                a.fillOval(x - 54, y - 54, 108, 108);
                a.setColor(good);
                a.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                float q = Math.min(1f, p * 2f);
                a.drawArc(x - 39, y - 39, 78, 78, 90, (int) (-360 * q));
                if (p > .35f) {
                    float r = Math.min(1f, (p - .35f) / .35f);
                    Path2D path = new Path2D.Float();
                    path.moveTo(x - 17, y);
                    path.lineTo(x - 17 + 13 * r, y + 13 * r);
                    if (r >= 1f) path.lineTo(x + 21, y - 17);
                    a.draw(path);
                }
                for (int i = 0; i < 8; i++) {
                    double ang = i * Math.PI / 4;
                    double dist = 42 + 36 * p;
                    int xx = x + (int) (Math.cos(ang) * dist), yy = y + (int) (Math.sin(ang) * dist);
                    a.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, 1f - p)));
                    a.setColor(GOLD);
                    a.fillOval(xx - 3, yy - 3, 6, 6);
                }
            } else if (kind.equals("failure")) {
                a.setColor(mix(surfaceHi, bad, .18f));
                a.fillOval(x - 50, y - 50, 100, 100);
                a.setColor(bad);
                a.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                a.drawLine(x - 14, y - 14, x + 14, y + 14);
                a.drawLine(x + 14, y - 14, x - 14, y + 14);
            } else {
                int offset = (int) (Math.sin(time * 2.4) * 4);
                a.translate(x, y + offset);
                if (kind.equals("welcome") || kind.equals("create")) {
                    drawCard(a, -78, -44, 156, 88);
                    a.setColor(GOLD);
                    a.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    drawSpark(a, -106, -24, 7);
                    drawSpark(a, 104, -34, 6);
                    drawSpark(a, 94, 36, 4);
                } else if (kind.equals("card")) {
                    a.rotate(-.11);
                    drawCard(a, -67, -33, 134, 66);
                }
            }
            a.dispose();
        }
    }
}
