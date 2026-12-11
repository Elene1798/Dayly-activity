
package com.example.dailyactivity;

import com.example.dailyactivity.model.PendingRegistration;
import com.example.dailyactivity.model.User;
import com.example.dailyactivity.repository.PendingRegistrationRepository;
import com.example.dailyactivity.repository.UserRepository;
import com.example.dailyactivity.service.EmailService;
import com.example.dailyactivity.service.UserVisitService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Locale;

@Controller
public class AuthController {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int CODE_LIFETIME_MINUTES = 10;
    private static final int MAX_ATTEMPTS = 5;

    private final UserRepository userRepository;
    private final PendingRegistrationRepository pendingRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserVisitService userVisitService;
    private final EmailService emailService;

    public AuthController(
            UserRepository userRepository,
            PendingRegistrationRepository pendingRepository,
            PasswordEncoder passwordEncoder,
            UserVisitService userVisitService,
            EmailService emailService) {

        this.userRepository = userRepository;
        this.pendingRepository = pendingRepository;
        this.passwordEncoder = passwordEncoder;
        this.userVisitService = userVisitService;
        this.emailService = emailService;
    }

    @GetMapping("/register")
    public String registerPage() {
        return "register";
    }

    @PostMapping("/register")
    public String register(
            @RequestParam String username,
            @RequestParam String email,
            @RequestParam String password,
            Model model) {

        username = username.trim();
        email = email.trim().toLowerCase(Locale.ROOT);

        if (username.isEmpty() || email.isEmpty() || password.isBlank()) {
            model.addAttribute("error", "Заполни все поля.");
            return "register";
        }

        if (!email.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) {
            model.addAttribute("error", "Введи корректный адрес электронной почты.");
            return "register";
        }

        if (userRepository.existsByUsername(username)) {
            model.addAttribute("error", "Такой логин уже существует.");
            return "register";
        }

        if (userRepository.existsByEmailIgnoreCase(email)) {
            model.addAttribute("error", "Этот адрес электронной почты уже используется.");
            return "register";
        }

        // Удаляем предыдущие незавершённые заявки с таким логином или email.
        pendingRepository.findByUsername(username)
                .ifPresent(pendingRepository::delete);

        pendingRepository.findByEmailIgnoreCase(email)
                .ifPresent(pendingRepository::delete);

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));

        PendingRegistration pending = new PendingRegistration(
                username,
                email,
                passwordEncoder.encode(password),
                passwordEncoder.encode(code),
                LocalDateTime.now().plusMinutes(CODE_LIFETIME_MINUTES)
        );

        pendingRepository.save(pending);

        try {
            emailService.sendEmail(
                    email,
                    "Подтверждение регистрации — Daily Activity",
                    "Привет!\n\n"
                            + "Твой код подтверждения регистрации: " + code + "\n\n"
                            + "Код действует 10 минут.\n"
                            + "Если ты не регистрировался на Daily Activity, просто проигнорируй это письмо"
            );
        } catch (Exception e) {
            pendingRepository.delete(pending);
            model.addAttribute(
                    "error",
                    "Не удалось отправить письмо. Проверь адрес и попробуй ещё раз"
            );
            return "register";
        }

        model.addAttribute("email", email);
        return "verify-registration";
    }

    @GetMapping("/verify-registration")
    public String verifyRegistrationPage(
            @RequestParam String email,
            Model model) {

        model.addAttribute("email", email);
        return "verify-registration";
    }

    @PostMapping("/verify-registration")
    public String verifyRegistration(
            @RequestParam String email,
            @RequestParam String code,
            Model model) {

        email = email.trim().toLowerCase(Locale.ROOT);

        PendingRegistration pending = pendingRepository
                .findByEmailIgnoreCase(email)
                .orElse(null);

        if (pending == null) {
            model.addAttribute("error", "Заявка не найдена. Начни регистрацию заново");
            return "verify-registration";
        }

        if (pending.getExpiresAt().isBefore(LocalDateTime.now())) {
            pendingRepository.delete(pending);
            model.addAttribute("error", "Срок действия кода истёк. Зарегистрируйся ещё раз");
            return "verify-registration";
        }

        if (pending.getAttempts() >= MAX_ATTEMPTS) {
            pendingRepository.delete(pending);
            model.addAttribute("error", "Превышено количество попыток. Начни регистрацию заново");
            return "register";
        }

        if (!passwordEncoder.matches(code.trim(), pending.getCodeHash())) {
            pending.setAttempts(pending.getAttempts() + 1);
            pendingRepository.save(pending);

            model.addAttribute("email", email);
            model.addAttribute("error", "Неверный код подтверждения.");
            return "verify-registration";
        }

        User user = new User(
                pending.getUsername(),
                pending.getPassword()
        );

        user.setDisplayName(pending.getUsername());
        user.setEmail(pending.getEmail());
        user.setEmailVerified(true);

        userRepository.save(user);
        pendingRepository.delete(pending);

        return "redirect:/login?registered";
    }

    @GetMapping("/login")
    public String loginPage(
            @RequestParam(required = false) String error,
            @RequestParam(required = false) String registered,
            @RequestParam(required = false) String passwordReset,
            Model model) {

        if (error != null) {
            model.addAttribute("error", "Неверный логин или пароль");
        }

        if (registered != null) {
            model.addAttribute(
                    "success",
                    "Почта подтверждена! Регистрация прошла успешно. Выполните вход"
            );
        }

        if (passwordReset != null) {
            model.addAttribute(
                    "success",
                    "Пароль успешно изменён! Можете войти с новым паролем"
            );
        }

        return "login";
    }
}
