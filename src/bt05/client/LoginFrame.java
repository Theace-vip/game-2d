package bt05.client;

import bt05.common.Frames;
import bt05.common.Log;
import bt05.common.Protocol;
import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/** Cua so dang nhap / dang ky tai khoan (thong tin luu trong MySQL). */
public final class LoginFrame extends JFrame implements NetClient.Listener {

    private final JTextField hostField = new JTextField("127.0.0.1", 14);
    private final JTextField portField = new JTextField(String.valueOf(Protocol.TCP_PORT), 6);
    private final JTextField userField = new JTextField("player1", 14);
    private final JPasswordField passField = new JPasswordField("123456", 14);
    private final JTextArea logArea = new JTextArea(6, 50);
    private final JButton loginBtn = new JButton("Đăng nhập");
    private final JButton registerBtn = new JButton("Đăng ký");

    private NetClient net;
    private boolean busy;

    public LoginFrame() {
        super("BT05 - Nhóm 05 - Game 2D trên lưới");
        Log.init("client");
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("Kết nối máy chủ"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 6, 4, 6);
        c.anchor = GridBagConstraints.WEST;

        add(form, new JLabel("Máy chủ (IP/tên miền):"), c, 0, 0);
        add(form, hostField, c, 1, 0);
        add(form, new JLabel("Cổng TCP:"), c, 0, 1);
        add(form, portField, c, 1, 1);
        add(form, new JLabel("Tên đăng nhập:"), c, 0, 2);
        add(form, userField, c, 1, 2);
        add(form, new JLabel("Mật khẩu:"), c, 0, 3);
        add(form, passField, c, 1, 3);

        JPanel buttons = new JPanel();
        buttons.add(loginBtn);
        buttons.add(registerBtn);
        c.gridx = 0;
        c.gridy = 4;
        c.gridwidth = 2;
        form.add(buttons, c);

        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);

        JPanel info = new JPanel(new BorderLayout());
        info.setBorder(BorderFactory.createTitledBorder("Nhật ký"));
        info.add(new JScrollPane(logArea), BorderLayout.CENTER);

        JLabel footer = new JLabel(" Nhóm 05 - " + Protocol.MAGIC_STR
                + " - TCP " + Protocol.TCP_PORT + ", UDP " + Protocol.UDP_PORT
                + " - tài khoản demo: player1..player4 / 123456");

        setLayout(new BorderLayout(8, 8));
        add(form, BorderLayout.NORTH);
        add(info, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);

        loginBtn.addActionListener(e -> doLogin(0));
        registerBtn.addActionListener(e -> doLogin(1));
        passField.addActionListener(e -> doLogin(0));

        pack();
        setLocationRelativeTo(null);
        appendLog("Nhập máy chủ rồi bấm Đăng nhập. Tài khoản demo: player1 / 123456");
    }

    private void add(JPanel p, java.awt.Component comp, GridBagConstraints c, int x, int y) {
        c.gridx = x;
        c.gridy = y;
        p.add(comp, c);
    }

    private void doLogin(int mode) {
        if (busy) {
            return;
        }
        String host = hostField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            appendLog("Cổng TCP không hợp lệ.");
            return;
        }
        String user = userField.getText().trim();
        String pass = new String(passField.getPassword());
        if (user.isEmpty()) {
            appendLog("Hãy nhập tên đăng nhập.");
            return;
        }
        if (net != null) {
            net.close();
            net = null;
        }
        setBusy(true);
        appendLog((mode == 1 ? "Đang đăng ký" : "Đang đăng nhập") + " tới " + host + ":" + port + " ...");
        new Thread(() -> {
            try {
                NetClient client = new NetClient(host, port, this);
                net = client;
                client.send(Protocol.T_LOGIN,
                        new Frames.Writer().str(user).str(pass).u8(mode).bytes());
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> {
                    appendLog("Không kết nối được tới " + host + ":" + port + " - " + e.getMessage());
                    setBusy(false);
                });
            }
        }, "connect").start();
    }

    private void setBusy(boolean value) {
        busy = value;
        SwingUtilities.invokeLater(() -> {
            loginBtn.setEnabled(!value);
            registerBtn.setEnabled(!value);
            hostField.setEnabled(!value);
            portField.setEnabled(!value);
            userField.setEnabled(!value);
            passField.setEnabled(!value);
        });
    }

    private void appendLog(String text) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(text + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    @Override
    public void onLogin(boolean ok, int playerId, long token, int udpPort, String name, String message) {
        SwingUtilities.invokeLater(() -> {
            if (!ok) {
                appendLog("Thất bại: " + message);
                setBusy(false);
                return;
            }
            appendLog("Thành công: " + name + " (id=" + playerId + "), cổng UDP = " + udpPort);
            LobbyFrame lobby = new LobbyFrame(net, playerId, token, udpPort, name);
            net.setListener(lobby);
            lobby.setVisible(true);
            dispose();
        });
    }

    @Override
    public void onLobby(byte[] payload) {
    }

    @Override
    public void onChat(String from, String text) {
    }

    @Override
    public void onGameStart(byte[] payload) {
    }

    @Override
    public void onScore(byte[] payload) {
    }

    @Override
    public void onGameEnd(byte[] payload) {
    }

    @Override
    public void onLeaderboard(byte[] payload) {
    }

    @Override
    public void onError(String message) {
        appendLog("Lỗi: " + message);
    }

    @Override
    public void onDisconnected(String reason) {
        appendLog("Mất kết nối: " + reason);
        setBusy(false);
    }
}
