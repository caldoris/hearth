package caldoris.hearth.backend;

import java.io.IOException;

public final class BannedException extends IOException {
    public BannedException() {
        super(FirebaseConfig.BAN_MESSAGE);
    }
}
