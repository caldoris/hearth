package caldoris.hearth.client;

import caldoris.hearth.backend.SocialModels;
import caldoris.hearth.social.GroupChats;
import caldoris.hearth.social.SocialService;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class SendTargets {
    private SendTargets() {
    }

    public static final class Target {
        private final String labelText;
        private final BiConsumer<Path, Consumer<Boolean>> action;

        Target(String labelText, BiConsumer<Path, Consumer<Boolean>> action) {
            this.labelText = labelText;
            this.action = action;
        }

        public String label() {
            return labelText;
        }

        public void send(Path picture, Consumer<Boolean> done) {
            action.accept(picture, done);
        }
    }

    public static List<Target> matching(String search) {
        SocialService service = SocialService.get();
        List<Target> targets = new ArrayList<>();
        if (service.currentParty() != null) {
            targets.add(new Target("Guild chat", (picture, done) -> service.sendPartyMessage("", null, picture, done)));
        }
        List<Target> groups = new ArrayList<>();
        for (GroupChats.GroupView group : service.groupViews()) {
            String id = group.info().partyId();
            groups.add(new Target("Group: " + group.info().displayName(),
                    (picture, done) -> service.sendGroupMessage(id, "", null, picture, done)));
        }
        List<Target> friends = new ArrayList<>();
        for (SocialModels.UserRecord friend : service.friendsSnapshot()) {
            if (friend.publicKeyBase64() != null) {
                friends.add(new Target(friend.username(),
                        (picture, done) -> service.sendDirect(friend.uuid(), friend.username(), "", null, picture, done)));
            }
        }
        groups.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
        friends.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
        targets.addAll(groups);
        targets.addAll(friends);
        String wanted = search.toLowerCase(java.util.Locale.ROOT);
        targets.removeIf(target -> !target.label().toLowerCase(java.util.Locale.ROOT).contains(wanted));
        return targets;
    }
}
