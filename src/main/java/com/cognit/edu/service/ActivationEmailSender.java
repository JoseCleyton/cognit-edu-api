package com.cognit.edu.service;

import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class ActivationEmailSender {
    private static final Logger log = LoggerFactory.getLogger(ActivationEmailSender.class);

    private final JavaMailSender mailSender;
    private final Executor executor;
    private final String appPublicUrl;
    private final String mailFrom;

    public ActivationEmailSender(JavaMailSender mailSender, @Qualifier("activationEmailExecutor") Executor executor,
            @Value("${app.public-url:http://localhost:4200}") String appPublicUrl,
            @Value("${spring.mail.username:no-reply@cognit-edu.com}") String mailFrom) {
        this.mailSender = mailSender;
        this.executor = executor;
        this.appPublicUrl = appPublicUrl.replaceAll("/$", "");
        this.mailFrom = mailFrom;
    }

    @TransactionalEventListener
    public void send(ActivationEmail event) {
        try {
            executor.execute(() -> sendEmail(event));
        } catch (RejectedExecutionException exception) {
            log.error("Failed to schedule activation email for access request {}: {}",
                    event.requestId(), exception.getClass().getSimpleName());
        }
    }

    private void sendEmail(ActivationEmail event) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailFrom);
        message.setTo(event.email());
        message.setSubject("Seu acesso ao CognitEdu está pronto");
        message.setText("""
                Olá, %s!

                Seu pagamento foi confirmado e o acesso ao CognitEdu foi criado.

                Usuário: %s
                Para definir sua senha, acesse este link em até 24 horas:
                %s/ativar-conta?token=%s

                Se você não solicitou este acesso, ignore esta mensagem.
                """.formatted(event.name(), event.login(), appPublicUrl, event.token()));
        try {
            mailSender.send(message);
        } catch (MailException exception) {
            log.error("Failed to send activation email for access request {}: {}",
                    event.requestId(), exception.getClass().getSimpleName());
        }
    }

    public record ActivationEmail(UUID requestId, String name, String email, String login, String token) {}
}
