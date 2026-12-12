package bt05.client;

import bt05.common.Frames;
import bt05.common.Log;
import bt05.common.Protocol;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Cửa sổ chơi: bàn lưới 2D, gửi vị trí qua UDP 20 lần/giây, nhận trạng thái và nội suy.
 * Có 2 bảng xếp hạng (trong trận và toàn game), tấn công bằng Space, tạm dừng, thoát ván, đăng xuất.
 */
public final class GameFrame extends JFrame {

    /** Toàn bộ luật chơi, hiện ở nút Hướng dẫn và trong khung "Cách chơi". */
    static final String RULES = "MỤC TIÊU\n"
            + "- Bạn là vòng tròn xanh có tên kèm chữ \"(bạn)\". Đi qua các chấm vàng để ăn vật phẩm.\n"
            + "- Mỗi vật phẩm +10 điểm. Ván dài 2 phút 30 giây, ai nhiều điểm nhất thắng.\n"
            + "- Bằng điểm thì ai ăn nhiều vật phẩm hơn thắng, vẫn bằng thì người vào trước thắng.\n"
            + "\nĐIỀU KHIỂN\n"
            + "- ← hoặc A: sang trái;  → hoặc D: sang phải;  ↑ hoặc W: lên;  ↓ hoặc S: xuống.\n"
            + "- SPACE: tấn công người gần nhất trong 3 ô. Người bị đánh choáng 1 giây, không di chuyển được.\n"
            + "- Mỗi người đánh được 1 lần/giây; đang bị choáng thì không đánh được.\n"
            + "- Nhấp vào bàn chơi nếu phím không có tác dụng.\n"
            + "\nNÚT TRÊN CỬA SỔ\n"
            + "- Tạm dừng / Tiếp tục: dừng cả ván cho mọi người, đồng hồ cũng dừng.\n"
            + "- Thoát ván: rời ván, về phòng chờ (điểm của ván đó không được tính).\n"
            + "- Đăng xuất: ngắt kết nối, trở về màn hình đăng nhập.\n"
            + "\nBẢNG XẾP HẠNG\n"
            + "- \"Trong trận\": điểm và vật phẩm của ván đang chơi, server gửi qua TCP 2 lần/giây.\n"
            + "- \"Toàn game\": tổng hợp từ MySQL (số trận thắng, số ván, tổng điểm) của mọi người.\n";

    private static final Color DARK = new Color(31, 42, 55);
    private static final Color ACCENT = new Color(30, 110, 220);
    private static final Color YELLOW = new Color(240, 176, 20);

    private final LobbyFrame lobby;
    private final NetClient net;
    private final int myId;
    private final long token;
    private final int udpPort;
    private final int cols;
    private final int rows;
    private final int duration;
    private final int itemCount;
    private final int matchId;
    private final String myName;

