package com.farmdirect.auth.service;

import java.util.Date;
import javax.crypto.SecretKey;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.farmdirect.auth.model.AuthUser;

@Service
public class TokenService {
    private static final long LIFETIME_MS = 3_600_000;
    private final SecretKey key;
    public TokenService(@Value("${farmdirect.jwt.secret}") String secret) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
    }
    public String create(AuthUser user) {
        Date now = new Date();
        var builder = Jwts.builder().subject(user.getEmail()).claim("role", user.getRole().name())
                .claim("userId", user.getId());
        if (user.getProfileId() != null) builder.claim("profileId", user.getProfileId());
        return builder.issuedAt(now).expiration(new Date(now.getTime()+LIFETIME_MS))
                .signWith(key, Jwts.SIG.HS256).compact();
    }
    public long lifetimeSeconds() { return LIFETIME_MS / 1000; }
}
