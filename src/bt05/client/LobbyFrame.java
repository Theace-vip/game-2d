package bt05.client;

import bt05.common.Frames;
import bt05.common.Log;
import bt05.common.Protocol;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;

/**
 * Phòng chờ: danh sách người chơi, nút sẵn sàng, chat và bảng xếp hạng lấy từ MySQL.
 * Mọi thông điệp ở cửa sổ này đi qua TCP.
 */
public final class LobbyFrame extends JFrame implements NetClient.Listener {

    private final NetClient net;
    private final int myId;
    private final long token;
    private final int udpPort;
    private final String myName;

    private final JTextArea roster = new JTextArea(9, 30);
    private final JTextArea chatArea = new JTextArea(12, 60);
    private final JTextField chatInput = new JTextField();
    private final JTextArea boardArea = new JTextArea(9, 34);
    private final JToggleButton readyBtn = new JToggleButton("Sẵn sàng");
    private final JLabel status = new JLabel(" ");
    private final JButton refreshBtn = new JButton("Xem bảng xếp hạng");
    private final JButton helpBtn = new JButton("Hướng dẫn");
    private final JButton logoutBtn = new JButton("Đăng xuất");

    private volatile Map<Integer, String> names = new LinkedHashMap<>();
    private GameFrame gameFrame;

