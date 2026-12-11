
package com.example.dailyactivity;

import com.example.dailyactivity.model.EmailVerification;
import com.example.dailyactivity.model.User;
import com.example.dailyactivity.repository.EmailVerificationRepository;
import com.example.dailyactivity.repository.UserRepository;
import com.example.dailyactivity.service.EmailService;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Locale;

@Controller
public class EmailVerificationController {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int CODE_LIFETIME_MINUTES = 10;
    private static final int MAX_ATTEMPTS = 5;

    private final UserRepository userRepository;
    private final EmailVerificationRepository verificationRepository;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;

    public EmailVerificationController(
            UserRepository userRepository,
            EmailVerificationRepository verificationRepository,
            EmailService emailService,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.verificationRepository = verificationRepository;
        this.emailService = emailService;
        this.passwordEncoder = passwordEncoder;
    }

    @PostMapping("/email/send")
    public String sendCode(
            Authentication authentication,
            @RequestParam String email) {

        User user = getUser(authentication);

        email = email.trim().toLowerCase(Locale.ROOT);

        if (email.isBlank()
                || !email.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) {
            return "redirect:/section?emailError=invalid";
        }

        if (userRepository.existsByEmailIgnoreCase(email)) {
            boolean belongsToCurrentUser = user.getEmail() != null
                    && user.getEmail().equalsIgnoreCase(email);

            if (!belongsToCurrentUser) {
                return "redirect:/section?emailError=used";
            }
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));

        verificationRepository.deleteByUserId(user.getId());

        EmailVerification verification = new EmailVerification(
                user.getId(),
                email,
                passwordEncoder.encode(code),
                LocalDateTime.now().plusMinutes(CODE_LIFETIME_MINUTES)
        );

        verificationRepository.save(verification);

        try {
            emailService.sendEmail(
                    email,
                    "Подтверждение почты — Daily Activity",
                    "Привет!\n\n"
                            + "Твой код подтверждения: " + code + "\n\n"
                            + "Код действует 10 минут.\n"
                            + "Если ты не запрашивал подтверждение почты, просто проигнорируй это письмо."
            );
        } catch (Exception e) {
            verificationRepository.deleteByUserId(user.getId());
            return "redirect:/section?emailError=send";
        }

        return "redirect:/email/verify";
    }

    @GetMapping("/email/verify")
    public String verificationPage(
            Authentication authentication,
            Model model) {

        User user = getUser(authentication);

        EmailVerification verification = verificationRepository
                .findByUserId(user.getId())
                .orElse(null);

        if (verification == null) {
            return "redirect:/section";
        }

        model.addAttribute("email", verification.getEmail());
        return "verify-email";
    }

    @PostMapping("/email/verify")
    public String verifyCode(
            Authentication authentication,
            @RequestParam String code,
            Model model) {

        User user = getUser(authentication);

        EmailVerification verification = verificationRepository
                .findByUserId(user.getId())
                .orElse(null);

        if (verification == null) {
            return "redirect:/section";
        }

        model.addAttribute("email", verification.getEmail());

        if (verification.getExpiresAt().isBefore(LocalDateTime.now())) {
            verificationRepository.delete(verification);
            model.addAttribute("error", "Срок действия кода истёк. Запроси новый код.");
            return "verify-email";
        }

        if (verification.getAttempts() >= MAX_ATTEMPTS) {
            verificationRepository.delete(verification);
            model.addAttribute("error", "Превышено количество попыток. Запроси новый код.");
            return "verify-email";
        }

        if (!passwordEncoder.matches(code.trim(), verification.getCodeHash())) {
            verification.setAttempts(verification.getAttempts() + 1);
            verificationRepository.save(verification);

            model.addAttribute("email", verification.getEmail());
            model.addAttribute("error", "Неверный код подтверждения.");
            return "verify-email";
        }

        user.setEmail(verification.getEmail());
        user.setEmailVerified(true);
        userRepository.save(user);

        verificationRepository.delete(verification);

        return "redirect:/section?emailVerified";
    }

    @PostMapping("/email/dismiss")
    public String dismissPrompt(Authentication authentication) {
        User user = getUser(authentication);

        user.setEmailReminderAfter(LocalDateTime.now().plusDays(7));

        userRepository.save(user);

        return "redirect:/section";
    }

    private User getUser(Authentication authentication) {
        return userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Пользователь не найден"));
    }
}
