package com.linguamate.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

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
        boolean devAuto="auto".equals(mode);
        boolean loopback="http".equals(base.getScheme()) &&
            ("localhost".equals(base.getHost()) || "127.0.0.1".equals(base.getHost()));
        String selected=devAuto?(key.isBlank()?"local":"resend"):mode;
        this.delivery=switch(selected) {
            case "local" -> new LocalDelivery(Path.of(directory));
            case "resend" -> {
                if (devAuto && from.isBlank()) from="LinguaMate <onboarding@resend.dev>";
                if (!("https".equals(base.getScheme()) || (devAuto && loopback)) || key.isBlank() || from.isBlank())
                    throw new IllegalArgumentException("Resend needs HTTPS, sender and API key");
                yield new ResendDelivery(URI.create("https://api.resend.com/emails"),key,from,mapper);
            }
            default -> throw new IllegalArgumentException("Unsupported mail mode");
        };
    }

    public boolean local() { return delivery instanceof LocalDelivery; }

    public String verificationNotice(boolean success) {
        if (!success) return "账号已创建，但发送失败。请检查邮件配置后重新发送。";
        return local() ? "验证链接已写入本地收件箱 .local/mail，未发送到真实邮箱。"
            : "Resend 已受理验证邮件，请检查收件箱和垃圾邮件。";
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
        String link=origin+route+"#token="+token;
        String action=reset?"重置密码":"验证邮箱";
        String expiry=reset?"30 分钟":"24 小时";
        String note="链接在 "+expiry+" 内有效，仅可使用一次。若非本人操作，请忽略此邮件。";
        String text=subject+"\n\n请打开以下链接完成操作：\n"+link+"\n\n"+note;
        String safe=HtmlUtils.htmlEscape(link);
        String html="""
            <!doctype html><html lang="zh-CN"><body style="margin:0;background:#f5f8f6;padding:28px 12px">
            <div style="max-width:500px;margin:auto;padding:32px;background:white;border-radius:20px;color:#183732;font:16px/1.7 sans-serif">
            <strong style="color:#116454;font-size:20px">あ　LinguaMate</strong>
            <h1 style="font-size:24px">%s</h1>
            <p>请点击下方按钮，继续完成%s。</p>
            <p style="margin:26px 0"><a href="%s" style="background:#116454;color:white;padding:14px 24px;text-decoration:none;border-radius:10px">%s</a></p>
            <p>%s</p><p style="font-size:13px;color:#526e66">按钮无法打开时，请复制以下完整地址到浏览器。</p>
            <p style="font-size:13px;word-break:break-all">%s</p></div></body></html>
            """.formatted(subject,action,safe,action,note,safe);
        delivery.deliver(recipient,subject,text,html);
    }
}
