package it.salvucci.dvbtv;

public class TvChannelItem {
    public final long id;
    public final String lcn;
    public final int lcnInt;
    public final String name;
    public final String normKey;
    public String epgChannelId;

    public TvChannelItem(long id, String lcn, int lcnInt, String name, String normKey) {
        this.id = id;
        this.lcn = lcn;
        this.lcnInt = lcnInt;
        this.name = name;
        this.normKey = normKey;
    }

    public String displayNumber() {
        return lcnInt > 0 && lcnInt < 10000 ? String.valueOf(lcnInt) : (lcn == null ? "" : lcn);
    }
}
