package com.candidate_manager.notification.infrastructure;

import com.candidate_manager.notification.application.EmailNotificationProperties;
import com.candidate_manager.notification.application.NotificationMail;
import com.candidate_manager.notification.application.NotificationMailer;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

@Component
class SmtpNotificationMailer implements NotificationMailer {

    private static final String SENDER_NAME = "Candidate Manager";
    private static final Locale POLISH = Locale.forLanguageTag("pl-PL");

    private final JavaMailSender mailSender;
    private final EmailNotificationProperties properties;
    private final TemplateEngine templateEngine;

    SmtpNotificationMailer(JavaMailSender mailSender, EmailNotificationProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
        this.templateEngine = new TemplateEngine();
        templateEngine.addTemplateResolver(resolver(TemplateMode.HTML, "*.html", 1));
        templateEngine.addTemplateResolver(resolver(TemplateMode.TEXT, "*.txt", 2));
    }

    @Override
    public void send(NotificationMail mail) {
        Context context = new Context(POLISH);
        context.setVariable("mail", mail);
        String html = templateEngine.process("notifications.html", context);
        String text = templateEngine.process("notifications.txt", context);
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.from(), SENDER_NAME);
            helper.setTo(mail.to());
            helper.setSubject(mail.subject());
            helper.setText(text, html);
        } catch (MessagingException | UnsupportedEncodingException failure) {
            throw new MailSendException("Cannot build the notification e-mail", failure);
        }
        mailSender.send(message);
    }

    private static ClassLoaderTemplateResolver resolver(TemplateMode mode, String pattern, int order) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("email/");
        resolver.setTemplateMode(mode);
        resolver.setResolvablePatterns(Set.of(pattern));
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resolver.setOrder(order);
        resolver.setCheckExistence(true);
        return resolver;
    }
}
