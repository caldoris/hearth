package caldoris.hearth.hiding.protection;

public interface HiderFromPacketAccess {
    void hider$setFromPacket();
    default void hider$setSilent() {}
}
