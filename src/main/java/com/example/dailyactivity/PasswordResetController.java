
package com.example.dailyactivity;

import com.example.dailyactivity.model.PasswordResetToken;
import com.example.dailyactivity.model.User;
import com.example.dailyactivity.repository.PasswordResetTokenRepository;
import com.example.dailyactivity.repository.UserRepository;
import com.example.dailyactivity.service.EmailService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Locale;

@Controller
public class PasswordResetController {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TOKEN_LIFETIME_MINUTES = 30;

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    @Value("${app.base-url:http://localhost:8080}")
    private String baseUrl;

    public PasswordResetController(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            PasswordEncoder passwordEncoder,
            EmailService emailService) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
    }

    @GetMapping("/forgot-password")
    public String forgotPasswordPage() {
        return "forgot-password";
    }

    @PostMapping("/forgot-password")
    public String sendResetLink(
            @RequestParam String email,
            Model model) {

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

        User user = userRepository
                .findByEmailIgnoreCase(normalizedEmail)
                .filter(User::isEmailVerified)
                .orElse(null);


        // Всегда показываем одинаковый ответ, чтобы не раскрывать,
        // зарегистрирован ли пользователь с таким адресом.
        if (user != null) {
            try {
                byte[] randomBytes = new byte[32];
                RANDOM.nextBytes(randomBytes);

                String token = Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(randomBytes);

                String tokenHash = hashToken(token);

                tokenRepository.deleteByUserId(user.getId());

                PasswordResetToken resetToken = new PasswordResetToken(
                        tokenHash,
                        user.getId(),
                        LocalDateTime.now().plusMinutes(TOKEN_LIFETIME_MINUTES)
                );

                tokenRepository.save(resetToken);

                String resetLink = baseUrl.replaceAll("/+$", "")
                        + "/reset-password?token=" + token;

                emailService.sendEmail(
                        user.getEmail(),
                        "Восстановление пароля — Daily Activity",
                        "Привет!\n\n"
                                + "Мы получили запрос на восстановление пароля.\n\n"
                                + "Чтобы задать новый пароль, перейди по ссылке:\n"
                                + resetLink + "\n\n"
                                + "Ссылка действует 30 минут и может быть использована только один раз.\n\n"
                                + "Если ты не запрашивал восстановление пароля, просто проигнорируй это письмо."
                );

            } catch (Exception e) {
                tokenRepository.deleteByUserId(user.getId());
                model.addAttribute(
                        "error",
                        "Не удалось отправить письмо. Попробуй немного позже"
                );
                return "forgot-password";
            }
        }

        model.addAttribute(
                "success",
                "Если для этого адреса есть подтверждённый аккаунт, "
                        + "на него будет отправлено письмо с ссылкой для восстановления пароля. Не нашли письмо? Проверьте спам"
        );

        return "forgot-password";
    }

    @GetMapping("/reset-password")
    public String resetPasswordPage(
            @RequestParam(required = false) String token,
            Model model) {

        if (!isValidToken(token)) {
            model.addAttribute(
                    "error",
                    "Ссылка недействительна или срок её действия истёк. Запроси новую."
            );
            return "reset-password";
        }

        model.addAttribute("token", token);
        return "reset-password";
    }

    @PostMapping("/reset-password")
    public String resetPassword(
            @RequestParam String token,
            @RequestParam String password,
            @RequestParam String confirmPassword,
            Model model) {

        PasswordResetToken resetToken = findValidToken(token);

        if (resetToken == null) {
            model.addAttribute(
                    "error",
                    "Ссылка недействительна или срок её действия истёк. Запроси новую."
            );
            return "reset-password";
        }

        if (password.length() < 8) {
            model.addAttribute("token", token);
            model.addAttribute("error", "Пароль должен содержать не менее 8 символов.");
            return "reset-password";
        }

        if (!password.equals(confirmPassword)) {
            model.addAttribute("token", token);
            model.addAttribute("error", "Пароли не совпадают.");
            return "reset-password";
        }

        User user = userRepository.findById(resetToken.getUserId())
                .orElse(null);

        if (user == null) {
            tokenRepository.delete(resetToken);
            model.addAttribute("error", "Пользователь не найден.");
            return "reset-password";
        }

        user.setPassword(passwordEncoder.encode(password));
        userRepository.save(user);

        // Ссылка становится недействительной после успешного изменения пароля.
        tokenRepository.deleteByUserId(user.getId());

        return "redirect:/login?passwordReset";
    }

    private boolean isValidToken(String token) {
        return findValidToken(token) != null;
    }

    private PasswordResetToken findValidToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }

        try {
            String tokenHash = hashToken(token);

            PasswordResetToken resetToken = tokenRepository
                    .findByTokenHash(tokenHash)
                    .orElse(null);

            if (resetToken == null
                    || resetToken.getExpiresAt().isBefore(LocalDateTime.now())) {
                if (resetToken != null) {
                    tokenRepository.delete(resetToken);
                }
                return null;
            }

            return resetToken;

        } catch (Exception e) {
            return null;
        }
    }

    private String hashToken(String token) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));

        return java.util.HexFormat.of().formatHex(hash);
    }
}
