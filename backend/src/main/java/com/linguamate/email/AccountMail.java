package com.linguamate.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.file.Path;

@Service
public class AccountMail {
    private final Delivery delivery;
    private final String origin;

    AccountMail(@Value("${app.mail.mode:local}") String mode,
                @Value("${app.mail.origin:http://localhost:5173}") String origin,
                @Value("${app.mail.directory:.local/mail}") String directory,
                @Value("${RESEND_API_KEY:}") String key,
                @Value("${MAIL_FROM:}") String from, ObjectMapper mapper) {
        this.origin=origin.replaceFirst("/+$","");
        var base=URI.create(this.origin);
        if (base.getHost()==null || base.getUserInfo()!=null || !base.getPath().isEmpty()
                || base.getQuery()!=null || base.getFragment()!=null)
            throw new IllegalArgumentException("Invalid mail origin");
        this.delivery=switch(mode) {
            case "local" -> new LocalDelivery(Path.of(directory));
            case "resend" -> {
                if (!"https".equals(base.getScheme()) || key.isBlank() || from.isBlank())
                    throw new IllegalArgumentException("Resend needs HTTPS, sender and API key");
                yield new ResendDelivery(URI.create("https://api.resend.com/emails"),key,from,mapper);
            }
            default -> throw new IllegalArgumentException("Unsupported mail mode");
        };
    }

    public boolean trySend(String recipient, String token, boolean reset) {
        try {
            send(recipient,token,reset);
            return true;
        } catch (Delivery.Failed ex) {
            org.slf4j.LoggerFactory.getLogger(AccountMail.class).warn("Account mail delivery failed");
            return false;
        }
    }

    public void send(String recipient, String token, boolean reset) {
        String subject=reset?"重置 LinguaMate 密码":"验证 LinguaMate 邮箱";
        String route=reset?"/reset-password":"/verify-email";
        String text=subject+"\n\n请打开以下链接完成操作：\n"+origin+route+"#token="+token
            +"\n\n链接仅可使用一次。如果不是本人操作，请忽略本邮件。";
        delivery.deliver(recipient,subject,text);
    }
}
