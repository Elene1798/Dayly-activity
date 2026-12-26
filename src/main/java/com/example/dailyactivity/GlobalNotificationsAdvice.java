package com.example.dailyactivity;

import com.example.dailyactivity.model.ChallengeInviteView;
import com.example.dailyactivity.model.FriendRequestView;
import com.example.dailyactivity.model.User;
import com.example.dailyactivity.service.FriendService;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

@ControllerAdvice
public class GlobalNotificationsAdvice {

    private final FriendService friendService;

    public GlobalNotificationsAdvice(FriendService friendService) {
        this.friendService = friendService;
    }

    @ModelAttribute
    public void addNotifications(Authentication authentication, Model model) {
        boolean loggedIn = authentication != null
                && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal());

        if (!loggedIn) {
            return;
        }

        String username = authentication.getName();
        List<ChallengeInviteView> challengeInvites = friendService.getUnreadChallengeInvites(username);
        List<FriendRequestView> friendRequests = friendService.getIncomingRequests(username).stream()
                .map(f -> {
                    User requester = f.getRequester(); // проверь точное имя геттера в Friendship (например, getUser() или getFromUser())
                    String fromName = (requester.getDisplayName() != null && !requester.getDisplayName().isBlank())
                            ? requester.getDisplayName()
                            : requester.getUsername();
                    return new FriendRequestView(f.getId(), fromName);
                })
                .toList();


        List<FriendService.GameChallengeInviteView> gameChallengeInvites =
                friendService.getUnreadGameChallengeInvites(username);

        int unreadCount = challengeInvites.size()
                + friendRequests.size()
                + gameChallengeInvites.size();

        model.addAttribute("challengeInvites", challengeInvites);
        model.addAttribute("friendRequests", friendRequests);
        model.addAttribute("gameChallengeInvites", gameChallengeInvites);
        model.addAttribute("unreadNotificationsCount", unreadCount);

        model.addAttribute("challengeInvites", challengeInvites);
        model.addAttribute("friendRequests", friendRequests);
        model.addAttribute("unreadNotificationsCount", unreadCount);
    }
}