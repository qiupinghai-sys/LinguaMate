package com.linguamate.auth;

import com.linguamate.common.ApiFailure;
import com.linguamate.email.AccountMail;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.concurrent.*;

@RestController
@RequestMapping("/api/v1/auth")
class RecoveryApi {
    private final Recovery recovery;
    private final AccountMail mail;
    private final Throttle throttle;
    // Same bounded queue and response for all addresses. Only issue a link in the worker.
    private final ThreadPoolExecutor queue=new ThreadPoolExecutor(1,1,30,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(64), Thread.ofPlatform().name("password-mail-",0).factory());

    RecoveryApi(Recovery recovery, AccountMail mail, Throttle throttle) {
        this.recovery=recovery;
        this.mail=mail;
        this.throttle=throttle;
    }
    @PreDestroy void close() {queue.shutdownNow();}

    @PostMapping("/forgot-password")
    Map<String,String> forgot(@Valid @RequestBody SignupApi.EmailInput input,HttpServletRequest req) {
        String email=Accounts.normalize(input.email());
        throttle.check("forgot-ip:"+req.getRemoteAddr(),20);
        throttle.check("forgot:"+email,3);
        try {
            queue.execute(()->{
                try {
                    var token=recovery.issue(email);
                    if(token!=null) mail.trySend(email,token,true);
                } catch (RuntimeException exception) {
                    org.slf4j.LoggerFactory.getLogger(RecoveryApi.class).warn("Password mail task failed");
                }
            });
        } catch(RejectedExecutionException busy) {
            throw new ApiFailure(ApiFailure.Code.SERVICE_UNAVAILABLE);
        }
        return Map.of("message",mail.local()?"本地模式：若账号已验证，请查看 .local/mail，不会发送到真实邮箱。"
            :"已受理请求。若账号已验证，请检查邮箱和垃圾邮件。");
    }

    record Reset(@NotBlank @Size(max=128) String token,@NotNull String password) {}
    @PostMapping("/reset-password")
    Map<String,String> reset(@Valid @RequestBody Reset input,HttpServletRequest req) {
        throttle.check("reset:"+req.getRemoteAddr(),20);
        recovery.reset(input.token(),input.password());
        return Map.of("message","密码已重置，请使用新密码登录");
    }
}
