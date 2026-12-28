package caldoris.hearth.hiding;

import java.util.ArrayList;
import java.util.List;

public final class HideReport {
    private static final long OVERDUE_MILLIS = 15000L;

    private final long connectedAt = System.currentTimeMillis();
    private final boolean local;
    private final boolean activeAtConnect;
    private final boolean disguiseAtConnect;

    private boolean hooked;
    private boolean closed;
    private boolean warned;
    private String error;
    private String connectionType;
    private boolean brandSeen;
    private boolean brandRewritten;
    private String brandBefore;
    private String brandAfter;
    private int registerSeen;
    private int registerDropped;
    private final List<String> channelsRemoved = new ArrayList<String>();

    public HideReport(boolean local, boolean activeAtConnect, boolean disguiseAtConnect) {
        this.local = local;
        this.activeAtConnect = activeAtConnect;
        this.disguiseAtConnect = disguiseAtConnect;
    }

    public synchronized void markHooked() {
        hooked = true;
    }

    public synchronized void setConnectionType(String type) {
        connectionType = type;
    }

    public synchronized String connectionType() {
        return connectionType;
    }

    public synchronized boolean serverAskedForMods() {
        return "MODDED".equalsIgnoreCase(connectionType);
    }

    public synchronized void markClosed() {
        closed = true;
    }

    public synchronized void markWarned() {
        warned = true;
    }

    public synchronized boolean warned() {
        return warned;
    }

    public synchronized void markError(String text) {
        if (error == null) {
            error = text;
        }
    }

    public synchronized void markBrand(String before, String after, boolean rewritten) {
        brandSeen = true;
        brandBefore = before;
        brandAfter = after;
        brandRewritten = rewritten;
    }

    public synchronized void markRegister(ChannelFilter.Registered result) {
        registerSeen++;
        if (result.drop && result.total > 0) {
            registerDropped++;
        }
        channelsRemoved.addAll(result.removed);
    }

    public boolean local() {
        return local;
    }

    public boolean activeAtConnect() {
        return activeAtConnect;
    }

    public boolean disguiseAtConnect() {
        return disguiseAtConnect;
    }

    public synchronized boolean hooked() {
        return hooked;
    }

    public synchronized boolean brandSeen() {
        return brandSeen;
    }

    public synchronized boolean brandRewritten() {
        return brandRewritten;
    }

    public synchronized String brandBefore() {
        return brandBefore;
    }

    public synchronized String brandAfter() {
        return brandAfter;
    }

    public synchronized int registerSeen() {
        return registerSeen;
    }

    public synchronized int registerDropped() {
        return registerDropped;
    }

    public synchronized List<String> channelsRemoved() {
        return new ArrayList<String>(channelsRemoved);
    }

    public synchronized boolean closed() {
        return closed;
    }

    public long connectedAt() {
        return connectedAt;
    }

    public synchronized String problem(long now) {
        if (local || !activeAtConnect) {
            return null;
        }
        if (error != null) {
            return error;
        }
        if (!hooked) {
            return "the hook couldn't be attached to the connection";
        }
        if (!brandSeen && !closed && now - connectedAt > OVERDUE_MILLIS) {
            return "the game never sent the client brand through the hook";
        }
        return null;
    }
}
