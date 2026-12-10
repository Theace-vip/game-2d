package bt05.server;

/** Vat pham tren luoi 2D do server quan ly. */
public final class Item {
    public final int id;
    public volatile int cx;
    public volatile int cy;

    public Item(int id, int cx, int cy) {
        this.id = id;
        this.cx = cx;
        this.cy = cy;
    }
}
