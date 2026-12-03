package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cognit.edu.config.DatabaseInitializer;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(OutputCaptureExtension.class)
class ActivationEmailTransactionTest {

    @Test
    void commitsPaymentBeforeAttemptingEmailAndLogsSmtpFailure(CapturedOutput output) throws Exception {
        try (var context = new AnnotationConfigApplicationContext(TestConfig.class)) {
            UUID id = UUID.randomUUID();
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            ResultSet rs = mock(ResultSet.class);
            when(rs.getObject("id", UUID.class)).thenReturn(id);
            when(rs.getString("license_type")).thenReturn("NETWORK");
            when(rs.getString("billing_period")).thenReturn("MONTHLY");
            when(rs.getString("applicant_name")).thenReturn("Pessoa");
            when(rs.getString("organization_name")).thenReturn("Rede");
            when(rs.getString("email")).thenReturn("buyer@example.com");
            when(rs.getObject("price_cents")).thenReturn(5000L);
            doAnswer(invocation -> {
                RowMapper<?> mapper = invocation.getArgument(1);
                return List.of(mapper.mapRow(rs, 0));
            }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(id));

            var manager = context.getBean(TestTransactionManager.class);
            JavaMailSender mail = context.getBean(JavaMailSender.class);
            doAnswer(invocation -> {
                assertTrue(manager.committed);
                throw new MailSendException("SMTP unavailable");
            }).when(mail).send(any(SimpleMailMessage.class));

            context.getBean(AccessRequestService.class)
                    .confirmCheckoutProPayment(id, "123", "approved", new BigDecimal("50.00"), "BRL");

            assertTrue(manager.committed);
            verify(jdbc).update(org.mockito.ArgumentMatchers.contains("SET status = 'PAID'"),
                    any(Timestamp.class), any(UUID.class), any(Timestamp.class), eq(id));
            verify(mail).send(any(SimpleMailMessage.class));
            assertTrue(output.getAll().contains("Failed to send activation email for access request " + id));
        }
    }

    @Test
    void doesNotSendEmailWhenTransactionRollsBack() {
        try (var context = new AnnotationConfigApplicationContext(TestConfig.class)) {
            var transactions = new TransactionTemplate(context.getBean(TestTransactionManager.class));
            transactions.executeWithoutResult(status -> {
                context.publishEvent(
                        new ActivationEmailSender.ActivationEmail(UUID.randomUUID(), "Name", "user@example.com",
                                "login", "token"));
                status.setRollbackOnly();
            });
            verify(context.getBean(JavaMailSender.class), never()).send(any(SimpleMailMessage.class));
        }
    }

    @Test
    void logsWhenEmailCannotBeScheduled(CapturedOutput output) {
        UUID id = UUID.randomUUID();
        JavaMailSender mail = mock(JavaMailSender.class);
        Executor executor = task -> { throw new RejectedExecutionException(); };
        var sender = new ActivationEmailSender(mail, executor, "https://example.com", "no-reply@example.com");
        sender.send(new ActivationEmailSender.ActivationEmail(id, "Name", "user@example.com", "login", "secret"));
        verify(mail, never()).send(any(SimpleMailMessage.class));
        assertTrue(output.getAll().contains("Failed to schedule activation email for access request " + id));
        org.junit.jupiter.api.Assertions.assertFalse(output.getAll().contains("secret"));
    }

    @Configuration
    @EnableTransactionManagement
    static class TestConfig {
        @Bean JdbcTemplate jdbc() { return mock(JdbcTemplate.class); }
        @Bean JavaMailSender mail() { return mock(JavaMailSender.class); }
        @Bean TestTransactionManager transactionManager() { return new TestTransactionManager(); }
        @Bean("activationEmailExecutor") Executor executor() { return new SyncTaskExecutor(); }
        @Bean ActivationEmailSender activationEmailSender(JavaMailSender mail, Executor executor) {
            return new ActivationEmailSender(mail, executor, "https://example.com", "no-reply@example.com");
        }
        @Bean AccessRequestService accessRequestService(JdbcTemplate jdbc, ApplicationEventPublisher events) {
            return new AccessRequestService(jdbc, mock(LicensePricingService.class), mock(AsaasCheckoutClient.class),
                    mock(PasswordEncoder.class), mock(DatabaseInitializer.class), events, "https://example.com", "");
        }
    }

    static class TestTransactionManager extends AbstractPlatformTransactionManager {
        boolean committed;

        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) {}
        @Override protected void doCommit(DefaultTransactionStatus status) { committed = true; }
        @Override protected void doRollback(DefaultTransactionStatus status) {}
    }
}