    private final BoardPanel board = new BoardPanel();
    private final JLabel nameLabel = new JLabel();
    private final JLabel scoreLabel = new JLabel("0");
    private final JLabel itemsLabel = new JLabel("0");
    private final JLabel timeLabel = new JLabel("02:30");
    private final JLabel netLabel = new JLabel("RTT: -- ms");
    private final JLabel statusLabel = new JLabel(" ");
    private final JProgressBar timeBar = new JProgressBar(0, Protocol.GAME_SECONDS);
    private final DefaultTableModel matchModel = new DefaultTableModel(
            new Object[]{"Hạng", "Tên", "Điểm", "Vật phẩm", "Trạng thái"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final DefaultTableModel globalModel = new DefaultTableModel(
            new Object[]{"Hạng", "Tên", "Thắng", "Ván", "Tổng điểm"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final JTable matchTable = new JTable(matchModel);
    private final JTable globalTable = new JTable(globalModel);
    private final JTabbedPane tabs = new JTabbedPane();
    private final JTextArea chatArea = new JTextArea(6, 26);
    private final JTextField chatInput = new JTextField();
    private final JButton pauseBtn = new JButton("Tạm dừng");
    private final JButton resumeBtn = new JButton("Tiếp tục");
    private final JButton helpBtn = new JButton("Hướng dẫn");
    private final JButton leaveBtn = new JButton("Thoát ván");
    private final JButton logoutBtn = new JButton("Đăng xuất");
    private final JButton refreshBtn = new JButton("Tải lại");

    private final DatagramSocket udpSocket;
    private final InetSocketAddress serverUdp;
    private final Set<Integer> pressedKeys = new HashSet<>();
    private final Map<Integer, Integer> scores = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> itemsEaten = new ConcurrentHashMap<>();
    private final Map<Integer, Boolean> stunned = new ConcurrentHashMap<>();
    private volatile Map<Integer, String> playerNames = Map.of();

    private volatile boolean closed;
    private volatile boolean paused;
    private volatile boolean myStunned;
    private volatile double myX = 1.5;
    private volatile double myY = 1.5;
    private volatile int myScore;
    private volatile int timeLeft = Protocol.GAME_SECONDS;
    private volatile boolean ownPositionKnown;
    private volatile boolean tableDirty = true;

    /** Che do do so lieu (bat bang -Dbt05.measure=<ten>): ghi CSV tung goi. */
    private final String measureName = System.getProperty("bt05.measure", "").trim();
    private final boolean measure = !measureName.isEmpty();
    private PrintWriter measureOut;
    private int measurePingSent;
    private int measurePingRecv;
    private int measureTcpSent;
    private int measureTcpRecv;
    private long measureStartedMs;
    private long lastStateNanos;
    private int tcpProbeSeq;

    private int seq;
    private int pingSeq;
    private int pingAck;
    private double rttLast = -1;
    private long lastTickNanos;
    private long lastPingNanos;
    private long lastAttackNanos;
    private long lastTableRefresh;
    private Timer tickTimer;

    public GameFrame(LobbyFrame lobby, NetClient net, int myId, long token, String host, int udpPort,
                     int cols, int rows, int duration, int itemCount, int matchId,
                     String myName, Map<Integer, String> names) {
        super("BT05 - Nhóm 05 - Phòng chơi");
        this.lobby = lobby;
        this.net = net;
        this.myId = myId;
        this.token = token;
        this.udpPort = udpPort;
        this.cols = cols;
        this.rows = rows;
        this.duration = duration;
        this.itemCount = itemCount;
        this.matchId = matchId;
        this.myName = myName;

        this.udpSocket = createSocket();
        this.serverUdp = new InetSocketAddress(host, udpPort);
        this.playerNames = names;
        board.setNames(names);
        board.setOwn(myId, myX, myY, 0);

        setLayout(new BorderLayout(8, 8));
        add(buildHeader(), BorderLayout.NORTH);
        add(buildCenter(), BorderLayout.CENTER);
        add(buildToolbar(), BorderLayout.SOUTH);

        timeBar.setMaximum(Math.max(1, duration));
        timeBar.setValue(duration);
        timeBar.setStringPainted(false);
        timeBar.setForeground(new Color(70, 190, 120));

        bindKeys();
        chatInput.addActionListener(e -> sendChat());
        pauseBtn.addActionListener(e -> net.send(Protocol.T_PAUSE, new byte[]{1}));
        resumeBtn.addActionListener(e -> net.send(Protocol.T_PAUSE, new byte[]{0}));
        helpBtn.addActionListener(e -> showRules());
        leaveBtn.addActionListener(e -> leaveGame());
        logoutBtn.addActionListener(e -> logout());
        refreshBtn.addActionListener(e -> net.send(Protocol.T_LEADERBOARD_REQ, new byte[0]));
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedIndex() == 1) {
                net.send(Protocol.T_LEADERBOARD_REQ, new byte[0]);
            }
        });

        updatePauseButtons();
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                leaveGame();
            }

            @Override
            public void windowLostFocus(java.awt.event.WindowEvent e) {
                pressedKeys.clear();
            }
        });

        setPreferredSize(new Dimension(1200, 780));
        pack();
        setLocationRelativeTo(null);

        initMeasure();
        lastTickNanos = System.nanoTime();
        lastPingNanos = lastTickNanos;
        tickTimer = new Timer(50, e -> tick());
        tickTimer.start();

        Thread receiver = new Thread(this::udpLoop, "udp-receiver");
        receiver.setDaemon(true);
        receiver.start();

        appendChat("*", "Ván bắt đầu: " + cols + "x" + rows + " ô, " + duration / 60 + " phút "
                + (duration % 60) + " giây, " + itemCount + " vật phẩm. Ăn vật phẩm +10 điểm, SPACE để tấn công.");
    }

    // ------------------------------------------------------------------
    // Giao diện
    // ------------------------------------------------------------------

    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout(12, 4));
        header.setBackground(DARK);
        header.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));

        nameLabel.setText(" " + myName + " ");
        nameLabel.setForeground(new Color(200, 225, 255));
        nameLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));

        scoreLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        scoreLabel.setForeground(Color.WHITE);
        itemsLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        itemsLabel.setForeground(new Color(255, 214, 102));
        itemsLabel.setText("0 vật phẩm");

        JLabel scoreCaption = new JLabel("ĐIỂM");
        scoreCaption.setForeground(new Color(150, 165, 185));
        scoreCaption.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        left.add(nameLabel);
        left.add(scoreCaption);
        left.add(scoreLabel);
        left.add(itemsLabel);

        JPanel center = new JPanel(new BorderLayout(6, 2));
        center.setOpaque(false);
        timeLabel.setForeground(Color.WHITE);
        timeLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 20));
        timeLabel.setHorizontalAlignment(JLabel.CENTER);
        center.add(timeLabel, BorderLayout.NORTH);
        center.add(timeBar, BorderLayout.CENTER);
        center.setPreferredSize(new Dimension(300, 46));

        netLabel.setForeground(new Color(170, 185, 205));
        netLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        netLabel.setHorizontalAlignment(JLabel.RIGHT);
        netLabel.setPreferredSize(new Dimension(290, 20));

        header.add(left, BorderLayout.WEST);
        header.add(center, BorderLayout.CENTER);
        header.add(netLabel, BorderLayout.EAST);
        return header;
    }

    private JComponent buildCenter() {
        JPanel boardWrap = new JPanel(new BorderLayout(4, 4));
        boardWrap.setBorder(BorderFactory.createTitledBorder("Bàn chơi 30 x 20 ô"));
        JScrollPane boardScroll = new JScrollPane(board);
        boardScroll.setBorder(null);
        boardScroll.getViewport().setBackground(board.getBackground());
        boardWrap.add(boardScroll, BorderLayout.CENTER);
        JPanel legend = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 2));
        legend.add(legendDot(YELLOW, "vật phẩm (+10 điểm)"));
        legend.add(legendDot(ACCENT, "bạn"));
        legend.add(legendDot(new Color(140, 150, 160), "người khác"));
        JLabel keys = new JLabel("← A   → D   ↑ W   ↓ S   SPACE tấn công");
        keys.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        legend.add(keys);
        boardWrap.add(legend, BorderLayout.SOUTH);

        styleTable(matchTable);
        styleTable(globalTable);
        matchTable.getColumnModel().getColumn(0).setPreferredWidth(40);
        matchTable.getColumnModel().getColumn(1).setPreferredWidth(90);
        tabs.addTab("Trong trận", new JScrollPane(matchTable));
        JPanel globalWrap = new JPanel(new BorderLayout(4, 4));
        globalWrap.add(new JScrollPane(globalTable), BorderLayout.CENTER);
        globalWrap.add(refreshBtn, BorderLayout.SOUTH);
        tabs.addTab("Toàn game (MySQL)", globalWrap);

        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);
        chatArea.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        JPanel chatPanel = new JPanel(new BorderLayout(4, 4));
        chatPanel.setBorder(BorderFactory.createTitledBorder("Chat (TCP)"));
        chatPanel.add(new JScrollPane(chatArea), BorderLayout.CENTER);
        chatPanel.add(chatInput, BorderLayout.SOUTH);
        chatPanel.setPreferredSize(new Dimension(340, 190));

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        tools.setBorder(BorderFactory.createTitledBorder("Điều khiển ván"));
        tools.add(pauseBtn);
        tools.add(resumeBtn);
        tools.add(leaveBtn);
        tools.add(helpBtn);
        tools.add(logoutBtn);
        tools.add(refreshBtn2());
        for (JButton b : new JButton[]{pauseBtn, resumeBtn, leaveBtn, helpBtn, logoutBtn}) {
            b.setPreferredSize(new Dimension(120, 30));
        }

        JPanel right = new JPanel(new BorderLayout(6, 6));
        right.add(tabs, BorderLayout.CENTER);
        JPanel southRight = new JPanel(new BorderLayout(4, 4));
        southRight.add(chatPanel, BorderLayout.CENTER);
        right.add(southRight, BorderLayout.SOUTH);
        right.setPreferredSize(new Dimension(360, 100));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, boardWrap, right);
        split.setResizeWeight(0.63);
        split.setBorder(null);

        JPanel center = new JPanel(new BorderLayout(6, 6));
        center.add(split, BorderLayout.CENTER);
        center.add(tools, BorderLayout.SOUTH);
        return center;
    }

    /** Nút phụ: đưa bảng xếp hạng toàn game lên tab tương ứng. */
    private JButton refreshBtn2() {
        JButton b = new JButton("BXH toàn game");
        b.addActionListener(e -> {
            tabs.setSelectedIndex(1);
            net.send(Protocol.T_LEADERBOARD_REQ, new byte[0]);
        });
        return b;
    }

    private JComponent buildToolbar() {
        JPanel bar = new JPanel(new BorderLayout());
        statusLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        statusLabel.setForeground(new Color(200, 60, 60));
        bar.add(statusLabel, BorderLayout.CENTER);
        JLabel hint = new JLabel("Nhóm 05 - gói tin " + Protocol.MAGIC_STR
                + " - UDP " + udpPort + " (20 vị trí/giây) ");
        hint.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        hint.setForeground(new Color(110, 120, 130));
        bar.add(hint, BorderLayout.EAST);
        return bar;
    }

    private JComponent legendDot(Color color, String text) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        JLabel dot = new JLabel("●");
        dot.setForeground(color);
        dot.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        JLabel t = new JLabel(text);
        t.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        p.add(dot);
        p.add(t);
        return p;
    }

    private void styleTable(JTable table) {
        table.setRowHeight(24);
        table.setFocusable(false);
        table.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        table.getTableHeader().setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        table.getTableHeader().setBackground(new Color(235, 239, 245));
        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(JLabel.CENTER);
        if (table.getColumnCount() > 0) {
            table.getColumnModel().getColumn(0).setCellRenderer(center);
        }
    }

    // ------------------------------------------------------------------
    // Bàn phím
    // ------------------------------------------------------------------

    private void bindKeys() {
        bindKey(KeyEvent.VK_LEFT);
        bindKey(KeyEvent.VK_RIGHT);
        bindKey(KeyEvent.VK_UP);
        bindKey(KeyEvent.VK_DOWN);
        bindKey(KeyEvent.VK_A);
        bindKey(KeyEvent.VK_D);
        bindKey(KeyEvent.VK_W);
        bindKey(KeyEvent.VK_S);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "attack");
        getRootPane().getActionMap().put("attack", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!chatInput.hasFocus()) {
                    attack();
                }
            }
        });
    }

    private void bindKey(int keyCode) {
        String name = "press-" + keyCode;
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(keyCode, 0), name);
        getRootPane().getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                pressedKeys.add(keyCode);
            }
        });
        String release = "release-" + keyCode;
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(keyCode, 0, true), release);
        getRootPane().getActionMap().put(release, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                pressedKeys.remove(keyCode);
            }
        });
    }

    /** Gửi gói tấn công UDP (0x13, 17 byte). Server tự chọn người gần nhất trong 3 ô. */
    private void attack() {
        if (closed) {
            return;
        }
        long now = System.nanoTime();
        if (now - lastAttackNanos < Protocol.ATTACK_COOLDOWN_MS * 1_000_000L) {
            return;
        }
        lastAttackNanos = now;
        ByteBuffer bb = ByteBuffer.allocate(17);
        bb.put(Protocol.MAGIC);
        bb.put(Protocol.U_ATTACK);
        bb.putInt(myId);
        bb.putLong(token);
        send(bb.array(), 17);
        board.flashAttack();
    }

    private static DatagramSocket createSocket() {
        try {
            return new DatagramSocket();
        } catch (SocketException e) {
            throw new IllegalStateException("Không mở được cổng UDP", e);
        }
    }

    public void setNames(Map<Integer, String> map) {
        this.playerNames = map;
        board.setNames(map);
        tableDirty = true;
        board.repaint();
    }

    // ------------------------------------------------------------------
    // Gửi vị trí và ping qua UDP
    // ------------------------------------------------------------------

    private void tick() {
        if (closed) {
            return;
        }
        long now = System.nanoTime();
        double dt = (now - lastTickNanos) / 1e9;
        lastTickNanos = now;
        if (dt <= 0 || dt > 0.5) {
            dt = 0.05;
        }
        double dx = 0;
        double dy = 0;
        if (!myStunned && !paused) {
            if (pressedKeys.contains(KeyEvent.VK_LEFT) || pressedKeys.contains(KeyEvent.VK_A)) {
                dx -= 1;
            }
            if (pressedKeys.contains(KeyEvent.VK_RIGHT) || pressedKeys.contains(KeyEvent.VK_D)) {
                dx += 1;
            }
            if (pressedKeys.contains(KeyEvent.VK_UP) || pressedKeys.contains(KeyEvent.VK_W)) {
                dy -= 1;
            }
            if (pressedKeys.contains(KeyEvent.VK_DOWN) || pressedKeys.contains(KeyEvent.VK_S)) {
                dy += 1;
            }
        }
        if (dx != 0 || dy != 0) {
            if (dx != 0 && dy != 0) {
                dx *= 0.7071;
                dy *= 0.7071;
            }
            myX = Protocol.clamp(myX + dx * Protocol.MOVE_SPEED * dt, 0.5, cols - 0.5);
            myY = Protocol.clamp(myY + dy * Protocol.MOVE_SPEED * dt, 0.5, rows - 0.5);
        }
        sendPosition();
        board.setOwn(myId, myX, myY, myScore);
        board.repaint();

        // Che do do: ping 20 lan/giay (thay vi 1 lan/giay) va them mot goi TCP de do RTT kenh TCP.
        long pingPeriod = measure ? 50_000_000L : 1_000_000_000L;
        if (now - lastPingNanos >= pingPeriod) {
            sendPing();
            lastPingNanos = now;
        }
        if (measure) {
            sendTcpProbe();
        }
        updateLabels();
        if (tableDirty && System.currentTimeMillis() - lastTableRefresh > 200) {
            refreshMatchTable();
        }
    }

    private void sendPosition() {
        ByteBuffer bb = ByteBuffer.allocate(29);
        bb.put(Protocol.MAGIC);
        bb.put(Protocol.U_POSITION);
        bb.putInt(myId);
        bb.putLong(token);
        bb.putInt(++seq);
        bb.putFloat((float) myX);
        bb.putFloat((float) myY);
        send(bb.array(), 29);
    }

    private void sendPing() {
        ByteBuffer bb = ByteBuffer.allocate(29);
        bb.put(Protocol.MAGIC);
        bb.put(Protocol.U_PING);
        bb.putInt(myId);
        bb.putLong(token);
        bb.putInt(++pingSeq);
        bb.putLong(System.nanoTime());
        measurePingSent++;
        send(bb.array(), 29);
    }

    /**
     * Goi do RTT kenh TCP: gui chat "#m <seq> <nanoTime>". Server phat lai cho moi nguoi,
     * ke ca nguoi gui, nen client tinh duoc khu hoi ma khong can sua server.
     */
    private void sendTcpProbe() {
        measureTcpSent++;
        net.send(Protocol.T_CHAT, new Frames.Writer()
                .str("#m " + (++tcpProbeSeq) + " " + System.nanoTime()).bytes());
    }

    private void send(byte[] data, int length) {
        if (closed) {
            return;
        }
        try {
            udpSocket.send(new DatagramPacket(data, length, serverUdp));
        } catch (IOException e) {
            if (!closed) {
                Log.warn("Không gửi được gói UDP: " + e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------
    // Nhận trạng thái qua UDP
    // ------------------------------------------------------------------

    private void udpLoop() {
        byte[] buf = new byte[Protocol.MAX_UDP];
        DatagramPacket pkt = new DatagramPacket(buf, buf.length);
        while (!closed) {
            try {
                pkt.setLength(buf.length);
                udpSocket.receive(pkt);
            } catch (IOException e) {
                if (!closed) {
                    Log.error("Lỗi nhận UDP: " + e.getMessage());
                }
                return;
            }
            try {
                handle(pkt);
            } catch (RuntimeException e) {
                Log.error("Lỗi xử lý gói UDP: " + e);
            }
        }
    }

    private void handle(DatagramPacket pkt) {
        int len = pkt.getLength();
        if (!Protocol.isMagic(pkt.getData(), len)) {
            Log.warn("Bỏ gói UDP sai định danh (" + len + " byte)");
            return;
        }
        ByteBuffer bb = ByteBuffer.wrap(pkt.getData(), 0, len);
        bb.position(4);
        int type = bb.get() & 0xFF;

        if (type == (Protocol.U_STATE & 0xFF)) {
            int stateSeq = bb.getInt();
            if (measure) {
                long nowNanos = System.nanoTime();
                double gap = lastStateNanos == 0 ? Double.NaN : (nowNanos - lastStateNanos) / 1e6;
                lastStateNanos = nowNanos;
                measureRow("state", stateSeq, Double.NaN, gap);
            }
            int left = bb.getShort() & 0xFFFF;
            int count = bb.get() & 0xFF;
            List<BoardPanel.Spot> spots = new ArrayList<>(count);
            boolean stunChanged = false;
            for (int i = 0; i < count; i++) {
                int id = bb.getInt();
                float x = bb.getFloat();
                float y = bb.getFloat();
                int score = bb.getInt();
                boolean st = (bb.get() & 0xFF) == 1;
                spots.add(new BoardPanel.Spot(id, x, y, score, st));
                scores.put(id, score);
                Boolean old = stunned.put(id, st);
                if (old == null || old != st) {
                    stunChanged = true;
                }
                if (id == myId) {
                    myScore = score;
                    myStunned = st;
                    if (!ownPositionKnown) {
                        myX = x;
                        myY = y;
                        ownPositionKnown = true;
                    }
                }
            }
            int items = bb.get() & 0xFF;
            List<int[]> cells = new ArrayList<>(items);
            for (int i = 0; i < items; i++) {
                bb.getShort();                       // item id
                int cx = bb.getShort();
                int cy = bb.getShort();
                cells.add(new int[]{cx, cy});
            }
            if (stunChanged) {
                tableDirty = true;
                board.setStunned(myStunned);
            }
            timeLeft = left;
            board.applyState(spots, cells);
            board.repaint();
        } else if (type == (Protocol.U_PING_ACK & 0xFF)) {
            bb.getInt();                             // playerId
            bb.getInt();                             // seq
            long sentNanos = bb.getLong();
            double rtt = (System.nanoTime() - sentNanos) / 1e6;
            pingAck++;
            rttLast = rtt;
            if (measure) {
                measurePingRecv++;
                measureRow("udp_ping", pingSeq, rtt, Double.NaN);
            }
        }
    }

    private void updateLabels() {
        int lost = pingSeq - pingAck;
        int lossPct = pingSeq == 0 ? 0 : (int) Math.round(100.0 * lost / pingSeq);
        scoreLabel.setText(String.valueOf(myScore));
        itemsLabel.setText(myScore / Protocol.SCORE_PER_ITEM + " vật phẩm");
        timeLabel.setText(String.format("%02d:%02d", timeLeft / 60, timeLeft % 60));
        timeBar.setValue(Math.max(0, Math.min(duration, timeLeft)));
        timeBar.setForeground(timeLeft <= 20 ? new Color(220, 80, 70) : new Color(70, 190, 120));
        netLabel.setText(String.format("RTT %.0f ms · mất gói %d%% · UDP %d", rttLast, lossPct, udpPort));
        if (myStunned) {
            statusLabel.setText("Bạn đang bị choáng 1 giây, không di chuyển được.");
        } else if (paused) {
            statusLabel.setText("Ván đang tạm dừng.");
        } else {
            statusLabel.setText(" ");
        }
    }

    // ------------------------------------------------------------------
    // Dữ liệu từ kênh TCP (LobbyFrame chuyển tiếp)
    // ------------------------------------------------------------------

    /** Cập nhật bảng điểm chính xác do server công bố qua TCP. */
    public void updateScores(byte[] payload) {
        try (DataInputStream r = new DataInputStream(new ByteArrayInputStream(payload))) {
            int count = r.readUnsignedByte();
            for (int i = 0; i < count; i++) {
                int id = r.readInt();
                int score = r.readInt();
                int items = r.readInt();
                scores.put(id, score);
                itemsEaten.put(id, items);
            }
            tableDirty = true;
        } catch (IOException e) {
            Log.error("Lỗi đọc bảng điểm: " + e.getMessage());
        }
    }

    /** Bảng xếp hạng toàn game lấy từ MySQL. */
    public void updateLeaderboard(byte[] payload) {
        try (DataInputStream r = new DataInputStream(new ByteArrayInputStream(payload))) {
            int count = r.readUnsignedByte();
            List<Object[]> rows = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String name = Protocol.readStr(r);
                int wins = r.readInt();
                int matches = r.readInt();
                int total = r.readInt();
                rows.add(new Object[]{i + 1, name, wins, matches, total});
            }
            SwingUtilities.invokeLater(() -> {
                globalModel.setRowCount(0);
                for (Object[] row : rows) {
                    globalModel.addRow(row);
                }
            });
        } catch (IOException e) {
            Log.error("Lỗi đọc bảng xếp hạng: " + e.getMessage());
        }
    }

    private void refreshMatchTable() {
        List<Integer> ids = new ArrayList<>(scores.keySet());
        ids.sort((a, b) -> {
            int c = Integer.compare(scores.getOrDefault(b, 0), scores.getOrDefault(a, 0));
            if (c != 0) {
                return c;
            }
            c = Integer.compare(itemsEaten.getOrDefault(b, 0), itemsEaten.getOrDefault(a, 0));
            return c != 0 ? c : Integer.compare(a, b);
        });
        SwingUtilities.invokeLater(() -> {
            matchModel.setRowCount(0);
            int rank = 1;
            for (int id : ids) {
                String name = namesOf(id) + (id == myId ? " (bạn)" : "");
                String state = stunned.getOrDefault(id, false) ? "Choáng" : "Đang chơi";
                matchModel.addRow(new Object[]{rank++, name, scores.getOrDefault(id, 0),
                        itemsEaten.getOrDefault(id, 0), state});
            }
        });
        tableDirty = false;
        lastTableRefresh = System.currentTimeMillis();
    }

    private String namesOf(int id) {
        String n = playerNames.get(id);
        return n != null ? n : "#" + id;
    }

    public void appendChat(String from, String text) {
        if (text != null && text.startsWith("#m ")) {
            handleTcpProbe(text);
            return;
        }
        SwingUtilities.invokeLater(() -> {
            chatArea.append(from + ": " + text + "\n");
            chatArea.setCaretPosition(chatArea.getDocument().getLength());
        });
    }

    /** Nhận thông báo tạm dừng / tiếp tục của cả ván. */
    public void setPaused(boolean value) {
        this.paused = value;
        board.setPaused(value);
        updatePauseButtons();
        updateLabels();
    }

    private void updatePauseButtons() {
        pauseBtn.setEnabled(!paused);
        resumeBtn.setEnabled(paused);
    }

    private void sendChat() {
        String text = chatInput.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        chatInput.setText("");
        net.send(Protocol.T_CHAT, new Frames.Writer().str(text).bytes());
    }

    private void showRules() {
        JTextArea area = new JTextArea(RULES, 22, 60);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        area.setCaretPosition(0);
        JOptionPane.showMessageDialog(this, new JScrollPane(area), "Hướng dẫn chơi",
                JOptionPane.INFORMATION_MESSAGE);
    }

    /** Thoát ván: báo server, về phòng chờ. */
    private void leaveGame() {
        int answer = JOptionPane.showConfirmDialog(this,
                "Thoát ván và về phòng chờ?\nĐiểm của ván này sẽ không được tính cho bạn.",
                "Thoát ván", JOptionPane.YES_NO_OPTION);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        net.send(Protocol.T_LEAVE, new byte[0]);
        closeGame();
        if (lobby != null) {
            lobby.backToLobby();
        }
    }

    /** Đăng xuất: ngắt kết nối và về màn hình đăng nhập. */
    private void logout() {
        int answer = JOptionPane.showConfirmDialog(this,
                "Đăng xuất khỏi tài khoản " + myName + "?", "Đăng xuất",
                JOptionPane.YES_NO_OPTION);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        net.send(Protocol.T_LEAVE, new byte[0]);
        closeGame();
        net.close();
        if (lobby != null) {
            lobby.dispose();
        }
        new LoginFrame().setVisible(true);
    }

    // ------------------------------------------------------------------
    // Che do do so lieu (-Dbt05.measure=<ten>)
    // ------------------------------------------------------------------

    private void initMeasure() {
        if (!measure) {
            return;
        }
        measureStartedMs = System.currentTimeMillis();
        String path = "logs/measure-" + measureName + ".csv";
        try {
            new java.io.File("logs").mkdirs();
            measureOut = new PrintWriter(new BufferedWriter(new FileWriter(path, true)));
            measureOut.println("kind,seq,t_ms,rtt_ms,gap_ms");
            measureOut.flush();
            Log.info("Do so lieu: ghi " + path);
        } catch (IOException e) {
            Log.error("Khong mo duoc tep do " + path + ": " + e.getMessage());
        }
    }

    private synchronized void measureRow(String kind, int seq, double rtt, double gap) {
        if (measureOut == null) {
            return;
        }
        measureOut.println(kind + "," + seq + "," + System.currentTimeMillis()
                + "," + (Double.isNaN(rtt) ? "" : String.format("%.2f", rtt))
                + "," + (Double.isNaN(gap) ? "" : String.format("%.1f", gap)));
        measureOut.flush();
    }

    private void handleTcpProbe(String text) {
        String[] parts = text.trim().split(" ");
        if (parts.length < 3) {
            return;
        }
        try {
            int seqNo = Integer.parseInt(parts[1]);
            long sentNanos = Long.parseLong(parts[2]);
            double rtt = (System.nanoTime() - sentNanos) / 1e6;
            if (measure) {
                measureTcpRecv++;
                measureRow("tcp_ping", seqNo, rtt, Double.NaN);
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private void closeMeasure() {
        if (measureOut == null) {
            return;
        }
        double seconds = (System.currentTimeMillis() - measureStartedMs) / 1000.0;
        System.out.printf("Do xong %.1f giay: UDP ping gui=%d nhan=%d (mat %.1f%%), "
                        + "TCP probe gui=%d nhan=%d (mat %.1f%%)%n",
                seconds, measurePingSent, measurePingRecv, loss(measurePingSent, measurePingRecv),
                measureTcpSent, measureTcpRecv, loss(measureTcpSent, measureTcpRecv));
        measureOut.close();
        measureOut = null;
    }

    private static double loss(int sent, int received) {
        return sent == 0 ? 0 : 100.0 * (sent - received) / sent;
    }

    public void closeGame() {
        closeMeasure();
        closed = true;
        if (tickTimer != null) {
            tickTimer.stop();
        }
        try {
            udpSocket.close();
        } catch (RuntimeException ignored) {
        }
        dispose();
    }
}
