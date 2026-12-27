package com.example.dailyactivity.service;

import com.example.dailyactivity.model.*;
import com.example.dailyactivity.repository.ChallengeInviteRepository;
import com.example.dailyactivity.repository.FriendInviteRepository;
import com.example.dailyactivity.repository.FriendshipRepository;
import com.example.dailyactivity.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.dailyactivity.model.GameChallengeInvite;
import com.example.dailyactivity.repository.GameChallengeInviteRepository;

import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;

@Service
public class FriendService {

    private static final String CODE_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int CODE_LENGTH = 12;

    private final UserRepository userRepository;
    private final FriendInviteRepository friendInviteRepository;
    private final FriendshipRepository friendshipRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final ChallengeInviteRepository challengeInviteRepository;
    private final GameChallengeInviteRepository gameChallengeInviteRepository;

    public FriendService(UserRepository userRepository,
                         FriendInviteRepository friendInviteRepository,
                         FriendshipRepository friendshipRepository,
                         ChallengeInviteRepository challengeInviteRepository,
                         GameChallengeInviteRepository gameChallengeInviteRepository) {
        this.userRepository = userRepository;
        this.friendInviteRepository = friendInviteRepository;
        this.friendshipRepository = friendshipRepository;
        this.challengeInviteRepository = challengeInviteRepository;
        this.gameChallengeInviteRepository = gameChallengeInviteRepository;
    }

    public record InviteResult(boolean ok, String message) {
    }

    @Transactional
    public String getOrCreateInviteCode(String username) {
        User owner = getUserByUsername(username);
        return friendInviteRepository.findByOwner(owner)
                .map(FriendInvite::getCode)
                .orElseGet(() -> {
                    String code = generateUniqueCode();
                    FriendInvite invite = new FriendInvite(code, owner);
                    return friendInviteRepository.save(invite).getCode();
                });
    }

    @Transactional
    public InviteResult sendRequestByCode(String code, String requesterUsername) {
        User requester = getUserByUsername(requesterUsername);

        Optional<FriendInvite> inviteOpt = friendInviteRepository.findByCode(code);
        if (inviteOpt.isEmpty()) {
            return new InviteResult(false, "Ссылка приглашения недействительна или устарела.");
        }

        User owner = inviteOpt.get().getOwner();
        if (owner.getId().equals(requester.getId())) {
            return new InviteResult(false, "Это твоя собственная ссылка приглашения.");
        }

        Optional<Friendship> existingOpt = friendshipRepository.findBetween(requester, owner);
        if (existingOpt.isPresent()) {
            Friendship existing = existingOpt.get();
            return switch (existing.getStatus()) {
                case ACCEPTED -> new InviteResult(true, "Вы уже друзья!");
                case PENDING -> {
                    if (existing.getRequester().getId().equals(owner.getId())) {
                        existing.setStatus(FriendshipStatus.ACCEPTED);
                        friendshipRepository.save(existing);
                        yield new InviteResult(true, "Друг уже кидал тебе заявку — вы теперь друзья!");
                    }
                    yield new InviteResult(true, "Заявка в друзья уже отправлена.");
                }
                case DECLINED -> {
                    existing.setRequester(requester);
                    existing.setAddressee(owner);
                    existing.setStatus(FriendshipStatus.PENDING);
                    friendshipRepository.save(existing);
                    yield new InviteResult(true, "Заявка в друзья отправлена повторно.");
                }
            };
        }

        Friendship friendship = new Friendship(requester, owner, FriendshipStatus.PENDING);
        friendshipRepository.save(friendship);
        return new InviteResult(true, "Заявка в друзья отправлена! Жди подтверждения.");
    }

    @Transactional
    public void acceptRequest(Long requestId, String currentUsername) {
        User currentUser = getUserByUsername(currentUsername);
        Friendship friendship = friendshipRepository.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Заявка не найдена"));

        if (!friendship.getAddressee().getId().equals(currentUser.getId())) {
            throw new SecurityException("Нельзя принять чужую заявку");
        }

        friendship.setStatus(FriendshipStatus.ACCEPTED);
        friendshipRepository.save(friendship);
    }