    public LobbyFrame(NetClient net, int myId, long token, int udpPort, String myName) {
        super("Phòng chờ - " + myName + " (nhóm 05)");
        this.net = net;
        this.myId = myId;
        this.token = token;
        this.udpPort = udpPort;
        this.myName = myName;
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        roster.setEditable(false);
        roster.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);
        boardArea.setEditable(false);
        boardArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));

        JPanel rosterPanel = new JPanel(new BorderLayout(4, 4));
        rosterPanel.setBorder(BorderFactory.createTitledBorder("Người chơi trong phòng"));
        rosterPanel.add(new JScrollPane(roster), BorderLayout.CENTER);
        JPanel rosterSouth = new JPanel(new BorderLayout(4, 4));
        rosterSouth.add(readyBtn, BorderLayout.WEST);
        rosterSouth.add(status, BorderLayout.CENTER);
        JPanel rosterButtons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 6, 0));
        rosterButtons.add(helpBtn);
        rosterButtons.add(logoutBtn);
        rosterSouth.add(rosterButtons, BorderLayout.EAST);
        rosterPanel.add(rosterSouth, BorderLayout.SOUTH);

        JPanel boardPanel = new JPanel(new BorderLayout(4, 4));
        boardPanel.setBorder(BorderFactory.createTitledBorder("Bảng xếp hạng toàn game (MySQL)"));
        boardPanel.add(new JScrollPane(boardArea), BorderLayout.CENTER);
        boardPanel.add(refreshBtn, BorderLayout.SOUTH);

        JSplitPane upper = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, rosterPanel, boardPanel);
        upper.setResizeWeight(0.55);

        JPanel chatPanel = new JPanel(new BorderLayout(4, 4));
        chatPanel.setBorder(BorderFactory.createTitledBorder("Chat (TCP)"));
        chatPanel.add(new JScrollPane(chatArea), BorderLayout.CENTER);
        chatPanel.add(chatInput, BorderLayout.SOUTH);

        JSplitPane vertical = new JSplitPane(JSplitPane.VERTICAL_SPLIT, upper, chatPanel);
        vertical.setResizeWeight(0.55);

        add(vertical, BorderLayout.CENTER);
        setPreferredSize(new Dimension(940, 620));
        pack();
        setLocationRelativeTo(null);

        readyBtn.addActionListener(e -> {
            net.send(Protocol.T_READY, new Frames.Writer().u8(readyBtn.isSelected() ? 1 : 0).bytes());
            appendChat("*", readyBtn.isSelected() ? "Bạn đã báo sẵn sàng" : "Bạn đã bỏ sẵn sàng");
        });
        refreshBtn.addActionListener(e -> requestLeaderboard());
        helpBtn.addActionListener(e -> showRules());
        logoutBtn.addActionListener(e -> logout());
        chatInput.addActionListener(e -> sendChat());
        requestLeaderboard();
        appendChat("*", "Chào " + myName + "! Khi 2 người trở lên cùng bấm Sẵn sàng, ván chơi sẽ bắt đầu.");
        appendChat("*", "Cách chơi: dùng phím mũi tên hoặc WASD để đi qua các chấm vàng, "
                + "mỗi vật phẩm +10 điểm, hết 2 phút 30 giây ai nhiều điểm nhất thắng; SPACE để tấn công "
                + "(người bị đánh choáng 1 giây). Bấm Hướng dẫn để xem chi tiết.");
    }

    private void showRules() {
        String text = "BƯỚC 1 - VÀO PHÒNG CHỜ\n"
                + "Nhập tên đăng nhập và mật khẩu, bấm Đăng nhập (hoặc Đăng ký).\n\n"
                + "BƯỚC 2 - BẮT ĐẦU VÁN\n"
                + "Bấm Sẵn sàng. Khi có 2 người trở lên cùng sẵn sàng, server tự bắt đầu ván.\n\n"
                + GameFrame.RULES
                + "\nĐIỂM VÀ NGƯỜI THẮNG\n"
                + "Server tính điểm khi bạn chạm vật phẩm, rồi gửi bảng điểm về bằng TCP 2 lần/giây.\n"
                + "Hết 2 phút 30 giây, server công bố người thắng và lưu ván vào MySQL.\n";
        JOptionPane.showMessageDialog(this, text, "Hướng dẫn chơi",
                JOptionPane.INFORMATION_MESSAGE);
    }

    /** Từ cửa sổ chơi trở về phòng chờ (sau khi thoát ván). */
    void backToLobby() {
        readyBtn.setSelected(false);
        setVisible(true);
        toFront();
        requestLeaderboard();
    }

    /** Đăng xuất: ngắt kết nối và về màn hình đăng nhập. */
    private void logout() {
        int answer = JOptionPane.showConfirmDialog(this,
                "Đăng xuất khỏi tài khoản " + myName + "?", "Đăng xuất",
                JOptionPane.YES_NO_OPTION);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        net.close();
        dispose();
        new LoginFrame().setVisible(true);
    }

    private void requestLeaderboard() {
        net.send(Protocol.T_LEADERBOARD_REQ, new byte[0]);
    }

    private void sendChat() {
        String text = chatInput.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        chatInput.setText("");
        net.send(Protocol.T_CHAT, new Frames.Writer().str(text).bytes());
    }

    private void appendChat(String from, String text) {
        SwingUtilities.invokeLater(() -> {
            chatArea.append(from + ": " + text + "\n");
            chatArea.setCaretPosition(chatArea.getDocument().getLength());
        });
    }

    // ------------------------------------------------------------------
    // Su kien tu server
    // ------------------------------------------------------------------

    @Override
    public void onLobby(byte[] payload) {
        try (DataInputStream r = new DataInputStream(new ByteArrayInputStream(payload))) {
            int count = r.readUnsignedByte();
            Map<Integer, String> map = new LinkedHashMap<>();
            StringBuilder sb = new StringBuilder();
            int readyCount = 0;
            for (int i = 0; i < count; i++) {
                int id = r.readInt();
                String name = Protocol.readStr(r);
                boolean ready = r.readUnsignedByte() == 1;
                map.put(id, name);
                if (ready) {
                    readyCount++;
                }
                sb.append(id == myId ? "► " : "  ").append(name)
                        .append(ready ? "   [sẵn sàng]" : "   [chờ]").append('\n');
            }
            int running = r.readUnsignedByte();
            int left = r.readUnsignedShort();
            names = map;
            int finalReady = readyCount;
            SwingUtilities.invokeLater(() -> {
                roster.setText(sb.toString());
                status.setText(" " + count + " người, " + finalReady + " sẵn sàng"
                        + (running == 1 ? " - ván đang chạy (" + left + " giây)" : ""));
            });
            GameFrame gf = gameFrame;
            if (gf != null) {
                gf.setNames(map);
            }
        } catch (IOException e) {
            Log.error("Lỗi đọc gói phòng chờ: " + e.getMessage());
        }
    }

    @Override
    public void onGameStart(byte[] payload) {
        try (DataInputStream r = new DataInputStream(new ByteArrayInputStream(payload))) {
            int matchId = r.readInt();
            int cols = r.readUnsignedShort();
            int rows = r.readUnsignedShort();
            int duration = r.readUnsignedShort();
            int itemCount = r.readUnsignedByte();
            SwingUtilities.invokeLater(() -> {
                if (gameFrame != null) {
                    gameFrame.closeGame();
                }
                gameFrame = new GameFrame(this, net, myId, token, net.host(), udpPort,
                        cols, rows, duration, itemCount, matchId, myName, names);
                gameFrame.setVisible(true);
                setVisible(false);
                appendChat("*", "Ván #" + matchId + " bắt đầu: " + cols + "x" + rows
                        + " ô, " + duration + " giây, " + itemCount + " vật phẩm.");
            });
        } catch (IOException e) {
            Log.error("Lỗi đọc gói bắt đầu ván: " + e.getMessage());
        }
    }

    @Override
    public void onScore(byte[] payload) {
        GameFrame gf = gameFrame;
        if (gf != null) {
            gf.updateScores(payload);
        }
    }

    @Override
    public void onGameEnd(byte[] payload) {
        try (DataInputStream r = new DataInputStream(new ByteArrayInputStream(payload))) {
            int winnerId = r.readInt();
            String winnerName = Protocol.readStr(r);
            int count = r.readUnsignedByte();
            StringBuilder sb = new StringBuilder("Kết quả ván chơi:\n\n");
            for (int i = 0; i < count; i++) {
                int id = r.readInt();
                String name = Protocol.readStr(r);
                int score = r.readInt();
                int items = r.readInt();
                sb.append(String.format("%-10s %5d điểm  (%d vật phẩm)%s%n",
                        name, score, items, id == winnerId ? "   <-- THẮNG" : ""));
            }
            sb.append("\nNgười thắng: ").append(winnerName.isEmpty() ? "(không có)" : winnerName);
            SwingUtilities.invokeLater(() -> {
                if (gameFrame != null) {
                    gameFrame.closeGame();
                    gameFrame = null;
                }
                readyBtn.setSelected(false);
                setVisible(true);
                JOptionPane.showMessageDialog(this, sb.toString(), "Kết thúc ván",
                        JOptionPane.INFORMATION_MESSAGE);
                requestLeaderboard();
            });
        } catch (IOException e) {
            Log.error("Lỗi đọc gói kết thúc: " + e.getMessage());
        }
    }

    @Override
    public void onPause(boolean paused) {
        GameFrame gf = gameFrame;
        if (gf != null) {
            SwingUtilities.invokeLater(() -> gf.setPaused(paused));
        }
        appendChat("*", paused ? "Ván đã tạm dừng" : "Ván tiếp tục");
    }

    @Override
    public void onLeaderboard(byte[] payload) {
        GameFrame gf = gameFrame;
        if (gf != null) {
            gf.updateLeaderboard(payload);
        }
        try (DataInputStream r = new DataInputStream(new ByteArrayInputStream(payload))) {
            int count = r.readUnsignedByte();
            StringBuilder sb = new StringBuilder("#  Tên          Thắng  Ván  Tổng điểm\n");
            for (int i = 0; i < count; i++) {
                String name = Protocol.readStr(r);
                int wins = r.readInt();
                int matches = r.readInt();
                int total = r.readInt();
                sb.append(String.format("%-2d %-12s %5d %4d %7d%n", i + 1, name, wins, matches, total));
            }
            String text = sb.toString();
            SwingUtilities.invokeLater(() -> boardArea.setText(text));
        } catch (IOException e) {
            Log.error("Lỗi đọc bảng xếp hạng: " + e.getMessage());
        }
    }

    @Override
    public void onChat(String from, String text) {
        appendChat(from, text);
        GameFrame gf = gameFrame;
        if (gf != null) {
            gf.appendChat(from, text);
        }
    }

    @Override
    public void onLogin(boolean ok, int playerId, long token, int udpPort, String name, String message) {
    }

    @Override
    public void onError(String message) {
        appendChat("*", "Lỗi: " + message);
    }

    @Override
    public void onDisconnected(String reason) {
        SwingUtilities.invokeLater(() -> {
            if (gameFrame != null) {
                gameFrame.closeGame();
                gameFrame = null;
            }
            JOptionPane.showMessageDialog(this, "Mất kết nối tới máy chủ:\n" + reason,
                    "Mất kết nối", JOptionPane.WARNING_MESSAGE);
            new LoginFrame().setVisible(true);
            dispose();
        });
    }
}
