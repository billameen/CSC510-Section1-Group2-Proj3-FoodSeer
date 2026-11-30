package FoodSeer.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;
import java.nio.charset.StandardCharsets;

/**
 * Provides a token for the user.
 */
@Component
public class JwtTokenProvider {

    /** Signing secret, from APP_JWT_SECRET (see application.properties). */
    @Value("${app.jwt-secret}")
    private String jwtSecret;

    /** How long a login lasts, in milliseconds. */
    @Value("${app.jwt-expiration-milliseconds}")
    private Long jwtExpirationDate;

    /**
     * Stops startup with a clear message when the secret is missing or too
     * short to sign with, instead of a WeakKeyException on the first login.
     * There is deliberately no default: a secret everyone knows would let
     * anyone forge a login token.
     */
    @PostConstruct
    void checkSecret () {
        if ( jwtSecret == null || jwtSecret.isBlank() ) {
            throw new IllegalStateException( "APP_JWT_SECRET is not set. Put a random value in .env "
                    + "(see .env.example), for example the output of `openssl rand -hex 32`." );
        }
        try {
            key();
        } catch ( final WeakKeyException e ) {
            throw new IllegalStateException( "APP_JWT_SECRET is too short to sign tokens: use at least "
                    + "32 characters, for example the output of `openssl rand -hex 32`.", e );
        }
    }

    /**
     * Generates the token
     * @param authentication authentication object
     * @return the generated token
     */
    public String generateToken(Authentication authentication) {
        String username = authentication.getName();

        Date currentDate = new Date();
        Date expireDate = new Date(currentDate.getTime() + jwtExpirationDate);


        return Jwts.builder()
                .setSubject(username)
                .setIssuedAt(currentDate)
                .setExpiration(expireDate)
                .signWith(key())
                .compact();
    }

    private SecretKey key() {
        // jwtSecret in properties might be base64, hex, or plain text.
        try {
            // Try base64 first
            return Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret));
        } catch ( final Exception e ) {
            // If it's hex, decode hex string to bytes
            if ( jwtSecret.matches("[0-9a-fA-F]+") && (jwtSecret.length() % 2 == 0) ) {
                final int len = jwtSecret.length();
                final byte[] data = new byte[len / 2];
                for ( int i = 0; i < len; i += 2 ) {
                    data[i / 2] = (byte) ( (Character.digit(jwtSecret.charAt(i), 16) << 4)
                            + Character.digit(jwtSecret.charAt(i + 1), 16) );
                }
                return Keys.hmacShaKeyFor(data);
            }

            // Fallback to raw bytes of the string
            return Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * Returns the username
     * @param token token to use for authentication
     * @return the username that is authenticated
     */
    public String getUsername(String token) {
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(key())
                .build()
                .parseClaimsJws(token)
                .getBody();

        return claims.getSubject(); //username

    }

    /**
     * Checks the token is valid.
     * @param token token to check
     * @return true if the signature and expiry are valid, false otherwise
     */
    public boolean validateToken(String token) {
        try {
            Jwts.parserBuilder()
                    .setSigningKey(key())
                    .build()
                    .parseClaimsJws(token);
            return true;
        } catch (final JwtException | IllegalArgumentException e) {
            // Expired, tampered, malformed or empty: the caller is simply not
            // authenticated. Never let this surface as a 500.
            return false;
        }
    }
}