    @Transactional
    public void declineRequest(Long requestId, String currentUsername) {
        User currentUser = getUserByUsername(currentUsername);
        Friendship friendship = friendshipRepository.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Заявка не найдена"));

        if (!friendship.getAddressee().getId().equals(currentUser.getId())) {
            throw new SecurityException("Нельзя отклонить чужую заявку");
        }

        friendship.setStatus(FriendshipStatus.DECLINED);
        friendshipRepository.save(friendship);
    }

    /**
     * Безопасный вариант для @ControllerAdvice: если пользователя нет в БД
     * (например, in-memory админ), возвращаем пустой список.
     */
    @Transactional(readOnly = true)
    public List<Friendship> getIncomingRequests(String username) {
        return findUserByUsername(username)
                .map(user -> friendshipRepository.findAllByAddresseeAndStatusOrderByCreatedAtDesc(
                        user, FriendshipStatus.PENDING
                ))
                .orElse(List.of());
    }

    @Transactional(readOnly = true)
    public List<User> getFriends(String username) {
        return findUserByUsername(username)
                .map(user -> friendshipRepository.findAllAccepted(user, FriendshipStatus.ACCEPTED)
                        .stream()
                        .map(f -> f.getRequester().getId().equals(user.getId())
                                ? f.getAddressee()
                                : f.getRequester())
                        .toList())
                .orElse(List.of());
    }

