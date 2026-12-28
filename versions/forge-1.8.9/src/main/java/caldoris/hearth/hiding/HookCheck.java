package caldoris.hearth.hiding;

import caldoris.hearth.modtools.ModHider;

import java.util.ArrayList;
import java.util.List;

public final class HookCheck {
    private HookCheck() {
    }

    public static boolean healthy() {
        return problems().isEmpty();
    }

    public static List<String> problems() {
        List<String> list = new ArrayList<String>();
        HideReport report = ModHider.get().lastReport();
        if (report != null) {
            String problem = report.problem(System.currentTimeMillis());
            if (problem != null) {
                list.add(problem);
            }
        }
        return list;
    }
}
