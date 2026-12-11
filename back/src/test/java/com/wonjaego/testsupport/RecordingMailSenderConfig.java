package com.wonjaego.testsupport;

import jakarta.mail.internet.MimeMessage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

// 실제 메일 발송 경계(JavaMailSender)를 보낸 메일을 기록만 하는 가짜로 바꿔 끼운다. MailService 는 진짜를 쓴다.
// 앱은 SimpleMailMessage 만 보낸다. MIME 메일 경로는 실제 SMTP 로 새지 않도록 막아 둔다.
@TestConfiguration
public class RecordingMailSenderConfig {

    @Bean
    @Primary
    public RecordingMailSender recordingMailSender() {
        return new RecordingMailSender();
    }

    public record SentMail(String to, String subject, String text) {
    }

    public static class RecordingMailSender implements JavaMailSender {

        private final List<SentMail> sent = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void send(SimpleMailMessage... simpleMessages) {
            Arrays.stream(simpleMessages).forEach(message ->
                    sent.add(new SentMail(String.join(",", message.getTo()), message.getSubject(), message.getText())));
        }

        @Override
        public MimeMessage createMimeMessage() {
            throw new UnsupportedOperationException("RecordingMailSender 는 SimpleMailMessage 만 기록한다");
        }

        @Override
        public MimeMessage createMimeMessage(InputStream contentStream) {
            throw new UnsupportedOperationException("RecordingMailSender 는 SimpleMailMessage 만 기록한다");
        }

        @Override
        public void send(MimeMessage... mimeMessages) {
            throw new UnsupportedOperationException("RecordingMailSender 는 SimpleMailMessage 만 기록한다");
        }

        public List<SentMail> sent() {
            return List.copyOf(sent);
        }

        public void clear() {
            sent.clear();
        }
    }
}
