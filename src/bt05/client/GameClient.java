package bt05.client;

import bt05.common.Protocol;
import bt05.server.GameServer;
import java.util.Arrays;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Diem chay chinh cua ung dung BT05 (nhom 05).
 *
 * <pre>
 *   java -jar BT05-Nhom05.jar            -> mo giao dien client
 *   java -jar BT05-Nhom05.jar server     -> chay may chu (TCP 6050, UDP 6051)
 * </pre>
 */
public final class GameClient {

    private GameClient() {
    }

    public static void main(String[] args) {
        if (args.length > 0 && "server".equalsIgnoreCase(args[0])) {
            GameServer.main(Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // dung look and feel mac dinh neu khong dat duoc
        }
        System.out.println("[client] NHÓM 05 - TCP " + Protocol.TCP_PORT + " / UDP " + Protocol.UDP_PORT
                + " - định danh gói tin " + Protocol.MAGIC_STR);
        SwingUtilities.invokeLater(() -> new LoginFrame().setVisible(true));
    }
}
