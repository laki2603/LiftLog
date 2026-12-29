package io.liftlog.backend;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
/** Single-owner bootstrap for personal hosting, not public registration. */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {
    record Login(String username,String password){}
    private final String username,password;
    private final JwtEncoder jwt;
    private Instant window=Instant.EPOCH;private int attempts;
    AuthController(@Value("${app.owner.username}")String username,@Value("${app.owner.password}")String password,JwtEncoder jwt){
        if(password.length()<16||username.isBlank()||username.length()>128)throw new IllegalStateException("Set LIFTLOG_PASSWORD to at least 16 characters and a valid owner username");
        this.username=username;this.password=password;this.jwt=jwt;
    }
    @PostMapping("/token")
    synchronized Map<String,Object> token(@RequestBody Login login){
        Instant now=Instant.now();
        if(window.plusSeconds(60).isBefore(now)){window=now;attempts=0;}
        if(attempts>=10)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Try later");
        attempts++;
        if(login.username()==null||login.password()==null||login.password().length()>1024||
           !MessageDigest.isEqual(password.getBytes(StandardCharsets.UTF_8),login.password().getBytes(StandardCharsets.UTF_8))||!username.equals(login.username()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        attempts=0;
        var claims=JwtClaimsSet.builder().issuer("liftlog-personal").subject(username).issuedAt(now).expiresAt(now.plus(Duration.ofHours(12))).build();
        return Map.of("token",jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue(),"expiresIn",43200);
    }
}
