
package com.example.dailyactivity;

import com.example.dailyactivity.service.EmailService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class EmailServiceTest {

    @Autowired
    private EmailService emailService;

    @Test
    void sendTestEmail() {
        emailService.sendTestEmail("klopackster@mail.ru");
    }
}
