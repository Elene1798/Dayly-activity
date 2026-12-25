package com.example.dailyactivity;

import com.example.dailyactivity.model.Activity;
import com.example.dailyactivity.service.ActivityService;
import com.example.dailyactivity.service.FriendService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.security.Principal;
import java.util.Map;

@Controller
public class FriendInviteController {

    public static final String PENDING_INVITE_SESSION_KEY = "PENDING_INVITE_CODE";

    private final FriendService friendService;
    private final ActivityService activityService;

    public FriendInviteController(FriendService friendService, ActivityService activityService) {
        this.friendService = friendService;
        this.activityService = activityService;
    }

    @PostMapping("/friends/invite")
    @ResponseBody
    public Map<String, String> createInvite(Principal principal, HttpServletRequest request) {
        String code = friendService.getOrCreateInviteCode(principal.getName());
        String baseUrl = ServletUriComponentsBuilder.fromRequestUri(request)
                .replacePath(null)
                .build()
                .toUriString();
        return Map.of("inviteUrl", baseUrl + "/invite/" + code);
    }

    @GetMapping("/invite/{code}")
    public String handleInvite(@PathVariable String code,
                               Principal principal,
                               HttpSession session,
                               RedirectAttributes redirectAttributes) {
        if (principal == null) {
            session.setAttribute(PENDING_INVITE_SESSION_KEY, code);
            return "redirect:/login";
        }
        return applyInvite(code, principal.getName(), redirectAttributes);
    }

    @GetMapping("/friends/invite/claim")
    public String claimPendingInvite(Principal principal,
                                     HttpSession session,
                                     RedirectAttributes redirectAttributes) {
        String code = (String) session.getAttribute(PENDING_INVITE_SESSION_KEY);
        session.removeAttribute(PENDING_INVITE_SESSION_KEY);
        if (principal == null || code == null || code.isBlank()) {
            return "redirect:/section";
        }
        return applyInvite(code, principal.getName(), redirectAttributes);
    }

    private String applyInvite(String code, String currentUsername, RedirectAttributes ra) {
        FriendService.InviteResult result = friendService.sendRequestByCode(code, currentUsername);
        ra.addFlashAttribute("friendToast", result.message());
        return "redirect:/section";
    }

    @PostMapping("/friends/requests/{id}/accept")
    public String acceptRequest(@PathVariable Long id,
                                Principal principal,
                                RedirectAttributes ra) {
        friendService.acceptRequest(id, principal.getName());
        ra.addFlashAttribute("friendToast", "Заявка принята — вы теперь друзья!");
        return "redirect:/section";
    }

    @PostMapping("/friends/requests/{id}/decline")
    public String declineRequest(@PathVariable Long id,
                                 Principal principal,
                                 @RequestHeader(value = "Referer", required = false) String referer) {
        if (principal == null) {
            return "redirect:/login";
        }
        friendService.declineRequest(id, principal.getName());
        return redirectBack(referer);
    }

    private String redirectBack(String referer) {
        if (referer != null) {
            try {
                java.net.URI uri = java.net.URI.create(referer);
                String path = uri.getRawPath();
                if (path != null && path.startsWith("/") && !path.startsWith("//")) {
                    String query = uri.getRawQuery();
                    return "redirect:" + path + (query != null ? "?" + query : "");
                }
            } catch (IllegalArgumentException ignored) {
                // Fallback below
            }
        }
        return "redirect:/section";
    }

    @PostMapping("/friends/challenges/send")
    @ResponseBody
    public Map<String, Object> sendChallenge(@RequestParam Long friendId,
                                             @RequestParam Long activityId,
                                             @RequestParam String activityTitle,
                                             Principal principal) {
        friendService.sendChallengeInvite(principal.getName(), friendId, activityId, activityTitle);
        return Map.of("ok", true, "message", "Вызов отправлен!");
    }

    @GetMapping("/friends/challenges/{id}/open")
    public String openChallenge(@PathVariable Long id,
                                @RequestParam Long activityId,
                                @RequestParam String challenger,
                                Principal principal) {
        friendService.markChallengeInviteRead(id, principal.getName());
        
        Activity activity = activityService.getActivityById(activityId).orElse(null);
        String category = (activity != null && activity.getCategory() != null)
                ? activity.getCategory()
                : "active";

        return "redirect:/activity?category="
                + java.net.URLEncoder.encode(category, java.nio.charset.StandardCharsets.UTF_8)
                + "&activityId=" + activityId
                + "&challengeActivity=" + activityId
                + "&challenger=" + java.net.URLEncoder.encode(challenger, java.nio.charset.StandardCharsets.UTF_8)
                + "#activity-" + activityId;
    }

    @PostMapping("/friends/challenges/{id}/decline")
    public String declineChallenge(@PathVariable Long id,
                                   Principal principal,
                                   @RequestHeader(value = "Referer", required = false) String referer) {
        if (principal == null) {
            return "redirect:/login";
        }
        friendService.declineChallengeInvite(id, principal.getName());
        return redirectBack(referer);
    }

    @PostMapping("/friends/{friendId}/remove")
    public String removeFriend(@PathVariable Long friendId,
                               Principal principal,
                               RedirectAttributes ra) {
        if (principal == null) {
            return "redirect:/login";
        }
        friendService.removeFriend(friendId, principal.getName());
        ra.addFlashAttribute("friendToast", "Друг удалён из списка.");
        return "redirect:/section";
    }

}