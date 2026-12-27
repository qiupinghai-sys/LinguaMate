package com.linguamate.auth;

import com.linguamate.common.ApiFailure;
import com.linguamate.email.AccountMail;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
class SignupApi {
    record Register(@NotBlank @Email @Size(max=254) String email, @NotNull String password) {}
    record EmailInput(@NotBlank @Email @Size(max=254) String email) {}
    record Token(@NotBlank @Size(max=128) String token) {}

    private final PasswordEncoder encoder;
    private final Signup signup;
    private final AccountMail mail;
    private final Throttle throttle;
    SignupApi(PasswordEncoder encoder,Signup signup,AccountMail mail,Throttle throttle) {
        this.encoder=encoder;
        this.signup=signup;
        this.mail=mail;
        this.throttle=throttle;
    }

    static void validatePassword(String password) {
        int count=password.codePointCount(0,password.length());
        if(count<6 || count>64
                || password.chars().noneMatch(c -> c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z')
                || password.chars().noneMatch(c -> c >= '0' && c <= '9')) {
            throw new ApiFailure(ApiFailure.Code.VALIDATION_ERROR);
        }
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> register(@Valid @RequestBody Register input,HttpServletRequest req) {
        throttle.check("register:"+req.getRemoteAddr(),15);
        validatePassword(input.password());
        String address=Accounts.normalize(input.email());
        String raw=signup.create(address,encoder.encode(input.password()));
        // create() has committed. A mail outage must not roll back the account.
        if(raw==null) return Map.of("verificationRequired",false,"message","注册成功，当前开发环境可直接登录。");
        boolean sent=mail.trySend(address,raw,false);
        return Map.of("verificationRequired",true,"message",mail.verificationNotice(sent));
    }

    @PostMapping("/verify")
    Map<String,String> verify(@Valid @RequestBody Token input,HttpServletRequest req) {
        throttle.check("verify:"+req.getRemoteAddr(),30);
        signup.verify(input.token());
        return Map.of("message","邮箱已验证");
    }

    @PostMapping("/resend")
    Map<String,String> resend(@Valid @RequestBody EmailInput input,HttpServletRequest req) {
        String email=Accounts.normalize(input.email());
        if (signup.localAccess()) return Map.of("message","当前开发环境无需验证，请直接登录。");
        throttle.check("resend-ip:"+req.getRemoteAddr(),20);
        throttle.check("resend:"+email,3);
        String token=signup.issue(email);
        if(token!=null) mail.trySend(email,token,false);
        return Map.of("message",mail.local()?"本地模式：若账号待验证，请查看 .local/mail，不会发送到真实邮箱。"
            :"已受理重发请求。若账号待验证，请检查邮箱和垃圾邮件。");
    }
}