    private User getUserByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Пользователь не найден: " + username));
    }

    private Optional<User> findUserByUsername(String username) {
        return userRepository.findByUsername(username);
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) {
                sb.append(CODE_CHARS.charAt(secureRandom.nextInt(CODE_CHARS.length())));
            }
            String code = sb.toString();
            if (friendInviteRepository.findByCode(code).isEmpty()) {
                return code;
            }
        }
        throw new IllegalStateException("Не удалось сгенерировать уникальный инвайт-код");
    }

    @Transactional
    public void sendChallengeInvite(String fromUsername, Long toUserId, Long activityId, String activityTitle) {
        User fromUser = getUserByUsername(fromUsername);
        User toUser = userRepository.findById(toUserId)
                .orElseThrow(() -> new IllegalArgumentException("Друг не найден"));

        boolean isFriend = getFriends(fromUsername).stream()
                .anyMatch(friend -> friend.getId().equals(toUser.getId()));
        if (!isFriend) {
            throw new SecurityException("Отправлять вызов можно только друзьям");
        }

        ChallengeInvite invite = new ChallengeInvite(fromUser, toUser, activityId, activityTitle);
        challengeInviteRepository.save(invite);
    }

    @Transactional(readOnly = true)
    public List<ChallengeInviteView> getUnreadChallengeInvites(String username) {
        return findUserByUsername(username)
                .map(user -> challengeInviteRepository
                        .findAllByToUserAndReadFlagFalseOrderByCreatedAtDesc(user)
                        .stream()
                        .map(inv -> {
                            User sender = inv.getFromUser();
                            String fromName = (sender.getDisplayName() != null && !sender.getDisplayName().isBlank())
                                    ? sender.getDisplayName()
                                    : sender.getUsername();
                            return new ChallengeInviteView(
                                    inv.getId(),
                                    fromName,
                                    inv.getActivityId(),
                                    inv.getActivityTitle()
                            );
                        })
                        .toList())
                .orElse(List.of());
    }

    @Transactional
    public void markChallengeInviteRead(Long inviteId, String username) {
        User user = getUserByUsername(username);
        challengeInviteRepository.findById(inviteId).ifPresent(inv -> {
            if (inv.getToUser().getId().equals(user.getId())) {
                inv.setReadFlag(true);
                challengeInviteRepository.save(inv);
            }
        });
    }

    @Transactional
    public void declineChallengeInvite(Long inviteId, String currentUsername) {
        User currentUser = getUserByUsername(currentUsername);
        ChallengeInvite invite = challengeInviteRepository.findById(inviteId)
                .orElseThrow(() -> new IllegalArgumentException("Вызов не найден"));

        if (!invite.getToUser().getId().equals(currentUser.getId())) {
            throw new SecurityException("Нельзя отклонить чужой вызов");
        }

        invite.setReadFlag(true);
        challengeInviteRepository.save(invite);
    }

    @Transactional
    public void removeFriend(Long friendId, String currentUsername) {
        User currentUser = getUserByUsername(currentUsername);
        User friend = userRepository.findById(friendId)
                .orElseThrow(() -> new IllegalArgumentException("Пользователь не найден"));

        if (currentUser.getId().equals(friend.getId())) {
            return;
        }

        friendshipRepository.findBetween(currentUser, friend)
                .ifPresent(friendshipRepository::delete);
    }

    @Transactional
    public void sendGameChallengeInvite(String fromUsername,
                                        Long toUserId,
                                        Long gameId,
                                        String gameType,
                                        String roomCode,
                                        String gameTitle) {
        User fromUser = getUserByUsername(fromUsername);
        User toUser = userRepository.findById(toUserId)
                .orElseThrow(() -> new IllegalArgumentException("Друг не найден"));

        boolean isFriend = getFriends(fromUsername).stream()
                .anyMatch(friend -> friend.getId().equals(toUser.getId()));
        if (!isFriend) {
            throw new SecurityException("Отправлять вызов можно только друзьям");
        }

        if (gameId == null) {
            throw new IllegalArgumentException("Не указан ID мини-игры");
        }

        String normalizedRoom = roomCode == null ? "" : roomCode.trim().toUpperCase();
        if (normalizedRoom.isBlank()) {
            throw new IllegalArgumentException("Код комнаты не указан");
        }

        GameChallengeInvite invite = new GameChallengeInvite(
                fromUser,
                toUser,
                gameId,
                gameType,
                normalizedRoom,
                gameTitle
        );
        gameChallengeInviteRepository.save(invite);
    }

    @Transactional
    public GameChallengeInvite consumeGameChallengeInvite(Long inviteId, String currentUsername) {
        User currentUser = getUserByUsername(currentUsername);
        GameChallengeInvite invite = gameChallengeInviteRepository.findById(inviteId)
                .orElseThrow(() -> new IllegalArgumentException("Вызов в комнату не найден"));

        if (!invite.getToUser().getId().equals(currentUser.getId())) {
            throw new SecurityException("Нельзя открыть чужой вызов");
        }

        invite.setReadFlag(true);
        return gameChallengeInviteRepository.save(invite);
    }

    public record GameChallengeInviteView(
            Long id,
            String fromName,
            Long gameId,
            String gameType,
            String roomCode,
            String gameTitle
    ) {
    }

    @Transactional(readOnly = true)
    public List<GameChallengeInviteView> getUnreadGameChallengeInvites(String username) {
        return findUserByUsername(username)
                .map(user -> gameChallengeInviteRepository
                        .findAllByToUserAndReadFlagFalseOrderByCreatedAtDesc(user)
                        .stream()
                        .map(inv -> {
                            User sender = inv.getFromUser();
                            String fromName = (sender.getDisplayName() != null && !sender.getDisplayName().isBlank())
                                    ? sender.getDisplayName()
                                    : sender.getUsername();
                            return new GameChallengeInviteView(
                                    inv.getId(),
                                    fromName,
                                    inv.getGameId(),
                                    inv.getGameType(),
                                    inv.getRoomCode(),
                                    inv.getGameTitle()
                            );
                        })
                        .toList())
                .orElse(List.of());
    }

    @Transactional
    public void declineGameChallengeInvite(Long inviteId, String currentUsername) {
        User currentUser = getUserByUsername(currentUsername);
        GameChallengeInvite invite = gameChallengeInviteRepository.findById(inviteId)
                .orElseThrow(() -> new IllegalArgumentException("Вызов в комнату не найден"));

        if (!invite.getToUser().getId().equals(currentUser.getId())) {
            throw new SecurityException("Нельзя отклонить чужой вызов");
        }

        invite.setReadFlag(true);
        gameChallengeInviteRepository.save(invite);
    }
}