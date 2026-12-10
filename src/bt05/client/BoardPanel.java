package bt05.client;

import bt05.common.Protocol;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.JPanel;

/**
 * Vẽ bàn chơi: lưới, vật phẩm, người chơi, trạng thái choáng, tạm dừng.
 * Vị trí người chơi khác được nội suy giữa hai gói trạng thái để chuyển động mượt.
 */
public final class BoardPanel extends JPanel {

    /** Một dòng trong gói trạng thái UDP. */
    public static final class Spot {
        public final int id;
        public final double x;
        public final double y;
        public final int score;
        public final boolean stunned;

        public Spot(int id, double x, double y, int score, boolean stunned) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.score = score;
            this.stunned = stunned;
        }
    }

    /** Người chơi khác, nội suy từ vị trí cũ sang vị trí mới trong 50 ms. */
    private static final class Remote {
        final int id;
        volatile double fromX, fromY, toX, toY;
        volatile long t0;
        volatile int score;
        volatile boolean stunned;

        Remote(int id, double x, double y, int score) {
            this.id = id;
            this.fromX = x;
            this.fromY = y;
            this.toX = x;
            this.toY = y;
            this.score = score;
            this.t0 = System.nanoTime();
        }

        double renderX(long now) {
            return fromX + (toX - fromX) * progress(now);
        }

        double renderY(long now) {
            return fromY + (toY - fromY) * progress(now);
        }

        private double progress(long now) {
            double p = (now - t0) / 50_000_000.0;
            return p > 1 ? 1 : p;
        }
    }

    private static final Color BG = new Color(247, 249, 252);
    private static final Color GRID = new Color(226, 231, 239);
    private static final Color GOLD = new Color(240, 176, 20);

    private final Map<Integer, Remote> remotes = new ConcurrentHashMap<>();
    private volatile List<int[]> items = new ArrayList<>();
    private volatile Map<Integer, String> names = Map.of();
    private volatile int myId = -1;
    private volatile double myX = 5;
    private volatile double myY = 5;
    private volatile int myScore;
    private volatile boolean stunned;
    private volatile boolean paused;
    /** Thoi diem an vat pham gan nhat, dung de hien dau "+10" trong 0,9 giay. */
    private volatile long pickupAt;
    /** Thoi diem bam tan cong, dung de ve vong tron lan ra trong 0,3 giay. */
    private volatile long attackAt;

    public BoardPanel() {
        setPreferredSize(new Dimension(Protocol.COLS * Protocol.CELL, Protocol.ROWS * Protocol.CELL));
        setBackground(BG);
    }

    public void setNames(Map<Integer, String> map) {
        this.names = map;
        repaint();
    }

    public void setOwn(int id, double x, double y, int score) {
        this.myId = id;
        this.myX = x;
        this.myY = y;
        if (score > myScore) {
            pickupAt = System.nanoTime();
        }
        this.myScore = score;
    }

    public void setStunned(boolean value) {
        this.stunned = value;
        repaint();
    }

    public void setPaused(boolean value) {
        this.paused = value;
        repaint();
    }

    public void flashAttack() {
        attackAt = System.nanoTime();
        repaint();
    }

    /** Cập nhật toàn bộ trạng thái nhận từ server qua UDP. */
    public void applyState(List<Spot> spots, List<int[]> itemCells) {
        long now = System.nanoTime();
        for (Spot s : spots) {
            if (s.id == myId) {
                if (s.score > myScore) {
                    pickupAt = now;
                }
                myScore = s.score;
                stunned = s.stunned;
                continue;
            }
            Remote r = remotes.get(s.id);
            if (r == null) {
                r = new Remote(s.id, s.x, s.y, s.score);
                r.stunned = s.stunned;
                remotes.put(s.id, r);
            } else {
                r.fromX = r.renderX(now);
                r.fromY = r.renderY(now);
                r.toX = s.x;
                r.toY = s.y;
                r.t0 = now;
                r.score = s.score;
                r.stunned = s.stunned;
            }
        }
        remotes.keySet().removeIf(id -> {
            for (Spot s : spots) {
                if (s.id == id) {
                    return false;
                }
            }
            return true;
        });
        items = itemCells;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = Protocol.COLS * Protocol.CELL;
        int h = Protocol.ROWS * Protocol.CELL;
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        g.setColor(GRID);
        for (int x = 0; x <= Protocol.COLS; x++) {
            g.drawLine(x * Protocol.CELL, 0, x * Protocol.CELL, h - 1);
        }
        for (int y = 0; y <= Protocol.ROWS; y++) {
            g.drawLine(0, y * Protocol.CELL, w - 1, y * Protocol.CELL);
        }

        for (int[] c : items) {
            int px = c[0] * Protocol.CELL + 5;
            int py = c[1] * Protocol.CELL + 5;
            int d = Protocol.CELL - 10;
            g.setColor(new Color(250, 214, 110));
            g.fillOval(px - 2, py - 2, d + 4, d + 4);
            g.setColor(GOLD);
            g.fillOval(px, py, d, d);
            g.setColor(new Color(255, 250, 225));
            g.fillOval(px + d / 4, py + d / 4, d / 2, d / 2);
        }

        long now = System.nanoTime();
        for (Remote r : remotes.values()) {
            drawPlayer(g, r.id, r.renderX(now), r.renderY(now), false, r.stunned);
        }
        drawPlayer(g, myId, myX, myY, true, stunned);

        long sinceAttack = now - attackAt;
        if (attackAt > 0 && sinceAttack < 300_000_000L) {
            double t = sinceAttack / 300_000_000.0;
            int cx = (int) Math.round(myX * Protocol.CELL);
            int cy = (int) Math.round(myY * Protocol.CELL);
            int radius = (int) (Protocol.CELL + t * Protocol.ATTACK_RANGE * Protocol.CELL);
            g.setColor(new Color(220, 60, 60, (int) (200 * (1 - t))));
            g.setStroke(new BasicStroke(3f));
            g.drawOval(cx - radius, cy - radius, radius * 2, radius * 2);
            g.setStroke(new BasicStroke(1f));
        }

        if (pickupAt > 0 && now - pickupAt < 900_000_000L) {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            g.setColor(new Color(200, 120, 0));
            g.drawString("+" + Protocol.SCORE_PER_ITEM,
                    (int) Math.round(myX * Protocol.CELL) + 12,
                    (int) Math.round(myY * Protocol.CELL) - Protocol.CELL / 2 - 8);
        }

        if (paused) {
            g.setColor(new Color(255, 255, 255, 200));
            g.fillRect(0, 0, w, h);
            g.setColor(new Color(31, 42, 55));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 28));
            String text = "TẠM DỪNG";
            int tw = g.getFontMetrics().stringWidth(text);
            g.drawString(text, (w - tw) / 2, h / 2);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            String sub = "Bấm \"Tiếp tục\" để chơi tiếp";
            int sw = g.getFontMetrics().stringWidth(sub);
            g.drawString(sub, (w - sw) / 2, h / 2 + 28);
        }
        g.dispose();
    }

    private void drawPlayer(Graphics2D g, int id, double x, double y, boolean me, boolean isStunned) {
        int cx = (int) Math.round(x * Protocol.CELL);
        int cy = (int) Math.round(y * Protocol.CELL);
        int radius = Protocol.CELL / 2 - 3;

        g.setColor(new Color(0, 0, 0, 35));
        g.fillOval(cx - radius + 1, cy - radius + 2, radius * 2, radius * 2);

        Color body = me ? new Color(30, 110, 220) : colorFor(id);
        if (isStunned) {
            body = body.darker();
        }
        g.setColor(body);
        g.fillOval(cx - radius, cy - radius, radius * 2, radius * 2);
        g.setColor(me ? new Color(15, 60, 140) : new Color(60, 60, 60));
        g.setStroke(new BasicStroke(me ? 2.5f : 1.5f));
        g.drawOval(cx - radius, cy - radius, radius * 2, radius * 2);
        g.setStroke(new BasicStroke(1f));

        if (isStunned) {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            g.setColor(new Color(200, 40, 40));
            String s = "CHOÁNG";
            int sw = g.getFontMetrics().stringWidth(s);
            g.drawString(s, cx - sw / 2, cy + radius + 13);
        }

        String name = names.get(id);
        if (name == null) {
            name = "#" + id;
        }
        if (me) {
            name = name + " (bạn)";
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        int tw = g.getFontMetrics().stringWidth(name);
        int labelY = cy - radius - 6;
        g.setColor(new Color(255, 255, 255, 220));
        g.fillRoundRect(cx - tw / 2 - 4, labelY - 11, tw + 8, 15, 6, 6);
        g.setColor(new Color(35, 40, 48));
        g.drawString(name, cx - tw / 2, labelY + 1);
    }

    private static Color colorFor(int id) {
        float hue = ((id * 57) % 360) / 360f;
        return Color.getHSBColor(hue, 0.65f, 0.85f);
    }
}
