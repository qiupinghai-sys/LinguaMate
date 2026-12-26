package com.linguamate.auth;

import com.linguamate.common.ApiFailure;
import static com.linguamate.common.ApiFailure.Code.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
class SessionApi {
    private final Accounts accounts;
    private final PasswordEncoder passwords;
    private final String dummy;
    private final Throttle throttle;
    SessionApi(Accounts accounts,PasswordEncoder passwords,Throttle throttle) {
        this.accounts=accounts;
        this.passwords=passwords;
        this.throttle=throttle;
        dummy=passwords.encode(UUID.randomUUID().toString());
    }

    record Login(@NotBlank @Email @Size(max=254) String email, @NotEmpty @Size(max=128) String password) {}

    @GetMapping("/auth/csrf")
    Map<String,String> token(CsrfToken csrf) { return Map.of("token",csrf.getToken()); }

    @PostMapping("/auth/login")
    Accounts.Profile login(@Valid @RequestBody Login login, HttpServletRequest request) {
        throttle.check("login-ip:"+request.getRemoteAddr(),30);
        throttle.check("login:"+Accounts.normalize(login.email()),8);
        var account=accounts.find(login.email()).orElse(null);
        if (!passwords.matches(login.password(),account==null?dummy:account.hash()) || account==null)
            throw new ApiFailure(INVALID_CREDENTIALS);
        if ("DISABLED".equals(account.status())) throw new ApiFailure(ACCOUNT_DISABLED);
        var key=new Accounts.Identity(account.profile().id(),account.version());
        var user=accounts.active(key).orElseThrow(()->new ApiFailure(EMAIL_UNVERIFIED));
        request.getSession().invalidate();
        request.getSession(true).setAttribute(AuthSecurity.KEY,key);
        return user;
    }

    @GetMapping("/me")
    Accounts.Profile me(@AuthenticationPrincipal Accounts.Profile profile) { return profile; }

    @PostMapping("/auth/logout")
    Map<String,String> logout(HttpServletRequest request) {
        request.getSession().invalidate();
        return Map.of("message","已退出登录");
    }
}
