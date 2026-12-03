package com.turbo.system.identity.service;

import com.turbo.system.common.error.BusinessException;
import com.turbo.system.common.error.ErrorCode;
import com.turbo.system.common.security.SecurityUtils;
import com.turbo.system.common.security.UserPrincipal;
import com.turbo.system.identity.dto.TokenResponse;
import com.turbo.system.identity.dto.UserResponse;
import com.turbo.system.identity.entity.RefreshToken;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.RefreshTokenRepository;
import com.turbo.system.identity.repository.UserRepository;
import com.turbo.system.security.JwtProperties;
import com.turbo.system.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int REFRESH_TOKEN_BYTES = 48;
    private static final String TOKEN_TYPE = "Bearer";

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;

    public AuthService(UserRepository userRepository, RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder, JwtService jwtService, JwtProperties jwtProperties) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
    }

    @Transactional
    public TokenResponse login(String username, String rawPassword) {
        User user = userRepository.findByUsername(username)
                .filter(candidate -> passwordEncoder.matches(rawPassword, candidate.getPasswordHash()))
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_CREDENTIALS));
        if (!user.isEnabled()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号已被禁用");
        }
        return issueTokens(user);
    }

    @Transactional
    public TokenResponse refresh(String rawToken) {
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash(rawToken))
                .orElseThrow(() -> new BusinessException(ErrorCode.TOKEN_INVALID));
        if (stored.isRevoked() || !stored.getExpiresAt().isAfter(Instant.now())) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_REVOKED);
        }
        User user = userRepository.findById(stored.getUserId())
                .filter(User::isEnabled)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED, "账号已被禁用或不存在"));
        stored.setRevoked(true);
        refreshTokenRepository.save(stored);
        return issueTokens(user);
    }

    @Transactional
    public void logout(String rawToken) {
        refreshTokenRepository.findByTokenHash(hash(rawToken)).ifPresent(stored -> {
            if (!stored.isRevoked()) {
                stored.setRevoked(true);
                refreshTokenRepository.save(stored);
            }
        });
    }

    @Transactional(readOnly = true)
    public UserResponse currentUser() {
        UserPrincipal principal = SecurityUtils.currentUser();
        if (principal.id() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        User user = userRepository.findById(principal.id())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return UserResponse.from(user);
    }

    private TokenResponse issueTokens(User user) {
        JwtService.IssuedAccessToken accessToken = jwtService.issueAccessToken(user);
        String rawRefreshToken = generateRefreshToken();
        RefreshToken entity = new RefreshToken();
        entity.setUserId(user.getId());
        entity.setTokenHash(hash(rawRefreshToken));
        entity.setExpiresAt(Instant.now().plus(jwtProperties.refreshTokenTtl()));
        refreshTokenRepository.save(entity);
        return new TokenResponse(accessToken.token(), rawRefreshToken, TOKEN_TYPE, accessToken.expiresIn(),
                UserResponse.from(user));
    }

    private static String generateRefreshToken() {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
